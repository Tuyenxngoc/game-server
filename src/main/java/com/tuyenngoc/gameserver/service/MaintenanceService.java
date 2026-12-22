package com.tuyenngoc.gameserver.service;

import com.tuyenngoc.gameserver.network.MessageSender;
import com.tuyenngoc.gameserver.server.ServerManager;
import lombok.extern.slf4j.Slf4j;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

@Slf4j
public class MaintenanceService {
    public static final int RECOMMENDED_MIN_SECONDS = 180;

    private final ServerManager serverManager;
    private final MessageSender messageSender;
    private final Runnable shutdownAction;
    private final long tickPeriodMillis;
    private final ScheduledExecutorService scheduler;

    private final AtomicInteger remainingSeconds = new AtomicInteger(0);
    private ScheduledFuture<?> countdownTask;

    public MaintenanceService(ServerManager serverManager, MessageSender messageSender) {
        this(serverManager, messageSender, () -> {
            serverManager.stop();
            System.exit(0);
        }, 1000L);
    }

    MaintenanceService(ServerManager serverManager,
                       MessageSender messageSender,
                       Runnable shutdownAction,
                       long tickPeriodMillis) {
        this.serverManager = serverManager;
        this.messageSender = messageSender;
        this.shutdownAction = shutdownAction;
        this.tickPeriodMillis = tickPeriodMillis;
        this.scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "MaintenanceScheduler");
            thread.setDaemon(true);
            return thread;
        });
    }

    public synchronized boolean startCountdown(int seconds) {
        if (seconds <= 0) {
            throw new IllegalArgumentException("Countdown seconds must be positive.");
        }
        if (isScheduled()) {
            return false;
        }

        serverManager.setMaintenanceMode(true);
        remainingSeconds.set(seconds);
        broadcastMaintenanceNotice(seconds);
        log.info("Maintenance countdown started: {} seconds.", seconds);

        countdownTask = scheduler.scheduleAtFixedRate(this::onTick, tickPeriodMillis, tickPeriodMillis, TimeUnit.MILLISECONDS);
        return true;
    }

    public synchronized boolean cancel() {
        if (!isScheduled()) {
            return false;
        }

        countdownTask.cancel(false);
        countdownTask = null;
        remainingSeconds.set(0);
        serverManager.setMaintenanceMode(false);

        messageSender.sendServerInfo(null, "Lịch bảo trì server đã được hủy.", true);
        log.info("Maintenance countdown cancelled.");
        return true;
    }

    public synchronized boolean isScheduled() {
        return countdownTask != null && !countdownTask.isDone() && !countdownTask.isCancelled();
    }

    public int getRemainingSeconds() {
        return Math.max(0, remainingSeconds.get());
    }

    public synchronized void shutdown() {
        if (countdownTask != null) {
            countdownTask.cancel(false);
            countdownTask = null;
        }
        remainingSeconds.set(0);
        scheduler.shutdownNow();
    }

    private void onTick() {
        int remaining = remainingSeconds.decrementAndGet();

        if (remaining > 0 && shouldBroadcastReminder(remaining)) {
            broadcastMaintenanceNotice(remaining);
            log.info("Maintenance in {} seconds...", remaining);
            return;
        }

        if (remaining <= 0) {
            synchronized (this) {
                if (countdownTask != null) {
                    countdownTask.cancel(false);
                    countdownTask = null;
                }
            }
            log.info("Maintenance countdown finished. Shutting down server...");
            shutdownAction.run();
        }
    }

    static boolean shouldBroadcastReminder(int remainingSeconds) {
        return remainingSeconds % 60 == 0 || remainingSeconds == 30 || remainingSeconds == 10;
    }

    private void broadcastMaintenanceNotice(int seconds) {
        String message = "Server sẽ bảo trì sau " + seconds + " giây, vui lòng thoát game để tránh mất dữ liệu.";
        messageSender.sendServerInfo(null, message, true);
    }
}
