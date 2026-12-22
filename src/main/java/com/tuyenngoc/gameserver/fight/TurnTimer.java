package com.tuyenngoc.gameserver.fight;

import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * The only turn timer of a fight: turn timeout, shot wait and boss delay all go through it.
 * Scheduling replaces whatever was pending, and {@link #cancel()} invalidates it.
 * <p>
 * Must be used only from the fight loop thread, which is also the executor running the tasks.
 */
public class TurnTimer {
    private final ScheduledExecutorService executor;
    private ScheduledFuture<?> pending;
    private long generation;

    public TurnTimer(ScheduledExecutorService executor) {
        this.executor = executor;
    }

    public void schedule(long delayMs, Runnable task) {
        cancel();
        long expected = generation;
        // cancel(false) không dừng được task đã được lấy ra khỏi hàng đợi, nên so generation để bỏ qua task cũ
        pending = executor.schedule(() -> {
            if (expected == generation) {
                task.run();
            }
        }, delayMs, TimeUnit.MILLISECONDS);
    }

    public void cancel() {
        generation++;
        if (pending != null) {
            pending.cancel(false);
            pending = null;
        }
    }
}
