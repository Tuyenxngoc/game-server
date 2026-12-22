package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.app.ApplicationContext;
import com.tuyenngoc.gameserver.entity.ArmyMap;
import com.tuyenngoc.gameserver.entity.EquipmentChest;
import com.tuyenngoc.gameserver.entity.Room;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.fight.FightManager;
import com.tuyenngoc.gameserver.fight.FightWait;
import com.tuyenngoc.gameserver.fight.MatchStartSnapshot;
import com.tuyenngoc.gameserver.fight.Player;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.MessageSender;
import com.tuyenngoc.gameserver.server.MapManager;
import com.tuyenngoc.gameserver.service.ClanService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledExecutorService;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Clan items are read from the database; that lookup must happen before the match reaches the shared fight loop.
 */
class MatchStartClanItemsTest {

    private static final byte TEST_MAP_ID = (byte) 121;
    private static final short CLAN_ID = 7;

    private MessageSender noopSender;
    private RecordingClanService clanService;

    @BeforeEach
    void setUp() {
        noopSender = new MessageSender(null) {
            @Override
            public void sendTo(User user, Message ms) {
            }
        };
        clanService = new RecordingClanService();
        ApplicationContext.getInstance().registerBean(MessageSender.class, noopSender);
        ApplicationContext.getInstance().registerBean(ClanService.class, clanService);
        MapManager.addMap(createMapWithEightSpawnPoints());
    }

    @AfterEach
    void tearDown() {
        ApplicationContext.getInstance().clearDependencies();
        MapManager.ARMY_MAPS.remove(TEST_MAP_ID);
    }

    @Test
    void startGameLoadsMemberClanItemsOnCallerThreadOutsideFightWaitLock() throws Exception {
        Room room = new Room((byte) 0, (byte) 0, 100, 100, (byte) 30, (byte) 39,
                null, false, (byte) 1, (byte) 8, (byte) 8, (byte) 0);
        FightWait fw = room.getFightWaits()[0];
        User owner = createUser(1, CLAN_ID);
        User sameClanMember = createUser(2, CLAN_ID);
        User clanless = createUser(3, (short) 0);
        fw.addUser(owner);
        fw.addUser(sameClanMember);
        fw.addUser(clanless);
        clanService.lockToCheck = fw;

        // Thành viên chưa sẵn sàng nên trận không bắt đầu, nhưng clan items đã phải được nạp trước bước kiểm tra
        fw.startGame(owner.getUserId());

        assertEquals(List.of(CLAN_ID), clanService.requestedClanIds, "Each member clan must be loaded exactly once");
        assertEquals(List.of(Thread.currentThread()), clanService.callingThreads,
                "Clan items must be loaded on the caller thread, not on the fight loop");
        assertEquals(List.of(false), clanService.heldFightWaitLock,
                "The database lookup must not run while holding the FightWait lock");

        fw.leaveTeam(clanless.getUserId());
        fw.leaveTeam(sameClanMember.getUserId());
        fw.leaveTeam(owner.getUserId());
    }

    @Test
    void fightStartUsesSnapshotClanItemsWithoutQueryingClanService() throws Exception {
        FightManager fm = new FightManager(null, clanService, noopSender);
        User[] users = new User[8];
        users[0] = createUser(1, CLAN_ID);
        boolean[] clanItems = new boolean[16];
        clanItems[5] = true;
        MatchStartSnapshot snapshot = new MatchStartSnapshot(1L, (byte) 0, TEST_MAP_ID, 0, (byte) 1, false,
                users, new byte[8][8], Map.of(CLAN_ID, clanItems));

        fm.startGame(snapshot);
        flushLoop(fm);

        assertTrue(clanService.requestedClanIds.isEmpty(), "The fight loop must not query clan items from the database");
        Player player = fm.getPlayers()[0];
        assertNotNull(player);
        assertTrue(player.getClanItems()[5], "Player must receive clan items from the snapshot");
    }

    @Test
    void nonOwnerStartGameDoesNotQueryClanService() throws Exception {
        Room room = new Room((byte) 0, (byte) 0, 100, 100, (byte) 30, (byte) 39,
                null, false, (byte) 1, (byte) 8, (byte) 8, (byte) 0);
        FightWait fw = room.getFightWaits()[0];
        User owner = createUser(1, CLAN_ID);
        User guest = createUser(2, (short) 9);
        fw.addUser(owner);
        fw.addUser(guest);

        fw.startGame(guest.getUserId());

        assertTrue(clanService.requestedClanIds.isEmpty(),
                "Non-owner START_ARMY calls must be rejected before querying clan items from DB");

        fw.leaveTeam(guest.getUserId());
        fw.leaveTeam(owner.getUserId());
    }

