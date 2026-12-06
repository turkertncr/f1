package org.app.f1.service;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

public interface SingleFlightLoader<T> {

    default List<T> loadData(int sessionKey, int driverNumber, int lapNumber,
                             ConcurrentHashMap<String, CompletableFuture<List<T>>> o) {
        String key = generateKey(sessionKey, driverNumber, lapNumber);
        CompletableFuture<List<T>> mine = new CompletableFuture<>();
        CompletableFuture<List<T>> existing = o.putIfAbsent(key, mine);
        if (existing != null) {
            return await(existing);
        }

        try {
            List<T> result = doFlightTask(sessionKey, driverNumber, lapNumber);
            mine.complete(result);
            return result;
        } catch (Throwable t) {
            mine.completeExceptionally(t);
            throw t;
        } finally {
            o.remove(key, mine);
        }
    }

    private String generateKey(int sessionKey, int driverNumber, int lapNumber) {
        return String.format("%d:%d:%d", sessionKey, driverNumber, lapNumber);
    }

    List<T> doFlightTask(int sessionKey, int driverNumber, int lapNumber);

    private static <T> T await(CompletableFuture<T> future) {
        try {
            return future.copy().orTimeout(30, TimeUnit.SECONDS).join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof RuntimeException re) throw re;
            if (e.getCause() instanceof Error err) throw err;
            throw e;
        }
    }
}
