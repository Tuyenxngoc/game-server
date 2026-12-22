package com.tuyenngoc.gameserver.server;

import com.tuyenngoc.gameserver.server.ExchangeLimitManager;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class ExchangeLimitManagerTest {

    @Test
    void tryAcquireGoldAndSilverSlotsRespectsLimitsUnderConcurrency() throws Exception {
        ExchangeLimitManager manager = new ExchangeLimitManager();
        int[] expectedGoldLimits = {10, 5, 2};
        int[] expectedSilverLimits = {15, 10, 5};
        int contenders = 32;

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int vip = 0; vip < expectedGoldLimits.length; vip++) {
                int vipLevel = vip;
                int acquiredGold = runConcurrentAcquires(executor, contenders, () -> manager.tryAcquireGoldSlot(vipLevel));
                assertEquals(expectedGoldLimits[vip], acquiredGold, "Gold VIP-" + (vip + 1) + " must not exceed server limit");
                assertTrue(manager.isGoldLimitReached(vip));
                assertFalse(manager.tryAcquireGoldSlot(vip));

                int acquiredSilver = runConcurrentAcquires(executor, contenders, () -> manager.tryAcquireSilverSlot(vipLevel));
                assertEquals(expectedSilverLimits[vip], acquiredSilver, "Silver VIP-" + (vip + 1) + " must not exceed server limit");
                assertTrue(manager.isSilverLimitReached(vip));
                assertFalse(manager.tryAcquireSilverSlot(vip));
            }
        }
    }

    @Test
    void resetCountersRestoresSlotsAndInvalidVipReturnsFalse() {
        ExchangeLimitManager manager = new ExchangeLimitManager();

        assertFalse(manager.tryAcquireGoldSlot(-1));
        assertFalse(manager.tryAcquireGoldSlot(3));
        assertTrue(manager.isGoldLimitReached(-1));
        assertTrue(manager.isGoldLimitReached(3));
        assertFalse(manager.tryAcquireSilverSlot(-1));
        assertFalse(manager.tryAcquireSilverSlot(3));
        assertTrue(manager.isSilverLimitReached(-1));
        assertTrue(manager.isSilverLimitReached(3));

        assertTrue(manager.tryAcquireGoldSlot(2));
        assertTrue(manager.tryAcquireGoldSlot(2));
        assertFalse(manager.tryAcquireGoldSlot(2));
        assertTrue(manager.isGoldLimitReached(2));

        manager.resetCounters();

        assertFalse(manager.isGoldLimitReached(2));
        assertTrue(manager.tryAcquireGoldSlot(2));
    }

    @FunctionalInterface
    private interface AcquireAction {
        boolean acquire();
    }

    private int runConcurrentAcquires(ExecutorService executor, int threads, AcquireAction action) throws Exception {
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>(threads);

        for (int i = 0; i < threads; i++) {
            futures.add(executor.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                if (action.acquire()) {
                    successCount.incrementAndGet();
                }
            }));
        }

        ready.await();
        start.countDown();
        for (Future<?> future : futures) {
            future.get();
        }
        return successCount.get();
    }
}
