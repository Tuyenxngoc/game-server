package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.fight.FightLoopExecutor;
import io.netty.channel.EventLoop;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class FightLoopExecutorTest {

    @AfterEach
    void tearDown() {
        FightLoopExecutor.shutdown();
    }

    @Test
    void nineHundredBoardsShareBoundedEventLoopPool() {
        Set<EventLoop> distinctLoops = new HashSet<>();
        for (int i = 0; i < 900; i++) {
            distinctLoops.add(FightLoopExecutor.next());
        }

        assertEquals(FightLoopExecutor.threadCount(), distinctLoops.size(),
                "900 boards must share exactly FightLoopExecutor.threadCount() EventLoops");
        assertTrue(FightLoopExecutor.isRunning());
    }

    @Test
    void pinnedEventLoopRunsTasksSequentiallyOnSingleDaemonThread() throws InterruptedException {
        EventLoop loop = FightLoopExecutor.next();
        CopyOnWriteArrayList<Integer> order = new CopyOnWriteArrayList<>();
        AtomicReference<Thread> workerThread = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(20);

        for (int i = 0; i < 20; i++) {
            final int step = i;
            loop.submit(() -> {
                Thread current = Thread.currentThread();
                workerThread.compareAndSet(null, current);
                assertSame(workerThread.get(), current, "All tasks for one FightManager must run on the same thread");
                assertTrue(current.isDaemon(), "Fight loop thread must be daemon");
                assertTrue(current.getName().startsWith("fight-loop"), "Unexpected thread name: " + current.getName());
                order.add(step);
                latch.countDown();
            });
        }

        assertTrue(latch.await(2, TimeUnit.SECONDS));
        for (int i = 0; i < 20; i++) {
            assertEquals(i, order.get(i));
        }
    }

    @Test
    void shutdownStopsGroupAndAllowsCleanReinitialization() {
        EventLoop first = FightLoopExecutor.next();
        assertTrue(FightLoopExecutor.isRunning());

        FightLoopExecutor.shutdown();
        assertFalse(FightLoopExecutor.isRunning());
        assertTrue(first.isShuttingDown());

        EventLoop second = FightLoopExecutor.next();
        assertTrue(FightLoopExecutor.isRunning());
        assertFalse(second.isShuttingDown());
        assertNotSame(first, second);
    }
}
