package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.app.ApplicationContext;
import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.entity.ArmyMap;
import com.tuyenngoc.gameserver.entity.EquipmentChest;
import com.tuyenngoc.gameserver.entity.Room;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.fight.FightWait;
import com.tuyenngoc.gameserver.fight.MatchStartSnapshot;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.MessageSender;
import com.tuyenngoc.gameserver.server.MapManager;
import com.tuyenngoc.gameserver.service.ClanService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RandomMapSyncTest {

    private Map<Byte, ArmyMap> savedMaps;
    private Map<Integer, List<Message>> sentByUser;
    private MessageSender recordingSender;

    @BeforeEach
    void setUp() {
        savedMaps = new HashMap<>(MapManager.ARMY_MAPS);
        MapManager.ARMY_MAPS.clear();
        for (byte id : new byte[]{0, 5, 10, 27, 30, 31}) {
            ArmyMap m = new ArmyMap();
            m.setId(id);
            m.setName("Map " + id);
            MapManager.addMap(m);
        }

        sentByUser = new HashMap<>();
        recordingSender = new MessageSender(null) {
            @Override
            public void sendTo(User user, Message ms) {
                if (user != null) {
                    sentByUser.computeIfAbsent(user.getUserId(), k -> new ArrayList<>()).add(ms);
                }
            }
        };
        ApplicationContext.getInstance().registerBean(MessageSender.class, recordingSender);
        ApplicationContext.getInstance().registerBean(ClanService.class, new ClanService(null, null, null));
    }

    @AfterEach
    void tearDown() {
        MapManager.ARMY_MAPS.clear();
        MapManager.ARMY_MAPS.putAll(savedMaps);
        ApplicationContext.getInstance().clearDependencies();
    }

    @Test
    void randomMapSyncsAcrossSetMapLateJoinSnapshotAndFightComplete() throws Exception {
        Room room = new Room((byte) 0, (byte) 0, 0, 1000, (byte) 0, (byte) 29,
                null, false, (byte) 1, (byte) 8, (byte) 8, (byte) 0);
        FightWait fw = room.getFightWaits()[0];

        User owner = createUser(1);
        User joiner = createUser(2);
        fw.addUser(owner);
        sentByUser.clear();

        // 1. Chủ phòng chọn map 27 (Ngẫu nhiên)
        fw.setMap(owner.getUserId(), FightWait.RANDOM_MAP_ID);

        assertEquals(FightWait.RANDOM_MAP_ID, fw.getMapId(), "Display mapId in room must remain 27 (Random)");
        byte resolvedMap = fw.getEffectiveMapId();
        assertTrue(Set.of((byte) 0, (byte) 5, (byte) 10).contains(resolvedMap),
                "Resolved random map must be a playable non-boss map, got " + resolvedMap);

        List<Message> ownerMsgs = sentByUser.getOrDefault(owner.getUserId(), List.of());
        byte sentTrainingMap = readSingleByte(findFirst(ownerMsgs, Cmd.TRAINING_MAP));
        byte sentMapSelect = readSingleByte(findFirst(ownerMsgs, Cmd.MAP_SELECT));
        assertEquals(resolvedMap, sentTrainingMap, "Owner must receive TRAINING_MAP with resolved random map");
        assertEquals(FightWait.RANDOM_MAP_ID, sentMapSelect, "Owner must receive MAP_SELECT(27)");
        assertTrue(indexOf(ownerMsgs, Cmd.TRAINING_MAP) < indexOf(ownerMsgs, Cmd.MAP_SELECT),
                "TRAINING_MAP must be sent before MAP_SELECT");

        // 2. Người chơi thứ 2 vào phòng SAU khi chủ phòng chọn map 27 -> phải nhận đúng cùng resolvedMap
        sentByUser.clear();
        fw.addUser(joiner);
        List<Message> joinerMsgs = sentByUser.getOrDefault(joiner.getUserId(), List.of());
        assertEquals(resolvedMap, readSingleByte(findFirst(joinerMsgs, Cmd.TRAINING_MAP)),
                "Late joiner must receive TRAINING_MAP matching the room's resolved random map");
        assertEquals(FightWait.RANDOM_MAP_ID, readSingleByte(findFirst(joinerMsgs, Cmd.MAP_SELECT)),
                "Late joiner must receive MAP_SELECT(27)");
        assertTrue(indexOf(joinerMsgs, Cmd.TRAINING_MAP) < indexOf(joinerMsgs, Cmd.MAP_SELECT),
                "TRAINING_MAP must be sent before MAP_SELECT for late joiner");

        // 3. Snapshot khi vào trận phải mang resolvedMap (KHÔNG phải 27) để server load đúng map như client
        MatchStartSnapshot snapshot = fw.createMatchStartSnapshot(1L);
        assertEquals(resolvedMap, snapshot.mapId(), "MatchStartSnapshot must use resolved random mapId, not 27");
        assertNotEquals(FightWait.RANDOM_MAP_ID, snapshot.mapId());

        // 4. Khi ván kết thúc (fightComplete), random map mới và gửi TRAINING_MAP + MAP_SELECT(27) cho cả phòng
        setField(fw, "started", true);
        setField(fw, "currentMatchId", 1L);
        sentByUser.clear();
        fw.fightComplete(1L);

        byte nextResolvedMap = fw.getEffectiveMapId();
        assertTrue(Set.of((byte) 0, (byte) 5, (byte) 10).contains(nextResolvedMap),
                "Next match random map must be a valid playable map, got " + nextResolvedMap);
        for (User u : new User[]{owner, joiner}) {
            List<Message> msgs = sentByUser.getOrDefault(u.getUserId(), List.of());
            assertEquals(nextResolvedMap, readSingleByte(findFirst(msgs, Cmd.TRAINING_MAP)),
                    "User " + u.getUserId() + " must receive fresh TRAINING_MAP on fightComplete");
            assertEquals(FightWait.RANDOM_MAP_ID, readSingleByte(findFirst(msgs, Cmd.MAP_SELECT)),
                    "User " + u.getUserId() + " must receive MAP_SELECT(27) on fightComplete");
        }
        assertEquals(nextResolvedMap, fw.createMatchStartSnapshot(2L).mapId(),
                "Subsequent match snapshot must use newly rolled random map");

        // 5. Đổi sang map thường (map 5) -> xóa randomMapId, không gửi TRAINING_MAP
        sentByUser.clear();
        fw.setMap(owner.getUserId(), (byte) 5);
        assertEquals((byte) 5, fw.getMapId());
        assertEquals((byte) 5, fw.getEffectiveMapId());
        assertEquals((byte) 5, fw.createMatchStartSnapshot(3L).mapId());
        assertEquals(-1, indexOf(sentByUser.getOrDefault(owner.getUserId(), List.of()), Cmd.TRAINING_MAP),
                "Selecting a regular map must not send TRAINING_MAP");

        fw.leaveTeam(owner.getUserId());
        fw.leaveTeam(joiner.getUserId());
    }

    private User createUser(int id) {
        User u = new User(null, recordingSender);
        u.setUserId(id);
        u.setUsername("player" + id);
        u.setActiveCharacterId((byte) 0);
        u.setLevels(new int[10]);
        u.setXps(new int[10]);
        u.setPoints(new int[10]);
        u.setAddedPoints(new short[10][5]);
        u.setFightItems(new byte[36]);
        u.setCharacterEquips(new EquipmentChest[10][6]);
        return u;
    }

    private static Message findFirst(List<Message> msgs, byte cmd) {
        return msgs.stream()
                .filter(m -> m.getCommand() == cmd)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Expected command " + cmd + " in " + msgs.size() + " messages"));
    }

    private static int indexOf(List<Message> msgs, byte cmd) {
        for (int i = 0; i < msgs.size(); i++) {
            if (msgs.get(i).getCommand() == cmd) {
                return i;
            }
        }
        return -1;
    }

    private static byte readSingleByte(Message ms) throws Exception {
        return new DataInputStream(new ByteArrayInputStream(ms.getData())).readByte();
    }

    private static void setField(Object target, String fieldName, Object value) throws Exception {
        Field f = target.getClass().getDeclaredField(fieldName);
        f.setAccessible(true);
        f.set(target, value);
    }
}
