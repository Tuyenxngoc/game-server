package com.teamobi.mobiarmy2.fight;

import com.teamobi.mobiarmy2.constant.DailyMissionType;
import com.teamobi.mobiarmy2.entity.User;
import com.teamobi.mobiarmy2.fight.boss.Ghost2;
import com.teamobi.mobiarmy2.fight.boss.GiftBox;
import com.teamobi.mobiarmy2.fight.boss.GiftBoxFalling;
import com.teamobi.mobiarmy2.fight.boss.UFOPet;
import com.teamobi.mobiarmy2.server.ClanItemManager;
import com.teamobi.mobiarmy2.util.RandomUtil;
import com.teamobi.mobiarmy2.util.Utils;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.List;

@Slf4j
@Getter
@Setter
public class Player {
    // Hằng số K trong công thức: P = stat / (stat + K)
    // Ý nghĩa:
    // - Khi stat = 3825 → hiệu quả = 50%
    // - Điều khiển tốc độ tăng (diminishing return)
    // - Stat càng cao → tăng hiệu quả càng chậm, không bao giờ đạt 100%
    // Dùng cho các hệ: luck (tỉ lệ), phòng thủ (giảm damage), v.v.
    public static final int STAT_HALF_EFFECT_POINT = 3825;

    protected IFightBase fightManager;
    protected User user;
    protected byte characterId;
    protected byte index;
    protected short gunId;
    protected boolean isTeamBlue;

    protected short x;
    protected short y;
    protected short width;
    protected short height;
    protected short steps;
    protected boolean isFlying;

    protected int hp;
    protected int maxHp;
    protected int damagePercent;
    protected int defense;
    protected int luck;
    protected byte stamina;
    protected byte angry;
    protected byte pixel;

    protected boolean isDead;
    protected boolean killCredited;
    protected boolean isLucky;
    protected boolean isPoisoned;
    protected Player poisonSource;
    protected Player fallAttacker;
    protected boolean isDoubleShoot;
    protected boolean isDoubleSpeed;
    protected boolean isUsePow;
    protected boolean itemUsed;
    protected byte usedItemId;

    protected byte invisibleCount; // Số lần vô hình
    protected byte vanishCount; // Số lần tàn hình
    protected byte vampireCount; // Số lần hút máu
    protected byte freezeCount;
    protected byte windStopCount;
    protected byte eyeSmokeCount;
    protected byte skippedTurns;
    protected byte inactiveTurns;
    protected boolean actedInMatch;

    protected byte[] items;
    protected boolean[] clanItems;

    protected boolean isUpdateHP;
    protected boolean isUpdateAngry;
    protected boolean isUpdatePoison;
    protected boolean isUpdateEyeSmoke;
    protected boolean isUpdateFreeze;
    protected boolean isUpdateXP;
    protected boolean isUpdateCup;

    protected int xpUp;
    protected int allXpUp;
    protected int cupUp;
    protected int allCupUp;
    protected int xpExist;
    protected List<Reward> rewards;

    public Player(IFightBase fightManager, byte characterId, short x, short y, short width, short height, int maxHp,
                  int xpExist) {
        this.fightManager = fightManager;
        this.characterId = characterId;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.maxHp = maxHp;
        this.hp = maxHp;
        this.pixel = calculateHpPixel();
        this.xpExist = xpExist;
    }

    public Player(IFightBase fightManager, int index, int x, int y, int hp, int maxHp, short gunId, byte characterId, boolean isTeamBlue) {
        this.fightManager = fightManager;
        this.gunId = gunId;
        this.characterId = characterId;
        this.index = (byte) index;

        this.isTeamBlue = isTeamBlue;
        this.x = (short) x;
        this.y = (short) y;

        this.stamina = 60;
        this.width = 24;
        this.height = 24;

        this.items = new byte[8];
        this.clanItems = new boolean[ClanItemManager.getClanItemArraySize()];
        this.usedItemId = -1;
        this.xpExist = 0;

        this.hp = hp;
        this.maxHp = maxHp;
        this.pixel = calculateHpPixel();
        this.damagePercent = 100;
        this.defense = 0;
        this.luck = 0;
    }

