package com.tuyenngoc.gameserver.fight.bullet;

import com.tuyenngoc.gameserver.fight.Bullet;
import com.tuyenngoc.gameserver.fight.BulletManager;
import com.tuyenngoc.gameserver.fight.FightMapManager;
import com.tuyenngoc.gameserver.fight.Player;

public class ItemLaser extends Bullet {
    private final int baseDamage;

    public ItemLaser(BulletManager bulletManager, int damage, Player player, int x, int y, int vx, int vy) {
        super(bulletManager, (byte) 14, damage, player, x, y, vx, vy, 10, 50);
        this.baseDamage = damage;
        this.canSuperType = false;
        this.canCollide = false;
    }

    @Override
    public void update() {
        super.update();
        if (isCollected) {
            FightMapManager map = bulletManager.getFightMapManager();
            if (!isOutOfBounds(bullId, x, y, map.getWidth(), map.getHeight())) {
                bulletManager.addBullet(new ItemLaserDelay(bulletManager, baseDamage, player, x, y));
            }
        }
    }
}