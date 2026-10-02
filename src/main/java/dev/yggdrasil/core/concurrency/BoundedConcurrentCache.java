package dev.yggdrasil.core.concurrency;

import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Function;

/**
 * Virtual-thread-friendly bounded cache backed by {@link ConcurrentHashMap}.
 * <p>
 * Lookups are completely lock-free (no {@code synchronized} monitor contention across thousands
 * of concurrent virtual threads), while insertion enforces an approximate upper bound via FIFO
 * eviction to prevent unbounded memory growth.
 */
public final class BoundedConcurrentCache<K, V> {

    private final int maxSize;
    private final ConcurrentHashMap<K, V> map;
    private final ConcurrentLinkedQueue<K> evictionQueue = new ConcurrentLinkedQueue<>();

    public BoundedConcurrentCache(int maxSize) {
        if (maxSize < 1) {
            throw new IllegalArgumentException("maxSize must be >= 1");
        }
        this.maxSize = maxSize;
        this.map = new ConcurrentHashMap<>(Math.min(maxSize, 256));
    }

    public V get(K key) {
        return key == null ? null : map.get(key);
    }

    public V getOrCompute(K key, Function<K, V> loader) {
        Objects.requireNonNull(key, "key must not be null");
        Objects.requireNonNull(loader, "loader must not be null");

        V existing = map.get(key);
        if (existing != null) {
            return existing;
        }

        V computed = loader.apply(key);
        if (computed == null) {
            return null;
        }

        V previous = map.putIfAbsent(key, computed);
        if (previous != null) {
            return previous;
        }

        evictionQueue.offer(key);
        evictIfNeeded();
        return computed;
    }

    private void evictIfNeeded() {
        while (map.size() > maxSize) {
            K oldest = evictionQueue.poll();
            if (oldest == null) {
                break;
            }
            map.remove(oldest);
        }
    }

    public int size() {
        return map.size();
    }
}