    public Player(IFightBase fightManager, User user, byte index, boolean isTeamBlue, short x, short y, byte[] items,
                  int[] abilities, boolean[] clanItems) {
        this.fightManager = fightManager;
        this.user = user;
        this.gunId = user.getGunId();
        this.characterId = user.getActiveCharacterId();
        this.index = index;
        this.isTeamBlue = isTeamBlue;
        this.x = x;
        this.y = y;
        this.stamina = 60;
        this.width = 24;
        this.height = 24;
        this.items = items;
        this.clanItems = clanItems;
        this.usedItemId = -1;
        this.xpExist = user.getCurrentLevel() / 2 + 2;

        this.maxHp = abilities[0];
        this.damagePercent = abilities[1];
        this.defense = abilities[2];
        this.luck = abilities[3];

        if (user.hasClan()) {
            applyClanBonuses();
        }

        this.hp = maxHp;
        this.pixel = calculateHpPixel();
    }

    private byte calculateHpPixel() {
        return maxHp > 0 ? (byte) (hp * 25 / maxHp) : 0;
    }

    private boolean hasClanItem(int index) {
        return clanItems != null && index >= 0 && index < clanItems.length && clanItems[index];
    }

    private void applyClanBonuses() {
        if (hasClanItem(1)) { // 5% may mắn
            luck = Utils.calculatePercentBonus(luck, 5);
        }
        if (hasClanItem(3)) { // 5% phòng thủ
            defense = Utils.calculatePercentBonus(defense, 5);
        }
        if (hasClanItem(5)) { // 5% HP
            maxHp = Utils.calculatePercentBonus(maxHp, 5);
        }
        if (hasClanItem(6)) { // 5% sức mạnh
            damagePercent = Utils.calculatePercentBonus(damagePercent, 5);
        }
        if (hasClanItem(8)) { // 10% may mắn
            luck = Utils.calculatePercentBonus(luck, 10);
        }
        if (hasClanItem(10)) { // 10% phòng thủ
            defense = Utils.calculatePercentBonus(defense, 10);
        }
        if (hasClanItem(12)) { // 10% HP
            maxHp = Utils.calculatePercentBonus(maxHp, 10);
        }
        if (hasClanItem(13)) { // 10% sức mạnh
            damagePercent = Utils.calculatePercentBonus(damagePercent, 10);
        }
        if (hasClanItem(14)) { // 30% phòng thủ cho Canon (0) và AK (1)
            if (characterId == 0 || characterId == 1) {
                defense = Utils.calculatePercentBonus(defense, 30);
            }
        }
        if (hasClanItem(15)) { // 15% sức mạnh cho King Kong (3) và Proton (2)
            if (characterId == 2 || characterId == 3) {
                damagePercent = Utils.calculatePercentBonus(damagePercent, 15);
            }
        }
    }

    public synchronized void die() {
        hp = 0;
        pixel = 0;
        isUpdateHP = true;
        isDead = true;
        isLucky = false;
        fallAttacker = null;
    }

    public void nextLuck() {
        // Tỉ lệ = luck / (luck + BASE_STAT_LIMIT)
        isLucky = RandomUtil.nextInt(luck + STAT_HALF_EFFECT_POINT) < luck;
    }

    public void decreaseWindStopCount() {
        if (windStopCount > 0) {
            windStopCount--;
        }
    }

    public void incrementSkippedTurns() {
        skippedTurns++;
    }

    public synchronized void updateHP(int addHp) {
        isUpdateHP = true;
        hp += addHp;

        // Nếu may mắn và máu thấp hơn 10 thì máu bằng 10
        if (isLucky && hp < 10) {
            hp = 10;
        }

        if (hp <= 0) {
            hp = 0;
            isDead = true;
        } else if (hp < 10) {
            hp = 10;
        } else if (hp > maxHp) {
            hp = maxHp;
        }
        int oldPixel = pixel;
        pixel = calculateHpPixel();

        if (addHp < 0 && !isDead && !(this instanceof Boss) && oldPixel > pixel) {
            updateAngry((oldPixel - pixel) * 4);
        }
    }

