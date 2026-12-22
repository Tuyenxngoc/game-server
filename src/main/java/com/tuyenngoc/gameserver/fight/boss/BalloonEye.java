package com.tuyenngoc.gameserver.fight.boss;

import com.tuyenngoc.gameserver.fight.Boss;
import com.tuyenngoc.gameserver.fight.IFightManager;

public class BalloonEye extends Boss {
    public BalloonEye(IFightManager fightManager, short x, short y, int maxHp) {
        super(fightManager, (byte) 21, "Balloon Eye", x, y, (short) 13, (short) 14, maxHp, 80);
        super.isFlying = true;
    }

    @Override
    public boolean shouldCollide() {
        return !isDead;
    }

    @Override
    public void turnAction() {
        throw new UnsupportedOperationException("Cannot call nextTurn from BalloonEye!");
    }
}
