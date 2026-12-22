package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.constant.DailyMissionType;
import com.tuyenngoc.gameserver.entity.DailyMission;
import com.tuyenngoc.gameserver.entity.DailyMissionState;
import com.tuyenngoc.gameserver.entity.LevelXpRequired;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.fight.*;
import com.tuyenngoc.gameserver.fight.boss.UFOPet;
import com.tuyenngoc.gameserver.fight.bullet.ItemBomHenGio;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.MessageSender;
import com.tuyenngoc.gameserver.server.DailyMissionManager;
import com.tuyenngoc.gameserver.server.UserXpManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

import static org.junit.jupiter.api.Assertions.*;

class AbyssFallKillAttributionTest {

    private List<LevelXpRequired> originalXpLevels;
    private int originalDailyMissionCount;
    private final List<ScheduledExecutorService> createdLoops = new ArrayList<>();

    @BeforeEach
    void setUp() {
        originalXpLevels = new ArrayList<>(UserXpManager.LEVEL_XP_REQUIRED_LIST);
        originalDailyMissionCount = DailyMissionManager.DAILY_MISSION_COUNT;
        if (UserXpManager.LEVEL_XP_REQUIRED_LIST.isEmpty()) {
            for (short lvl = 1; lvl <= 20; lvl++) {
                UserXpManager.LEVEL_XP_REQUIRED_LIST.add(new LevelXpRequired(lvl, (lvl - 1) * 1000));
            }
        }
        DailyMissionManager.clear();
        DailyMissionManager.DAILY_MISSION_COUNT = 1;
        DailyMissionManager.addMission(new DailyMission(
                (byte) 1, DailyMissionType.KILL_ENEMY, "[Ngày] Hạ 5 địch", 5, "r", 0, 0, 100, 5));
    }

    @AfterEach
    void tearDown() {
        DailyMissionManager.clear();
        DailyMissionManager.DAILY_MISSION_COUNT = originalDailyMissionCount;
        for (ScheduledExecutorService loop : createdLoops) {
            loop.shutdownNow();
        }
        createdLoops.clear();
        UserXpManager.LEVEL_XP_REQUIRED_LIST.clear();
        UserXpManager.LEVEL_XP_REQUIRED_LIST.addAll(originalXpLevels);
    }

    @Test
    void diggingGroundUnderEnemyAwardsXpCupAndMissionWhenEnemyFallsIntoAbyss() throws Exception {
        FightManager fm = createThinBridgeFight(200, 12);
        Player blueShooter = addPlayer(fm, 0, true, (byte) 0, 100, 200, 1000, 12);
        Player redVictim = addPlayer(fm, 1, false, (byte) 6, 250, 200, 1000, 12);
        Player redAlly = addPlayer(fm, 3, false, (byte) 0, 400, 200, 1000, 12);

        blueShooter.getUser().setCup(1000);
        redVictim.getUser().setCup(1000);
        blueShooter.getUser().ensureDailyMissionsCurrent();

        // Bắn đạn phá cầu ngay dưới chân redVictim (sát thương = 0 để chắc chắn chết hoàn toàn do rơi vực)
        BulletManager bm = getBulletManager(fm);
        Bullet digBullet = new Bullet(bm, (byte) 0, 0, blueShooter, 250, 205, 0, 0, 0, 0);
        bm.handleCollision((short) 250, (short) 205, digBullet);

        assertFalse(redVictim.isDead(), "Victim must still be alive before falling");
        assertEquals(blueShooter, redVictim.getFallAttacker(), "Shooter must be recorded as fallAttacker");

        // Chuyển lượt -> advanceTurn() gọi updateYPosition(), updateXpPlayers(), updateCupPlayers()
        setField(fm, "hasActionInTurn", true);
        fm.doNextTurn();

        assertTrue(redVictim.isDead(), "Victim must die after falling into abyss");
        assertFalse(redAlly.isDead());
        assertEquals(12, blueShooter.getAllXpUp(), "Shooter must gain victim xpExist");
        assertEquals(12, blueShooter.getUser().getXps()[0], "Shooter user XP must be updated");
        assertEquals(30, blueShooter.getAllCupUp(), "Shooter must gain 30 cup when cup difference is 0");
        assertEquals(1030, blueShooter.getUser().getCup(), "Shooter user cup must increase by 30");
        assertEquals(-30, redVictim.getAllCupUp(), "Victim must lose 30 cup");
        assertEquals(970, redVictim.getUser().getCup(), "Victim user cup must decrease by 30");
        int killProgress = blueShooter.getUser().getDailyMissionState().getEntries().stream()
                .filter(e -> e.getMissionId() == (byte) 1)
                .findFirst()
                .map(DailyMissionState.Entry::getProgress)
                .orElse(-1);
        assertEquals(1, killProgress,
                "KILL_ENEMY daily mission must increment on abyss kill");
        assertEquals(1, blueShooter.getUser().getMission()[7],
                "Kill Chicky mission (7) must increment on abyss kill");
    }