    public synchronized void updateAngry(int addAngry) {
        if (addAngry > 0 && isInAngryBoostZone()) {
            addAngry *= 2;
        }
        int next = angry + addAngry;
        if (next < 0) {
            next = 0;
        } else if (next > 100) {
            next = 100;
        }
        byte newAngry = (byte) next;
        if (newAngry != angry) {
            angry = newAngry;
            isUpdateAngry = true;
        }
    }

    private boolean isInAngryBoostZone() {
        if (this instanceof Boss) {
            return false;
        }
        if (fightManager instanceof IFightManager fm) {
            byte mapId = fm.getMatchMapId();
            if (mapId == 38) {
                FightMapManager map = fm.getFightMapManager();
                return map != null && map.isOnBrick(x, y, 103);
            }
        }
        return false;
    }

    public int applyClanXpMultiplier(int addXP) {
        if (hasClanItem(0)) {
            addXP *= 2;
        }
        if (hasClanItem(7)) {
            addXP *= 3;
        }
        return addXP;
    }

    public synchronized void addBonusAllXpUp(int bonusXp) {
        if (bonusXp > 0) {
            allXpUp += bonusXp;
        }
    }

    public synchronized void updateXp(int addXP, boolean shareXp) {
        if (user == null || addXP == 0) {
            return;
        }

        // Cộng XP cho đồng đội
        int teamXp = addXP / 4;
        if (shareXp && teamXp > 1 && fightManager instanceof IFightManager fm) {
            fm.giveXpToTeammates(isTeamBlue, teamXp, this);
        }

        addXP = applyClanXpMultiplier(addXP);
        isUpdateXP = true;
        xpUp += addXP;
        allXpUp += addXP;
    }

    public synchronized void updateCup(int addCup) {
        if (user == null || addCup == 0) {
            return;
        }
        isUpdateCup = true;
        cupUp += addCup;
        allCupUp += addCup;
    }

    public synchronized void updateXY(short x, short y) {
        if (this.isFlying) {
            this.x = x;
            this.y = y;
            return;
        }
        while (!this.isDead && (this.x != x || this.y != y)) {
            short preX = this.x;
            short preY = this.y;
            int step = this.isDoubleSpeed ? 2 : 1;
            int remainingX = Math.abs(x - this.x);

            // Chỉ bước ngang khi khoảng cách còn lại đủ ít nhất 1 bước (tránh dao động qua lại đốt sạch stamina khi đi x2 khoảng lẻ)
            if (remainingX >= step) {
                if (this.x < x) {
                    move(true);
                } else {
                    move(false);
                }
            } else {
                // Đã khớp X (hoặc lệch < 1 bước) -> chỉ kiểm tra rơi thẳng đứng rồi thoát
                updateYPosition();
                return;
            }

            // Nếu không di chuyển được nữa (vướng tường, đóng băng, hết stamina hoặc đã chạm đất) thì thoát
            if (preX == this.x && preY == this.y) {
                return;
            }
        }
    }

    private void move(boolean addX) {
        FightMapManager mapManager = fightManager.getFightMapManager();
        if (this.isDead || this.freezeCount > 0) {
            return;
        }
        byte step = 1;
        if (this.isDoubleSpeed) {
            step = 2;
        }
        if (steps > stamina) {
            return;
        }
        steps++;
        if (addX) {
            x += step;
        } else {
            x -= step;
        }

        // Logic vướng tường (Wall check)
        if (mapManager.isCollision(x, (short) (y - 5))) {
            steps--; // Trả lại step
            if (addX) {
                x -= step;
            } else {
                x += step;
            }
            return;
        }

        // Bước ngang hợp lệ do chính người chơi/boss thực hiện -> xóa dấu vết đục đất cũ
        fallAttacker = null;

        // Logic leo dốc (Slope check): xét từ cao (y - 4) xuống thấp (y), gặp đất thì đặt y lên đó.
        // Vòng lặp không dừng sau lần gặp đất đầu tiên: các lần xét sau tính theo y mới,
        // nên có thể leo tiếp lên lớp đất phía trên (tối đa 4 + 3 + 2 + 1 = 10px trong một bước)
        boolean onGround = false;
        for (short i = 4; i >= 0; i--) {
            if (mapManager.isCollision(x, (short) (y - i))) {
                y -= i;
                onGround = true;
            }
        }

        // Nếu không có đất dưới chân -> rơi (Fall)
        if (!onGround) {
            updateYPosition();
        }
    }

