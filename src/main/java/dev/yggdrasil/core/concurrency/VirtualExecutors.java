package dev.yggdrasil.core.concurrency;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadFactory;

/**
 * Structured, bounded Java 25 Virtual Thread execution helper.
 * <p>
 * Best practices enforced:
 * <ul>
 *   <li>Named virtual threads ({@code yggdrasil-vt-*}) for clear observability and JFR profiling</li>
 *   <li>Per-call {@link ExecutorService} lifecycle via try-with-resources (never pools virtual threads)</li>
 *   <li>Optional {@link Semaphore} concurrency cap to protect downstream stores/I/O from unbounded fan-out</li>
 *   <li>Preserves input ordering and restores interrupt flags cleanly</li>
 * </ul>
 */
public final class VirtualExecutors {

    private static final ThreadFactory VIRTUAL_THREAD_FACTORY = Thread.ofVirtual()
        .name("yggdrasil-vt-", 0)
        .factory();

    private VirtualExecutors() {
    }

    public static ExecutorService newExecutor() {
        return Executors.newThreadPerTaskExecutor(VIRTUAL_THREAD_FACTORY);
    }

    /**
     * Executes all tasks concurrently on named virtual threads and returns results in the exact
     * same order as {@code tasks}. Limits simultaneous active tasks to {@code maxConcurrency}
     * when {@code maxConcurrency > 0}.
     */
    public static <T> List<T> runAll(List<? extends Callable<T>> tasks, int maxConcurrency) {
        Objects.requireNonNull(tasks, "tasks must not be null");
        if (tasks.isEmpty()) {
            return List.of();
        }
        if (tasks.size() == 1) {
            try {
                return List.of(tasks.get(0).call());
            } catch (RuntimeException e) {
                throw e;
            } catch (Exception e) {
                throw new IllegalStateException("Virtual thread task failed", e);
            }
        }

        Semaphore limiter = maxConcurrency > 0 ? new Semaphore(maxConcurrency) : null;
        List<Future<T>> futures = new ArrayList<>(tasks.size());

        try (ExecutorService executor = newExecutor()) {
            for (Callable<T> task : tasks) {
                futures.add(executor.submit(() -> {
                    if (limiter == null) {
                        return task.call();
                    }
                    limiter.acquire();
                    try {
                        return task.call();
                    } finally {
                        limiter.release();
                    }
                }));
            }

            List<T> results = new ArrayList<>(tasks.size());
            for (Future<T> future : futures) {
                results.add(future.get());
            }
            return results;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            cancelAll(futures);
            throw new IllegalStateException("Virtual thread execution interrupted", e);
        } catch (ExecutionException e) {
            cancelAll(futures);
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException re) {
                throw re;
            }
            throw new IllegalStateException("Virtual thread task failed", cause);
        }
    }

    private static <T> void cancelAll(List<Future<T>> futures) {
        for (Future<T> future : futures) {
            future.cancel(true);
        }
    }
}
