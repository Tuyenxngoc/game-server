package com.tuyenngoc.gameserver.fight.boss;

import com.tuyenngoc.gameserver.fight.Boss;
import com.tuyenngoc.gameserver.fight.IFightManager;

public class BalloonGunBig extends Boss {
    public BalloonGunBig(IFightManager fightManager, short x, short y, int maxHp) {
        super(fightManager, (byte) 19, "Balloon Gun Big", x, y, (short) 35, (short) 39, maxHp, 80);
        super.isFlying = true;
    }

    @Override
    public boolean shouldCollide() {
        return !isDead;
    }

    @Override
    public void turnAction() {
        throw new UnsupportedOperationException("Cannot call nextTurn from BalloonGunBig!");
    }
}