    public synchronized void updateYPosition() {
        if (isFlying || isDead) {
            return;
        }
        FightMapManager mapManager = fightManager.getFightMapManager();
        // Rơi theo từng pixel cho đến khi chạm đất hoặc ra ngoài bản đồ
        while (y < mapManager.getHeight() + 200) {
            if (mapManager.isCollision(x, y)) {
                fallAttacker = null;
                return;
            }
            y++;
        }

        // Nếu rơi quá bản đồ thì chết; nếu do đối thủ đục mất nền đất dưới chân thì ghi nhận công hạ gục
        Player killer = fallAttacker;
        die();
        if (killer != null) {
            onKilledBy(killer);
        }
    }

    public boolean isCollision(short x, short y) {
        if (invisibleCount > 0) {
            return false;
        }
        return Utils.inRegion(x, y, this.x - this.width / 2, this.y - this.height, this.width, this.height);
    }

    public synchronized void collision(short bx, short by, Bullet bull) {
        // Bỏ qua nếu đã bại hoặc đang vô hình
        if (isDead || invisibleCount > 0 || characterId == 17) {
            return;
        }

        // Bỏ qua va chạm cho boom bum
        if ((bull.bullId == 31 || bull.bullId == 32 || bull.bullId == 35) && this.index >= 8) {
            return;
        }

        Player shooter = bull.getPlayer();
        int bullId = bull.getBullId();
        int shooterCharacterId = shooter.getCharacterId();

        // Logic tính toán tầm ảnh hưởng
        int impactRadius = Bullet.getImpactRadiusByBullId(bull.getBullId());
        if (bullId == 35 && shooterCharacterId == 15) {// T. rex jump
            impactRadius = 250;
        }

        // Nhân đôi tầm ảnh hưởng nếu sử dụng kỹ năng pow với các nhân vật cụ thể
        // Riêng Chicky (6) chỉ nhân đôi tầm ảnh hưởng cho quả trứng (bullId == 20), không nhân đôi đạn mẹ (bullId == 19)
        if (shooter.isUsePow() && (shooterCharacterId == 3 || shooterCharacterId == 4
                || (shooterCharacterId == 6 && bullId == 20)
                || shooterCharacterId == 7 || shooterCharacterId == 8)) {
            impactRadius *= 2;
        }

        // Kiểm tra điều kiện để bỏ qua xử lý va chạm
        if (!Utils.intersectRegions(x, y, width, height, bx, by, impactRadius * 2, impactRadius * 2)) {
            return;
        }

        // Tính toán khoảng cách từ điểm va chạm
        int deltaX = Math.abs(x - bx);
        int deltaY = Math.abs(y - height / 2 - by);
        int distance = (int) Math.hypot(deltaX, deltaY);

        // Tính sát thương
        int damage = bull.getDamage();
        if (distance > width / 2) {
            damage -= (int) Math.round((double) damage * (distance - width / 2) / impactRadius);
        }
        if (damage <= 0) {
            return;
        }

        // Nhân đôi sát thương nếu may mắn
        if (shooter.isLucky) {
            damage *= 2;
        }

        // Tăng sát thương từ item clan khi sử dụng tuyệt chiêu Pow
        if (shooter.isUsePow()) {
            if (shooter.hasClanItem(4)) {
                damage = Utils.calculatePercentBonus(damage, 5); // +5% damage
            }
            if (shooter.hasClanItem(11)) {
                damage = Utils.calculatePercentBonus(damage, 10); // +10% damage
            }
        }

        // Tăng sát thương khi đạn siêu cao
        byte superType = bull.getBulletManager().getSuperType();
        switch (superType) {
            case 1 -> damage = Utils.calculatePercentBonus(damage, 10);// +10%
            case 2 -> damage = Utils.calculatePercentBonus(damage, 20);// +20%
            case 4 -> damage = Utils.calculatePercentBonus(damage, 30);// +30%
        }

        // Tính toán điểm phòng thủ
        int effectiveDefense = defense;
        if (isLucky) {
            // Giảm sát thương
            damage = Math.round((float) damage / 2);

            // Cộng thêm 10% chỉ số phòng thủ khi may mắn
            effectiveDefense = Utils.calculatePercentBonus(defense, 10);
        }

        if (effectiveDefense > 0) {
            log.info("Effective Defense: {}", effectiveDefense);

            // Áp dụng công thức phòng thủ: D = A * STAT_HALF_EFFECT_POINT /
            // (STAT_HALF_EFFECT_POINT + DEF)
            damage = (int) Math
                    .round((double) damage * STAT_HALF_EFFECT_POINT / (STAT_HALF_EFFECT_POINT + effectiveDefense));
        }

        log.info("Damage: {}", damage);

        int oldHp = hp;
        updateHP(-damage);
        int actualDamage = oldHp - hp;
        if (actualDamage > 0
                && superType > 0
                && shooter != this
                && !(shooter instanceof Boss)
                && !(this instanceof GiftBox)
                && !(this instanceof GiftBoxFalling)
                && shooter.isTeamBlue() != this.isTeamBlue()) {
            bull.getBulletManager().setSuperHitEnemy(true);
        }
        onDamagedBy(shooter, actualDamage);

        // Hiệu ứng Ma cà rồng (Item 35): hút 50% sát thương thực tế gây lên kẻ địch
        if (actualDamage > 0
                && shooter.getVampireCount() > 0
                && shooter != this
                && !shooter.isDead()
                && !(shooter instanceof Boss)
                && !(this instanceof GiftBox)
                && !(this instanceof GiftBoxFalling)
                && shooter.isTeamBlue() != this.isTeamBlue()) {
            int healAmount = actualDamage / 2;
            if (healAmount > 0 && shooter.getHp() < shooter.getMaxHp()) {
                shooter.updateHP(healAmount);
            }
        }

        if (isDead) {
            onKilledBy(shooter);
        }
    }

