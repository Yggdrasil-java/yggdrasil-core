package dev.yggdrasil.core.evaluator;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Network (IPv4/IPv6 CIDR without DNS lookups) and geolocation (Haversine distance in km) evaluators.
 */
public final class NetworkAndGeoOperators {

    private static final double EARTH_RADIUS_KM = 6371.0088;

    private NetworkAndGeoOperators() {
    }

    /**
     * Checks whether {@code actual} IP literal matches a single CIDR string (e.g. {@code "10.0.0.0/8"})
     * or any CIDR in a collection/array of CIDR strings.
     */
    static boolean ipInCidr(Object actual, Object expected) {
        if (!(actual instanceof CharSequence ipSeq) || expected == null) {
            return false;
        }
        byte[] ipBytes = parseIpLiteral(ipSeq.toString().trim());
        if (ipBytes == null) {
            return false;
        }

        if (expected instanceof CharSequence cidrSeq) {
            return matchesCidr(ipBytes, cidrSeq.toString().trim());
        }
        if (expected instanceof Collection<?> || expected.getClass().isArray()) {
            for (Object item : DefaultOperators.toList(expected)) {
                if (item instanceof CharSequence cidrSeq && matchesCidr(ipBytes, cidrSeq.toString().trim())) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean isValidCidr(String cidr) {
        if (cidr == null || cidr.isBlank()) {
            return false;
        }
        int slash = cidr.indexOf('/');
        if (slash <= 0 || slash == cidr.length() - 1) {
            return false;
        }
        byte[] networkBytes = parseIpLiteral(cidr.substring(0, slash).trim());
        if (networkBytes == null) {
            return false;
        }
        int maxBits = networkBytes.length * 8;
        try {
            int prefixLen = Integer.parseInt(cidr.substring(slash + 1).trim());
            return prefixLen >= 0 && prefixLen <= maxBits;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static boolean matchesCidr(byte[] ipBytes, String cidr) {
        int slash = cidr.indexOf('/');
        if (slash <= 0 || slash == cidr.length() - 1) {
            return false;
        }
        byte[] networkBytes = parseIpLiteral(cidr.substring(0, slash).trim());
        if (networkBytes == null || networkBytes.length != ipBytes.length) {
            return false;
        }

        int prefixLen;
        try {
            prefixLen = Integer.parseInt(cidr.substring(slash + 1).trim());
        } catch (NumberFormatException e) {
            return false;
        }
        int maxBits = networkBytes.length * 8;
        if (prefixLen < 0 || prefixLen > maxBits) {
            return false;
        }

        int fullBytes = prefixLen / 8;
        int remainingBits = prefixLen % 8;

        for (int i = 0; i < fullBytes; i++) {
            if (ipBytes[i] != networkBytes[i]) {
                return false;
            }
        }
        if (remainingBits > 0) {
            int mask = 0xFF << (8 - remainingBits);
            return (ipBytes[fullBytes] & mask) == (networkBytes[fullBytes] & mask);
        }
        return true;
    }

    /**
     * Parses strictly numeric IPv4 or IPv6 literals without ever triggering a DNS lookup.
     */
    private static byte[] parseIpLiteral(String ip) {
        if (ip == null || ip.isEmpty()) {
            return null;
        }
        if (ip.indexOf(':') >= 0) {
            // Strict IPv6 literal character whitelist (prevents hostname resolution)
            for (int i = 0; i < ip.length(); i++) {
                char c = ip.charAt(i);
                boolean valid = (c >= '0' && c <= '9')
                    || (c >= 'a' && c <= 'f')
                    || (c >= 'A' && c <= 'F')
                    || c == ':' || c == '.';
                if (!valid) {
                    return null;
                }
            }
            try {
                return InetAddress.getByName(ip).getAddress();
            } catch (UnknownHostException e) {
                return null;
            }
        }
        return parseIpv4(ip);
    }

    private static byte[] parseIpv4(String ip) {
        String[] parts = ip.split("\\.", -1);
        if (parts.length != 4) {
            return null;
        }
        byte[] bytes = new byte[4];
        for (int i = 0; i < 4; i++) {
            String p = parts[i];
            if (p.isEmpty() || p.length() > 3) {
                return null;
            }
            int octet = 0;
            for (int j = 0; j < p.length(); j++) {
                char c = p.charAt(j);
                if (c < '0' || c > '9') {
                    return null;
                }
                octet = octet * 10 + (c - '0');
            }
            if (octet > 255) {
                return null;
            }
            bytes[i] = (byte) octet;
        }
        return bytes;
    }

    /**
     * Evaluates whether {@code actual} coordinate is farther than {@code km} from the expected target coordinate.
     * <p>
     * Actual coordinate formats: {@code [lat, lon]}, {@code {"lat": ..., "lon": ...}},
     * {@code {"latitude": ..., "longitude": ...}}, or {@code "lat,lon"}.
     * Expected target formats: {@code [lat, lon, km]} or
     * {@code {"lat": ..., "lon": ..., "km": ...}} (also accepts {@code radiusKm} / {@code distanceKm}).
     */
    static boolean geoDistanceGreaterThan(Object actual, Object expected) {
        GeolocationPoint origin = parsePoint(actual);
        GeolocationTarget target = parseTarget(expected);
        if (origin == null || target == null) {
            return false;
        }
        return haversineKm(
            origin.latitude(), origin.longitude(),
            target.point().latitude(), target.point().longitude()
        ) > target.radiusKilometers();
    }

    static boolean geoWithinRadius(Object actual, Object expected) {
        GeolocationPoint origin = parsePoint(actual);
        GeolocationTarget target = parseTarget(expected);
        if (origin == null || target == null) {
            return false;
        }
        return haversineKm(
            origin.latitude(), origin.longitude(),
            target.point().latitude(), target.point().longitude()
        ) <= target.radiusKilometers();
    }

    public static boolean isValidGeoTarget(Object value) {
        return parseTarget(value) != null;
    }

    /**
     * Computes great-circle Haversine distance in km between two coordinate values
     * ({@code [lat, lon]}, {@code {"lat", "lon"}}, or {@code "lat,lon"}), or {@code null}
     * if either coordinate is missing or invalid.
     */
    public static Double distanceKm(Object coordA, Object coordB) {
        GeolocationPoint p1 = parsePoint(coordA);
        GeolocationPoint p2 = parsePoint(coordB);
        if (p1 == null || p2 == null) {
            return null;
        }
        return haversineKm(p1.latitude(), p1.longitude(), p2.latitude(), p2.longitude());
    }

    public static double haversineKm(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double rLat1 = Math.toRadians(lat1);
        double rLat2 = Math.toRadians(lat2);

        double sinLat = Math.sin(dLat / 2.0);
        double sinLon = Math.sin(dLon / 2.0);
        double a = sinLat * sinLat + Math.cos(rLat1) * Math.cos(rLat2) * sinLon * sinLon;
        double c = 2.0 * Math.atan2(Math.sqrt(a), Math.sqrt(Math.max(0.0, 1.0 - a)));
        return EARTH_RADIUS_KM * c;
    }

    private static GeolocationPoint parsePoint(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Map<?, ?> map) {
            Double lat = readDouble(map, "lat", "latitude");
            Double lon = readDouble(map, "lon", "longitude");
            return buildPoint(lat, lon);
        }
        if (value instanceof Collection<?> || value.getClass().isArray()) {
            List<Object> list = DefaultOperators.toList(value);
            if (list.size() >= 2 && list.get(0) instanceof Number a && list.get(1) instanceof Number b) {
                return buildPoint(a.doubleValue(), b.doubleValue());
            }
        }
        if (value instanceof CharSequence seq) {
            String[] parts = seq.toString().split(",", -1);
            if (parts.length == 2) {
                try {
                    return buildPoint(Double.parseDouble(parts[0].trim()), Double.parseDouble(parts[1].trim()));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return null;
    }

    private static GeolocationTarget parseTarget(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Map<?, ?> map) {
            GeolocationPoint point = map.containsKey("origin")
                ? parsePoint(map.get("origin"))
                : parsePoint(map);
            Double km = readDouble(map, "km", "radiusKm", "distanceKm");
            if (point == null || km == null || km < 0 || !Double.isFinite(km)) {
                return null;
            }
            return new GeolocationTarget(point, km);
        }
        if (value instanceof Collection<?> || value.getClass().isArray()) {
            List<Object> list = DefaultOperators.toList(value);
            if (list.size() == 3
                && list.get(0) instanceof Number lat
                && list.get(1) instanceof Number lon
                && list.get(2) instanceof Number km) {
                GeolocationPoint point = buildPoint(lat.doubleValue(), lon.doubleValue());
                double radius = km.doubleValue();
                if (point != null && radius >= 0 && Double.isFinite(radius)) {
                    return new GeolocationTarget(point, radius);
                }
            }
        }
        return null;
    }

    private static GeolocationPoint buildPoint(Double lat, Double lon) {
        if (lat == null || lon == null || !Double.isFinite(lat) || !Double.isFinite(lon)) {
            return null;
        }
        if (lat < -90.0 || lat > 90.0 || lon < -180.0 || lon > 180.0) {
            return null;
        }
        return new GeolocationPoint(lat, lon);
    }

    private static Double readDouble(Map<?, ?> map, String... keys) {
        for (String key : keys) {
            Object val = map.get(key);
            if (val instanceof Number num) {
                return num.doubleValue();
            }
        }
        return null;
    }
}
