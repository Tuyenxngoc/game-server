package com.tuyenngoc.gameserver.server;

import com.tuyenngoc.gameserver.constant.GameConstants;
import com.tuyenngoc.gameserver.entity.ArmyMap;
import com.tuyenngoc.gameserver.fight.MapBrick;
import com.tuyenngoc.gameserver.server.MapManager;
import com.tuyenngoc.gameserver.util.Utils;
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

    @Test
    void preloadBricksSkipsNullShortAndTruncatedMapDataWithoutThrowing() {
        ArmyMap nullDataMap = new ArmyMap();
        nullDataMap.setId(TEST_MAP_ID);
        nullDataMap.setData(null);
        MapManager.addMap(nullDataMap);
        assertDoesNotThrow(MapManager::preloadBricks);

        ArmyMap shortMap = new ArmyMap();
        shortMap.setId(TEST_MAP_ID);
        shortMap.setData(new byte[]{0, 100, 0, 100});
        MapManager.addMap(shortMap);
        assertDoesNotThrow(MapManager::preloadBricks);

        // Claims 5 bricks but only contains 1 full brick record (brickId=1)
        ArmyMap truncatedMap = new ArmyMap();
        truncatedMap.setId(TEST_MAP_ID);
        truncatedMap.setData(new byte[]{0, 100, 0, 100, 5, 1, 0, 0, 0, 0});
        MapManager.addMap(truncatedMap);
        MapManager.MAP_BRICKS.remove(1);
        assertDoesNotThrow(MapManager::preloadBricks);
        assertTrue(MapManager.MAP_BRICKS.containsKey(1));
    }

    @Test
    void preloadBricksHandlesUnsignedBrickCountAbove127() {
        byte[] desertTempleData = Utils.getFile(GameConstants.MAP_PATH + "/54_DenCoSaMac.map");
        assertNotNull(desertTempleData, "54_DenCoSaMac.map must exist");
        int brickCount = desertTempleData[4] & 0xFF;
        assertTrue(brickCount > 127, "54_DenCoSaMac.map should exercise unsigned brick count (> 127)");

        int lastBrickId = desertTempleData[5 + (brickCount - 1) * 5] & 0xFF;
        MapManager.MAP_BRICKS.remove(lastBrickId);

        ArmyMap map = new ArmyMap();
        map.setId(TEST_MAP_ID);
        map.setData(desertTempleData);
        MapManager.addMap(map);

        MapManager.preloadBricks();

        assertTrue(MapManager.MAP_BRICKS.containsKey(lastBrickId),
                "preloadBricks must read brickCount as unsigned byte and load bricks past index 127");
    }

    @Test
    void loadMapBrickReturnsNullAndDoesNotCacheMissingBrick() {
        int missingBrickId = 999_999;
        MapManager.MAP_BRICKS.remove(missingBrickId);

        assertNull(MapManager.loadMapBrick(missingBrickId));
        assertFalse(MapManager.MAP_BRICKS.containsKey(missingBrickId),
                "Failed brick loads must not be cached so a later call can retry");
    }
}
