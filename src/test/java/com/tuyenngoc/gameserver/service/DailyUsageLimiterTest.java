package com.tuyenngoc.gameserver.service;

import com.tuyenngoc.gameserver.service.DailyUsageLimiter;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DailyUsageLimiterTest {

    @Test
    void blocksAfterLimitAndResetsOnNextDay() {
        AtomicReference<LocalDate> today = new AtomicReference<>(LocalDate.of(2026, 12, 18));
        DailyUsageLimiter limiter = new DailyUsageLimiter(3, today::get);

        assertTrue(limiter.tryConsume(1));
        assertTrue(limiter.tryConsume(1));
        assertTrue(limiter.tryConsume(1));
        assertFalse(limiter.tryConsume(1));
        assertEquals(3, limiter.getUsedToday(1));
        assertEquals(0, limiter.getRemainingToday(1));

        today.set(LocalDate.of(2026, 12, 19));
        assertEquals(0, limiter.getUsedToday(1));
        assertEquals(3, limiter.getRemainingToday(1));
        assertTrue(limiter.tryConsume(1));
    }

    @Test
    void countsEachUserSeparately() {
        DailyUsageLimiter limiter = new DailyUsageLimiter(1, () -> LocalDate.of(2026, 12, 18));

        assertTrue(limiter.tryConsume(1));
        assertFalse(limiter.tryConsume(1));
        assertTrue(limiter.tryConsume(2));
    }
}