    @Test
    void startGameLoadsEachDistinctMemberClanOnce() throws Exception {
        Room room = new Room((byte) 0, (byte) 0, 100, 100, (byte) 30, (byte) 39,
                null, false, (byte) 1, (byte) 8, (byte) 8, (byte) 0);
        FightWait fw = room.getFightWaits()[0];
        User owner = createUser(1, CLAN_ID);
        User otherClanMember = createUser(2, (short) 9);
        User duplicateClanMember = createUser(3, (short) 9);
        fw.addUser(owner);
        fw.addUser(otherClanMember);
        fw.addUser(duplicateClanMember);

        fw.startGame(owner.getUserId());

        assertEquals(2, clanService.requestedClanIds.size(), "Each distinct clan must be loaded once");
        assertEquals(Set.of(CLAN_ID, (short) 9), Set.copyOf(clanService.requestedClanIds));

        fw.leaveTeam(duplicateClanMember.getUserId());
        fw.leaveTeam(otherClanMember.getUserId());
        fw.leaveTeam(owner.getUserId());
    }

    @Test
    void fightStartHandlesMissingClanInSnapshotWithoutQueryingDb() throws Exception {
        FightManager fm = new FightManager(null, clanService, noopSender);
        User[] users = new User[8];
        users[0] = createUser(1, CLAN_ID);
        MatchStartSnapshot snapshot = new MatchStartSnapshot(1L, (byte) 0, TEST_MAP_ID, 0, (byte) 1, false,
                users, new byte[8][8], Map.of());

        fm.startGame(snapshot);
        flushLoop(fm);

        assertTrue(clanService.requestedClanIds.isEmpty(), "Missing clan in snapshot must not trigger DB lookup on fight loop");
        Player player = fm.getPlayers()[0];
        assertNotNull(player);
        assertFalse(player.getClanItems()[5], "Player whose clan is missing from snapshot must default to no clan items");
    }

    @Test
    void matchStartSnapshotDefensivelyCopiesClanItemsMap() {
        MatchStartSnapshot nullMapSnapshot = new MatchStartSnapshot(1L, (byte) 0, TEST_MAP_ID, 0, (byte) 1, false,
                new User[8], new byte[8][8], null);
        assertTrue(nullMapSnapshot.clanItemsByClanId().isEmpty());

        Map<Short, boolean[]> mutable = new HashMap<>();
        mutable.put(CLAN_ID, new boolean[16]);
        MatchStartSnapshot snapshot = new MatchStartSnapshot(1L, (byte) 0, TEST_MAP_ID, 0, (byte) 1, false,
                new User[8], new byte[8][8], mutable);
        mutable.put((short) 99, new boolean[16]);

        assertFalse(snapshot.clanItemsByClanId().containsKey((short) 99),
                "Mutating caller map must not affect MatchStartSnapshot");
        assertThrows(UnsupportedOperationException.class,
                () -> snapshot.clanItemsByClanId().put((short) 100, new boolean[16]));
    }

    private static ArmyMap createMapWithEightSpawnPoints() {
        // width=500, height=200, 0 brick, 8 điểm xuất phát (x, y) dạng short big-endian
        byte[] data = new byte[6 + 8 * 4];
        data[0] = 0x01;
        data[1] = (byte) 0xF4;
        data[3] = (byte) 0xC8;
        data[4] = 0;
        data[5] = 8;
        for (int i = 0; i < 8; i++) {
            data[6 + i * 4 + 1] = (byte) (20 + i * 25);
            data[6 + i * 4 + 3] = 50;
        }
        ArmyMap map = new ArmyMap();
        map.setId(TEST_MAP_ID);
        map.setData(data);
        return map;
    }

    private User createUser(int id, short clanId) {
        User u = new User(null, noopSender);
        u.setUserId(id);
        u.setUsername("player" + id);
        u.setClanId(clanId);
        u.setActiveCharacterId((byte) 0);
        u.setXu(10000);
        u.setLevels(new int[10]);
        u.setXps(new int[10]);
        u.setPoints(new int[10]);
        u.setAddedPoints(new short[10][5]);
        u.setFightItems(new byte[36]);
        u.setCharacterEquips(new EquipmentChest[10][6]);
        return u;
    }

    private static void flushLoop(FightManager fm) throws Exception {
        Field f = FightManager.class.getDeclaredField("fightLoop");
        f.setAccessible(true);
        ScheduledExecutorService loop = (ScheduledExecutorService) f.get(fm);
        loop.submit(() -> {
        }).get();
    }

    private static class RecordingClanService extends ClanService {
        final List<Short> requestedClanIds = new CopyOnWriteArrayList<>();
        final List<Thread> callingThreads = new CopyOnWriteArrayList<>();
        final List<Boolean> heldFightWaitLock = new CopyOnWriteArrayList<>();
        volatile Object lockToCheck;

        RecordingClanService() {
            super(null, null, null);
        }

        @Override
        public boolean[] getClanItems(short clanId) {
            requestedClanIds.add(clanId);
            callingThreads.add(Thread.currentThread());
            heldFightWaitLock.add(lockToCheck != null && Thread.holdsLock(lockToCheck));
            boolean[] items = new boolean[16];
            items[5] = true;
            return items;
        }
    }
}
