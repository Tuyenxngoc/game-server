package com.tuyenngoc.gameserver.fight.boss;

import com.tuyenngoc.gameserver.fight.Boss;
import com.tuyenngoc.gameserver.fight.IFightManager;

public class BalloonGun extends Boss {
    public BalloonGun(IFightManager fightManager, short x, short y, int maxHp) {
        super(fightManager, (byte) 18, "Balloon Gun", x, y, (short) 21, (short) 20, maxHp, 80);
        super.isFlying = true;
    }

    @Override
    public boolean shouldCollide() {
        return !isDead;
    }

    @Override
    public void turnAction() {
        throw new UnsupportedOperationException("Cannot call nextTurn from BalloonGun!");
    }
}