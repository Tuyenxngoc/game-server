package com.tuyenngoc.gameserver.fight;

/**
 * Explosion hole dug into a single map tile.
 *
 * @param tileIndex index of the tile in {@link FightMapManager#getMapTiles()} (matches client {@code CMap.index})
 * @param x         explosion center x on the map
 * @param y         explosion center y on the map
 * @param holeType  bullet id that created the hole
 */
public record MapHole(short tileIndex, short x, short y, byte holeType) {

    /**
     * Maps a bullet ID to its hole mask index (0..9), matching client {@code CMap.getHoleType(int)}.
     */
    public static byte holeMaskIndex(byte bullId) {
        return switch (bullId) {
            case 1, 27 -> 1;
            case 11, 17, 18, 19, 21, 44 -> 2;
            case 0, 24, 48, 52 -> 3;
            case 10 -> 4;
            case 9 -> 5;
            case 6, 12 -> 6;
            case 7, 15, 22, 37, 42, 43, 45, 57 -> 7;
            case 25, 31, 32, 47 -> 8;
            case 3 -> 9;
            default -> 0;
        };
    }
}
