package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.constant.DailyMissionType;
import com.tuyenngoc.gameserver.fight.aim.BulletProfile;
import com.tuyenngoc.gameserver.fight.boss.UFOPet;
import com.tuyenngoc.gameserver.fight.bullet.*;
import com.tuyenngoc.gameserver.util.RandomUtil;
import com.tuyenngoc.gameserver.util.Utils;

import java.util.ArrayList;
import java.util.List;

public class BulletFactory {
    /**
     * Bullet id fired by a playable character without items or special skills.
     *
     * <p>Phải khớp với các nhánh {@code case} theo characterId trong {@link #createBullets}.
     * Thêm nhân vật chơi được mới thì cập nhật cả hai nơi.
     *
     * @return the bullet id, or -1 if the character is not playable (e.g. a boss)
     */
    public static int getDefaultBulletId(int characterId) {
        return switch (characterId) {
            case 0 -> 0;   // Gunner
            case 1 -> 1;   // Aka
            case 2 -> 2;   // 3 tia
            case 3 -> 9;   // King Kong
            case 4 -> 10;  // Rocket
            case 5 -> 11;  // Granos
            case 6 -> 19;  // Chicky
            case 7 -> 21;  // Tazran
            case 8 -> 17;  // Apache
            case 9 -> 49;  // Magenta
            default -> -1;
        };
    }

    /**
     * Bullet id corresponding to a battle item id that fires a special projectile.
     *
     * @return the bullet id, or -1 if the item does not replace the player's shot
     */
    public static int getItemBulletId(int usedItemId) {
        return switch (usedItemId) {
            case 1 -> 5;   // Item bay (Teleport)
            case 6 -> 6;   // Item bom phá đất
            case 7 -> 7;   // Item lựu đạn
            case 8 -> 4;   // Item bom hủy diệt (B52)
            case 9 -> 8;   // Item tổ nhện
            case 11 -> 16; // Item trái phá
            case 16 -> 14; // Item laser
            case 17 -> 13; // Item vòi rồng
            case 18 -> 22; // Item chuột gắn bom
            case 19 -> 26; // Item tên lửa
            case 20 -> 25; // Item đạn xuyên đất
            case 21 -> 23; // Item sao băng
            case 22 -> 28; // Item mưa đạn
            case 23 -> 30; // Item khoan đất
            case 24 -> 50; // Item tự sát
            case 25 -> 51; // Item bom mù
            case 26 -> 52; // Item khoan đất 2
            case 28 -> 54; // Item đóng băng
            case 29 -> 55; // Item khói độc
            case 30 -> 56; // Item tổ nhện 2
            case 31 -> 57; // Item bom hẹn giờ
            default -> -1;
        };
    }

    /**
     * Validates that {@code bullId} is the exact bullet expected for {@code player} in its current turn state
     * (either the active shooting item's bullet, or the character's default bullet if no shooting item is active).
     */
    public static boolean isValidPlayerBullet(Player player, byte bullId) {
        if (player == null) {
            return false;
        }
        int expected = player.getUsedItemId() > 0
                ? getItemBulletId(player.getUsedItemId())
                : getDefaultBulletId(player.getCharacterId());
        return expected >= 0 && bullId == expected;
    }

    public static int[] getInitTrajectory(Player pl, int angle, int force, int radius) {
        int cos = Utils.cos(angle);
        int sin = Utils.sin(angle);

        // Tính vị trí bắt đầu của viên đạn
        int x = pl.getX() + (radius * cos >> 10);
        int y = pl.getY() - 12 - (radius * sin >> 10);

        // Tính vận tốc ban đầu của viên đạn
        int vx = (force * cos >> 10);
        int vy = -(force * sin >> 10);

        return new int[]{x, y, vx, vy};
    }