    @Test
    void ufoPetDiggingGroundUnderEnemyCreditsOwner() throws Exception {
        FightManager fm = createThinBridgeFight(200, 12);
        Player blueOwner = addPlayer(fm, 0, true, (byte) 0, 100, 200, 1000, 10);
        Player redVictim = addPlayer(fm, 1, false, (byte) 0, 250, 200, 1000, 14);
        blueOwner.getUser().setCup(1000);
        redVictim.getUser().setCup(1000);

        UFOPet ufoPet = new UFOPet(fm, blueOwner, (short) 250, (short) 100);
        BulletManager bm = getBulletManager(fm);
        Bullet ufoLaser = new Bullet(bm, (byte) 42, 0, ufoPet, 250, 205, 0, 0, 0, 0);
        bm.handleCollision((short) 250, (short) 205, ufoLaser);

        redVictim.updateYPosition();

        assertTrue(redVictim.isDead());
        assertEquals(14, blueOwner.getAllXpUp(), "UFO pet owner must receive XP for abyss fall kill");
        assertEquals(30, blueOwner.getAllCupUp(), "UFO pet owner must receive Cup for abyss fall kill");
        assertEquals(-30, redVictim.getAllCupUp(), "Victim must lose Cup for UFO pet abyss fall kill");
    }

    @Test
    void timeBombDiggingGroundUnderEnemyDuringAdvanceTurnCreditsBombOwner() throws Exception {
        FightManager fm = createThinBridgeFight(200, 12);
        Player blueOwner = addPlayer(fm, 0, true, (byte) 0, 100, 200, 1000, 10);
        Player redVictim = addPlayer(fm, 1, false, (byte) 0, 250, 200, 1000, 16);
        Player redAlly = addPlayer(fm, 3, false, (byte) 0, 400, 200, 1000, 10);
        blueOwner.getUser().setCup(1000);
        redVictim.getUser().setCup(1000);

        BulletManager bm = getBulletManager(fm);
        // Sát thương 0 để chắc chắn chết hoàn toàn do bom đục mất nền đất
        ItemBomHenGio bombBullet = new ItemBomHenGio(bm, 0, blueOwner, 250, 205, 0, 0);
        bm.getActiveBombs().add(new BomHenGio(1, bombBullet, 2));

        setField(fm, "hasActionInTurn", true);
        fm.doNextTurn();

        assertTrue(redVictim.isDead());
        assertFalse(redAlly.isDead());
        assertEquals(16, blueOwner.getAllXpUp(), "Time bomb owner must receive XP when bomb drops enemy into abyss");
        assertEquals(30, blueOwner.getAllCupUp(), "Time bomb owner must receive Cup when bomb drops enemy into abyss");
        assertEquals(-30, redVictim.getAllCupUp());
    }

    @Test
    void landingOnLowerGroundClearsFallAttackerSoLaterSelfWalkDoesNotCreditEnemy() throws Exception {
        FightManager fm = createThinBridgeFight(150, 10);
        // Tầng đất thứ 2 ở y = 210 kéo dài đến x = 260 (sau 260 là vực)
        int[] lowerBridge = new int[261 * 12];
        Arrays.fill(lowerBridge, 0xFF00FF00);
        fm.getFightMapManager().addNewTiles(
                new MapTile(2, (short) 0, (short) 210, new ImageData(261, 12, lowerBridge), true));

        Player blueShooter = addPlayer(fm, 0, true, (byte) 0, 100, 150, 1000, 10);
        Player redPlayer = addPlayer(fm, 1, false, (byte) 0, 250, 150, 1000, 12);
        blueShooter.getUser().setCup(1000);
        redPlayer.getUser().setCup(1000);

        // Đục tầng 1 dưới chân redPlayer -> rơi xuống tầng 2 (y = 210), KHÔNG chết
        BulletManager bm = getBulletManager(fm);
        Bullet digBullet = new Bullet(bm, (byte) 0, 0, blueShooter, 250, 155, 0, 0, 0, 0);
        bm.handleCollision((short) 250, (short) 155, digBullet);
        redPlayer.updateYPosition();

        assertFalse(redPlayer.isDead(), "Player must survive by landing on lower bridge");
        assertEquals(210, redPlayer.getY());
        assertNull(redPlayer.getFallAttacker(), "Landing safely must clear fallAttacker");

        // Sau đó redPlayer tự đi bộ ra khỏi mép tầng 2 (250 -> 265) và rơi vực chết
        redPlayer.updateXY((short) 265, (short) 210);

        assertTrue(redPlayer.isDead(), "Player walking off cliff must die");
        assertEquals(0, blueShooter.getAllXpUp(), "Self-walk into abyss must NOT credit previous shooter XP");
        assertEquals(0, blueShooter.getAllCupUp(), "Self-walk into abyss must NOT credit previous shooter Cup");
        assertEquals(0, redPlayer.getAllCupUp());
    }

