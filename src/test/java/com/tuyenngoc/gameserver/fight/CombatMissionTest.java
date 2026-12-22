package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.constant.DailyMissionType;
import com.tuyenngoc.gameserver.constant.MatchResult;
import com.tuyenngoc.gameserver.entity.DailyMission;
import com.tuyenngoc.gameserver.entity.DailyMissionState;
import com.tuyenngoc.gameserver.entity.FightItem;
import com.tuyenngoc.gameserver.entity.LevelXpRequired;
import com.tuyenngoc.gameserver.entity.SpecialItem;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.fight.*;
import com.tuyenngoc.gameserver.fight.boss.GiftBox;
import com.tuyenngoc.gameserver.fight.boss.GiftBoxFalling;
import com.tuyenngoc.gameserver.fight.boss.UFOPet;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.MessageSender;
import com.tuyenngoc.gameserver.server.DailyMissionManager;
import com.tuyenngoc.gameserver.server.FightItemManager;
import com.tuyenngoc.gameserver.server.SpecialItemManager;
import com.tuyenngoc.gameserver.server.UserXpManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class CombatMissionTest {

    private List<FightItem> originalFightItems;
    private List<LevelXpRequired> originalXpLevels;
    private HashMap<Byte, SpecialItem> originalSpecialItems;
    private final List<ScheduledExecutorService> createdLoops = new ArrayList<>();

    @BeforeEach
    void setUp() {
        originalFightItems = new ArrayList<>(FightItemManager.FIGHT_ITEMS);
        originalXpLevels = new ArrayList<>(UserXpManager.LEVEL_XP_REQUIRED_LIST);
        originalSpecialItems = new HashMap<>(SpecialItemManager.SPECIAL_ITEMS);

        if (FightItemManager.FIGHT_ITEMS.size() < 5) {
            FightItemManager.FIGHT_ITEMS.clear();
            for (byte i = 0; i < 10; i++) {
                FightItem item = new FightItem();
                item.setName("Item" + i);
                FightItemManager.FIGHT_ITEMS.add(item);
            }
        }
        if (UserXpManager.LEVEL_XP_REQUIRED_LIST.isEmpty()) {
            for (short lvl = 1; lvl <= 20; lvl++) {
                UserXpManager.LEVEL_XP_REQUIRED_LIST.add(new LevelXpRequired(lvl, (lvl - 1) * 1000));
            }
        }
        for (byte id = 62; id <= 68; id++) {
            SpecialItemManager.SPECIAL_ITEMS.computeIfAbsent(id, k -> {
                SpecialItem item = new SpecialItem();
                item.setId(k);
                item.setName("Mat" + k);
                item.setDetail("Material");
                return item;
            });
        }
    }

    @AfterEach
    void tearDown() {
        DailyMissionManager.clear();
        for (ScheduledExecutorService loop : createdLoops) {
            loop.shutdownNow();
        }
        createdLoops.clear();
        FightItemManager.FIGHT_ITEMS.clear();
        FightItemManager.FIGHT_ITEMS.addAll(originalFightItems);
        UserXpManager.LEVEL_XP_REQUIRED_LIST.clear();
        UserXpManager.LEVEL_XP_REQUIRED_LIST.addAll(originalXpLevels);
        SpecialItemManager.SPECIAL_ITEMS.clear();
        SpecialItemManager.SPECIAL_ITEMS.putAll(originalSpecialItems);
    }

    // ==================== Mission 6, 7, 8: Kill Tarzan / Chicky / Magenta ====================

    @Test
    void killMissionsMapTarzanChickyMagentaCorrectlyAndIncludeBotsButExcludeFriendlyFireAndSelf() throws Exception {
        FightManager fm = createFight(false, (byte) 1, 4, 10_000L);
        Player blueShooter = addPlayer(fm, 0, true, (byte) 0, false, 100, 200);
        Player blueAllyTarzan = addPlayer(fm, 2, true, (byte) 7, false, 150, 200);
        Player redChicky = addPlayer(fm, 1, false, (byte) 6, false, 250, 200);
        Player redTarzanBot = addPlayer(fm, 3, false, (byte) 7, true, 300, 200);
        Player redMagenta = addPlayer(fm, 5, false, (byte) 9, false, 350, 200);

        // 1. Kill enemy Chicky (characterId = 6) -> mission 7 (NOT 6)
        redChicky.die();
        redChicky.onKilledBy(blueShooter);
        assertEquals(0, blueShooter.getUser().getMission()[6], "Chicky must NOT credit Tarzan mission (6)");
        assertEquals(1, blueShooter.getUser().getMission()[7], "Chicky must credit Chicky mission (7)");

        // 2. Kill enemy Tarzan BOT (characterId = 7) -> mission 6 (NOT 7)
        redTarzanBot.die();
        redTarzanBot.onKilledBy(blueShooter);
        assertEquals(1, blueShooter.getUser().getMission()[6], "Enemy bot Tarzan must credit Tarzan mission (6)");
        assertEquals(1, blueShooter.getUser().getMission()[7]);

        // 3. Kill enemy Magenta (characterId = 9) -> mission 8
        redMagenta.die();
        redMagenta.onKilledBy(blueShooter);
        assertEquals(1, blueShooter.getUser().getMission()[8], "Magenta must credit Magenta mission (8)");

        // 4. Friendly fire on teammate Tarzan -> MUST NOT credit mission 6
        blueAllyTarzan.die();
        blueAllyTarzan.onKilledBy(blueShooter);
        assertEquals(1, blueShooter.getUser().getMission()[6], "Friendly fire must NOT credit kill mission");

        // 5. Self kill -> MUST NOT credit kill mission
        blueShooter.setCharacterId((byte) 7);
        blueShooter.die();
        blueShooter.onKilledBy(blueShooter);
        assertEquals(1, blueShooter.getUser().getMission()[6], "Self kill must NOT credit kill mission");

        // 6. Bot killing enemy Magenta -> bot never accumulates missions
        Player blueMagenta = addPlayer(fm, 4, true, (byte) 9, false, 200, 200);
        blueMagenta.die();
        blueMagenta.onKilledBy(redTarzanBot);
        assertEquals(0, redTarzanBot.getUser().getMission()[8], "Bot must never accumulate mission progress");

        fm.abortGame();
        flushLoop(fm);
    }

    // ==================== Mission 1: Deal HP Damage ====================

    @Test
    void damageMissionCreditsActualEnemyDamageFromBulletsBotTargetsUfoAndPoisonOnly() throws Exception {
        FightManager fm = createFight(false, (byte) 1, 4, 10_000L);
        Player blueShooter = addPlayer(fm, 0, true, (byte) 0, false, 100, 200);
        Player blueAlly = addPlayer(fm, 2, true, (byte) 1, false, 160, 200);
        Player redEnemy = addPlayer(fm, 1, false, (byte) 6, false, 260, 200);
        Player redBot = addPlayer(fm, 3, false, (byte) 7, true, 320, 200);
        redEnemy.setDefense(0);
        redBot.setDefense(0);
        blueAlly.setDefense(0);
        blueShooter.setDefense(0);

        BulletManager bm = new BulletManager(fm, fm.getFightMapManager());

        // 1. Direct hit on enemy (1000 HP, 280 dmg) -> +280
        Bullet bEnemy = new Bullet(bm, (byte) 0, 280, blueShooter, 260, 190, 0, 0, 0, 0);
        redEnemy.collision((short) 260, (short) 190, bEnemy);
        assertEquals(280, blueShooter.getUser().getMission()[1]);

        // 2. Overkill hit on enemy Bot (only 120 HP left, 280 dmg) -> +120 (actual HP, not 280!)
        redBot.setHp(120);
        Bullet bBot = new Bullet(bm, (byte) 0, 280, blueShooter, 320, 190, 0, 0, 0, 0);
        redBot.collision((short) 320, (short) 190, bBot);
        assertEquals(400, blueShooter.getUser().getMission()[1], "Must credit actual HP dealt (120) against bot");
        assertEquals(1, blueShooter.getUser().getMission()[6], "Overkill on bot Tarzan also credits kill mission 6");

        // 3. Friendly fire hit on teammate -> MUST NOT credit mission 1
        Bullet bAlly = new Bullet(bm, (byte) 0, 280, blueShooter, 160, 190, 0, 0, 0, 0);
        blueAlly.collision((short) 160, (short) 190, bAlly);
        assertEquals(400, blueShooter.getUser().getMission()[1], "Friendly fire must NOT credit damage mission");

        // 4. Self hit -> MUST NOT credit mission 1
        Bullet bSelf = new Bullet(bm, (byte) 0, 280, blueShooter, 100, 190, 0, 0, 0, 0);
        blueShooter.collision((short) 100, (short) 190, bSelf);
        assertEquals(400, blueShooter.getUser().getMission()[1], "Self damage must NOT credit damage mission");

        // 5. Hitting GiftBox & GiftBoxFalling -> MUST NOT credit mission 1, but still grants box reward
        GiftBox giftBox = new GiftBox(fm, (short) 200, (short) 150);
        GiftBoxFalling giftBoxFalling = new GiftBoxFalling(fm, (short) 220, (short) 200);
        Bullet bGift1 = new Bullet(bm, (byte) 0, 280, blueShooter, 200, 145, 0, 0, 0, 0);
        Bullet bGift2 = new Bullet(bm, (byte) 0, 280, redEnemy, 220, 195, 0, 0, 0, 0);
        giftBox.collision((short) 200, (short) 145, bGift1);
        giftBoxFalling.collision((short) 220, (short) 195, bGift2);
        assertEquals(400, blueShooter.getUser().getMission()[1], "GiftBox must NOT credit damage mission");
        assertEquals(0, redEnemy.getUser().getMission()[1], "GiftBoxFalling must NOT credit damage mission");
        assertTrue(giftBox.isDead());
        assertTrue(giftBoxFalling.isDead());

        // 6. UFOPet laser hitting enemy credits owner's mission 1; hitting owner does NOT
        UFOPet ufo = new UFOPet(fm, blueShooter, redEnemy.getX(), (short) (redEnemy.getY() - 120));
        Bullet bUfoEnemy = new Bullet(bm, (byte) 42, 200, ufo, redEnemy.getX(), (short) (redEnemy.getY() - 10), 0, 0, 0, 0);
        redEnemy.collision(redEnemy.getX(), (short) (redEnemy.getY() - 10), bUfoEnemy);
        assertEquals(600, blueShooter.getUser().getMission()[1], "UFOPet enemy damage must credit owner's mission 1");

        Bullet bUfoSelf = new Bullet(bm, (byte) 42, 200, ufo, blueShooter.getX(), (short) (blueShooter.getY() - 10), 0, 0, 0, 0);
        blueShooter.collision(blueShooter.getX(), (short) (blueShooter.getY() - 10), bUfoSelf);
        assertEquals(600, blueShooter.getUser().getMission()[1], "UFOPet self damage must NOT credit owner's mission 1");

        // 7. Poison tick credits poisoner's mission 1 (150 HP per turn)
        redEnemy.setHp(500);
        redEnemy.setPoisoned(true);
        redEnemy.setPoisonSource(blueShooter);
        setField(fm, "playerTurn", 0);
        setField(fm, "hasActionInTurn", true);
        fm.doNextTurn();
        assertEquals(350, redEnemy.getHp());
        assertEquals(750, blueShooter.getUser().getMission()[1], "Poison damage tick must credit poisoner's mission 1");

        fm.abortGame();
        flushLoop(fm);
    }

    // ==================== Mission 12: Super High / Super Far Shot ====================

    @Test
    void superShotMissionCreditsOncePerSuperHighOrSuperFarShotEvenForMultiBulletCharacter() throws Exception {
        // Large map so super-high arc (dropHeight >= 350) and super-far (> 375 px) stay in bounds
        FightManager fm = createFightWithMap(false, (byte) 1, 2, 10_000L, 1200, 800, 700);
        // Miss 6 (characterId = 1, bullId = 1) shoots 2 bullets per turn
        Player blueMiss6 = addPlayer(fm, 0, true, (byte) 1, false, 150, 700);
        Player redTarget = addPlayer(fm, 1, false, (byte) 0, false, 450, 700);
        blueMiss6.setGunId((short) 1);
        redTarget.setHp(5000);
        redTarget.setMaxHp(5000);

        // Find a high-angle shot that lands on redTarget with superType > 0
        BulletManager probeBm = new BulletManager(fm, fm.getFightMapManager());
        short hitAngle = -1;
        byte hitForce = -1;
        for (short angle = 75; angle <= 88 && hitAngle == -1; angle++) {
            for (byte force = 20; force <= 30; force++) {
                probeBm.resetBullets();
                probeBm.addShoot(blueMiss6, (byte) 1, angle, force, (byte) 0, (byte) 1);
                probeBm.updateBullets();
                if (probeBm.getSuperType() == 1 || probeBm.getSuperType() == 2) {
                    hitAngle = angle;
                    hitForce = force;
                    break;
                }
            }
        }
        assertTrue(hitAngle > 0, "Expected to find a super-high trajectory hitting target");

        // Reset target HP and execute real FightManager.createShoot
        redTarget.setHp(5000);
        blueMiss6.getUser().getMission()[12] = 0;
        fm.createShoot(blueMiss6, (byte) 1, hitAngle, hitForce, (byte) 0, (byte) 1, false);
        assertEquals(1, blueMiss6.getUser().getMission()[12],
                "Super-high shot must credit mission 12 exactly ONCE per shot (not once per bullet)");

        // Super-far shot: gunId = 2 (Electician / bullId = 2), horizontal distance > 375 px
        Player blueElec = addPlayer(fm, 2, true, (byte) 2, false, 100, 700);
        blueElec.setGunId((short) 2);
        redTarget.setX((short) 560);
        redTarget.setHp(5000);

        short farAngle = -1;
        byte farForce = -1;
        for (short angle = 25; angle <= 65 && farAngle == -1; angle++) {
            for (byte force = 15; force <= 30; force++) {
                probeBm.resetBullets();
                probeBm.addShoot(blueElec, (byte) 2, angle, force, (byte) 0, (byte) 1);
                probeBm.updateBullets();
                if (probeBm.getSuperType() == 4) {
                    farAngle = angle;
                    farForce = force;
                    break;
                }
            }
        }
        assertTrue(farAngle > 0, "Expected to find a super-far trajectory (superType == 4)");

        redTarget.setHp(5000);
        blueElec.getUser().getMission()[12] = 0;
        fm.createShoot(blueElec, (byte) 2, farAngle, farForce, (byte) 0, (byte) 1, false);
        assertEquals(1, blueElec.getUser().getMission()[12],
                "Super-far shot (superType == 4) must credit mission 12 once");

        // Normal low close-range shot -> superType == 0 -> must NOT credit mission 12
        redTarget.setX((short) 200);
        redTarget.setHp(5000);
        fm.createShoot(blueElec, (byte) 2, (short) 20, (byte) 12, (byte) 0, (byte) 1, false);
        assertEquals(1, blueElec.getUser().getMission()[12],
                "Normal shot must NOT credit mission 12");

        // Super-high shot straight up hitting SELF (angle = 90, force = 30) -> must NOT credit mission 12
        blueMiss6.setHp(5000);
        blueMiss6.setMaxHp(5000);
        blueMiss6.getUser().getMission()[12] = 0;
        fm.createShoot(blueMiss6, (byte) 1, (short) 90, (byte) 30, (byte) 0, (byte) 1, false);
        assertEquals(0, blueMiss6.getUser().getMission()[12],
                "Super-high shot hitting self must NOT credit mission 12");

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void superFarChecksCharacterIdNotGunId() throws Exception {
        FightManager fm = createFightWithMap(false, (byte) 1, 2, 10_000L, 1200, 800, 700);
        Player redTarget = addPlayer(fm, 1, false, (byte) 0, false, 560, 700);
        redTarget.setMaxHp(5000);
        redTarget.setHp(5000);
        BulletManager probeBm = new BulletManager(fm, fm.getFightMapManager());

        // 1. King Kong (characterId = 3, bullId = 9) với gunId mặc định = 0 vẫn phải kích hoạt Siêu xa (superType == 4)
        Player blueKong = addPlayer(fm, 0, true, (byte) 3, false, 100, 700);
        blueKong.setGunId((short) 0);
        boolean kongSuperFar = false;
        for (short angle = 30; angle <= 65 && !kongSuperFar; angle++) {
            for (byte force = 15; force <= 30; force++) {
                redTarget.setHp(5000);
                probeBm.resetBullets();
                probeBm.addShoot(blueKong, (byte) 9, angle, force, (byte) 0, (byte) 1);
                probeBm.updateBullets();
                if (probeBm.getSuperType() == 4) {
                    kongSuperFar = true;
                    break;
                }
            }
        }
        assertTrue(kongSuperFar, "King Kong (characterId=3) must trigger super-far (superType == 4) regardless of gunId");

        // 2. Electician (characterId = 2, bullId = 2) với gunId khác 2/3 vẫn phải kích hoạt Siêu xa (superType == 4)
        Player blueElec = addPlayer(fm, 0, true, (byte) 2, false, 100, 700);
        blueElec.setGunId((short) 10);
        boolean elecSuperFar = false;
        for (short angle = 25; angle <= 65 && !elecSuperFar; angle++) {
            for (byte force = 15; force <= 30; force++) {
                redTarget.setHp(5000);
                probeBm.resetBullets();
                probeBm.addShoot(blueElec, (byte) 2, angle, force, (byte) 0, (byte) 1);
                probeBm.updateBullets();
                if (probeBm.getSuperType() == 4) {
                    elecSuperFar = true;
                    break;
                }
            }
        }
        assertTrue(elecSuperFar, "Electician (characterId=2) must trigger super-far (superType == 4) regardless of gunId");

        // 3. Chicky (characterId = 6, bullId = 19) dù mặc súng có gunId = 2 cũng KHÔNG được kích hoạt Siêu xa
        Player blueChicky = addPlayer(fm, 0, true, (byte) 6, false, 100, 700);
        blueChicky.setGunId((short) 2);
        boolean chickyHit = false;
        for (short angle = 10; angle <= 50; angle++) {
            for (byte force = 15; force <= 30; force++) {
                redTarget.setHp(5000);
                probeBm.resetBullets();
                probeBm.addShoot(blueChicky, (byte) 19, angle, force, (byte) 0, (byte) 1);
                probeBm.updateBullets();
                if (redTarget.getHp() < 5000) {
                    chickyHit = true;
                    assertNotEquals(4, probeBm.getSuperType(),
                            "Chicky (characterId=6) with gunId=2 must NOT trigger super-far (superType == 4)");
                }
            }
        }
        assertTrue(chickyHit, "Expected at least one Chicky long-range hit to verify no super-far");

        fm.abortGame();
        flushLoop(fm);
    }

    // ==================== Mission 0, 13, 14, 15, 17: PvP Win Missions ====================

    @Test
    void pvpSoloWinCreditsMission0AndCharacterMissionIncludingAgainstBotAndSkipsLoserAndDraw() throws Exception {
        // 1v1 human (Gunner) vs bot (Miss 6), valid duration (10s)
        FightManager fm = createFight(false, (byte) 1, 2, 10_000L);
        Player blueGunner = addPlayer(fm, 0, true, (byte) 0, false, 100, 200);
        Player redBot = addPlayer(fm, 1, false, (byte) 1, true, 300, 200);

        invokeFightComplete(fm, MatchResult.BLUE_WIN);
        assertEquals(1, blueGunner.getUser().getMission()[0], "PvP 1v1 win vs bot must credit solo mission (0)");
        assertEquals(1, blueGunner.getUser().getMission()[13], "Gunner win must credit mission 13");
        assertEquals(0, blueGunner.getUser().getMission()[17], "1v1 must NOT credit 5+ player mission (17)");
        assertEquals(0, redBot.getUser().getMission()[0], "Bot must never receive mission credit");

        // Draw must NOT credit any win missions
        invokeFightComplete(fm, MatchResult.DRAW);
        assertEquals(1, blueGunner.getUser().getMission()[0], "Draw must NOT credit solo mission");
        assertEquals(1, blueGunner.getUser().getMission()[13], "Draw must NOT credit character win mission");

        // Loss must NOT credit winner missions to loser
        invokeFightComplete(fm, MatchResult.RED_WIN);
        assertEquals(1, blueGunner.getUser().getMission()[0], "Loss must NOT credit solo mission");
        assertEquals(1, blueGunner.getUser().getMission()[13], "Loss must NOT credit character win mission");

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void pvp2v2DoesNotCreditSoloOrFivePlusWhilePvp3v3CreditsMission17AndCharacterWins() throws Exception {
        // 2v2 (4 players): neither solo (0) nor 5+ (17), but character wins still count
        FightManager fm2v2 = createFight(false, (byte) 1, 4, 10_000L);
        Player b0 = addPlayer(fm2v2, 0, true, (byte) 1, false, 100, 200); // Miss 6 -> 14
        Player b2 = addPlayer(fm2v2, 2, true, (byte) 2, false, 140, 200); // Proton -> 15
        Player r1 = addPlayer(fm2v2, 1, false, (byte) 0, false, 300, 200);
        addPlayer(fm2v2, 3, false, (byte) 6, true, 340, 200);

        invokeFightComplete(fm2v2, MatchResult.BLUE_WIN);
        assertEquals(0, b0.getUser().getMission()[0]);
        assertEquals(0, b0.getUser().getMission()[17]);
        assertEquals(1, b0.getUser().getMission()[14], "Miss 6 win must credit mission 14");
        assertEquals(1, b2.getUser().getMission()[15], "Proton win must credit mission 15");
        assertEquals(0, r1.getUser().getMission()[13], "Loser Gunner must NOT credit mission 13");

        fm2v2.abortGame();
        flushLoop(fm2v2);

        // 3v3 (6 players >= 5): winners credit mission 17 (and NOT mission 0)
        FightManager fm3v3 = createFight(false, (byte) 1, 6, 10_000L);
        Player w0 = addPlayer(fm3v3, 0, true, (byte) 0, false, 80, 200);  // Gunner
        Player w2 = addPlayer(fm3v3, 2, true, (byte) 6, false, 120, 200); // Chicky (no char win mission)
        Player w4 = addPlayer(fm3v3, 4, true, (byte) 1, false, 160, 200); // Miss 6 (left early -> user = null)
        User leaverUser = w4.getUser();
        w4.setUser(null);
        addPlayer(fm3v3, 1, false, (byte) 0, true, 300, 200);
        addPlayer(fm3v3, 3, false, (byte) 1, true, 340, 200);
        addPlayer(fm3v3, 5, false, (byte) 2, true, 380, 200);

        invokeFightComplete(fm3v3, MatchResult.BLUE_WIN);
        assertEquals(0, w0.getUser().getMission()[0]);
        assertEquals(1, w0.getUser().getMission()[17], "6-player win must credit mission 17");
        assertEquals(1, w0.getUser().getMission()[13], "Gunner win must credit mission 13");
        assertEquals(1, w2.getUser().getMission()[17]);
        assertEquals(0, w2.getUser().getMission()[13]);
        assertEquals(0, w2.getUser().getMission()[14]);
        assertEquals(0, w2.getUser().getMission()[15]);
        assertEquals(0, leaverUser.getMission()[17], "Player who left early must NOT receive win missions");
        assertEquals(0, leaverUser.getMission()[14]);

        fm3v3.abortGame();
        flushLoop(fm3v3);
    }

    // ==================== Mission 2, 3, 4: Boss Wins & Short Match Guard ====================

    @Test
    void bossWinCreditsUfoBalloonGhostMissionsAndNeverCreditsPvpSolo() throws Exception {
        // UFO (map 35) with 2 human players -> mission 2, NOT mission 0 (solo)
        FightManager ufoFm = createFight(true, (byte) 35, 2, 10_000L);
        Player ufoP0 = addPlayer(ufoFm, 0, true, (byte) 0, false, 100, 200);
        Player ufoP1 = addPlayer(ufoFm, 1, true, (byte) 2, false, 140, 200);
        invokeFightComplete(ufoFm, MatchResult.BLUE_WIN);
        assertEquals(1, ufoP0.getUser().getMission()[2], "Map 35 win must credit UFO mission (2)");
        assertEquals(0, ufoP0.getUser().getMission()[0], "2-player Boss win must NOT credit PvP solo (0)");
        assertEquals(1, ufoP0.getUser().getMission()[13], "Gunner Boss win credits mission 13");
        assertEquals(1, ufoP1.getUser().getMission()[2]);
        assertEquals(1, ufoP1.getUser().getMission()[15], "Proton Boss win credits mission 15");
        ufoFm.abortGame();
        flushLoop(ufoFm);

        // Khí Cầu (map 36) -> mission 3
        FightManager balloonFm = createFight(true, (byte) 36, 1, 10_000L);
        Player balP0 = addPlayer(balloonFm, 0, true, (byte) 1, false, 100, 200);
        invokeFightComplete(balloonFm, MatchResult.BLUE_WIN);
        assertEquals(1, balP0.getUser().getMission()[3], "Map 36 win must credit Balloon mission (3)");
        assertEquals(1, balP0.getUser().getMission()[14], "Miss 6 Boss win credits mission 14");
        balloonFm.abortGame();
        flushLoop(balloonFm);

        // Ma (map 38 & 39) -> mission 4
        FightManager ghost1Fm = createFight(true, (byte) 38, 1, 10_000L);
        Player g1 = addPlayer(ghost1Fm, 0, true, (byte) 6, false, 100, 200);
        invokeFightComplete(ghost1Fm, MatchResult.BLUE_WIN);
        assertEquals(1, g1.getUser().getMission()[4], "Map 38 win must credit Ghost mission (4)");
        ghost1Fm.abortGame();
        flushLoop(ghost1Fm);

        FightManager ghost2Fm = createFight(true, (byte) 39, 1, 10_000L);
        Player g2 = addPlayer(ghost2Fm, 0, true, (byte) 6, false, 100, 200);
        invokeFightComplete(ghost2Fm, MatchResult.BLUE_WIN);
        assertEquals(1, g2.getUser().getMission()[4], "Map 39 win must credit Ghost mission (4)");
        ghost2Fm.abortGame();
        flushLoop(ghost2Fm);

        // Other boss map (map 30 Bom) -> does NOT credit 2/3/4
        FightManager bomFm = createFight(true, (byte) 30, 1, 10_000L);
        Player bomP0 = addPlayer(bomFm, 0, true, (byte) 0, false, 100, 200);
        invokeFightComplete(bomFm, MatchResult.BLUE_WIN);
        assertEquals(0, bomP0.getUser().getMission()[2]);
        assertEquals(0, bomP0.getUser().getMission()[3]);
        assertEquals(0, bomP0.getUser().getMission()[4]);
        assertEquals(1, bomP0.getUser().getMission()[13]);
        bomFm.abortGame();
        flushLoop(bomFm);
    }

    @Test
    void shortInvalidMatchUnder5SecondsDoesNotCreditAnyWinMissions() throws Exception {
        FightManager fm = createFight(false, (byte) 1, 2, 1_000L);
        Player blueGunner = addPlayer(fm, 0, true, (byte) 0, false, 100, 200);
        addPlayer(fm, 1, false, (byte) 1, false, 300, 200);

        invokeFightComplete(fm, MatchResult.BLUE_WIN);
        assertEquals(0, blueGunner.getUser().getMission()[0], "Short invalid match must NOT credit solo mission");
        assertEquals(0, blueGunner.getUser().getMission()[13], "Short invalid match must NOT credit Gunner mission");

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void fightManagerDailyMissionHooksCreditPlayWinPvpBossAndItemUsage() throws Exception {
        DailyMissionManager.clear();
        DailyMissionManager.DAILY_MISSION_COUNT = 5;
        DailyMissionManager.addMission(new DailyMission((byte) 1, DailyMissionType.PLAY_MATCH, "[Ngày] Chơi 3 ván", 3, "r", 0, 0, 0, 0));
        DailyMissionManager.addMission(new DailyMission((byte) 2, DailyMissionType.WIN_MATCH, "[Ngày] Thắng 2 ván", 2, "r", 0, 0, 0, 0));
        DailyMissionManager.addMission(new DailyMission((byte) 3, DailyMissionType.WIN_PVP, "[Ngày] Thắng 2 PvP", 2, "r", 0, 0, 0, 0));
        DailyMissionManager.addMission(new DailyMission((byte) 4, DailyMissionType.WIN_BOSS, "[Ngày] Thắng 1 Boss", 1, "r", 0, 0, 0, 0));
        DailyMissionManager.addMission(new DailyMission((byte) 5, DailyMissionType.USE_FIGHT_ITEM, "[Ngày] Dùng 2 item", 2, "r", 0, 0, 0, 0));

        // 1. Valid PvP win: winner gets PLAY_MATCH + WIN_MATCH + WIN_PVP; loser gets only PLAY_MATCH
        FightManager pvpFm = createFight(false, (byte) 1, 2, 10_000L);
        Player blue = addPlayer(pvpFm, 0, true, (byte) 0, false, 100, 200);
        Player red = addPlayer(pvpFm, 1, false, (byte) 1, false, 300, 200);
        blue.getUser().ensureDailyMissionsCurrent();
        red.getUser().ensureDailyMissionsCurrent();

        // Use a real fight item (item 0 = heal) -> credits USE_FIGHT_ITEM; Pow (100) must NOT
        blue.setItems(new byte[]{0, -1, -1, -1, -1, -1, -1, -1});
        blue.getUser().getFightItems()[0] = 5;
        blue.setAngry((byte) 100);
        pvpFm.useItem(blue.getUser().getUserId(), (byte) 0);
        flushLoop(pvpFm);
        assertEquals(1, dailyProgress(blue.getUser(), (byte) 5), "Using fight item must credit USE_FIGHT_ITEM");

        invokeFightComplete(pvpFm, MatchResult.BLUE_WIN);
        assertEquals(1, dailyProgress(blue.getUser(), (byte) 1));
        assertEquals(1, dailyProgress(blue.getUser(), (byte) 2));
        assertEquals(1, dailyProgress(blue.getUser(), (byte) 3));
        assertEquals(0, dailyProgress(blue.getUser(), (byte) 4));

        assertEquals(1, dailyProgress(red.getUser(), (byte) 1), "Loser of valid match still credits PLAY_MATCH");
        assertEquals(0, dailyProgress(red.getUser(), (byte) 2), "Loser must NOT credit WIN_MATCH");
        assertEquals(0, dailyProgress(red.getUser(), (byte) 3), "Loser must NOT credit WIN_PVP");
        pvpFm.abortGame();
        flushLoop(pvpFm);

        // 2. Valid Boss win: credits PLAY_MATCH + WIN_MATCH + WIN_BOSS (NOT WIN_PVP)
        FightManager bossFm = createFight(true, (byte) 35, 1, 10_000L);
        Player bossPlayer = addPlayer(bossFm, 0, true, (byte) 0, false, 100, 200);
        bossPlayer.getUser().ensureDailyMissionsCurrent();
        invokeFightComplete(bossFm, MatchResult.BLUE_WIN);
        assertEquals(1, dailyProgress(bossPlayer.getUser(), (byte) 1));
        assertEquals(1, dailyProgress(bossPlayer.getUser(), (byte) 2));
        assertEquals(0, dailyProgress(bossPlayer.getUser(), (byte) 3));
        assertEquals(1, dailyProgress(bossPlayer.getUser(), (byte) 4));
        bossFm.abortGame();
        flushLoop(bossFm);
    }

    private static int dailyProgress(User user, byte dailyMissionId) {
        return user.getDailyMissionState().getEntries().stream()
                .filter(e -> e.getMissionId() == dailyMissionId)
                .findFirst()
                .map(DailyMissionState.Entry::getProgress)
                .orElse(-1);
    }

    // ==================== Helpers ====================

    private FightManager createFight(boolean bossRoom, byte mapId, int numPlayers, long elapsedMs) throws Exception {
        return createFightWithMap(bossRoom, mapId, numPlayers, elapsedMs, 500, 300, 200);
    }

    private FightManager createFightWithMap(
            boolean bossRoom, byte mapId, int numPlayers, long elapsedMs,
            int mapWidth, int mapHeight, int groundY) throws Exception {
        MessageSender noopSender = new MessageSender(null) {
            @Override
            public void sendTo(User user, Message ms) {
            }

            @Override
            public void sendMoneyErrorMessage(User user, String message) {
            }

            @Override
            public void sendServerMessage(User user, String message) {
            }
        };
        ScheduledExecutorService loop = Executors.newSingleThreadScheduledExecutor();
        createdLoops.add(loop);
        FightManager fm = new FightManager(null, null, noopSender, loop) {
            @Override
            void broadcastToTeam(Message ms) {
            }
        };

        FightMapManager map = fm.getFightMapManager();
        map.getMapTiles().clear();
        map.getHoles().clear();
        setField(map, "width", (short) mapWidth);
        setField(map, "height", (short) mapHeight);
        int tileHeight = Math.max(50, mapHeight - groundY);
        int[] pixels = new int[mapWidth * tileHeight];
        Arrays.fill(pixels, 0xff808080);
        map.addNewTiles(new MapTile(1, (short) 0, (short) groundY, new ImageData(mapWidth, tileHeight, pixels), true));

        setField(fm, "totalPlayers", 8);
        setField(fm, "playerTurn", 0);
        setField(fm, "bossTurn", 7);
        setField(fm, "isBossTurn", false);
        setField(fm, "turnCount", 4);
        setField(fm, "startTime", System.currentTimeMillis() - elapsedMs);
        setField(fm, "phase", FightPhase.PLAYER_ACTION);
        MatchStartSnapshot snapshot = new MatchStartSnapshot(
                1L, (byte) (bossRoom ? 5 : 0), mapId, 0, (byte) numPlayers, false,
                new User[8], new byte[8][8]);
        setField(fm, "currentMatch", snapshot);
        return fm;
    }

    private static Player addPlayer(
            FightManager fm, int slot, boolean isTeamBlue, byte characterId, boolean bot, int x, int y) {
        User u = createUser(slot + 1, characterId, bot);
        Player p = new Player(fm, slot, x, y, 1000, 1000, characterId, characterId, isTeamBlue);
        p.setUser(u);
        p.setClanItems(new boolean[20]);
        p.setXpExist(10);
        fm.getPlayers()[slot] = p;
        return p;
    }

    private static User createUser(int id, byte activeCharId, boolean bot) {
        MessageSender noop = new MessageSender(null) {
            @Override
            public void sendTo(User user, Message ms) {
            }
        };
        User u = new User(null, noop);
        u.setUserId(id);
        u.setUsername((bot ? "Bot_" : "User_") + id);
        u.setBot(bot);
        u.setActiveCharacterId(activeCharId);
        u.setLevels(new int[10]);
        u.setXps(new int[10]);
        u.setPoints(new int[10]);
        u.setAddedPoints(new short[10][5]);
        u.setFightItems(new byte[36]);
        u.setSpecialItemChest(new HashMap<>());
        u.setMission(new int[18]);
        byte[] levels = new byte[18];
        Arrays.fill(levels, (byte) 1);
        u.setMissionLevel(levels);
        return u;
    }

    private static void invokeFightComplete(FightManager fm, MatchResult result) throws Exception {
        Method m = FightManager.class.getDeclaredMethod("fightComplete", MatchResult.class);
        m.setAccessible(true);
        m.invoke(fm, result);
    }

    private static void setField(Object target, String fieldName, Object value) throws Exception {
        Class<?> cls = target.getClass();
        while (cls != null) {
            try {
                Field f = cls.getDeclaredField(fieldName);
                f.setAccessible(true);
                f.set(target, value);
                return;
            } catch (NoSuchFieldException e) {
                cls = cls.getSuperclass();
            }
        }
        throw new NoSuchFieldException(fieldName);
    }

    private static void flushLoop(FightManager fm) throws Exception {
        Field f = FightManager.class.getDeclaredField("fightLoop");
        f.setAccessible(true);
        ScheduledExecutorService loop = (ScheduledExecutorService) f.get(fm);
        CountDownLatch latch = new CountDownLatch(1);
        loop.submit(latch::countDown);
        assertTrue(latch.await(5, TimeUnit.SECONDS), "fightLoop did not finish in time");
    }
}
