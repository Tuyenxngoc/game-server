package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.fight.boss.GiftBox;
import com.tuyenngoc.gameserver.fight.boss.GiftBoxFalling;
import com.tuyenngoc.gameserver.server.EffectManager;
import com.tuyenngoc.gameserver.server.MapManager;
import com.tuyenngoc.gameserver.util.RandomUtil;
import com.tuyenngoc.gameserver.util.Utils;
import lombok.Getter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class FightMapManager {
    @Getter
    private final List<MapTile> mapTiles = new ArrayList<>();
    @Getter
    private final List<MapHole> holes = new ArrayList<>();
    @Getter
    private short width;
    @Getter
    private short height;
    private short[] playerInitXPositions;
    private short[] playerInitYPositions;

    public List<short[]> getRandomPlayerPositions(int numPlayers) {
        //Kiểm tra nếu số người chơi lớn hơn số vị trí khả dụng
        if (numPlayers > playerInitXPositions.length || numPlayers > playerInitYPositions.length) {
            throw new IllegalArgumentException("Số người chơi vượt quá số lượng vị trí khả dụng");
        }

        //Khởi tạo danh sách chỉ số vị trí
        List<Integer> indices = new ArrayList<>();
        for (int i = 0; i < playerInitXPositions.length; i++) {
            indices.add(i);
        }

        //Trộn ngẫu nhiên các chỉ số
        Collections.shuffle(indices);

        //Tạo danh sách vị trí người chơi dựa trên chỉ số đã trộn
        List<short[]> randomPositions = new ArrayList<>();
        for (int i = 0; i < numPlayers; i++) {
            short x = playerInitXPositions[indices.get(i)];
            short y = playerInitYPositions[indices.get(i)];
            randomPositions.add(new short[]{x, y});
        }

        return randomPositions;
    }

    public void loadMapId(byte mapId) {
        mapTiles.clear();
        holes.clear();
        byte[] mapData = MapManager.getMapData(mapId);

        if (mapData == null) {
            return;
        }

        int offset = 0;
        width = Utils.getShort(mapData, offset);
        offset += 2;
        height = Utils.getShort(mapData, offset);
        offset += 2;
        int count = mapData[offset++] & 0xFF;

        for (int i = 0; i < count; i++) {
            int brickId = mapData[offset] & 0xFF;
            short tileX = Utils.getShort(mapData, offset + 1);
            short tileY = Utils.getShort(mapData, offset + 3);
            offset += 5;

            MapBrick mapBrick = MapManager.loadMapBrick(brickId);
            if (mapBrick == null) {
                // Giữ đúng vị trí chỉ số tile để khớp 1-1 với CMap.index trên client
                mapTiles.add(new MapTile(brickId, tileX, tileY, null, false));
                continue;
            }

            MapTile mapTile = new MapTile(
                    brickId,
                    tileX,
                    tileY,
                    mapBrick.getImage(),
                    MapManager.isDestroyable(brickId)
            );

            mapTiles.add(mapTile);
        }

        int playerPointCount = mapData[offset++];
        this.playerInitXPositions = new short[playerPointCount];
        this.playerInitYPositions = new short[playerPointCount];
        for (int i = 0; i < playerPointCount; i++) {
            this.playerInitXPositions[i] = Utils.getShort(mapData, offset);
            offset += 2;
            this.playerInitYPositions[i] = Utils.getShort(mapData, offset);
            offset += 2;
        }
    }

    public boolean isCollision(short x, short y) {
        for (MapTile tile : mapTiles) {
            if (tile.isCollision(x, y)) {
                return true;
            }
        }
        return false;
    }

    public boolean hasGroundBelow(short x, short startY) {
        int limitY = height + 200;
        for (int py = startY; py < limitY; py++) {
            if (isCollision(x, (short) py)) {
                return true;
            }
        }
        return false;
    }

    public void collision(short X, short Y, Bullet bull) {
        Player attacker = (bull != null) ? bull.getPlayer() : null;
        IFightBase fightManager = (bull != null && bull.getBulletManager() != null)
                ? bull.getBulletManager().getFightManager()
                : null;
        List<Player> supportedBefore = null;
        if (attacker != null && fightManager != null) {
            ImageData holeImage = EffectManager.getHoleImageByBulletId(bull.getBullId());
            int halfW = (holeImage != null) ? holeImage.getWidth() / 2 + 1 : Integer.MAX_VALUE / 2;
            Player[] players = fightManager.getPlayers();
            int limit = Math.min(fightManager.getTotalPlayers(), players != null ? players.length : 0);
            for (int i = 0; i < limit; i++) {
                Player p = players[i];
                if (p == null || p.isDead() || p.isFlying()
                        || p instanceof GiftBox || p instanceof GiftBoxFalling) {
                    continue;
                }
                if (Math.abs(p.getX() - X) <= halfW && hasGroundBelow(p.getX(), p.getY())) {
                    if (supportedBefore == null) {
                        supportedBefore = new ArrayList<>();
                    }
                    supportedBefore.add(p);
                }
            }
        }

        boolean anyChanged = false;
        for (int i = 0; i < mapTiles.size(); i++) {
            if (mapTiles.get(i).collision(X, Y, bull)) {
                holes.add(new MapHole((short) i, X, Y, bull.getBullId()));
                anyChanged = true;
            }
        }

        if (anyChanged && supportedBefore != null) {
            for (Player p : supportedBefore) {
                if (!hasGroundBelow(p.getX(), p.getY())) {
                    p.setFallAttacker(attacker);
                }
            }
        }
    }

    public void addNewTiles(MapTile mapTile) {
        mapTiles.add(mapTile);
    }

    public boolean isOnBrick(short x, short y, int brickId) {
        for (MapTile tile : mapTiles) {
            if (tile.getBrickId() != brickId) {
                continue;
            }
            if (tile.isCollision(x, y) || tile.isCollision(x, (short) (y + 1))) {
                return true;
            }
        }
        return false;
    }

    public short[] getRandomPosition(int leftMargin, int rightMargin, int topMargin, int bottomMargin) {
        short x = (short) RandomUtil.nextInt(leftMargin, (width - rightMargin));
        short y = (short) RandomUtil.nextInt(topMargin, (height - bottomMargin));
        return new short[]{x, y};
    }
}