    @Test
    void selfDigAndFriendlyDigIntoAbyssAwardNoXpOrCup() throws Exception {
        FightManager fm = createThinBridgeFight(200, 12);
        Player blueShooter = addPlayer(fm, 0, true, (byte) 0, 100, 200, 1000, 12);
        Player blueAlly = addPlayer(fm, 2, true, (byte) 0, 250, 200, 1000, 12);
        blueShooter.getUser().setCup(1000);
        blueAlly.getUser().setCup(1000);

        BulletManager bm = getBulletManager(fm);
        // 1. Đục đất dưới chân đồng đội
        Bullet digAlly = new Bullet(bm, (byte) 0, 0, blueShooter, 250, 205, 0, 0, 0, 0);
        bm.handleCollision((short) 250, (short) 205, digAlly);
        blueAlly.updateYPosition();

        assertTrue(blueAlly.isDead());
        assertEquals(0, blueShooter.getAllXpUp(), "Friendly fire abyss kill must NOT award XP");
        assertEquals(0, blueShooter.getAllCupUp(), "Friendly fire abyss kill must NOT award Cup");
        assertEquals(0, blueAlly.getAllCupUp());

        // 2. Tự đục đất dưới chân mình
        Bullet digSelf = new Bullet(bm, (byte) 0, 0, blueShooter, 100, 205, 0, 0, 0, 0);
        bm.handleCollision((short) 100, (short) 205, digSelf);
        blueShooter.updateYPosition();

        assertTrue(blueShooter.isDead());
        assertEquals(0, blueShooter.getAllXpUp(), "Self-dig abyss death must NOT award XP");
        assertEquals(0, blueShooter.getAllCupUp(), "Self-dig abyss death must NOT award Cup");
    }

    @Test
    void lethalDirectHitThatAlsoBreaksBridgeCreditsKillExactlyOnce() throws Exception {
        FightManager fm = createThinBridgeFight(200, 12);
        Player blueShooter = addPlayer(fm, 0, true, (byte) 0, 100, 200, 1000, 10);
        Player redVictim = addPlayer(fm, 1, false, (byte) 0, 250, 200, 10, 15);
        blueShooter.getUser().setCup(1000);
        redVictim.getUser().setCup(1000);

        // Đạn vừa phá cầu vừa đủ sát thương giết trực tiếp redVictim
        BulletManager bm = getBulletManager(fm);
        Bullet lethalBullet = new Bullet(bm, (byte) 0, 300, blueShooter, 250, 200, 0, 0, 0, 0);
        bm.handleCollision((short) 250, (short) 200, lethalBullet);

        assertTrue(redVictim.isDead(), "Victim must die immediately from bullet damage");

        // Gọi tiếp updateYPosition() như trong advanceTurn() -> không được cộng lần 2
        redVictim.updateYPosition();

        assertEquals(15, blueShooter.getAllXpUp(), "XP must be credited exactly once");
        assertEquals(30, blueShooter.getAllCupUp(), "Cup must be credited exactly once");
        assertEquals(-30, redVictim.getAllCupUp());
    }

    private FightManager createThinBridgeFight(int bridgeY, int bridgeThickness) throws Exception {
        ScheduledExecutorService loop = Executors.newSingleThreadScheduledExecutor();
        createdLoops.add(loop);
        MessageSender noop = new MessageSender(null) {
            @Override
            public void sendTo(User user, Message ms) {
            }
        };
        FightManager fm = new FightManager(null, null, noop, loop) {
            @Override
            void broadcastToTeam(Message ms) {
            }
        };
        FightMapManager map = fm.getFightMapManager();
        setField(map, "width", (short) 500);
        setField(map, "height", (short) 300);

        int[] pixels = new int[500 * bridgeThickness];
        Arrays.fill(pixels, 0xFF00FF00);
        map.addNewTiles(new MapTile(1, (short) 0, (short) bridgeY, new ImageData(500, bridgeThickness, pixels), true));

        setField(fm, "totalPlayers", 8);
        setField(fm, "playerTurn", 0);
        setField(fm, "isBossTurn", false);
        setField(fm, "turnCount", 2);
        setField(fm, "startTime", System.currentTimeMillis() - 10_000L);
        setField(fm, "phase", FightPhase.PLAYER_ACTION);
        MatchStartSnapshot snapshot = new MatchStartSnapshot(
                1L, (byte) 0, (byte) 1, 0, (byte) 3, false, new User[8], new byte[8][8]);
        setField(fm, "currentMatch", snapshot);
        return fm;
    }

    private static Player addPlayer(
            FightManager fm, int slot, boolean isTeamBlue, byte characterId, int x, int y, int hp, int xpExist) {
        User u = createUser(slot + 1, characterId);
        Player p = new Player(fm, slot, x, y, hp, 1000, characterId, characterId, isTeamBlue);
        p.setUser(u);
        p.setClanItems(new boolean[20]);
        p.setXpExist(xpExist);
        fm.getPlayers()[slot] = p;
        return p;
    }

    private static User createUser(int id, byte activeCharId) {
        MessageSender noop = new MessageSender(null) {
            @Override
            public void sendTo(User user, Message ms) {
            }
        };
        User u = new User(null, noop);
        u.setUserId(id);
        u.setUsername("User_" + id);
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

    private static BulletManager getBulletManager(FightManager fm) throws Exception {
        Field f = FightManager.class.getDeclaredField("bulletManager");
        f.setAccessible(true);
        return (BulletManager) f.get(fm);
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
}
