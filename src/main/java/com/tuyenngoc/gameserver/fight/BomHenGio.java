package com.tuyenngoc.gameserver.fight;

public class BomHenGio {
    public int id;
    public int X;
    public int Y;
    public int count;
    public Bullet bull;

    public BomHenGio(int id, Bullet bull, int count) {
        this.id = id;
        this.X = bull.getX();
        this.Y = bull.getY();
        this.count = count;
        this.bull = bull;
    }

    /**
     * Drops the bomb vertically if terrain underneath was destroyed, matching client {@code TimeBomb.update()}
     * which checks a 14-pixel span {@code [X - 7, X + 6]} at {@code Y}.
     *
     * @return {@code true} if the bomb landed on terrain, {@code false} if it fell off the map
     */
    public boolean updateYPosition(FightMapManager mapManager) {
        int limitY = mapManager.getHeight() + 200;
        while (Y < limitY) {
            if (hasGroundSupport(mapManager)) {
                return true;
            }
            Y++;
        }
        return false;
    }

    private boolean hasGroundSupport(FightMapManager mapManager) {
        for (int dx = -7; dx < 7; dx++) {
            if (mapManager.isCollision((short) (X + dx), (short) Y)) {
                return true;
            }
        }
        return false;
    }
}