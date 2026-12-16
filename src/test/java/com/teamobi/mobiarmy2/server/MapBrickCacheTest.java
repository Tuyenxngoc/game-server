package com.teamobi.mobiarmy2.server;

import com.teamobi.mobiarmy2.entity.ArmyMap;
import com.teamobi.mobiarmy2.fight.MapBrick;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class MapBrickCacheTest {

    private static final byte TEST_MAP_ID = (byte) 120;
    private static final List<Integer> TEST_BRICK_IDS = List.of(1, 2, 3);

    @AfterEach
    void tearDown() {
        MapManager.ARMY_MAPS.remove(TEST_MAP_ID);
        TEST_BRICK_IDS.forEach(MapManager.MAP_BRICKS::remove);
    }

    @Test
    void preloadBricksLoadsEveryBrickReferencedByLoadedMaps() {
        MapManager.MAP_BRICKS.remove(1);
        MapManager.MAP_BRICKS.remove(2);

        // Header: width(2) height(2) brickCount(1), mỗi brick: id(1) x(2) y(2), cuối cùng là số điểm xuất phát
        byte[] mapData = {0, 100, 0, 100, 2, 1, 0, 0, 0, 0, 2, 0, 10, 0, 0, 0};
        ArmyMap map = new ArmyMap();
        map.setId(TEST_MAP_ID);
        map.setData(mapData);
        MapManager.addMap(map);

        MapManager.preloadBricks();

        assertTrue(MapManager.MAP_BRICKS.containsKey(1), "Brick 1 must be loaded before any match starts");
        assertTrue(MapManager.MAP_BRICKS.containsKey(2), "Brick 2 must be loaded before any match starts");
    }

    @Test
    void concurrentFirstLoadsShareOneBrickInstance() throws Exception {
        int brickId = 3;
        MapManager.MAP_BRICKS.remove(brickId);
        int threadCount = 16;
        CountDownLatch startSignal = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threadCount);
        try {
            List<Future<MapBrick>> results = new ArrayList<>();
            for (int i = 0; i < threadCount; i++) {
                results.add(pool.submit(() -> {
                    startSignal.await();
                    return MapManager.loadMapBrick(brickId);
                }));
            }
            startSignal.countDown();

            Set<MapBrick> distinct = Collections.newSetFromMap(new IdentityHashMap<>());
            for (Future<MapBrick> result : results) {
                distinct.add(result.get(10, TimeUnit.SECONDS));
            }
            assertEquals(1, distinct.size(), "Concurrent loads of the same brick must share one cached instance");
        } finally {
            pool.shutdownNow();
        }
    }
}
