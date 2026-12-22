package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.fight.ShotTiming;
import com.tuyenngoc.gameserver.fight.TurnTimer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TurnTimerTest {
    private final ScheduledExecutorService loop = Executors.newSingleThreadScheduledExecutor();
    private final TurnTimer timer = new TurnTimer(loop);
    private final List<String> ran = new CopyOnWriteArrayList<>();

    @AfterEach
    void tearDown() {
        loop.shutdownNow();
    }

    private void onLoop(Runnable r) throws Exception {
        loop.submit(r).get();
    }

    private void waitMs(long ms) throws Exception {
        TimeUnit.MILLISECONDS.sleep(ms);
        onLoop(() -> { });
    }

    @Test
    void scheduleReplacesPendingTask() throws Exception {
        onLoop(() -> {
            timer.schedule(50, () -> ran.add("timeout"));
            timer.schedule(80, () -> ran.add("shot"));
        });
        waitMs(200);
        assertEquals(List.of("shot"), ran);
    }

    @Test
    void cancelPreventsRun() throws Exception {
        onLoop(() -> {
            timer.schedule(50, () -> ran.add("x"));
            timer.cancel();
        });
        waitMs(150);
        assertEquals(List.of(), ran);
    }

    @Test
    void staleTaskAlreadyDueIsSkipped() throws Exception {
        // Task đã tới hạn nhưng đang xếp sau một task khác trên loop: cancel() phải vô hiệu nó
        onLoop(() -> {
            timer.schedule(10, () -> ran.add("stale"));
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            timer.cancel();
        });
        waitMs(100);
        assertEquals(List.of(), ran);
    }

    @Test
    void shotTimingBounds() {
        assertEquals(ShotTiming.MIN_MS, ShotTiming.estimateMs(0, 1));
        assertEquals(100 * ShotTiming.FRAME_MS + ShotTiming.EXPLOSION_AND_FALL_MS, ShotTiming.estimateMs(100, 1));
        assertEquals(100 * 2 * ShotTiming.FRAME_MS + ShotTiming.EXPLOSION_AND_FALL_MS, ShotTiming.estimateMs(100, 2));
        assertEquals(ShotTiming.MAX_MS, ShotTiming.estimateMs(5000, 2));
    }
}
