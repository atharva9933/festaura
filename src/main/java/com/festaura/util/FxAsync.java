package com.festaura.util;

import javafx.application.Platform;
import javafx.concurrent.Task;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Runs blocking work (DB, bcrypt, email, ML...) off the JavaFX thread and
 * delivers the result or error back on the FX thread.
 */
public final class FxAsync {

    private static final ExecutorService POOL = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "festaura-worker");
        t.setDaemon(true);
        return t;
    });

    private FxAsync() {
    }

    public static <T> void run(Callable<T> work, Consumer<T> onSuccess, Consumer<Throwable> onError) {
        Task<T> task = new Task<>() {
            @Override
            protected T call() throws Exception {
                return work.call();
            }
        };
        task.setOnSucceeded(e -> onSuccess.accept(task.getValue()));
        task.setOnFailed(e -> {
            Throwable ex = task.getException();
            if (onError != null) {
                onError.accept(ex);
            } else if (ex != null) {
                ex.printStackTrace();
            }
        });
        POOL.submit(task);
    }

    /** Readable message for an error thrown by a worker (unwraps ExceptionInInitializerError etc.). */
    public static String message(Throwable ex) {
        Throwable t = ex;
        // unwrap wrappers that add nothing: no message, or a message that is just the cause's toString()
        while (t.getCause() != null && (t instanceof ExceptionInInitializerError || t.getMessage() == null
                || t.getMessage().equals(t.getCause().toString()))) {
            t = t.getCause();
        }
        return t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
    }

    public static void ui(Runnable r) {
        if (Platform.isFxApplicationThread()) r.run(); else Platform.runLater(r);
    }
}
