package dev.yggdrasil.core.evaluator;

import java.lang.reflect.Array;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Case-insensitive text, blankness, and fuzzy similarity (Levenshtein) evaluators.
 */
public final class TextOperators {

    private static final double DEFAULT_MIN_SIMILARITY = 0.80;

    private TextOperators() {
    }

    static boolean equalsIgnoreCase(Object actual, Object expected) {
        if (actual == expected) {
            return true;
        }
        if (actual == null || expected == null) {
            return false;
        }
        if (actual instanceof CharSequence a && expected instanceof CharSequence e) {
            return a.toString().equalsIgnoreCase(e.toString());
        }
        return false;
    }

    static boolean containsIgnoreCase(Object actual, Object expected) {
        if (actual instanceof CharSequence a && expected instanceof CharSequence e) {
            return a.toString().toLowerCase(Locale.ROOT)
                .contains(e.toString().toLowerCase(Locale.ROOT));
        }
        return false;
    }

    static boolean startsWithIgnoreCase(Object actual, Object expected) {
        if (actual instanceof CharSequence a && expected instanceof CharSequence e) {
            return a.toString().toLowerCase(Locale.ROOT)
                .startsWith(e.toString().toLowerCase(Locale.ROOT));
        }
        return false;
    }

    static boolean endsWithIgnoreCase(Object actual, Object expected) {
        if (actual instanceof CharSequence a && expected instanceof CharSequence e) {
            return a.toString().toLowerCase(Locale.ROOT)
                .endsWith(e.toString().toLowerCase(Locale.ROOT));
        }
        return false;
    }

    static boolean isBlank(Object value) {
        if (value == null) {
            return true;
        }
        if (value instanceof CharSequence seq) {
            return seq.toString().isBlank();
        }
        if (value instanceof Collection<?> col) {
            return col.isEmpty();
        }
        if (value instanceof Map<?, ?> map) {
            return map.isEmpty();
        }
        if (value.getClass().isArray()) {
            return Array.getLength(value) == 0;
        }
        return false;
    }

    static boolean isEmpty(Object value) {
        if (value == null) {
            return true;
        }
        if (value instanceof CharSequence seq) {
            return seq.isEmpty();
        }
        if (value instanceof Collection<?> col) {
            return col.isEmpty();
        }
        if (value instanceof Map<?, ?> map) {
            return map.isEmpty();
        }
        if (value.getClass().isArray()) {
            return Array.getLength(value) == 0;
        }
        return false;
    }

    /**
     * Evaluates normalized Levenshtein similarity in {@code [0.0, 1.0]} (case-insensitive, trimmed).
     * <p>
     * Expected format:
     * <ul>
     *   <li>{@code "target string"} (uses default {@code minSimilarity = 0.80})</li>
     *   <li>{@code ["target string", 0.85]}</li>
     *   <li>{@code {"target": "target string", "minSimilarity": 0.85}}</li>
     * </ul>
     */
    public static boolean isValidFuzzyExpected(Object expected) {
        if (expected == null) {
            return false;
        }
        if (expected instanceof CharSequence seq) {
            return !seq.toString().isBlank();
        }
        if (expected instanceof List<?> list && !list.isEmpty() && list.get(0) instanceof CharSequence seq && !seq.toString().isBlank()) {
            if (list.size() == 1) {
                return true;
            }
            if (list.size() == 2 && list.get(1) instanceof Number num) {
                double d = num.doubleValue();
                return Double.isFinite(d) && d >= 0.0 && d <= 1.0;
            }
            return false;
        }
        if (expected instanceof Map<?, ?> map) {
            Object rawTarget = map.containsKey("target") ? map.get("target") : map.get("value");
            if (!(rawTarget instanceof CharSequence seq) || seq.toString().isBlank()) {
                return false;
            }
            Object rawThreshold = map.containsKey("minSimilarity") ? map.get("minSimilarity") : map.get("threshold");
            if (rawThreshold == null) {
                return true;
            }
            if (rawThreshold instanceof Number num) {
                double d = num.doubleValue();
                return Double.isFinite(d) && d >= 0.0 && d <= 1.0;
            }
            return false;
        }
        return false;
    }

    static boolean fuzzyMatch(Object actual, Object expected) {
        if (!(actual instanceof CharSequence actualSeq) || expected == null) {
            return false;
        }

        String target;
        double minSimilarity = DEFAULT_MIN_SIMILARITY;

        if (expected instanceof CharSequence seq) {
            target = seq.toString();
        } else if (expected instanceof List<?> list && !list.isEmpty() && list.get(0) != null) {
            target = list.get(0).toString();
            if (list.size() >= 2 && list.get(1) instanceof Number num) {
                minSimilarity = num.doubleValue();
            }
        } else if (expected instanceof Map<?, ?> map) {
            Object rawTarget = map.containsKey("target") ? map.get("target") : map.get("value");
            if (rawTarget == null) {
                return false;
            }
            target = rawTarget.toString();
            Object rawThreshold = map.containsKey("minSimilarity") ? map.get("minSimilarity") : map.get("threshold");
            if (rawThreshold instanceof Number num) {
                minSimilarity = num.doubleValue();
            }
        } else {
            return false;
        }

        if (minSimilarity < 0.0 || minSimilarity > 1.0 || Double.isNaN(minSimilarity)) {
            return false;
        }

        double similarity = normalizedSimilarity(actualSeq.toString(), target);
        return similarity >= minSimilarity;
    }

    static double normalizedSimilarity(String rawA, String rawB) {
        String a = rawA.trim().toLowerCase(Locale.ROOT);
        String b = rawB.trim().toLowerCase(Locale.ROOT);
        int maxLen = Math.max(a.length(), b.length());
        if (maxLen == 0) {
            return 1.0;
        }
        int distance = levenshteinDistance(a, b);
        return 1.0 - ((double) distance / maxLen);
    }

    private static int levenshteinDistance(String a, String b) {
        int m = a.length();
        int n = b.length();
        int[][] dp = new int[m + 1][n + 1];

        for (int i = 0; i <= m; i++) {
            dp[i][0] = i;
        }
        for (int j = 0; j <= n; j++) {
            dp[0][j] = j;
        }

        for (int i = 1; i <= m; i++) {
            char ca = a.charAt(i - 1);
            for (int j = 1; j <= n; j++) {
                char cb = b.charAt(j - 1);
                int cost = (ca == cb) ? 0 : 1;
                int value = Math.min(
                    Math.min(dp[i - 1][j] + 1, dp[i][j - 1] + 1),
                    dp[i - 1][j - 1] + cost
                );
                // Optimal String Alignment (Damerau-Levenshtein) for adjacent character transpositions
                if (i > 1 && j > 1 && ca == b.charAt(j - 2) && a.charAt(i - 2) == cb) {
                    value = Math.min(value, dp[i - 2][j - 2] + 1);
                }
                dp[i][j] = value;
            }
        }
        return dp[m][n];
    }
}
