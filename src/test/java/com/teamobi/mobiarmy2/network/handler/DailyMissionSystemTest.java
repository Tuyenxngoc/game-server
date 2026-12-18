package com.teamobi.mobiarmy2.network.handler;

import com.teamobi.mobiarmy2.constant.Cmd;
import com.teamobi.mobiarmy2.constant.DailyMissionType;
import com.teamobi.mobiarmy2.constant.GameString;
import com.teamobi.mobiarmy2.constant.UserState;
import com.teamobi.mobiarmy2.dao.UserDAO;
import com.teamobi.mobiarmy2.entity.DailyMission;
import com.teamobi.mobiarmy2.entity.DailyMissionState;
import com.teamobi.mobiarmy2.entity.LevelXpRequired;
import com.teamobi.mobiarmy2.entity.Mission;
import com.teamobi.mobiarmy2.entity.SpecialItem;
import com.teamobi.mobiarmy2.entity.SpecialItemChest;
import com.teamobi.mobiarmy2.entity.User;
import com.teamobi.mobiarmy2.fight.BulletFactory;
import com.teamobi.mobiarmy2.fight.BulletManager;
import com.teamobi.mobiarmy2.fight.FightMapManager;
import com.teamobi.mobiarmy2.fight.IFightBase;
import com.teamobi.mobiarmy2.fight.Player;
import com.teamobi.mobiarmy2.fight.boss.GiftBox;
import com.teamobi.mobiarmy2.network.Message;
import com.teamobi.mobiarmy2.network.MessageSender;
import com.teamobi.mobiarmy2.network.Session;
import com.teamobi.mobiarmy2.server.DailyMissionManager;
import com.teamobi.mobiarmy2.server.FabricateItemManager;
import com.teamobi.mobiarmy2.server.MissionManager;
import com.teamobi.mobiarmy2.server.SpecialItemManager;
import com.teamobi.mobiarmy2.server.UserXpManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class DailyMissionSystemTest {

    private record SentMissionEntry(
            byte id,
            byte level,
            String name,
            String reward,
            int requirement,
            int have,
            boolean isComplete
    ) {
    }

    private List<Message> sentMessages;
    private MessageSender recordingSender;
    private HashMap<Byte, SpecialItem> originalSpecialItems;
    private List<com.teamobi.mobiarmy2.entity.FabricateItem> originalFabricateItems;
    private List<LevelXpRequired> originalXpLevels;

    @BeforeEach
    void setUp() {
        MissionManager.clear();
        DailyMissionManager.clear();
        originalXpLevels = new ArrayList<>(UserXpManager.LEVEL_XP_REQUIRED_LIST);
        UserXpManager.LEVEL_XP_REQUIRED_LIST.clear();
        for (short lvl = 1; lvl <= 20; lvl++) {
            UserXpManager.LEVEL_XP_REQUIRED_LIST.add(new LevelXpRequired(lvl, (lvl - 1) * 1000));
        }

        originalSpecialItems = new HashMap<>(SpecialItemManager.SPECIAL_ITEMS);
        originalFabricateItems = FabricateItemManager.snapshot();

        sentMessages = new ArrayList<>();
        recordingSender = new MessageSender(null) {
            @Override
            public void sendTo(Session session, Message ms) {
                sentMessages.add(ms);
            }

            @Override
            public void sendTo(User user, Message ms) {
                sentMessages.add(ms);
            }
        };
    }

    @AfterEach
    void tearDown() {
        MissionManager.clear();
        DailyMissionManager.clear();
        UserXpManager.LEVEL_XP_REQUIRED_LIST.clear();
        UserXpManager.LEVEL_XP_REQUIRED_LIST.addAll(originalXpLevels);
        SpecialItemManager.SPECIAL_ITEMS.clear();
        SpecialItemManager.SPECIAL_ITEMS.putAll(originalSpecialItems);
        FabricateItemManager.restore(originalFabricateItems);
    }

    private void loadStandardDailyPool() {
        DailyMissionManager.addMission(new DailyMission((byte) 1, DailyMissionType.PLAY_MATCH, "[Ngày] Chơi 3 ván đấu", 3, "+500 xu, +500 xp", 500, 0, 500, 0));
        DailyMissionManager.addMission(new DailyMission((byte) 2, DailyMissionType.WIN_MATCH, "[Ngày] Thắng 2 ván đấu", 2, "+1k xu, +1k xp, +20 danh dự", 1000, 0, 1000, 20));
        DailyMissionManager.addMission(new DailyMission((byte) 3, DailyMissionType.WIN_MATCH, "[Ngày] Thắng 5 ván đấu", 5, "+2,5k xu, +2,5k xp, +50 danh dự", 2500, 0, 2500, 50));
        DailyMissionManager.addMission(new DailyMission((byte) 4, DailyMissionType.WIN_PVP, "[Ngày] Thắng 2 ván PvP", 2, "+1,5k xu, +1k xp, +30 danh dự", 1500, 0, 1000, 30));
        DailyMissionManager.addMission(new DailyMission((byte) 5, DailyMissionType.WIN_BOSS, "[Ngày] Thắng 1 ván đấu Trùm", 1, "+1,5k xu, +1,5k xp, +30 danh dự", 1500, 0, 1500, 30));
        DailyMissionManager.addMission(new DailyMission((byte) 6, DailyMissionType.DEAL_DAMAGE, "[Ngày] Gây 5.000 điểm HP", 5000, "+1k xu, +1k xp", 1000, 0, 1000, 0));
        DailyMissionManager.addMission(new DailyMission((byte) 7, DailyMissionType.DEAL_DAMAGE, "[Ngày] Gây 15.000 điểm HP", 15000, "+2,5k xu, +2,5k xp, +40 danh dự", 2500, 0, 2500, 40));
        DailyMissionManager.addMission(new DailyMission((byte) 8, DailyMissionType.KILL_ENEMY, "[Ngày] Hạ gục 3 kẻ địch", 3, "+1,5k xu, +1k xp, +25 danh dự", 1500, 0, 1000, 25));
        DailyMissionManager.addMission(new DailyMission((byte) 9, DailyMissionType.SUPER_SHOT, "[Ngày] Bắn 3 phát siêu cao/xa", 3, "+2k xu, +1,5k xp, +30 danh dự", 2000, 0, 1500, 30));
        DailyMissionManager.addMission(new DailyMission((byte) 10, DailyMissionType.USE_FIGHT_ITEM, "[Ngày] Dùng 5 item chiến đấu", 5, "+1k xu, +800 xp", 1000, 0, 800, 0));
        DailyMissionManager.addMission(new DailyMission((byte) 11, DailyMissionType.THROW_B52, "[Ngày] Ném 2 quả B52", 2, "+1,5k xu, +1k xp, +20 danh dự", 1500, 0, 1000, 20));
        DailyMissionManager.addMission(new DailyMission((byte) 12, DailyMissionType.UPGRADE_GEM, "[Ngày] Nâng cấp ngọc 1 lần", 1, "+2k xu, +1,5k xp, +30 danh dự", 2000, 0, 1500, 30));
    }

    private User newUser() {
        User user = new User(null, recordingSender);
        user.setUserId(42);
        user.setState(UserState.WAITING);
        user.setActiveCharacterId((byte) 0);
        user.setLevels(new int[]{1});
        user.setXps(new int[]{0});
        user.setPoints(new int[]{0});
        user.setSpecialItemChest(new HashMap<>());
        user.setEquipmentChest(new HashMap<>());
        user.setMission(new int[18]);
        byte[] levels = new byte[18];
        Arrays.fill(levels, (byte) 1);
        user.setMissionLevel(levels);
        user.resetDirtyState();
        return user;
    }

    private MissionMessageHandler newHandler(User user, AtomicReference<LocalDate> clock) {
        return new MissionMessageHandler(recordingSender) {
            @Override
            protected User us(Session session) {
                return user;
            }

            @Override
            protected LocalDate today() {
                return clock.get();
            }
        };
    }

    private Message requestAction(byte action, Byte missionId) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        DataOutputStream dos = new DataOutputStream(bos);
        dos.writeByte(action);
        if (missionId != null) {
            dos.writeByte(missionId);
        }
        dos.flush();
        return new Message(Cmd.MISSISON, bos.toByteArray());
    }

    private List<SentMissionEntry> parseMissionList(Message ms) throws IOException {
        assertEquals(Cmd.MISSISON, ms.getCommand());
        List<SentMissionEntry> list = new ArrayList<>();
        DataInputStream dis = new DataInputStream(new ByteArrayInputStream(ms.getData()));
        while (dis.available() > 0) {
            list.add(new SentMissionEntry(
                    dis.readByte(),
                    dis.readByte(),
                    dis.readUTF(),
                    dis.readUTF(),
                    dis.readInt(),
                    dis.readInt(),
                    dis.readBoolean()
            ));
        }
        return list;
    }

    private String readMoneyError(Message ms) throws IOException {
        assertEquals(Cmd.SET_MONEY_ERROR, ms.getCommand());
        DataInputStream dis = new DataInputStream(new ByteArrayInputStream(ms.getData()));
        return dis.readUTF();
    }

    // ==================== DailyMissionManager & Persistence ====================

    @Test
    void randomSelectionPicksFiveDistinctTypesAndValidatesBounds() {
        loadStandardDailyPool();
        // Invalid entries must be ignored
        DailyMissionManager.addMission(new DailyMission((byte) 0, DailyMissionType.PLAY_MATCH, "Invalid id 0", 3, "r", 0, 0, 0, 0));
        DailyMissionManager.addMission(new DailyMission((byte) -5, DailyMissionType.PLAY_MATCH, "Invalid neg", 3, "r", 0, 0, 0, 0));
        DailyMissionManager.addMission(new DailyMission((byte) 50, DailyMissionType.PLAY_MATCH, "Invalid req 0", 0, "r", 0, 0, 0, 0));
        assertEquals(12, DailyMissionManager.DAILY_MISSIONS.size());

        Random rng = new Random(12345L);
        for (int trial = 0; trial < 30; trial++) {
            List<DailyMission> picked = DailyMissionManager.pickRandomDailyMissions(5, rng);
            assertEquals(5, picked.size());
            Set<Byte> types = new HashSet<>();
            for (DailyMission dm : picked) {
                assertTrue(types.add(dm.getType()), "Must not pick duplicate DailyMissionType on same day");
                assertEquals(dm, DailyMissionManager.getMissionByProtocolId(dm.getProtocolId()));
            }
        }

        assertNull(DailyMissionManager.getMissionByProtocolId((byte) 0));
        assertNull(DailyMissionManager.getMissionByProtocolId((byte) 1));
        assertNull(DailyMissionManager.getMissionByProtocolId(Byte.MIN_VALUE));
    }

    @Test
    void userDaoSerializesAndParsesDailyMissionStateGracefully() {
        DailyMissionState state = new DailyMissionState();
        state.setDate(LocalDate.of(2026, 12, 6));
        state.setEntries(List.of(
                new DailyMissionState.Entry((byte) 2, 1, false),
                new DailyMissionState.Entry((byte) 6, 5000, true)
        ));

        String json = UserDAO.serializeDailyMissionState(state);
        assertNotNull(json);
        DailyMissionState parsed = UserDAO.parseDailyMissionState(json);
        assertNotNull(parsed);
        assertEquals(LocalDate.of(2026, 12, 6), parsed.getDate());
        assertEquals(2, parsed.getEntries().size());
        assertEquals((byte) 2, parsed.getEntries().get(0).getMissionId());
        assertEquals(1, parsed.getEntries().get(0).getProgress());
        assertFalse(parsed.getEntries().get(0).isClaimed());
        assertEquals((byte) 6, parsed.getEntries().get(1).getMissionId());
        assertEquals(5000, parsed.getEntries().get(1).getProgress());
        assertTrue(parsed.getEntries().get(1).isClaimed());

        assertNull(UserDAO.serializeDailyMissionState(null));
        assertNull(UserDAO.parseDailyMissionState(null));
        assertNull(UserDAO.parseDailyMissionState("   "));
        assertNull(UserDAO.parseDailyMissionState("{not-valid-json"));
    }

    // ==================== Protocol, Claiming, Midnight Rollover ====================

    @Test
    void dailyMissionsAppearAbovePermanentMissionsAndHideAfterClaim() throws IOException {
        // Seed 2 daily missions (count = 2 -> deterministic set) and 1 permanent mission
        DailyMissionManager.DAILY_MISSION_COUNT = 2;
        DailyMissionManager.addMission(new DailyMission((byte) 1, DailyMissionType.WIN_MATCH, "[Ngày] Thắng 2 ván", 2, "+1k xu, +500 xp", 1000, 2, 500, 25));
        DailyMissionManager.addMission(new DailyMission((byte) 2, DailyMissionType.DEAL_DAMAGE, "[Ngày] Gây 1000 HP", 1000, "+500 xu", 500, 0, 0, 0));
        MissionManager.addMission(new Mission((byte) 1, (byte) 0, (byte) 1, "Lv 1: Thắng 100 ván solo", 100, "+1k xp", 0, 0, 1000, 100));

        LocalDate day1 = LocalDate.of(2026, 12, 6);
        AtomicReference<LocalDate> clock = new AtomicReference<>(day1);
        User user = newUser();
        user.setXpX2Time(LocalDateTime.now().plusHours(4)); // Must NOT double daily XP
        MissionMessageHandler handler = newHandler(user, clock);

        // Action 0: assigns 2 daily missions on top (negative IDs), permanent mission below (positive ID)
        handler.handleGetMissions(null, requestAction((byte) 0, null));
        List<SentMissionEntry> initial = parseMissionList(sentMessages.getFirst());
        assertEquals(3, initial.size());
        assertTrue(initial.get(0).id() < 0, "Daily missions must come first with negative protocol IDs");
        assertTrue(initial.get(1).id() < 0, "Daily missions must come first with negative protocol IDs");
        assertEquals((byte) 1, initial.get(2).id(), "Permanent mission follows with positive ID");

        // Trying to claim incomplete daily mission -> MISSION_NOT_COMPLETED
        sentMessages.clear();
        handler.handleGetMissions(null, requestAction((byte) 1, (byte) -1));
        assertEquals(GameString.MISSION_NOT_COMPLETED, readMoneyError(sentMessages.getFirst()));

        // Progress daily mission 1 (WIN_MATCH) beyond cap -> clamps at 2
        user.updateDailyMission(DailyMissionType.WIN_MATCH, 5, day1);
        user.resetDirtyState();
        user.updateDailyMission(DailyMissionType.WIN_MATCH, 1, day1);
        assertFalse(user.isDirty(), "Already saturated daily mission must not redundantly mark dirty");

        // Claim daily mission 1 (protocolId = -1)
        sentMessages.clear();
        handler.handleGetMissions(null, requestAction((byte) 1, (byte) -1));
        assertEquals(1000, user.getXu());
        assertEquals(2, user.getLuong());
        assertEquals(500, user.getCurrentXp(), "Daily mission XP must not be multiplied by x2 XP");
        assertEquals(25, user.getCup());
        assertTrue(user.isDirty());

        Message updatedListMsg = sentMessages.stream()
                .filter(m -> m.getCommand() == Cmd.MISSISON)
                .findFirst().orElseThrow();
        List<SentMissionEntry> afterClaim = parseMissionList(updatedListMsg);
        assertEquals(2, afterClaim.size(), "Claimed daily mission must be hidden");
        assertEquals((byte) -2, afterClaim.get(0).id());
        assertEquals((byte) 1, afterClaim.get(1).id());

        Message okDlg = sentMessages.stream()
                .filter(m -> m.getCommand() == Cmd.SET_MONEY_ERROR)
                .findFirst().orElseThrow();
        assertEquals(GameString.createMissionCompleteMessage("+1k xu, +500 xp"), readMoneyError(okDlg));

        // Duplicate claim of daily mission -1 -> MISSION_COMPLETED, no duplicate rewards
        sentMessages.clear();
        handler.handleGetMissions(null, requestAction((byte) 1, (byte) -1));
        assertEquals(GameString.MISSION_COMPLETED, readMoneyError(sentMessages.getFirst()));
        assertEquals(1000, user.getXu());

        // Claiming unassigned or invalid negative ID -> MISSION_NOT_FOUND
        sentMessages.clear();
        handler.handleGetMissions(null, requestAction((byte) 1, (byte) -99));
        assertEquals(GameString.MISSION_NOT_FOUND, readMoneyError(sentMessages.getFirst()));
    }

    @Test
    void midnightRolloverWhileOnlineResetsProgressAndBlocksStaleClaim() throws IOException {
        DailyMissionManager.DAILY_MISSION_COUNT = 2;
        DailyMissionManager.addMission(new DailyMission((byte) 1, DailyMissionType.WIN_MATCH, "[Ngày] Thắng 2 ván", 2, "+1k xu", 1000, 0, 0, 0));
        DailyMissionManager.addMission(new DailyMission((byte) 2, DailyMissionType.DEAL_DAMAGE, "[Ngày] Gây 500 HP", 500, "+500 xu", 500, 0, 0, 0));

        LocalDate day1 = LocalDate.of(2026, 12, 6);
        LocalDate day2 = LocalDate.of(2026, 12, 7);
        AtomicReference<LocalDate> clock = new AtomicReference<>(day1);
        User user = newUser();
        MissionMessageHandler handler = newHandler(user, clock);

        // Complete mission 1 on Day 1 without claiming yet
        user.updateDailyMission(DailyMissionType.WIN_MATCH, 2, day1);
        user.resetDirtyState();

        // Clock crosses midnight -> Day 2 while user stays online
        clock.set(day2);
        handler.handleGetMissions(null, requestAction((byte) 1, (byte) -1));
        assertEquals(GameString.MISSION_NOT_COMPLETED, readMoneyError(sentMessages.getFirst()),
                "After midnight rollover, yesterday's progress must be reset");
        assertEquals(0, user.getXu());
        assertEquals(day2, user.getDailyMissionState().getDate());
        assertTrue(user.isDirty());

        // Listing missions on Day 2 shows both missions fresh at 0 progress
        sentMessages.clear();
        handler.handleGetMissions(null, requestAction((byte) 0, null));
        List<SentMissionEntry> day2List = parseMissionList(sentMessages.getFirst());
        assertEquals(2, day2List.size());
        for (SentMissionEntry entry : day2List) {
            assertEquals(0, entry.have());
            assertFalse(entry.isComplete());
        }
    }

    // ==================== Gameplay Hook Verification ====================

    @Test
    void gameplayHooksUpdateDailyMissionsForDamageKillB52AndGemUpgradeAndIgnoreBotsAndGiftBoxes() throws IOException {
        DailyMissionManager.DAILY_MISSION_COUNT = 4;
        DailyMissionManager.addMission(new DailyMission((byte) 1, DailyMissionType.DEAL_DAMAGE, "[Ngày] Gây 500 HP", 500, "+500 xu", 500, 0, 0, 0));
        DailyMissionManager.addMission(new DailyMission((byte) 2, DailyMissionType.KILL_ENEMY, "[Ngày] Hạ 2 địch", 2, "+500 xu", 500, 0, 0, 0));
        DailyMissionManager.addMission(new DailyMission((byte) 3, DailyMissionType.THROW_B52, "[Ngày] Ném 2 B52", 2, "+500 xu", 500, 0, 0, 0));
        DailyMissionManager.addMission(new DailyMission((byte) 4, DailyMissionType.UPGRADE_GEM, "[Ngày] Ép ngọc 1 lần", 1, "+500 xu", 500, 0, 0, 0));

        User user = newUser();
        user.ensureDailyMissionsCurrent();

        // 1. Player damage & kill enemy + GiftBox exclusion
        Player blue = new Player(null, 0, 100, 200, 1000, 1000, (short) 0, (byte) 0, true);
        blue.setUser(user);
        Player redBot = new Player(null, 1, 200, 200, 300, 300, (short) 0, (byte) 0, false);
        User botUser = newUser();
        botUser.setBot(true);
        redBot.setUser(botUser);

        redBot.onDamagedBy(blue, 250);
        redBot.die();
        redBot.onKilledBy(blue);

        // Destroying GiftBox must NOT count as KILL_ENEMY or DEAL_DAMAGE
        GiftBox giftBox = new GiftBox(null, (short) 150, (short) 150);
        giftBox.onDamagedBy(blue, 100);
        giftBox.die();
        giftBox.onKilledBy(blue);

        assertEquals(250, progressFor(user, (byte) 1), "Enemy bot damage must credit DEAL_DAMAGE");
        assertEquals(1, progressFor(user, (byte) 2), "Enemy kill must credit KILL_ENEMY, GiftBox must NOT");

        // 2. Throwing B52 credits THROW_B52
        FightMapManager mapManager = new FightMapManager();
        IFightBase stubFight = new IFightBase() {
            @Override public void startGame() {}
            @Override public void handlePlayerShoot(int userId, byte bullId, short x, short y, short angle, byte force, byte force2, byte numShoot) {}
            @Override public void sendMessageUpdateXY(int index) {}
            @Override public FightMapManager getFightMapManager() { return mapManager; }
            @Override public Player[] getPlayers() { return new Player[0]; }
            @Override public int getTotalPlayers() { return 0; }
            @Override public byte getWindX() { return 0; }
            @Override public byte getWindY() { return 0; }
            @Override public void doNextTurn() {}
            @Override public Player getPlayerTurn() { return null; }
        };
        BulletManager bm = new BulletManager(stubFight, mapManager);
        blue.setUsedItemId((byte) 8);
        BulletFactory.createBullets(bm, blue, (byte) 4, (short) 45, (byte) 20, (byte) 0, (byte) 1);
        assertEquals(1, progressFor(user, (byte) 3), "B52 shot must credit THROW_B52");

        // 3. Successful gem upgrade (even Lv 1 -> Lv 2) credits UPGRADE_GEM; failed upgrade does NOT
        SpecialItemManager.SPECIAL_ITEMS.clear();
        FabricateItemManager.clear();
        for (byte id = 0; id <= 2; id++) {
            SpecialItem gem = new SpecialItem();
            gem.setId(id);
            gem.setName("Gem_" + id);
            gem.setDetail("+stat");
            gem.setGem(true);
            gem.setPriceSellXu(100);
            SpecialItemManager.SPECIAL_ITEMS.put(id, gem);
        }
        user.getSpecialItemChest().put((byte) 0, new SpecialItemChest((short) 10, SpecialItemManager.getSpecialItemById((byte) 0)));

        Session invSession = new Session(1L, null, null, 16);
        invSession.setUser(user);
        AtomicInteger roll = new AtomicInteger(99); // fail first
        InventoryMessageHandler invHandler = new InventoryMessageHandler(recordingSender, null, null) {
            @Override
            protected int nextGemUpgradeRoll() {
                return roll.get();
            }
        };

        invHandler.imbueGem(invSession, selectGem((byte) 0, 5));
        invHandler.imbueGem(invSession, confirmGem());
        assertEquals(0, progressFor(user, (byte) 4), "Failed gem upgrade must NOT credit UPGRADE_GEM");

        roll.set(0); // succeed
        invHandler.imbueGem(invSession, selectGem((byte) 0, 5));
        invHandler.imbueGem(invSession, confirmGem());
        assertEquals(1, progressFor(user, (byte) 4), "Successful gem upgrade (any level) must credit UPGRADE_GEM");

        // Bot never gets daily state
        botUser.updateDailyMission(DailyMissionType.WIN_MATCH, 5);
        assertNull(botUser.getDailyMissionState());
    }

    private int progressFor(User user, byte dailyMissionId) {
        return user.getDailyMissionState().getEntries().stream()
                .filter(e -> e.getMissionId() == dailyMissionId)
                .findFirst()
                .map(DailyMissionState.Entry::getProgress)
                .orElse(-1);
    }

    private Message selectGem(byte gemId, int qty) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        DataOutputStream dos = new DataOutputStream(bos);
        dos.writeByte(0);
        dos.writeByte(1);
        dos.writeInt(gemId);
        dos.writeByte(qty);
        dos.flush();
        return new Message(Cmd.IMBUE, bos.toByteArray());
    }

    private Message confirmGem() throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        DataOutputStream dos = new DataOutputStream(bos);
        dos.writeByte(1);
        dos.flush();
        return new Message(Cmd.IMBUE, bos.toByteArray());
    }
}
