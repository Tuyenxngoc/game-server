package com.tuyenngoc.gameserver.fight.bullet;

import com.tuyenngoc.gameserver.fight.Bullet;
import com.tuyenngoc.gameserver.fight.BulletManager;
import com.tuyenngoc.gameserver.fight.Player;
import com.tuyenngoc.gameserver.fight.Point;

public class Jump extends Bullet {

    public Jump(BulletManager bulletManager, int damage, Player player) {
        super(bulletManager, (byte) 35, damage, player, player.getX(), player.getY() - 20, 0, 0, 0, 0);
    }

    @Override
    public void update() {
        isCollected = true;
        trajectory.add(new Point(x, y));
        y -= 2;
        trajectory.add(new Point(x, y));
        bulletManager.handleCollision(x, y, this);
    }
}