    /**
     * Ghi nhận nhiệm vụ gây sát thương HP (mission 1) khi đối tượng này chịu sát thương thực tế từ {@code attacker}.
     * Dùng chung cho sát thương đạn trực tiếp, UFO pet và sát thương độc theo lượt.
     */
    public void onDamagedBy(Player attacker, int actualDamage) {
        if (actualDamage <= 0 || this instanceof GiftBox || this instanceof GiftBoxFalling) {
            return;
        }
        Player dealer = (attacker instanceof UFOPet ufoPet) ? ufoPet.getOwner() : attacker;
        if (dealer == null || dealer instanceof Boss || dealer == this || dealer.isTeamBlue() == this.isTeamBlue()) {
            return;
        }
        if (dealer.getUser() != null) {
            dealer.getUser().updateMission(1, actualDamage);
            dealer.getUser().updateDailyMission(DailyMissionType.DEAL_DAMAGE, actualDamage);
        }
    }

    /**
     * Ghi nhận công hạ gục (nhiệm vụ, quà, XP, Cúp) khi người chơi/boss này bị tiêu diệt bởi {@code attacker}.
     * Dùng chung cho sát thương đạn trực tiếp, UFO pet, sát thương độc theo lượt và đục đất làm rơi vực.
     */
    public void onKilledBy(Player attacker) {
        if (!isDead || killCredited) {
            return;
        }
        Player killer = (attacker instanceof UFOPet ufoPet) ? ufoPet.getOwner() : attacker;
        if (killer == null || killer instanceof Boss || killer == this) {
            return;
        }
        killCredited = true;

        // Hộp quà trong trận: cả 2 phe đều nhận được khi phá vỡ
        switch (characterId) {
            case 23 -> {
                if (!killer.isBot() && killer.getUser() != null) {
                    GiftBoxFalling giftBoxFalling = (GiftBoxFalling) this;
                    killer.addReward(giftBoxFalling.getRandomReward());
                }
            }
            case 24 -> {
                if (!killer.isBot() && killer.getUser() != null) {
                    GiftBox giftBox = (GiftBox) this;
                    killer.addReward(giftBox.getRandomReward());
                }
            }
            case 26 -> {
                if (fightManager instanceof IFightManager fm && fm.getMatchMapId() == 39) {
                    FightMapManager map = fm.getFightMapManager();
                    int maxX = (map != null ? map.getWidth() : 0) - 100;
                    for (int i = 0; i < 2; i++) {
                        short spawnX = maxX >= 100 ? (short) RandomUtil.nextInt(100, maxX) : this.x;
                        short spawnY = (short) RandomUtil.nextInt(150);
                        fm.addPendingBoss(new Ghost2(fm, spawnX, spawnY, this.maxHp));
                    }
                }
            }
        }

        // Chỉ cộng nhiệm vụ hạ gục, XP và Cup nếu hạ gục kẻ địch
        if (killer.isTeamBlue() != this.isTeamBlue()) {
            if (killer.getUser() != null) {
                if (!(this instanceof GiftBox) && !(this instanceof GiftBoxFalling)) {
                    killer.getUser().updateDailyMission(DailyMissionType.KILL_ENEMY, 1);
                }
                switch (characterId) {
                    case 6 -> killer.getUser().updateMission(7, 1); // Chicky -> mission 7
                    case 7 -> killer.getUser().updateMission(6, 1); // Tarzan -> mission 6
                    case 9 -> killer.getUser().updateMission(8, 1); // Magenta -> mission 8
                }
            }

            // Cộng xp
            killer.updateXp(xpExist, true);

            // Logic cộng cup
            if (killer.getUser() != null && user != null) {
                int cupDifference = killer.getUser().getCup() - user.getCup();
                int cupUp = (3000 - cupDifference) / 100;
                if (cupUp > 0) {
                    if (cupUp > 60) {
                        cupUp = 60;
                    }
                    updateCup(-cupUp);
                    killer.updateCup(cupUp);
                }
            }
        }
    }

