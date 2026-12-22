package com.tuyenngoc.gameserver.fight.bullet;

import com.tuyenngoc.gameserver.fight.Bullet;
import com.tuyenngoc.gameserver.fight.BulletManager;
import com.tuyenngoc.gameserver.fight.FightMapManager;
import com.tuyenngoc.gameserver.fight.IFightManager;
import com.tuyenngoc.gameserver.fight.Player;

public class ItemKhoiDoc extends Bullet {
    public ItemKhoiDoc(BulletManager bulletManager, int damage, Player player, int x, int y, int vx, int vy) {
        super(bulletManager, (byte) 55, damage, player, x, y, vx, vy, 6, 60);
        this.canSuperType = false;
    }

    @Override
    public void update() {
        super.update();
        if (isCollected && bulletManager.getFightManager() instanceof IFightManager fm) {
            FightMapManager map = bulletManager.getFightMapManager();
            if (x >= -100 && x <= map.getWidth() + 100 && y <= map.getHeight() + 100) {
                fm.onBulletExplode(x, y, this);
            }
        }
    }
}