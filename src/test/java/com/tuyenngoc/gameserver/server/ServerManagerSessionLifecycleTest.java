package com.tuyenngoc.gameserver.server;

import com.tuyenngoc.gameserver.server.ServerManager;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class ServerManagerSessionLifecycleTest {

    @Test
    void concurrentDoubleLoginAllowsExactlyOneWinner() throws InterruptedException {
        ServerManager serverManager = new ServerManager(null, null, null, null, null);
        int userId = 42;
        int threads = 16;

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);

        AtomicInteger winners = new AtomicInteger(0);
        AtomicLong winningSessionId = new AtomicLong(-1);
        List<Long> rejectedExistingOwners = new CopyOnWriteArrayList<>();

        try {
            for (int i = 1; i <= threads; i++) {
                final long sessionId = 1000L + i;
                pool.submit(() -> {
                    ready.countDown();
                    try {
                        start.await();
                        Long existing = serverManager.tryClaimUser(userId, sessionId);
                        if (existing == null) {
                            winners.incrementAndGet();
                            winningSessionId.set(sessionId);
                        } else {
                            rejectedExistingOwners.add(existing);
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        done.countDown();
                    }
                });
            }

            assertTrue(ready.await(2, TimeUnit.SECONDS));
            start.countDown();
            assertTrue(done.await(5, TimeUnit.SECONDS));

            assertEquals(1, winners.get(), "Exactly one concurrent login may claim a userId");
            assertEquals(threads - 1, rejectedExistingOwners.size());
            assertEquals(1, serverManager.getUserCount());
            for (Long seenOwner : rejectedExistingOwners) {
                assertEquals(winningSessionId.get(), seenOwner, "All rejected logins must see the single winning sessionId");
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void disconnectKeepsUserClaimedUntilLogoutSaveReleasesOwnership() {
        ServerManager serverManager = new ServerManager(null, null, null, null, null);
        int userId = 99;
        long oldSessionId = 10L;
        long reconnectSessionId = 20L;

        // Session A logs in and claims userId
        assertNull(serverManager.tryClaimUser(userId, oldSessionId));

        // Netty channelInactive removes session from sessions map, BEFORE DB flush completes
        serverManager.removeSession(oldSessionId);

        // Fast reconnect from Session B MUST still be blocked while Session A is flushing to DB
        assertEquals(oldSessionId, serverManager.tryClaimUser(userId, reconnectSessionId));

        // Wrong session cannot release Session A's ownership
        assertFalse(serverManager.releaseUser(userId, reconnectSessionId));
        assertEquals(oldSessionId, serverManager.tryClaimUser(userId, reconnectSessionId));

        // Once Session A finishes handleUserLogoutCleanup(), it releases ownership
        assertTrue(serverManager.releaseUser(userId, oldSessionId));
        assertEquals(0, serverManager.getUserCount());

        // Now Session B can cleanly claim userId
        assertNull(serverManager.tryClaimUser(userId, reconnectSessionId));
        assertEquals(1, serverManager.getUserCount());
    }
}