    public static List<Bullet> createBullets(BulletManager bulletManager, Player pl, byte bullId, short angle,
                                             byte force, byte force2, byte numShoot) {
        List<Bullet> bullets = new ArrayList<>();

        boolean trainingMode = !(bulletManager.getFightManager() instanceof FightManager);
        BulletProfile profile = BulletProfile.forBulletId(bullId, trainingMode);
        force += (byte) profile.forceBonus();

        // Tính vị trí bắt đầu của viên đạn
        int[] initTraj = getInitTrajectory(pl, angle, force, BulletProfile.DEFAULT_START_RADIUS);
        int x = initTraj[0], y = initTraj[1], vx = initTraj[2], vy = initTraj[3];

        int characterId = pl.getCharacterId();
        boolean isUsingItem = pl.getUsedItemId() > 0;

        for (int k = 0; k < numShoot; k++) {
            switch (bullId) {
                case 0 -> { // Gunner
                    if (isUsingItem || (characterId != 0 && characterId != 14)) {
                        return bullets;
                    }
                    bullets.add(new Bullet(bulletManager, (byte) 0, BulletDamage.GUNNER.damage(pl.isUsePow(), numShoot == 2),
                            pl, x, y, vx, vy, profile.windPercent(), profile.gravity()));
                }
                case 1 -> { // Aka
                    if (isUsingItem || characterId != 1) {
                        return bullets;
                    }
                    int damage = BulletDamage.AKA.damage(pl.isUsePow(), numShoot == 2);
                    int n = pl.isUsePow() ? 6 : 2;
                    for (int i = 0; i < n; i++) {
                        bullets.add(new Bullet(bulletManager, (byte) 1, damage, pl, x, y, vx, vy,
                                profile.windPercent(), profile.gravity()));
                    }
                }
                case 2 -> { // 3tia
                    if (isUsingItem || (characterId != 2 && characterId != 14)) {
                        return bullets;
                    }
                    int n = pl.isUsePow() ? 4 : 2;
                    int damage = BulletDamage.TRIPLE.damage(pl.isUsePow(), numShoot == 2);
                    for (int i = 0; i < n; i++) {
                        int arg = angle + i * 5;
                        int[] traj1 = getInitTrajectory(pl, arg, force, 20);

                        bullets.add(new Bullet(bulletManager, (byte) 2, damage, pl, traj1[0], traj1[1], traj1[2],
                                traj1[3], profile.windPercent(), profile.gravity()));

                        if (i == 0) {
                            continue;
                        }

                        arg = angle - i * 5;
                        int[] traj2 = getInitTrajectory(pl, arg, force, 20);

                        bullets.add(new Bullet(bulletManager, (byte) 2, damage, pl, traj2[0], traj2[1], traj2[2],
                                traj2[3], profile.windPercent(), profile.gravity()));
                    }
                }

                // Item bom huy diet
                case 4 -> {
                    if (pl.getUsedItemId() != 8) {
                        return bullets;
                    }
                    if (pl.getUser() != null) {
                        pl.getUser().updateMission(5, 1);
                        pl.getUser().updateDailyMission(DailyMissionType.THROW_B52, 1);
                    }
                    bullets.add(new ItemBomB52(bulletManager, BulletDamage.ITEM_B52.damage(), pl, x, y, vx, vy));
                }

                // Item bay
                case 5 -> {
                    if (pl.getUsedItemId() != 1) {
                        return bullets;
                    }
                    pl.setLucky(false);
                    bullets.add(new ItemTeleport(bulletManager, 0, pl, x, y, vx, vy));
                }

                // Item bom pha dat
                case 6 -> {
                    if (pl.getUsedItemId() != 6) {
                        return bullets;
                    }
                    for (int i = 0; i < 3; i++) {
                        bullets.add(new Bullet(bulletManager, (byte) 6, BulletDamage.ITEM_DIG_BOMB.damage(), pl, x, y, vx, vy,
                                profile.windPercent(), profile.gravity()));
                    }
                }

                // Item luu dan
                case 7 -> {
                    if (pl.getUsedItemId() != 7) {
                        return bullets;
                    }
                    bullets.add(new Bullet(bulletManager, (byte) 7, BulletDamage.ITEM_GRENADE.damage(), pl, x, y, vx, vy,
                            profile.windPercent(), profile.gravity()));
                }

                // Item to nhen
                case 8 -> {
                    if (characterId == 13 || pl.getUsedItemId() == 9) {
                        bullets.add(new ItemToNhen(bulletManager, BulletDamage.ITEM_SPIDER_WEB.damage(), pl, x, y, vx, vy));
                    }
                    if (characterId == 22) {
                        bullets.add(new SpiderDropSilk(bulletManager, BulletDamage.BOSS_SPIDER_SILK.damage(), pl));
                    }
                }

                case 9 -> {// King kong
                    if (isUsingItem || characterId != 3) {
                        return bullets;
                    }
                    int arg2 = angle - 6;
                    for (int i = 0; i < 4; i++, arg2 += 4) {
                        int[] traj = getInitTrajectory(pl, arg2, force, 20);
                        x = traj[0];
                        y = traj[1];
                        vx = traj[2];
                        vy = traj[3];
                        bullets.add(new Bullet(bulletManager, (byte) 9,
                                BulletDamage.KING_KONG.damage(pl.isUsePow(), numShoot == 2), pl, x, y, vx, vy,
                                profile.windPercent(), profile.gravity()));
                    }
                }

                case 10 -> {// Rocket
                    if (isUsingItem || (characterId != 4 && characterId != 14)) {
                        return bullets;
                    }
                    for (int i = 0; i < 3; i++) {
                        bullets.add(new Bullet(bulletManager, (byte) 10,
                                BulletDamage.ROCKET.damage(pl.isUsePow(), numShoot == 2), pl, x, y, vx, vy,
                                profile.windPercent(), profile.gravity()));
                    }
                }

                case 11 -> {// Granos
                    if (isUsingItem || characterId != 5) {
                        return bullets;
                    }
                    for (int i = 0; i < 5; i++) {
                        bullets.add(new Bullet(bulletManager, (byte) 11,
                                BulletDamage.GRANOS.damage(pl.isUsePow(), numShoot == 2), pl, x, y, vx, vy,
                                profile.windPercent(), profile.gravity()));
                    }
                }

                // Item dan voi rong
                case 13 -> {
                    if (pl.getUsedItemId() != 17) {
                        return bullets;
                    }
                    pl.setLucky(false);
                    bullets.add(new ItemVoiRong(bulletManager, pl, x, y, vx, vy));
                }

                // Item dan laser
                case 14 -> {
                    if (characterId != 13 && pl.getUsedItemId() != 16) {
                        return bullets;
                    }
                    bullets.add(new ItemLaser(bulletManager, BulletDamage.ITEM_LASER.damage(), pl, x, y, vx, vy));
                }

                // Item dan trai pha
                case 16 -> {
                    if (pl.getUsedItemId() != 11) {
                        return bullets;
                    }
                    bullets.add(new ItemTraiPha(bulletManager, BulletDamage.ITEM_CANNON.damage(), pl, x, y, vx, vy));
                }

                // Apache
                case 17 -> {
                    if (isUsingItem || characterId != 8) {
                        return bullets;
                    }
                    bullets.add(new ApaBullet(bulletManager, BulletDamage.APACHE.damage(pl.isUsePow(), numShoot == 2), pl, x, y,
                            vx, vy, angle, force, force2));
                }

                // Chicky
                case 19 -> {
                    if (isUsingItem || characterId != 6) {
                        return bullets;
                    }
                    int motherDamage = BulletDamage.CHICKY.damage(pl.isUsePow(), numShoot == 2);
                    int eggDamage = BulletDamage.CHICKY_EGG.damage(pl.isUsePow(), numShoot == 2);
                    bullets.add(new ChickyBullet(bulletManager, motherDamage, eggDamage, pl, x, y, vx, vy, force2));
                }

                // Tazan
                case 21 -> {
                    if (isUsingItem || characterId != 7) {
                        return bullets;
                    }
                    bullets.add(new TazranBullet(bulletManager, BulletDamage.TAZRAN.damage(pl.isUsePow(), numShoot == 2), pl,
                            x, y, vx, vy));
                }

                // Item chuot gan bom
                case 22 -> {
                    if (pl.getUsedItemId() != 18) {
                        return bullets;
                    }
                    bullets.add(new ItemChuotGanBom(bulletManager, BulletDamage.ITEM_MOUSE_BOMB.damage(), pl, x, y, force, angle < 89));
                }

                // Item Sao Bang
                case 23 -> {
                    if (pl.getUsedItemId() != 21) {
                        return bullets;
                    }
                    bullets.add(new ItemSaoBang(bulletManager, BulletDamage.ITEM_METEOR.damage(), pl, x, y, vx, vy));
                }

                // Item Dan xuyen dat
                case 25 -> {
                    if (pl.getUsedItemId() != 20) {
                        return bullets;
                    }
                    vy = (force * Utils.sin(-angle) >> 10);
                    bullets.add(new ItemXuyenDat(bulletManager, BulletDamage.ITEM_PIERCE.damage(), pl, x, y, vx, vy, force));
                }

                // Item ten lua
                case 26 -> {
                    if (pl.getUsedItemId() != 19) {
                        return bullets;
                    }
                    bullets.add(new ItemTenLua(bulletManager, BulletDamage.ITEM_MISSILE.damage(), pl, x, y, vx, vy, force));
                }

                // Item mua dan
                case 28 -> {
                    if (pl.getUsedItemId() != 22) {
                        return bullets;
                    }
                    int newVy = -force / 2;
                    bullets.add(new ItemMuaDan(bulletManager, BulletDamage.ITEM_BULLET_RAIN.damage(), pl, x, y, 0, newVy));
                }

                // Item khoang dat
                case 30 -> {
                    if (pl.getUsedItemId() != 23) {
                        return bullets;
                    }
                    pl.setLucky(false);
                    bullets.add(new ItemKhoanDat(bulletManager, pl, force));
                }

                // Big boom bum
                case 31 -> {
                    if (characterId != 12) {
                        return bullets;
                    }
                    bullets.add(new BigBoomBum(bulletManager, BulletDamage.BOSS_BIG_BOOM.damage(), pl));
                }

                // Small boom bum
                case 32 -> {
                    if (characterId != 11) {
                        return bullets;
                    }
                    bullets.add(new SmallBoomBum(bulletManager, BulletDamage.BOSS_SMALL_BOOM.damage(), pl));
                }

                // dan nhen
                case 33 -> {
                    if (characterId != 13) {
                        return bullets;
                    }
                    for (int i = 0; i < 5; i++) {
                        bullets.add(new Bullet(bulletManager, (byte) 33, BulletDamage.BOSS_SPIDER_SHOT.damage(), pl, x, y, vx, vy,
                                profile.windPercent(), profile.gravity()));
                    }
                }

                // small bom add
                case 34 -> {
                    if (characterId != 12) {
                        return bullets;
                    }
                    pl.setLucky(false);
                    bullets.add(new SmallBoomAdd(bulletManager, 0, pl, x, y, vx, vy));
                }

                // T-rex or Robot jump
                case 35 -> {
                    if (characterId != 15 && characterId != 14) {
                        return bullets;
                    }
                    bullets.add(new Jump(bulletManager, BulletDamage.BOSS_JUMP.damage(), pl));
                }

                // Jump Fly
                case 36 -> {
                    if (characterId != 14 && characterId != 13) {
                        return bullets;
                    }
                    bullets.add(new JumpOrFly(bulletManager, 0, pl, x, y, vx, vy));
                }

                // T-rex Rocket
                case 37 -> {
                    if (characterId != 15) {
                        return bullets;
                    }
                    bullets.add(new BigRocKet(bulletManager, BulletDamage.BOSS_TREX_ROCKET.damage(), pl));
                }

                // T-rex lazer
                case 40 -> {
                    if (characterId != 15) {
                        return bullets;
                    }
                    bullets.add(new Bullet(bulletManager, (byte) 40, BulletDamage.BOSS_TREX_LASER.damage(), pl,
                            x + profile.startOffsetX(), y + profile.startOffsetY(), vx, vy,
                            profile.windPercent(), profile.gravity()));
                }

                // T-rex white
                case 41 -> {
                    if (characterId != 15) {
                        return bullets;
                    }
                    bullets.add(new Bullet(bulletManager, (byte) 41, BulletDamage.BOSS_TREX_WHITE.damage(), pl,
                            x + profile.startOffsetX(), y + profile.startOffsetY(), vx, vy,
                            profile.windPercent(), profile.gravity()));
                }

                // UFO Lazer
                case 42 -> {
                    if (characterId != 16) {
                        return bullets;
                    }
                    int damage = (pl instanceof UFOPet)
                            ? BulletDamage.BOSS_UFO_PET_LASER.damage()
                            : BulletDamage.BOSS_UFO_LASER.damage();
                    Bullet bullet = new Bullet(bulletManager, (byte) 42, damage, pl, pl.getX(), pl.getY(), vx, vy,
                            profile.windPercent(), profile.gravity());
                    bullet.setCanSuperType(false);
                    bullets.add(bullet);
                }

                // Balloon Gun Big
                case 43 -> {
                    if (characterId != 17) {
                        return bullets;
                    }
                    for (byte i = 0; i < 10; i++) {
                        if (i > 0) {
                            x = x + 105;
                        }
                        // if (x > this.fm.mapMNG.getWidth()) {
                        // x = 105 - (x - this.fm.mapMNG.getWidth());
                        // }
                        bullets.add(new Bullet(bulletManager, (byte) 43, BulletDamage.BOSS_BALLOON_GUN_BIG.damage(), pl, x,
                                (short) (y + profile.startOffsetY()), vx, vy,
                                profile.windPercent(), profile.gravity()));
                    }
                }

                // Balloon Gun
                case 44 -> {
                    if (characterId != 17) {
                        return bullets;
                    }
                    short vxrd = 0;
                    for (int i = 0; i < 15; i++) {
                        vxrd = (short) RandomUtil.nextInt(-10, 10);
                        bullets.add(
                                new Bullet(bulletManager, (byte) 44, BulletDamage.BOSS_BALLOON_GUN.damage(), pl,
                                        x + profile.startOffsetX(), y + profile.startOffsetY(), vx + vxrd, vy,
                                        profile.windPercent(), profile.gravity()));
                    }
                }

                // Balloon Lazer
                case 45 -> {
                    if (characterId != 17) {
                        return bullets;
                    }
                    bullets.add(new BalloonLazer(bulletManager, BulletDamage.BOSS_BALLOON_LASER.damage(), pl, x + 65, y - 27));
                }

                case 47 -> {
                    if (characterId != 22) {
                        return bullets;
                    }
                    for (byte i = 0; i < 5; i++) {
                        int arg = angle + i * 5;
                        int[] traj = getInitTrajectory(pl, arg, force, profile.startRadius());

                        bullets.add(new Bullet(bulletManager, (byte) 47, BulletDamage.BOSS_VENOMOUS_SPIDER_SHOT.damage(), pl, traj[0], traj[1], traj[2], traj[3],
                                profile.windPercent(), profile.gravity()));
                    }
                }
                // Magenta
                case 49 -> {
                    if (isUsingItem || characterId != 9) {
                        return bullets;
                    }
                    bullets.add(new MagentaBulletNew(bulletManager, (byte) 49,
                            BulletDamage.MAGENTA.damage(pl.isUsePow(), numShoot == 2), pl, x, y, vx, vy, force));
                }

                // Item tu sat
                case 50 -> {
                    if (pl.getUsedItemId() != 24) {
                        return bullets;
                    }
                    bullets.add(new ItemTuSat(bulletManager, BulletDamage.ITEM_SUICIDE.damage(), pl));
                }

                // Item bom mu
                case 51 -> {
                    if (pl.getUsedItemId() != 25) {
                        return bullets;
                    }
                    pl.setLucky(false);
                    bullets.add(new ItemBomMu(bulletManager, pl, x, y, vx, vy));
                }

                // Item Khoang dat 2
                case 52 -> {
                    if (pl.getUsedItemId() != 26) {
                        return bullets;
                    }
                    bullets.add(new ItemKhoanDat2(bulletManager, BulletDamage.ITEM_DRILL_2.damage(), pl, x, y, vx, vy));
                }

                // Item Dong Bang
                case 54 -> {
                    if (pl.getUsedItemId() != 28) {
                        return bullets;
                    }
                    pl.setLucky(false);
                    bullets.add(new ItemDongBang(bulletManager, pl, x, y, vx, vy));
                }

                // Item Khoi Doc
                case 55 -> {
                    if (pl.getUsedItemId() != 29) {
                        return bullets;
                    }
                    pl.setLucky(false);
                    bullets.add(new ItemKhoiDoc(bulletManager, BulletDamage.ITEM_POISON_SMOKE.damage(), pl, x, y, vx, vy));
                }

                // Item To nhen 2
                case 56 -> {
                    if (pl.getUsedItemId() != 30) {
                        return bullets;
                    }
                    int arg3 = angle - 5;
                    for (int i = 0; i < 3; i++, arg3 += 5) {
                        int[] traj = getInitTrajectory(pl, arg3, force, 20);
                        bullets.add(new ItemToNhen(bulletManager, BulletDamage.ITEM_SPIDER_WEB_2.damage(), pl, traj[0], traj[1], traj[2], traj[3]));
                    }
                }

                // Item Bom hen gio
                case 57 -> {
                    if (pl.getUsedItemId() != 31) {
                        return bullets;
                    }
                    pl.setLucky(false);
                    bullets.add(new ItemBomHenGio(bulletManager, BulletDamage.ITEM_TIME_BOMB.damage(), pl, x, y, vx, vy));
                }
            }
        }
        return bullets;
    }
}
