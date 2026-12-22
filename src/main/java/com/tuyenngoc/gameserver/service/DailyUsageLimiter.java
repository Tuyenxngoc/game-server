package com.tuyenngoc.gameserver.service;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Counts per-user uses of a feature and caps them per calendar day.
 * <p>
 * Counts are kept in memory only: they reset at midnight (server time zone) and on server restart.
 */
public class DailyUsageLimiter {
    private final int dailyLimit;
    private final Supplier<LocalDate> dateSupplier;
    private final Map<Integer, Integer> counts = new HashMap<>();
    private LocalDate currentDate;

    public DailyUsageLimiter(int dailyLimit) {
        this(dailyLimit, LocalDate::now);
    }

    public DailyUsageLimiter(int dailyLimit, Supplier<LocalDate> dateSupplier) {
        this.dailyLimit = dailyLimit;
        this.dateSupplier = dateSupplier;
        this.currentDate = dateSupplier.get();
    }

    /**
     * Records one use for {@code userId} if today's limit has not been reached.
     *
     * @return {@code true} if the use was recorded, {@code false} if the user is already at the limit
     */
    public synchronized boolean tryConsume(int userId) {
        rollOverIfNewDay();
        int used = counts.getOrDefault(userId, 0);
        if (used >= dailyLimit) {
            return false;
        }
        counts.put(userId, used + 1);
        return true;
    }

    public synchronized int getUsedToday(int userId) {
        rollOverIfNewDay();
        return counts.getOrDefault(userId, 0);
    }

    public synchronized int getRemainingToday(int userId) {
        return Math.max(0, dailyLimit - getUsedToday(userId));
    }

    public int getDailyLimit() {
        return dailyLimit;
    }

    private void rollOverIfNewDay() {
        LocalDate today = dateSupplier.get();
        if (!today.equals(currentDate)) {
            counts.clear();
            currentDate = today;
        }
    }
}
