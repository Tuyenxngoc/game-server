package com.tuyenngoc.gameserver.fight.boss;

import com.tuyenngoc.gameserver.fight.Boss;
import com.tuyenngoc.gameserver.fight.IFightManager;

public class BalloonFanBack extends Boss {
    public BalloonFanBack(IFightManager fightManager, short x, short y, int maxHp) {
        super(fightManager, (byte) 20, "Balloon Fan Back", x, y, (short) 10, (short) 19, maxHp, 80);
        super.isFlying = true;
    }

    @Override
    public boolean shouldCollide() {
        return !isDead;
    }

    @Override
    public void turnAction() {
        throw new UnsupportedOperationException("Cannot call nextTurn from BalloonFanBack!");
    }
}