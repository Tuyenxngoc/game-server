package com.tuyenngoc.gameserver.fight.boss;

import com.tuyenngoc.gameserver.fight.Boss;
import com.tuyenngoc.gameserver.fight.IFightManager;
import com.tuyenngoc.gameserver.fight.Reward;

public class GiftBoxFalling extends Boss {
    public GiftBoxFalling(IFightManager fightManager, short x, short y) {
        super(fightManager, (byte) 23, "Gift Box", x, y, (short) 30, (short) 30, (short) 1, 0);
    }

    @Override
    public void turnAction() {
        throw new UnsupportedOperationException("Cannot call nextTurn from GiftBoxFalling!");
    }

    @Override
    public boolean shouldCollide() {
        return !isDead;
    }

    public Reward getRandomReward() {
        return GiftBox.createRandomReward();
    }
}