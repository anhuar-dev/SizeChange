package dev.anhuar.db;

import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

// A fixed set of single-thread executors. A player always maps to the same one,
// which keeps their operations in order while different players run in parallel.
final class DatabaseThreads {

    private static final long SHUTDOWN_SECONDS = 10;

    private final ExecutorService[] threads;

    DatabaseThreads(String name, int count) {
        threads = new ExecutorService[count];
        for (int i = 0; i < count; i++) {
            String threadName = "SizeChange-" + name + "-" + i;
            threads[i] = Executors.newSingleThreadExecutor(task -> {
                Thread thread = new Thread(task, threadName);
                thread.setDaemon(true);
                return thread;
            });
        }
    }

    <T> CompletableFuture<T> submit(UUID uuid, Callable<T> work) {
        return submit(threads[Math.floorMod(uuid.hashCode(), threads.length)], work);
    }

    <T> CompletableFuture<T> submit(Callable<T> work) {
        return submit(threads[0], work);
    }

    private static <T> CompletableFuture<T> submit(ExecutorService thread, Callable<T> work) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return work.call();
            } catch (Exception e) {
                throw new CompletionException(e);
            }
        }, thread);
    }

    // Runs what is already queued, for at most SHUTDOWN_SECONDS in total.
    // Returns false if something was still pending.
    boolean shutdown() {
        for (ExecutorService thread : threads) {
            thread.shutdown();
        }
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(SHUTDOWN_SECONDS);
        boolean finished = true;
        try {
            for (ExecutorService thread : threads) {
                finished &= thread.awaitTermination(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
        return finished;
    }
}
