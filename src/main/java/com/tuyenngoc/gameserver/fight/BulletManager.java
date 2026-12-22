package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.fight.bullet.ItemBomHenGio;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

@Getter
@Setter
public class BulletManager {
    private IFightBase fightManager;
    private FightMapManager fightMapManager;
    private List<Bullet> bullets = new ArrayList<>();
    private byte typeShoot;
    private byte superType;
    private boolean superHitEnemy;
    private short superX;
    private short superY;
    private final List<VoiRong> voiRongs = new ArrayList<>();
    private final List<BomHenGio> activeBombs = new ArrayList<>();
    private final List<ItemBomHenGio> pendingBombs = new ArrayList<>();
    private int nextBombId = 0;

    public static class VoiRong {
        public final int x;
        public final int y;
        public int remainingTurns;

        public VoiRong(int x, int y, int remainingTurns) {
            this.x = x;
            this.y = y;
            this.remainingTurns = remainingTurns;
        }
    }

    public BulletManager(IFightBase fightManager, FightMapManager fightMapManager) {
        this.fightManager = fightManager;
        this.fightMapManager = fightMapManager;
    }

    public void addShoot(Player pl, byte bullId, short angle, byte force, byte force2, byte numShoot) {
        List<Bullet> newBullets = BulletFactory.createBullets(this, pl, bullId, angle, force, force2, numShoot);
        bullets.addAll(newBullets);
    }

    public void resetBullets() {
        bullets.clear();
        typeShoot = 0;
        superType = 0;
        superHitEnemy = false;
        superX = 0;
        superY = 0;
    }

    public void addBullet(Bullet bullet) {
        bullets.add(bullet);
    }

    public void addVoiRong(int x, int y, int turns) {
        voiRongs.add(new VoiRong(x, y, turns));
    }

    public boolean hasVoiRong() {
        return !voiRongs.isEmpty();
    }

    /**
     * Decrements remaining turns of active tornadoes and removes expired ones.
     */
    public void tickVoiRongs() {
        Iterator<VoiRong> it = voiRongs.iterator();
        while (it.hasNext()) {
            VoiRong vr = it.next();
            vr.remainingTurns--;
            if (vr.remainingTurns < 0) {
                it.remove();
            }
        }
    }

    public void addPendingBomb(ItemBomHenGio bomb) {
        pendingBombs.add(bomb);
    }

    /**
     * Ticks active time bombs (detonating those reaching countdown 1), then activates bombs placed in the turn
     * that just ended so newly placed bombs do not lose a turn immediately.
     */
    public void tickAndFlushBombs(IFightManager fm) {
        Iterator<BomHenGio> it = activeBombs.iterator();
        while (it.hasNext()) {
            BomHenGio bom = it.next();
            boolean onGround = bom.updateYPosition(fightMapManager);
            bom.count--;
            if (bom.count <= 1) {
                it.remove();
                if (onGround) {
                    handleCollision((short) bom.X, (short) bom.Y, bom.bull);
                }
                if (fm != null) {
                    fm.sendBombExplode(bom.id);
                }
            }
        }

        for (ItemBomHenGio pending : pendingBombs) {
            int id = nextBombId++;
            BomHenGio bom = new BomHenGio(id, pending, 5);
            activeBombs.add(bom);
            if (fm != null) {
                fm.sendBombPlaced(bom.id, bom.X, bom.Y);
            }
        }
        pendingBombs.clear();
    }

    /**
     * Clears match-scoped effects (tornadoes and time bombs) when a match ends or resets.
     */
    public void clearMatchState() {
        voiRongs.clear();
        activeBombs.clear();
        pendingBombs.clear();
        nextBombId = 0;
    }

    public void updateBullets() {
        boolean updated;
        do {
            updated = false;
            for (int i = 0; i < bullets.size(); i++) {
                Bullet bullet = bullets.get(i);
                if (bullet == null || bullet.isCollected()) {
                    continue;
                }
                bullet.update();
                updated = true;
            }
        } while (updated);
    }

    public short[] getCollisionPoint(Bullet bullet, short x1, short y1, short x2, short y2, boolean canPassThroughPlayers, boolean canPassThroughMap) {
        int deltaX = x2 - x1;
        int deltaY = y2 - y1;

        byte x_unit = 0;
        byte y_unit = 0;
        byte x_unit2 = 0;
        byte y_unit2 = 0;

        if (deltaX < 0) {
            x_unit = x_unit2 = -1;
        } else if (deltaX > 0) {
            x_unit = x_unit2 = 1;
        }
        if (deltaY < 0) {
            y_unit = y_unit2 = -1;
        } else if (deltaY > 0) {
            y_unit = y_unit2 = 1;
        }

        int k1 = Math.abs(deltaX);
        int k2 = Math.abs(deltaY);
        if (k1 > k2) {
            y_unit2 = 0;
        } else {
            k1 = Math.abs(deltaY);
            k2 = Math.abs(deltaX);
            x_unit2 = 0;
        }
        int k = k1 >> 1;
        short X = x1, Y = y1;

        for (int i = 0; i <= k1; i++) {
            // Check map collision
            if (!canPassThroughMap) {
                if (fightMapManager.isCollision(X, Y)) {
                    return new short[]{X, Y, 0};
                }
            }

            // Check player collision
            if (!canPassThroughPlayers) {
                Player shooter = bullet.getPlayer();
                for (int j = 0; j < fightManager.getTotalPlayers(); j++) {
                    Player target = fightManager.getPlayers()[j];

                    if (target == null) continue;

                    if (!target.shouldCollide() || !target.shouldCollideWith(bullet)) continue;

                    if (target == shooter && !bullet.isHasExitedShooter()) {
                        if (!target.isCollision(X, Y)) {
                            bullet.setHasExitedShooter(true);
                        }
                        continue;
                    }

                    if (target.isCollision(X, Y)) {
                        return new short[]{X, Y, 1};
                    }
                }
            }

            k += k2;
            if (k >= k1) {
                k -= k1;
                X += x_unit;
                Y += y_unit;
            } else {
                X += x_unit2;
                Y += y_unit2;
            }
        }
        return null;
    }

    public void handleCollision(short x, short y, Bullet bullet) {
        fightMapManager.collision(x, y, bullet);
        if (fightManager instanceof IFightManager fm) {
            fm.collisionPlayers(x, y, bullet);
        }
    }

}
