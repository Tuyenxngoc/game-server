package com.tuyenngoc.gameserver.fight.boss;

import com.tuyenngoc.gameserver.fight.Boss;
import com.tuyenngoc.gameserver.fight.IFightManager;
import com.tuyenngoc.gameserver.fight.Player;
import com.tuyenngoc.gameserver.util.RandomUtil;

public class TRex extends Boss {
    public TRex(IFightManager fightManager, short x, short y, int maxHp) {
        super(fightManager, (byte) 15, "T. rex", x, y, (short) 45, (short) 50, maxHp, 300);
    }

    @Override
    public void turnAction() {
        Player closestPlayer = fightManager.findClosestPlayer(x, y);
        if (closestPlayer == null) {
            fightManager.doNextTurn();
            return;
        }

        // Nhảy nếu người chơi ở gần khu vực
        if (Math.abs(x - closestPlayer.getX()) <= 90 && Math.abs(y - closestPlayer.getY()) <= 250) {
            fightManager.createShoot(this, (byte) 35, (short) 0, (byte) 0, (byte) 0, (byte) 1);
            return;
        }

        // Lấy random người chơi
        Player randomPlayer = fightManager.getRandomPlayer(null);
        if (randomPlayer == null) {
            randomPlayer = closestPlayer;
        }

        short targetY = (short) (randomPlayer.getY() - randomPlayer.getHeight() / 2);
        short halfW = (short) Math.max(1, randomPlayer.getWidth() / 2);
        short halfH = (short) Math.max(1, randomPlayer.getHeight() / 2);

        switch (RandomUtil.nextInt(3)) {
            case 0 -> // T. rex rocket
                    fightManager.createShoot(this, (byte) 37, (short) 110, (byte) 30, (byte) 0, (byte) 1);

            case 1 -> { // T. rex laser
                short[] forceArgXY = fightManager.getForceArgXY(
                        characterId, false, x, y, randomPlayer.getX(), targetY,
                        halfW, halfH, 110, 5, 10, 80);
                if (forceArgXY == null) {
                    fightManager.doNextTurn();
                    return;
                }
                fightManager.createShoot(this, (byte) 40, forceArgXY[0], (byte) forceArgXY[1], (byte) 0, (byte) 1);
            }

            default -> { // T. rex white
                short[] forceArgXY = fightManager.getForceArgXY(
                        characterId, false, x, y, randomPlayer.getX(), targetY,
                        halfW, halfH, 110, 5, 10, 80);
                if (forceArgXY == null) {
                    fightManager.doNextTurn();
                    return;
                }
                fightManager.createShoot(this, (byte) 41, forceArgXY[0], (byte) forceArgXY[1], (byte) 0, (byte) 1);
            }
        }
    }
}