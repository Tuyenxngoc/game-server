package com.tuyenngoc.gameserver.fight.bullet;

import com.tuyenngoc.gameserver.fight.Bullet;
import com.tuyenngoc.gameserver.fight.BulletManager;
import com.tuyenngoc.gameserver.fight.FightMapManager;
import com.tuyenngoc.gameserver.fight.Player;
import com.tuyenngoc.gameserver.fight.Point;

public class ItemKhoanDat extends Bullet {
    private final int maxFrame;

    public ItemKhoanDat(BulletManager bulletManager, Player player, byte force) {
        super(bulletManager, (byte) 30, 0, player, player.getX(), player.getY() + 8, 0, 2, 0, 0);
        this.maxFrame = Math.max(1, force * 2);
        this.canSuperType = false;
    }

    @Override
    public void update() {
        frame++;

        trajectory.add(new Point(x, y));

        // Client (Bullet.holeBulletUpdate) cộng y += 2 trước khi kiểm tra isLand(x, y) và đục tâm (x, y - 5)
        short checkY = (short) (y + 2);
        FightMapManager map = bulletManager.getFightMapManager();
        if (map.isCollision(x, checkY)) {
            bulletManager.handleCollision(x, (short) (checkY - 5), this);
        }

        if (checkY > map.getHeight() + 100 || frame >= maxFrame) {
            isCollected = true;
            return;
        }

        y += vy;
    }
}