package com.tuyenngoc.gameserver.fight.boss;

import com.tuyenngoc.gameserver.fight.Boss;
import com.tuyenngoc.gameserver.fight.IFightManager;
import com.tuyenngoc.gameserver.fight.Player;
import com.tuyenngoc.gameserver.util.RandomUtil;

public class BigBoom extends Boss {
    public BigBoom(IFightManager fightManager, short x, short y, int maxHp) {
        super(fightManager, (byte) 12, "Big boom", x, y, (short) 28, (short) 28, maxHp, 60);
    }

    @Override
    public void turnAction() {
        Player player = fightManager.findClosestPlayer(x, y);
        if (player == null) {
            fightManager.doNextTurn();
            return;
        }

        if (RandomUtil.nextInt(100) < 45) {
            short angle;
            if (player.getX() > x) {
                angle = (short) RandomUtil.nextInt(70, 75);
            } else {
                angle = (short) RandomUtil.nextInt(110, 115);
            }
            byte force = (byte) (Math.abs(x - player.getX()) / 20);
            if (force < 8) {
                force = 8;
            }
            if (force > 30) {
                force = 30;
            }
            fightManager.createShoot(this, (byte) 34, angle, force, (byte) 0, (byte) 1);
        } else {
            moveToTarget(player);
            int distance = calculateDistance(player.getX(), player.getY());
            if (distance < 35) {
                fightManager.createShoot(this, (byte) 31, (short) 0, (byte) 0, (byte) 0, (byte) 1);
                return;
            }
            fightManager.doNextTurn();
        }
    }
}
