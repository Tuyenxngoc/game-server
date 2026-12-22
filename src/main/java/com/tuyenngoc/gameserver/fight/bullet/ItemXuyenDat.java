package com.tuyenngoc.gameserver.fight.bullet;

import com.tuyenngoc.gameserver.fight.Bullet;
import com.tuyenngoc.gameserver.fight.BulletManager;
import com.tuyenngoc.gameserver.fight.FightMapManager;
import com.tuyenngoc.gameserver.fight.Player;
import com.tuyenngoc.gameserver.fight.Point;

public class ItemXuyenDat extends Bullet {
    private final int maxFrames;

    public ItemXuyenDat(BulletManager bulletManager, int damage, Player player, int x, int y, int vx, int vy, byte force) {
        super(bulletManager, (byte) 25, damage, player, x, y, vx, vy, 0, -50);
        // Thời gian tồn tại tỉ lệ với lực bắn (khớp công thức force / 2 của bản gốc)
        this.maxFrames = Math.max(1, force / 2);
        this.canPassThroughMap = true;
        this.canPassThroughPlayers = false;
        this.canSuperType = false;
    }

    @Override
    public void update() {
        frame++;
        short preX = x;
        short preY = y;
        x += vx;
        y += vy;

        // Xuyên địa hình nhưng vẫn dừng và kích nổ khi chạm người chơi
        short[] collisionResult = bulletManager.getCollisionPoint(this, preX, preY, x, y, canPassThroughPlayers, canPassThroughMap);
        if (collisionResult != null) {
            isCollected = true;
            x = collisionResult[0];
            y = collisionResult[1];
            trajectory.add(new Point(x, y));
            if (canCollide) {
                bulletManager.handleCollision(x, y, this);
            }
            return;
        }

        trajectory.add(new Point(x, y));

        FightMapManager map = bulletManager.getFightMapManager();
        // Khớp Bullet.undergUpdate() trên client: mỗi frame nằm trong đất đều đào lỗ 14x12 (mask 8)
        if (map.isCollision(x, y)) {
            map.collision(x, y, this);
        }

        // Khớp điều kiện kết thúc trên client: ra khỏi vùng [0..width] x [100..height] hoặc hết thời gian bay
        if (x < 0 || x > map.getWidth() || y > map.getHeight() || y < 100 || frame >= maxFrames) {
            if (x >= -100 && x <= map.getWidth() + 100 && y <= map.getHeight() + 100) {
                // Client gọi explode(4)/explode(11) -> makeHole thêm 1 lần tại điểm cuối
                map.collision(x, y, this);
            }
            isCollected = true;
            return;
        }

        updateAcceleration();
        applyGravityFieldEffect();
    }
}
