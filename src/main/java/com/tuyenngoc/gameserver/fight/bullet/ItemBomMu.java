package com.tuyenngoc.gameserver.fight.bullet;

import com.tuyenngoc.gameserver.fight.Bullet;
import com.tuyenngoc.gameserver.fight.BulletManager;
import com.tuyenngoc.gameserver.fight.FightMapManager;
import com.tuyenngoc.gameserver.fight.IFightManager;
import com.tuyenngoc.gameserver.fight.Player;

public class ItemBomMu extends Bullet {
    public ItemBomMu(BulletManager bulletManager, Player player, int x, int y, int vx, int vy) {
        super(bulletManager, (byte) 51, 0, player, x, y, vx, vy, 5, 60);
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