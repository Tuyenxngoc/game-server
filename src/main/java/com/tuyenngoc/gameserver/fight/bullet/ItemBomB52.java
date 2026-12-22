package com.tuyenngoc.gameserver.fight.bullet;

import com.tuyenngoc.gameserver.fight.Bullet;
import com.tuyenngoc.gameserver.fight.BulletManager;
import com.tuyenngoc.gameserver.fight.FightMapManager;
import com.tuyenngoc.gameserver.fight.Player;
import com.tuyenngoc.gameserver.fight.Point;

public class ItemBomB52 extends Bullet {
    private final int baseDamage;

    public ItemBomB52(BulletManager bulletManager, int damage, Player player, int x, int y, int vx, int vy) {
        super(bulletManager, (byte) 4, damage, player, x, y, vx, vy, 0, 80);
        this.baseDamage = damage;
        this.canSuperType = false;
        this.canCollide = false;
        bulletManager.setTypeShoot((byte) 1);
    }

    @Override
    public void update() {
        super.update();
        if (isCollected) {
            FightMapManager map = bulletManager.getFightMapManager();
            if (!isOutOfBounds(bullId, x, y, map.getWidth(), map.getHeight())) {
                bulletManager.addBullet(new B52Bullet(bulletManager, baseDamage, player, x - 140, y - 322, new Point(x, y)));
            }
        }
    }
}