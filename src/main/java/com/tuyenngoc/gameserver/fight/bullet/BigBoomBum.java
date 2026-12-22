package com.tuyenngoc.gameserver.fight.bullet;

import com.tuyenngoc.gameserver.fight.Bullet;
import com.tuyenngoc.gameserver.fight.BulletManager;
import com.tuyenngoc.gameserver.fight.Player;
import com.tuyenngoc.gameserver.fight.Point;
import com.tuyenngoc.gameserver.fight.boss.BigBoom;

public class BigBoomBum extends Bullet {
    public BigBoomBum(BulletManager bulletManager, int damage, Player player) {
        super(bulletManager, (byte) 31, damage, player, player.getX(), player.getY() - 20, 0, 0, 0, 0);
    }

    @Override
    public void update() {
        isCollected = true;
        trajectory.add(new Point(x, y));
        y -= 2;
        trajectory.add(new Point(x, y));

        ((BigBoom) player).bomAction();
        bulletManager.handleCollision(x, y, this);
    }
}