    private void addReward(Reward reward) {
        if (reward == null) {
            return;
        }
        if (rewards == null) {
            rewards = new ArrayList<>();
        }

        rewards.add(reward);
    }

    public synchronized void resetValueInNewTurn() {
        itemUsed = false;
        isUsePow = false;
        isDoubleShoot = false;
        usedItemId = -1;
        stamina = 60;
        steps = 0;
    }

    public synchronized void setXY(short x, short y) {
        if (x >= 0 && x <= fightManager.getFightMapManager().getWidth()
                && y <= fightManager.getFightMapManager().getHeight()) {
            this.x = x;
            this.y = y;
            this.fallAttacker = null;
        }
    }

    public synchronized void usedItem(int slot) {
        usedItemId = items[slot];
        if (usedItemId == 0 || usedItemId == 2 || usedItemId == 3 || usedItemId == 4 || usedItemId == 5
                || usedItemId == 10 || usedItemId == 27 || usedItemId == 32 || usedItemId == 33 || usedItemId == 34
                || usedItemId == 35 || usedItemId == 100) {
            usedItemId = -1;
        }
        itemUsed = true;
        items[slot] = -1;
    }

    public boolean isBot() {
        return user != null && user.isBot();
    }

    public boolean shouldCollide() {
        return true;
    }

    public boolean shouldCollideWith(Bullet bullet) {
        return true;
    }
}
