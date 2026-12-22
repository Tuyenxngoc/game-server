package com.tuyenngoc.gameserver.server;

import com.tuyenngoc.gameserver.constant.GameConstants;
import com.tuyenngoc.gameserver.entity.ArmyMap;
import com.tuyenngoc.gameserver.fight.ImageData;
import com.tuyenngoc.gameserver.fight.MapBrick;
import com.tuyenngoc.gameserver.util.RandomUtil;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class MapManager {
    public static final Map<Byte, ArmyMap> ARMY_MAPS = new HashMap<>();
    // ConcurrentHashMap: brick được nạp từ nhiều fight-loop và session thread cùng lúc
    public static final Map<Integer, MapBrick> MAP_BRICKS = new ConcurrentHashMap<>();
    public static final Set<Integer> UNDESTROYABLE_BRICK_IDS = Set.of(70, 71, 73, 74, 75, 77, 78, 79, 97);

    // Định dạng dữ liệu map (khớp FightMapManager.loadMapId): width(2) height(2) brickCount(1), mỗi brick: id(1) x(2) y(2)
    private static final int BRICK_COUNT_OFFSET = 4;
    private static final int BRICK_RECORD_BYTES = 5;

    public static void addMap(ArmyMap armyMap) {
        ARMY_MAPS.put(armyMap.getId(), armyMap);
    }

    public static byte randomMap(Set<Byte> notSelectableSet) {
        int count = 0;
        byte result = -1;
        for (Map.Entry<Byte, ArmyMap> entry : ARMY_MAPS.entrySet()) {
            if (!notSelectableSet.contains(entry.getKey())) {
                count++;
                // Xác suất chọn phần tử hiện tại
                if (RandomUtil.nextInt(count) == 0) {
                    result = entry.getKey();
                }
            }
        }

        return count > 0 ? result : -1;
    }

    public static byte[] getMapData(byte mapId) {
        ArmyMap armyMap = ARMY_MAPS.get(mapId);
        if (armyMap != null) {
            return armyMap.getData();
        }
        return null;
    }

    public static String getMapNames(byte... ids) {
        StringBuilder result = new StringBuilder();
        for (byte id : ids) {
            ArmyMap armyMap = ARMY_MAPS.get(id);
            if (armyMap != null) {
                result.append(armyMap.getName()).append(", ");
            }
        }
        if (!result.isEmpty()) {
            result.setLength(result.length() - 2);
        }
        return result.toString();
    }

    public static boolean isDestroyable(int brickId) {
        return !UNDESTROYABLE_BRICK_IDS.contains(brickId);
    }

    /**
     * Loads every brick image referenced by the maps in {@link #ARMY_MAPS} into {@link #MAP_BRICKS}.
     * Must run at startup after the maps are loaded, so matches never read brick images from disk on the fight loop.
     */
    public static void preloadBricks() {
        for (ArmyMap armyMap : ARMY_MAPS.values()) {
            byte[] mapData = armyMap.getData();
            if (mapData == null || mapData.length <= BRICK_COUNT_OFFSET) {
                continue;
            }
            int brickCount = mapData[BRICK_COUNT_OFFSET] & 0xFF;
            for (int i = 0; i < brickCount; i++) {
                int brickIdOffset = BRICK_COUNT_OFFSET + 1 + i * BRICK_RECORD_BYTES;
                if (brickIdOffset >= mapData.length) {
                    break;
                }
                loadMapBrick(mapData[brickIdOffset] & 0xFF);
            }
        }
    }

    /**
     * Returns the cached brick, reading its image from disk on first use.
     * Thread-safe: concurrent first loads of the same brick share one instance.
     *
     * @return the brick, or {@code null} if its image cannot be read (not cached, so the next call retries)
     */
    public static MapBrick loadMapBrick(int brickId) {
        return MAP_BRICKS.computeIfAbsent(brickId, MapManager::readBrick);
    }

    private static MapBrick readBrick(int brickId) {
        try {
            File imageFile = new File(String.format(GameConstants.MAP_ICON_PATH, brickId));
            BufferedImage image = ImageIO.read(imageFile);
            if (image == null) {
                throw new IOException("Failed to read image: " + imageFile.getAbsolutePath());
            }
            int width = image.getWidth();
            int height = image.getHeight();
            int[] pixelData = new int[width * height];
            image.getRGB(0, 0, width, height, pixelData, 0, width);
            ImageData imageData = new ImageData(width, height, pixelData);
            return new MapBrick(brickId, imageData);
        } catch (IOException e) {
            System.err.println("Error loading map brick with id " + brickId + ": " + e.getMessage());
            e.printStackTrace();
            return null;
        }
    }
}
