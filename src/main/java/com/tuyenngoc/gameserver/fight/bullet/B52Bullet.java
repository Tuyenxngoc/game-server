package com.tuyenngoc.gameserver.fight.bullet;

import com.tuyenngoc.gameserver.fight.Bullet;
import com.tuyenngoc.gameserver.fight.BulletManager;
import com.tuyenngoc.gameserver.fight.Player;
import com.tuyenngoc.gameserver.fight.Point;

public class B52Bullet extends Bullet {
    private final Point target;

    public B52Bullet(BulletManager bulletManager, int damage, Player player, int x, int y, Point target) {
        super(bulletManager, (byte) 3, damage, player, x, y, 5, 0, 0, 70);
        this.target = target;
        this.canSuperType = false;
        this.canPassThroughMap = true;
        this.canPassThroughPlayers = true;
    }

    @Override
    public void update() {
        super.update();
        if (isCollected) {
            return;
        }

        boolean reachedX = x >= target.getX();
        boolean reachedY = y >= target.getY();

        if (reachedX) {
            x = (short) target.getX();
            vx = 0;
        }

        if (reachedY) {
            y = (short) target.getY();
            vy = 0;
        }

        if (reachedX && reachedY) {
            isCollected = true;
            trajectory.add(new Point(x, y));
            if (canCollide) {
                bulletManager.handleCollision(x, y, this);
            }
        }
    }
}