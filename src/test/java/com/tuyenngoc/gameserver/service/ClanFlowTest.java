package com.tuyenngoc.gameserver.service;

import com.tuyenngoc.gameserver.constant.GameConstants;
import com.tuyenngoc.gameserver.dao.ClanDAO;
import com.tuyenngoc.gameserver.dto.json.ClanItemJson;
import com.tuyenngoc.gameserver.entity.ClanItemShop;
import com.tuyenngoc.gameserver.entity.EquipmentChest;
import com.tuyenngoc.gameserver.entity.LevelXpRequired;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.fight.Player;
import com.tuyenngoc.gameserver.server.ClanItemManager;
import com.tuyenngoc.gameserver.server.ClanXpManager;
import com.tuyenngoc.gameserver.server.HikariCPManager;
import com.tuyenngoc.gameserver.server.UserXpManager;
import com.tuyenngoc.gameserver.service.ClanService;
import com.tuyenngoc.gameserver.service.UserAutoSaveService;
import com.tuyenngoc.gameserver.util.Utils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class ClanFlowTest {

    private Map<Byte, ClanItemShop> originalClanItems;
    private List<LevelXpRequired> originalClanXp;
    private List<LevelXpRequired> originalUserXp;

    @BeforeEach
    void setUp() {
        originalClanItems = new TreeMap<>(ClanItemManager.CLAN_ITEM_MAP);
        originalClanXp = new ArrayList<>(ClanXpManager.LEVEL_XP_REQUIRED_LIST);
        originalUserXp = new ArrayList<>(UserXpManager.LEVEL_XP_REQUIRED_LIST);

        ClanItemManager.CLAN_ITEM_MAP.clear();
        for (byte id = 1; id <= 16; id++) {
            ClanItemManager.addClanItemShop(new ClanItemShop(id, (byte) 1, "Item " + id, (byte) 2, (byte) 1, 10000, 10));
        }
        ClanXpManager.LEVEL_XP_REQUIRED_LIST.clear();
        ClanXpManager.LEVEL_XP_REQUIRED_LIST.add(new LevelXpRequired((short) 1, 0));
        ClanXpManager.LEVEL_XP_REQUIRED_LIST.add(new LevelXpRequired((short) 2, 100));
        ClanXpManager.LEVEL_XP_REQUIRED_LIST.add(new LevelXpRequired((short) 3, 300));
    }

    @AfterEach
    void tearDown() {
        ClanItemManager.CLAN_ITEM_MAP.clear();
        ClanItemManager.CLAN_ITEM_MAP.putAll(originalClanItems);
        ClanXpManager.LEVEL_XP_REQUIRED_LIST.clear();
        ClanXpManager.LEVEL_XP_REQUIRED_LIST.addAll(originalClanXp);
        UserXpManager.LEVEL_XP_REQUIRED_LIST.clear();
        UserXpManager.LEVEL_XP_REQUIRED_LIST.addAll(originalUserXp);
    }

    private User createClanUser(byte characterId) {
        User user = new User(null, null);
        user.setUserId(100);
        user.setClanId((short) 1);
        user.setActiveCharacterId(characterId);
        user.setLevels(new int[10]);
        user.setCharacterEquips(new EquipmentChest[10][6]);
        user.getLevels()[characterId] = 10;
        return user;
    }

    @Test
    void item15Gives30PercentDefenseToCanonAndAkOnlyNotGranos() {
        boolean[] clanItems = new boolean[16];
        clanItems[14] = true; // ID 15: +30% Phòng thủ cho Canon (0) và AK (1)
        int[] baseAbilities = new int[]{1000, 100, 1000, 500};

        Player canon = new Player(null, createClanUser((byte) 0), (byte) 0, true, (short) 0, (short) 0, new byte[8], baseAbilities, clanItems);
        Player ak = new Player(null, createClanUser((byte) 1), (byte) 1, true, (short) 0, (short) 0, new byte[8], baseAbilities, clanItems);
        Player granos = new Player(null, createClanUser((byte) 5), (byte) 2, true, (short) 0, (short) 0, new byte[8], baseAbilities, clanItems);

        assertEquals(1300, canon.getDefense(), "Canon (characterId=0) must receive +30% defense");
        assertEquals(1300, ak.getDefense(), "AK (characterId=1) must receive +30% defense");
        assertEquals(1000, granos.getDefense(), "Granos (characterId=5) must NOT receive Canon/AK defense bonus");
    }

    @Test
    void item16Gives15PercentDamageToProtonAndKingKongOnly() {
        boolean[] clanItems = new boolean[16];
        clanItems[15] = true; // ID 16: +15% Sức mạnh cho King Kong (3) và Proton (2)
        int[] baseAbilities = new int[]{1000, 200, 500, 500};

        Player proton = new Player(null, createClanUser((byte) 2), (byte) 0, true, (short) 0, (short) 0, new byte[8], baseAbilities, clanItems);
        Player kingKong = new Player(null, createClanUser((byte) 3), (byte) 1, true, (short) 0, (short) 0, new byte[8], baseAbilities, clanItems);
        Player canon = new Player(null, createClanUser((byte) 0), (byte) 2, true, (short) 0, (short) 0, new byte[8], baseAbilities, clanItems);

        assertEquals(230, proton.getDamagePercent(), "Proton (characterId=2) must receive +15% damagePercent");
        assertEquals(230, kingKong.getDamagePercent(), "King Kong (characterId=3) must receive +15% damagePercent");
        assertEquals(200, canon.getDamagePercent(), "Canon (characterId=0) must NOT receive King Kong/Proton bonus");
    }

    @Test
    void playerHandlesShortClanItemsArraySafelyWithoutOutOfBounds() {
        boolean[] shortArray = new boolean[3];
        shortArray[0] = true;
        int[] baseAbilities = new int[]{1000, 100, 500, 500};

        Player player = assertDoesNotThrow(() ->
                new Player(null, createClanUser((byte) 0), (byte) 0, true, (short) 0, (short) 0, new byte[8], baseAbilities, shortArray)
        );
        player.updateXp(10, false);
        assertEquals(20, player.getAllXpUp());
    }

    @Test
    void getClanItemsHandlesNullAndExpiredItemsSafely() {
        ClanItemJson expired = new ClanItemJson();
        expired.setId((byte) 1);
        expired.setTime(LocalDateTime.now().minusMinutes(5));

        ClanItemJson active = new ClanItemJson();
        active.setId((byte) 15);
        active.setTime(LocalDateTime.now().plusHours(2));

        StubClanDAO dao = new StubClanDAO();
        dao.items = null;
        ClanService service = new ClanService(dao, null, null);

        boolean[] fromNull = service.getClanItems((short) 1);
        assertEquals(16, fromNull.length);
        assertFalse(fromNull[0]);

        dao.items = new ClanItemJson[]{expired, active};
        boolean[] result = service.getClanItems((short) 1);
        assertFalse(result[0], "Expired item must be false");
        assertTrue(result[14], "Active item 15 must map to index 14");
    }

    @Test
    void purchaseClanItemValidatesAtomicallyAndDoesNotCorruptPersonalContribution() {
        StubClanDAO dao = new StubClanDAO();
        dao.level = 2;
        dao.xu = 15000;
        dao.luong = 5;
        dao.items = new ClanItemJson[0];

        StubHikariManager txManager = new StubHikariManager();
        ClanService service = new ClanService(dao, txManager, null);

        ClanItemShop affordable = new ClanItemShop((byte) 2, (byte) 2, "+5% May mắn", (byte) 2, (byte) 1, 10000, 5);
        assertEquals(ClanService.PurchaseClanItemResult.NOT_AUTHORIZED,
                service.purchaseClanItem((short) 1, 999, affordable, true));
        assertEquals(15000, dao.xu, "Unauthorized member must not deduct clan xu");
        assertEquals(0, dao.items.length, "Unauthorized member must not add clan items");

        ClanItemShop levelTooHigh = new ClanItemShop((byte) 4, (byte) 4, "+5% Phòng thủ", (byte) 2, (byte) 1, 14000, 7);
        assertEquals(ClanService.PurchaseClanItemResult.LEVEL_INSUFFICIENT,
                service.purchaseClanItem((short) 1, 42, levelTooHigh, true));
        assertEquals(15000, dao.xu, "Failed level check must not deduct xu");

        ClanItemShop tooExpensive = new ClanItemShop((byte) 2, (byte) 2, "+5% May mắn", (byte) 2, (byte) 1, 20000, 10);
        assertEquals(ClanService.PurchaseClanItemResult.NOT_ENOUGH_XU,
                service.purchaseClanItem((short) 1, 42, tooExpensive, true));
        assertEquals(ClanService.PurchaseClanItemResult.NOT_ENOUGH_LUONG,
                service.purchaseClanItem((short) 1, 42, tooExpensive, false));

        assertEquals(ClanService.PurchaseClanItemResult.SUCCESS,
                service.purchaseClanItem((short) 1, 42, affordable, true));
        assertEquals(5000, dao.xu, "Xu must be deducted");
        assertEquals(1, dao.items.length, "Purchased item must be persisted");
        assertEquals(2, dao.items[0].getId());
        assertEquals(0, dao.gopContributeCalls, "Purchasing clan item must not subtract personal contribution totals");
        assertEquals(1, dao.purchaseLogs.size(), "Purchase log must be recorded");

        // Second purchase with only 5000 xu remaining must fail cleanly
        assertEquals(ClanService.PurchaseClanItemResult.NOT_ENOUGH_XU,
                service.purchaseClanItem((short) 1, 42, affordable, true));
        assertEquals(5000, dao.xu);
    }

    @Test
    void addXpOnlyBuffersUntilFlushThenWritesAccumulatedXpPerMember() {
        StubClanDAO dao = new StubClanDAO();
        ClanService service = new ClanService(dao, new StubHikariManager(), null);

        service.addXp((short) 1, 7, 100);
        service.addXp((short) 1, 7, 150);
        service.addXp((short) 1, 8, 50);
        assertTrue(dao.memberXpWrites.isEmpty(), "addXp must not touch the database");

        assertEquals(1, service.flushPendingXp());
        assertEquals(Map.of(7, 250, 8, 50), dao.memberXpWrites);
        assertEquals(300, dao.xp);
        assertEquals(3, dao.level, "Level must be recomputed from total clan XP (300 = level 3 in setUp table)");

        assertEquals(0, service.flushPendingXp(), "Flushed XP must not be written twice");
        assertEquals(Map.of(7, 250, 8, 50), dao.memberXpWrites);
    }

    @Test
    void failedFlushKeepsPendingXpForNextCycle() {
        StubClanDAO dao = new StubClanDAO();
        StubHikariManager txManager = new StubHikariManager();
        ClanService service = new ClanService(dao, txManager, null);
        service.addXp((short) 1, 7, 100);

        txManager.failNext = true;
        assertEquals(0, service.flushPendingXp());
        assertTrue(dao.memberXpWrites.isEmpty());

        assertEquals(1, service.flushPendingXp());
        assertEquals(Map.of(7, 100), dao.memberXpWrites, "XP from a failed flush must be retried exactly once");
    }

    @Test
    void xpAddedWhileFlushingIsKeptForNextCycle() {
        StubClanDAO dao = new StubClanDAO();
        ClanService service = new ClanService(dao, new StubHikariManager(), null);
        dao.beforeMemberXpWrite = () -> service.addXp((short) 1, 7, 40);

        service.addXp((short) 1, 7, 100);
        service.flushPendingXp();
        assertEquals(Map.of(7, 100), dao.memberXpWrites);

        service.flushPendingXp();
        assertEquals(Map.of(7, 140), dao.memberXpWrites, "XP earned during a flush must not be lost");
    }

    @Test
    void addXpIgnoresClanlessUsersAndNonPositiveXp() {
        StubClanDAO dao = new StubClanDAO();
        ClanService service = new ClanService(dao, new StubHikariManager(), null);

        service.addXp((short) 0, 7, 100);
        service.addXp((short) 1, 7, 0);
        service.addXp((short) 1, 7, -20);

        assertEquals(0, service.flushPendingXp());
        assertTrue(dao.memberXpWrites.isEmpty());
    }

    @Test
    void pendingXpIsClampedToMaxXpWithoutIntOverflow() {
        StubClanDAO dao = new StubClanDAO();
        ClanService service = new ClanService(dao, new StubHikariManager(), null);

        service.addXp((short) 1, 7, GameConstants.MAX_XP);
        service.addXp((short) 1, 7, GameConstants.MAX_XP);
        service.flushPendingXp();

        assertEquals(GameConstants.MAX_XP, dao.memberXpWrites.get(7));
    }

    @Test
    void autoSaveCycleAlsoFlushesPendingClanXp() {
        StubClanDAO dao = new StubClanDAO();
        ClanService service = new ClanService(dao, new StubHikariManager(), null);
        UserAutoSaveService autoSaveService = new UserAutoSaveService(List::of, null, service);
        try {
            service.addXp((short) 1, 7, 100);
            autoSaveService.runAutoSaveCycle();
            assertEquals(Map.of(7, 100), dao.memberXpWrites);
        } finally {
            autoSaveService.shutdown();
        }
    }

    @Test
    void failedFlushIsolatesPerClanAndMergesConcurrentXpOnRetry() {
        StubClanDAO dao = new StubClanDAO();
        StubHikariManager txManager = new StubHikariManager();
        ClanService service = new ClanService(dao, txManager, null);

        service.addXp((short) 1, 7, 100);
        service.addXp((short) 2, 9, 50);

        // Fail clan 1's transaction while adding concurrent XP to clan 1; clan 2 must still commit
        dao.failClanId = 1;
        dao.onFailedClanAttempt = () -> service.addXp((short) 1, 7, 40);

        assertEquals(1, service.flushPendingXp(), "Only the healthy clan should be counted as flushed");
        assertEquals(Map.of(9, 50), dao.memberXpWrites, "Clan 2 must succeed independently of clan 1 failure");

        // Next flush retries clan 1 with both rolled-back (100) and concurrent (40) XP combined
        dao.failClanId = 0;
        assertEquals(1, service.flushPendingXp());
        assertEquals(Map.of(7, 140, 9, 50), dao.memberXpWrites,
                "Rolled-back XP must merge with XP added during the failed flush");
    }

    @Test
    void userAutoSaveSwallowsClanFlushExceptionAndHandlesNullClanService() {
        ClanService failingClanService = new ClanService(null, null, null) {
            @Override
            public int flushPendingXp() {
                throw new RuntimeException("Simulated DB outage");
            }
        };
        UserAutoSaveService withFailingClan = new UserAutoSaveService(List::of, null, failingClanService);
        UserAutoSaveService withNullClan = new UserAutoSaveService(List::of, null, null);
        try {
            assertDoesNotThrow(withFailingClan::runAutoSaveCycle,
                    "Exceptions during clan XP flush must be caught so ScheduledExecutorService keeps running");
            assertDoesNotThrow(withNullClan::flushPendingClanXp);
        } finally {
            withFailingClan.shutdown();
            withNullClan.shutdown();
        }
    }

    @Test
    void concurrentAddXpAndFlushPreservesExactTotal() throws Exception {
        StubClanDAO dao = new StubClanDAO();
        ClanService service = new ClanService(dao, new StubHikariManager(), null);

        int writerThreads = 4;
        int addsPerThread = 500;
        int xpPerAdd = 3;
        CountDownLatch start = new CountDownLatch(1);
        AtomicBoolean doneWriting = new AtomicBoolean(false);
        ExecutorService pool = Executors.newFixedThreadPool(writerThreads + 1);
        try {
            List<Future<?>> writers = new ArrayList<>();
            for (int t = 0; t < writerThreads; t++) {
                final int userId = 10 + t;
                writers.add(pool.submit(() -> {
                    start.await();
                    for (int i = 0; i < addsPerThread; i++) {
                        service.addXp((short) 1, userId, xpPerAdd);
                    }
                    return null;
                }));
            }
            Future<?> flusher = pool.submit(() -> {
                start.await();
                while (!doneWriting.get()) {
                    service.flushPendingXp();
                }
                return null;
            });

            start.countDown();
            for (Future<?> writer : writers) {
                writer.get(10, TimeUnit.SECONDS);
            }
            doneWriting.set(true);
            flusher.get(10, TimeUnit.SECONDS);

            // Final drain after all writers finished
            service.flushPendingXp();

            int expectedPerUser = addsPerThread * xpPerAdd;
            for (int t = 0; t < writerThreads; t++) {
                assertEquals(expectedPerUser, dao.memberXpWrites.get(10 + t),
                        "No XP may be lost or double-counted under concurrent addXp + flushPendingXp");
            }
            assertEquals(writerThreads * expectedPerUser, dao.xp);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void xpMultipliersStackUpToX12AcrossClanItemsAndPersonalCard() {
        UserXpManager.LEVEL_XP_REQUIRED_LIST.clear();
        UserXpManager.LEVEL_XP_REQUIRED_LIST.add(new LevelXpRequired((short) 1, 0));
        UserXpManager.LEVEL_XP_REQUIRED_LIST.add(new LevelXpRequired((short) 2, 1000));

        User user = createClanUser((byte) 0);
        user.setXps(new int[10]);
        user.setPoints(new int[10]);
        user.setXpX2Time(LocalDateTime.now().plusHours(1));

        boolean[] clanItems = new boolean[16];
        clanItems[0] = true; // x2 clan
        clanItems[7] = true; // x3 clan
        int[] baseAbilities = new int[]{1000, 100, 500, 500};

        Player player = new Player(null, user, (byte) 0, true, (short) 0, (short) 0, new byte[8], baseAbilities, clanItems);

        // 1. Kill XP: 10 * 2 (clan) * 3 (clan) * 2 (personal) = 120
        player.updateXp(10, false);
        int pendingXp = player.getXpUp();
        assertEquals(60, pendingXp, "Clan x2 + x3 must stack to x6 on player");

        int appliedXp = user.applyPersonalXpMultiplier(pendingXp);
        user.updateXp(pendingXp, true);
        assertEquals(120, appliedXp, "Personal x2 must stack with clan x6 to x12");
        if (appliedXp > pendingXp) {
            player.addBonusAllXpUp(appliedXp - pendingXp);
        }
        assertEquals(120, user.getCurrentXp());
        assertEquals(120, player.getAllXpUp(), "Player allXpUp must match exact x12 XP credited to user");

        // 2. Boss win bonus (10 base XP): 10 * 2 * 3 * 2 = 120
        int bossBonus = player.applyClanXpMultiplier(10);
        int appliedBossBonus = user.applyPersonalXpMultiplier(bossBonus);
        user.updateXp(bossBonus, true);
        assertEquals(120, appliedBossBonus, "Boss win 10 XP bonus must also stack to x12");
        player.addBonusAllXpUp(appliedBossBonus);
        assertEquals(240, user.getCurrentXp());
        assertEquals(240, player.getAllXpUp());

        UserXpManager.LEVEL_XP_REQUIRED_LIST.clear();
    }

    @Test
    void levelPercentPrecisionMaxLevelAndMultiplierOverflowAreSafe() {
        // 1. High-level XP range (> 16.7M where float loses precision) must not falsely round to 100%
        assertEquals((byte) 99, Utils.calculateLevelPercent(60_419_046L, 60_419_047L));
        assertEquals((byte) 100, Utils.calculateLevelPercent(60_419_047L, 60_419_047L));
        assertEquals((byte) 0, Utils.calculateLevelPercent(-100L, -200L));
        assertEquals((byte) 0, Utils.calculateLevelPercent(100L, 0L));

        // 2. Clan max level (3, maxXp = 300 from setUp) returns 100% and nextRequiredXp = 300 (not 2B)
        assertEquals(300, ClanXpManager.getNextLevelRequiredXp(3));
        assertEquals((byte) 100, ClanXpManager.calculateLevelPercent(300, 3));
        assertEquals((byte) 100, ClanXpManager.calculateLevelPercent(999, 3));

        // 3. Player max level and personal x2 overflow protection
        UserXpManager.LEVEL_XP_REQUIRED_LIST.clear();
        UserXpManager.LEVEL_XP_REQUIRED_LIST.add(new LevelXpRequired((short) 1, 0));
        UserXpManager.LEVEL_XP_REQUIRED_LIST.add(new LevelXpRequired((short) 2, 1_439_580_953));
        UserXpManager.LEVEL_XP_REQUIRED_LIST.add(new LevelXpRequired((short) 3, 1_500_000_000));

        assertEquals((byte) 99, UserXpManager.calculateLevelPercent(1_499_999_999, 2));
        assertEquals(1_500_000_000, UserXpManager.getNextLevelRequiredXp(3));
        assertEquals((byte) 100, UserXpManager.calculateLevelPercent(1_500_000_000, 3));

        User user = createClanUser((byte) 0);
        user.setXps(new int[10]);
        user.setPoints(new int[10]);
        user.getLevels()[0] = 1;
        user.setXpX2Time(LocalDateTime.now().plusHours(1));
        assertEquals(GameConstants.MAX_XP, user.applyPersonalXpMultiplier(1_500_000_000),
                "Personal x2 must clamp to MAX_XP instead of overflowing 32-bit int");
        user.updateXp(1_500_000_000, true);
        assertEquals(GameConstants.MAX_XP, user.getCurrentXp());
        assertEquals(3, user.getCurrentLevel());
        assertEquals(100, user.getCurrentLevelPercent());
        assertEquals(1_500_000_000, user.getCurrentRequiredXp());

        UserXpManager.LEVEL_XP_REQUIRED_LIST.clear();
    }

    @Test
    void getStringNumberFormatsNegativeValues() {
        assertEquals("-40k", Utils.getStringNumber(-40000));
        assertEquals("10k", Utils.getStringNumber(10000));
    }

    private static class StubHikariManager extends HikariCPManager {
        boolean failNext = false;

        StubHikariManager() {
            super();
        }

        @Override
        public boolean transaction(TransactionConsumer transactionConsumer) {
            // Giả lập transaction lỗi đã rollback: không chạy consumer nên DAO không bị ghi gì
            if (failNext) {
                failNext = false;
                return false;
            }
            try {
                transactionConsumer.accept(null);
                return true;
            } catch (Exception e) {
                return false;
            }
        }
    }

    private static class StubClanDAO extends ClanDAO {
        int level = 1;
        int xu = 0;
        int luong = 0;
        int xp = 0;
        int gopContributeCalls = 0;
        ClanItemJson[] items = new ClanItemJson[0];
        List<String> purchaseLogs = new ArrayList<>();
        Map<Integer, Integer> memberXpWrites = new HashMap<>();
        Runnable beforeMemberXpWrite;
        short failClanId = 0;
        Runnable onFailedClanAttempt;

        StubClanDAO() {
            super(null);
        }

        @Override
        public synchronized void addMemberXp(Connection connection, short clanId, int userId, int xpGain) throws SQLException {
            if (failClanId != 0 && failClanId == clanId) {
                Runnable hook = onFailedClanAttempt;
                onFailedClanAttempt = null;
                if (hook != null) {
                    hook.run();
                }
                throw new SQLException("Simulated rollback for clan " + clanId);
            }
            Runnable hook = beforeMemberXpWrite;
            beforeMemberXpWrite = null;
            if (hook != null) {
                hook.run();
            }
            memberXpWrites.merge(userId, xpGain, Integer::sum);
            xp = (int) Math.min((long) xp + xpGain, GameConstants.MAX_XP);
        }

        @Override
        public int getXp(Connection connection, short clanId) {
            return xp;
        }

        @Override
        public void updateLevel(Connection connection, short clanId, int newLevel) {
            this.level = newLevel;
        }

        @Override
        public ClanItemJson[] getClanItems(short clanId) {
            return items;
        }

        @Override
        public ClanPurchaseSnapshot getClanPurchaseSnapshotForUpdate(Connection connection, short clanId) {
            return new ClanPurchaseSnapshot(42, level, xu, luong, items);
        }

        @Override
        public void updateXu(Connection connection, short clanId, int delta) {
            xu += delta;
        }

        @Override
        public void updateLuong(Connection connection, short clanId, int delta) {
            luong += delta;
        }

        @Override
        public void recordClanPurchaseLog(Connection connection, String txtContribute, int userId) {
            purchaseLogs.add(txtContribute);
        }

        @Override
        public void gopClanContribute(Connection connection, String txtContribute, int userId, int xu, int luong) throws SQLException {
            gopContributeCalls++;
        }

        @Override
        public void updateClanItems(Connection connection, short clanId, ClanItemJson[] updatedItems) {
            this.items = updatedItems;
        }

    }
}
