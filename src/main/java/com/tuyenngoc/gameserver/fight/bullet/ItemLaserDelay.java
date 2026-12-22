package com.tuyenngoc.gameserver.fight.bullet;

import com.tuyenngoc.gameserver.fight.Bullet;
import com.tuyenngoc.gameserver.fight.BulletManager;
import com.tuyenngoc.gameserver.fight.Player;
import com.tuyenngoc.gameserver.fight.Point;

public class ItemLaserDelay extends Bullet {
    public ItemLaserDelay(BulletManager bulletManager, int damage, Player player, int x, int y) {
        super(bulletManager, (byte) 15, damage, player, x, y, 0, 0, 0, 0);
    }

    @Override
    public void update() {
        // Delay 26 + 1 frames
        for (int i = 0; i < 26; i++) {
            trajectory.add(new Point(x, y));
        }
        super.update();
        isCollected = true;
    }
}