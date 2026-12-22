package com.tuyenngoc.gameserver.network.handler;

import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.constant.GameString;
import com.tuyenngoc.gameserver.constant.UserState;
import com.tuyenngoc.gameserver.dao.UserDAO;
import com.tuyenngoc.gameserver.entity.LevelXpRequired;
import com.tuyenngoc.gameserver.entity.Mission;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.MessageSender;
import com.tuyenngoc.gameserver.network.Session;
import com.tuyenngoc.gameserver.network.handler.MissionMessageHandler;
import com.tuyenngoc.gameserver.server.MissionManager;
import com.tuyenngoc.gameserver.server.UserXpManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MissionSystemCoreTest {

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
    private List<LevelXpRequired> originalXpLevels;

    @BeforeEach
    void setUp() {
        MissionManager.clear();
        originalXpLevels = new ArrayList<>(UserXpManager.LEVEL_XP_REQUIRED_LIST);
        UserXpManager.LEVEL_XP_REQUIRED_LIST.clear();
        for (short lvl = 1; lvl <= 20; lvl++) {
            UserXpManager.LEVEL_XP_REQUIRED_LIST.add(new LevelXpRequired(lvl, (lvl - 1) * 1000));
        }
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
        UserXpManager.LEVEL_XP_REQUIRED_LIST.clear();
        UserXpManager.LEVEL_XP_REQUIRED_LIST.addAll(originalXpLevels);
    }

    private User newUser(int missionArraySize) {
        User user = new User(null, recordingSender);
        user.setUserId(100);
        user.setState(UserState.WAITING);
        user.setActiveCharacterId((byte) 0);
        user.setLevels(new int[]{1});
        user.setXps(new int[]{0});
        user.setPoints(new int[]{0});
        user.setMission(new int[missionArraySize]);
        byte[] levels = new byte[missionArraySize];
        Arrays.fill(levels, (byte) 1);
        user.setMissionLevel(levels);
        user.resetDirtyState();
        return user;
    }

    private MissionMessageHandler newHandler(User user) {
        return new MissionMessageHandler(recordingSender) {
            @Override
            protected User us(Session session) {
                return user;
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

    private void loadThreeLevelMission(byte type, byte firstId) {
        MissionManager.addMission(new Mission(
                firstId, type, (byte) 1, "Lv 1 type " + type, 10, "+100 xu, +1000 xp",
                100, 1, 1000, 50));
        MissionManager.addMission(new Mission(
                (byte) (firstId + 1), type, (byte) 2, "Lv 2 type " + type, 50, "+500 xu, +5000 xp",
                500, 5, 5000, 200));
        MissionManager.addMission(new Mission(
                (byte) (firstId + 2), type, (byte) 3, "Lv 3 type " + type, 100, "+1000 xu, +10000 xp",
                1000, 10, 10000, 500));
    }

    // ==================== MissionManager tests ====================

    @Test
    void missionManagerSortsByTypeAndLevelAndComputesArraySizeFromMaxType() {
        // Add out-of-order types (5, 0, 2) and out-of-order levels (3, 1, 2)
        MissionManager.addMission(new Mission((byte) 30, (byte) 5, (byte) 2, "T5 L2", 20, "r", 0, 0, 0, 0));
        MissionManager.addMission(new Mission((byte) 29, (byte) 5, (byte) 1, "T5 L1", 10, "r", 0, 0, 0, 0));
        MissionManager.addMission(new Mission((byte) 3, (byte) 0, (byte) 3, "T0 L3", 30, "r", 0, 0, 0, 0));
        MissionManager.addMission(new Mission((byte) 1, (byte) 0, (byte) 1, "T0 L1", 10, "r", 0, 0, 0, 0));
        MissionManager.addMission(new Mission((byte) 2, (byte) 0, (byte) 2, "T0 L2", 20, "r", 0, 0, 0, 0));
        MissionManager.addMission(new Mission((byte) 10, (byte) 2, (byte) 1, "T2 L1", 10, "r", 0, 0, 0, 0));

        assertEquals(List.of((byte) 0, (byte) 2, (byte) 5),
                new ArrayList<>(MissionManager.MISSIONS_BY_TYPE.keySet()),
                "MISSIONS_BY_TYPE must be sorted ascending by missionType");
        assertEquals(List.of((byte) 1, (byte) 2, (byte) 3),
                MissionManager.MISSIONS_BY_TYPE.get((byte) 0),
                "Mission IDs within a type must be sorted ascending by level");
        assertEquals(List.of((byte) 29, (byte) 30),
                MissionManager.MISSIONS_BY_TYPE.get((byte) 5));
        assertEquals(6, MissionManager.getMissionArraySize(),
                "Array size must be maxMissionType + 1 (6), not total rows or map size");
        assertEquals((byte) 2, MissionManager.getMissionByTypeAndLevel((byte) 0, (byte) 2).getId());
        assertNull(MissionManager.getMissionByTypeAndLevel((byte) 0, (byte) 4));
    }

    @Test
    void missionManagerArraySizeForStandard18TypesWith54RowsIs18() {
        byte id = 1;
        for (byte type = 0; type < 18; type++) {
            loadThreeLevelMission(type, id);
            id += 3;
        }
        assertEquals(54, MissionManager.MISSIONS.size());
        assertEquals(18, MissionManager.MISSIONS_BY_TYPE.size());
        assertEquals(18, MissionManager.getMissionArraySize());
    }

    // ==================== UserDAO normalization tests ====================

    @Test
    void userDaoNormalizationShrinksLegacy54ElementArraysAndPreservesProgress() {
        int[] legacyProgress = new int[54];
        legacyProgress[1] = 123_456;
        legacyProgress[16] = 15;
        legacyProgress[17] = 42;

        byte[] legacyLevels = new byte[54];
        Arrays.fill(legacyLevels, (byte) 1);
        legacyLevels[1] = 2;
        legacyLevels[16] = 4;

        int[] normalizedProgress = UserDAO.normalizeMissionProgress(legacyProgress, 18);
        byte[] normalizedLevels = UserDAO.normalizeMissionLevels(legacyLevels, 18);

        assertEquals(18, normalizedProgress.length);
        assertEquals(123_456, normalizedProgress[1]);
        assertEquals(15, normalizedProgress[16]);
        assertEquals(42, normalizedProgress[17]);

        assertEquals(18, normalizedLevels.length);
        assertEquals((byte) 2, normalizedLevels[1]);
        assertEquals((byte) 4, normalizedLevels[16]);
        assertEquals((byte) 1, normalizedLevels[17]);
    }

    @Test
    void userDaoNormalizationHandlesShorterNullNegativeAndZeroLevels() {
        int[] shortWithNegative = new int[]{-5, 20};
        int[] paddedProgress = UserDAO.normalizeMissionProgress(shortWithNegative, 4);
        assertArrayEquals(new int[]{0, 20, 0, 0}, paddedProgress);

        byte[] shortWithZero = new byte[]{0, 3};
        byte[] paddedLevels = UserDAO.normalizeMissionLevels(shortWithZero, 4);
        assertArrayEquals(new byte[]{1, 3, 1, 1}, paddedLevels);

        assertArrayEquals(new int[]{0, 0, 0}, UserDAO.normalizeMissionProgress(null, 3));
        assertArrayEquals(new byte[]{1, 1, 1}, UserDAO.normalizeMissionLevels(null, 3));
        assertEquals(0, UserDAO.normalizeMissionProgress(new int[]{1, 2}, 0).length);
        assertEquals(0, UserDAO.normalizeMissionLevels(new byte[]{1, 2}, 0).length);
    }

    // ==================== User.updateMission tests ====================

    @Test
    void updateMissionClampsOverflowAndIgnoresInvalidInputsAndBots() {
        User user = newUser(5);

        user.updateMission(1, 0);
        user.updateMission(1, -10);
        user.updateMission(-1, 5);
        user.updateMission(5, 5);
        assertFalse(user.isDirty(), "Invalid updates must not mark user dirty");

        user.updateMission(1, Integer.MAX_VALUE - 5);
        assertEquals(Integer.MAX_VALUE - 5, user.getMission()[1]);
        assertTrue(user.isDirty());

        user.resetDirtyState();
        user.updateMission(1, 100);
        assertEquals(Integer.MAX_VALUE, user.getMission()[1],
                "Mission progress must clamp at Integer.MAX_VALUE without overflowing negative");
        assertTrue(user.isDirty());

        // Already saturated -> no redundant dirty mark
        user.resetDirtyState();
        user.updateMission(1, 100);
        assertEquals(Integer.MAX_VALUE, user.getMission()[1]);
        assertFalse(user.isDirty());

        // Bot must never update missions
        User bot = newUser(5);
        bot.setBot(true);
        bot.updateMission(1, 50);
        assertEquals(0, bot.getMission()[1]);
        assertFalse(bot.isDirty());
    }

    // ==================== MissionMessageHandler tests ====================

    @Test
    void sendMissionInfoUsesMissionTypeKeyNotLoopIndexAndClampsDisplayedProgress() throws IOException {
        // Non-contiguous types: 0 and 5
        loadThreeLevelMission((byte) 0, (byte) 1);
        loadThreeLevelMission((byte) 5, (byte) 16);

        User user = newUser(MissionManager.getMissionArraySize()); // size 6
        user.getMission()[0] = 25;   // exceeds Lv1 requirement (10)
        user.getMission()[5] = 7;    // below Lv1 requirement (10)
        user.getMissionLevel()[5] = 0; // corrupted 0 must not crash, treated as Lv 1

        MissionMessageHandler handler = newHandler(user);
        handler.handleGetMissions(null, requestAction((byte) 0, null));

        assertEquals(1, sentMessages.size());
        List<SentMissionEntry> entries = parseMissionList(sentMessages.getFirst());
        assertEquals(2, entries.size());

        SentMissionEntry type0 = entries.get(0);
        assertEquals((byte) 1, type0.id());
        assertEquals((byte) 1, type0.level());
        assertEquals(10, type0.requirement());
        assertEquals(10, type0.have(), "Displayed progress must be capped at requirement");
        assertTrue(type0.isComplete());

        SentMissionEntry type5 = entries.get(1);
        assertEquals((byte) 16, type5.id());
        assertEquals((byte) 1, type5.level());
        assertEquals(10, type5.requirement());
        assertEquals(7, type5.have(), "Must read mission[5], not mission[1]");
        assertFalse(type5.isComplete());
    }

    @Test
    void fullProgressionLv1ToLv3HidesMissionAfterFinalLevelAndAwardsRewardsWithoutXpMultiplier() throws IOException {
        loadThreeLevelMission((byte) 0, (byte) 1);
        User user = newUser(MissionManager.getMissionArraySize());
        // Active personal x2 XP must NOT double mission XP rewards
        user.setXpX2Time(LocalDateTime.now().plusHours(5));
        user.updateMission(0, 120);
        user.resetDirtyState();

        MissionMessageHandler handler = newHandler(user);

        // Claim Lv 1 (id = 1)
        handler.handleGetMissions(null, requestAction((byte) 1, (byte) 1));
        assertEquals((byte) 2, user.getMissionLevel()[0]);
        assertEquals(100, user.getXu());
        assertEquals(1, user.getLuong());
        assertEquals(1000, user.getCurrentXp(), "Mission XP must not be multiplied by x2 XP");
        assertEquals(50, user.getCup());
        assertTrue(user.isDirty());

        Message missionListAfterLv1 = sentMessages.stream()
                .filter(m -> m.getCommand() == Cmd.MISSISON)
                .findFirst().orElseThrow();
        List<SentMissionEntry> entriesAfterLv1 = parseMissionList(missionListAfterLv1);
        assertEquals(1, entriesAfterLv1.size());
        assertEquals((byte) 2, entriesAfterLv1.getFirst().id());
        assertEquals((byte) 2, entriesAfterLv1.getFirst().level());
        assertEquals(50, entriesAfterLv1.getFirst().have());
        assertTrue(entriesAfterLv1.getFirst().isComplete());

        Message errorDialogAfterLv1 = sentMessages.stream()
                .filter(m -> m.getCommand() == Cmd.SET_MONEY_ERROR)
                .findFirst().orElseThrow();
        assertEquals(GameString.createMissionCompleteMessage("+100 xu, +1000 xp"),
                readMoneyError(errorDialogAfterLv1));

        // Claim Lv 2 (id = 2)
        sentMessages.clear();
        handler.handleGetMissions(null, requestAction((byte) 1, (byte) 2));
        assertEquals((byte) 3, user.getMissionLevel()[0]);

        // Claim Lv 3 (id = 3) -> level becomes 4 and mission disappears from list
        sentMessages.clear();
        handler.handleGetMissions(null, requestAction((byte) 1, (byte) 3));
        assertEquals((byte) 4, user.getMissionLevel()[0]);
        assertEquals(1600, user.getXu());
        assertEquals(16, user.getLuong());
        assertEquals(16_000, user.getCurrentXp());
        assertEquals(750, user.getCup());

        Message missionListAfterLv3 = sentMessages.stream()
                .filter(m -> m.getCommand() == Cmd.MISSISON)
                .findFirst().orElseThrow();
        List<SentMissionEntry> entriesAfterLv3 = parseMissionList(missionListAfterLv3);
        assertTrue(entriesAfterLv3.isEmpty(),
                "Completed mission (all levels claimed) must be hidden from mission list");

        // Re-claiming Lv 3 must report MISSION_COMPLETED and not award anything again
        sentMessages.clear();
        handler.handleGetMissions(null, requestAction((byte) 1, (byte) 3));
        assertEquals((byte) 4, user.getMissionLevel()[0]);
        assertEquals(1600, user.getXu());
        assertTrue(sentMessages.stream().noneMatch(m -> m.getCommand() == Cmd.MISSISON));
        assertEquals(GameString.MISSION_COMPLETED, readMoneyError(sentMessages.getFirst()));
    }

    @Test
    void claimValidationBlocksSkipLevelDuplicateIncompleteUnknownAndOutOfBounds() throws IOException {
        loadThreeLevelMission((byte) 0, (byte) 1);
        loadThreeLevelMission((byte) 5, (byte) 16);

        // User array only has size 2 -> missionType 5 is out of bounds
        User user = newUser(2);
        user.getMission()[0] = 5; // below Lv 1 req (10)
        MissionMessageHandler handler = newHandler(user);

        // 1. Unknown missionId
        handler.handleGetMissions(null, requestAction((byte) 1, (byte) 99));
        assertEquals(GameString.MISSION_NOT_FOUND, readMoneyError(sentMessages.getFirst()));

        // 2. Mission type out of user array bounds (no ArrayIndexOutOfBoundsException)
        sentMessages.clear();
        handler.handleGetMissions(null, requestAction((byte) 1, (byte) 16));
        assertEquals(GameString.MISSION_NOT_FOUND, readMoneyError(sentMessages.getFirst()));

        // 3. Incomplete progress
        sentMessages.clear();
        handler.handleGetMissions(null, requestAction((byte) 1, (byte) 1));
        assertEquals(GameString.MISSION_NOT_COMPLETED, readMoneyError(sentMessages.getFirst()));
        assertEquals((byte) 1, user.getMissionLevel()[0]);

        // 4. Level skip attempt (progress >= Lv 2 req, still at Lv 1, tries claiming Lv 2)
        sentMessages.clear();
        user.getMission()[0] = 500;
        handler.handleGetMissions(null, requestAction((byte) 1, (byte) 2));
        assertEquals(GameString.MISSION_NOT_COMPLETED, readMoneyError(sentMessages.getFirst()));
        assertEquals((byte) 1, user.getMissionLevel()[0]);

        // 5. Already completed mission reports MISSION_COMPLETED even if progress < requirement
        sentMessages.clear();
        user.getMissionLevel()[0] = 2;
        user.getMission()[0] = 0;
        handler.handleGetMissions(null, requestAction((byte) 1, (byte) 1));
        assertEquals(GameString.MISSION_COMPLETED, readMoneyError(sentMessages.getFirst()));
    }

    @Test
    void zeroRewardMissionStillMarksUserDirtyOnClaim() throws IOException {
        MissionManager.addMission(new Mission((byte) 1, (byte) 0, (byte) 1, "No money mission", 5, "Badge", 0, 0, 0, 0));
        User user = newUser(1);
        user.getMission()[0] = 5;
        user.resetDirtyState();

        MissionMessageHandler handler = newHandler(user);
        handler.handleGetMissions(null, requestAction((byte) 1, (byte) 1));

        assertEquals((byte) 2, user.getMissionLevel()[0]);
        assertTrue(user.isDirty(), "Claiming a mission with 0 currency/xp rewards must still mark user dirty");
    }

    @Test
    void invalidActionOrNonWaitingStateIsIgnored() throws IOException {
        loadThreeLevelMission((byte) 0, (byte) 1);
        User user = newUser(1);
        user.getMission()[0] = 100;
        MissionMessageHandler handler = newHandler(user);

        // Unknown action = 2 must NOT fall through to missionComplete
        handler.handleGetMissions(null, requestAction((byte) 2, (byte) 1));
        assertTrue(sentMessages.isEmpty());
        assertEquals((byte) 1, user.getMissionLevel()[0]);

        // Non-WAITING state must be ignored
        user.setState(UserState.FIGHTING);
        handler.handleGetMissions(null, requestAction((byte) 0, null));
        handler.handleGetMissions(null, requestAction((byte) 1, (byte) 1));
        assertTrue(sentMessages.isEmpty());
        assertEquals((byte) 1, user.getMissionLevel()[0]);
    }
}
