package com.tuyenngoc.gameserver.fight.bullet;

import com.tuyenngoc.gameserver.fight.Bullet;
import com.tuyenngoc.gameserver.fight.BulletManager;
import com.tuyenngoc.gameserver.fight.Player;

public class JumpOrFly extends Bullet {
    public JumpOrFly(BulletManager bulletManager, int damage, Player player, int x, int y, int vx, int vy) {
        super(bulletManager, (byte) 36, damage, player, x, y, vx, vy, 0, 80);
        // Client không đào hố cho đạn 36 (boss nhảy/bay), chỉ cập nhật vị trí đáp xuống
        this.canCollide = false;
        this.canSuperType = false;
        this.canPassThroughPlayers = true;
    }

    @Override
    public void update() {
        super.update();
        if (isCollected) {
            player.setXY(x, y);
        }
    }
}