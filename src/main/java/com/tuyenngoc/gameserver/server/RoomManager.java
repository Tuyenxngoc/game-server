package com.tuyenngoc.gameserver.server;

import com.tuyenngoc.gameserver.config.RoomConfig;
import com.tuyenngoc.gameserver.config.ServerConfig;
import com.tuyenngoc.gameserver.entity.Room;
import com.tuyenngoc.gameserver.fight.FightWait;
import com.tuyenngoc.gameserver.util.RandomUtil;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class RoomManager {
    // Các hằng số cấu hình cho phòng đấu trùm
    public static final String[] BOSS_ROOM_NAME = {"Bom", "Nhện máy", "Người máy", "T-rex máy", "UFO", "Khí cầu", "Nhện độc", "Ma", "Trùm tự chọn", "Đấu trùm liên hoàn"};
    public static final byte[][] BOSS_ROOM_MAP_LIMIT = {{30, 31}, {32}, {33}, {34}, {35}, {36}, {37}, {38, 39}, null, null};
    public static final byte[] BOSS_ROOM_BOSS_ID = {12, 12, 13, 14, 15, 16, 17, 22, 25, 26};
    public static final byte[] BOSS_ROOM_MAP_ID = {30, 31, 32, 33, 34, 35, 36, 37, 38, 39};
    public static final byte ROOM_BOSS_TYPE = 5;

    public static final byte NUM_AREA = 10;
    public static final byte MAX_PLAYER_FIGHT = 8;
    public static final byte MAX_ELEMENT_FIGHT = 100;
    public static final byte NUM_PLAYER_PER_ROOM = 12;
    public static final byte NUM_PLAYER_INIT_ROOM = 8;
    public static final byte TRAINING_MAP_ID = 0;
    public static final byte ROOM_ICON_TYPE = 0;

    public static final RoomConfig[] ROOM_CONFIGS = {
            new RoomConfig("PHÒNG SƠ CẤP", "NEWBIE ROOM", 2, 0, 1000, (byte) 0, (byte) 29),
            new RoomConfig("PHÒNG TRUNG CẤP", "INTERMEDIATE ROOM", 1, 1000, 5000, (byte) 0, (byte) 29),
            new RoomConfig("PHÒNG VIP", "VIP ROOM", 1, 5000, 10000, (byte) 0, (byte) 29),
            new RoomConfig("PHÒNG ĐẤU TRƯỜNG", "ARENA", 1, 2000, 5000, (byte) 0, (byte) 29),
            new RoomConfig("PHÒNG TỰ DO", "FREEDOM ROOM", 1, 0, 10000, (byte) 0, (byte) 29),
            new RoomConfig("PHÒNG ĐẤU TRÙM", "BOSS ROOM", BOSS_ROOM_NAME.length, 100, 100, (byte) 30, (byte) 39),
            new RoomConfig("PHÒNG ĐẤU ĐỘI", "CLAN ROOM", 1, 0, 100000000, (byte) 0, (byte) 29)
    };

    private final ServerConfig serverConfig;
    private RoomConfig[] activeRoomConfigs = ROOM_CONFIGS;

    @Getter
    private Room[] rooms;

    @Getter
    private int startMapBoss;

    public RoomManager() {
        this(null);
    }

    public RoomManager(ServerConfig serverConfig) {
        this.serverConfig = serverConfig;
    }

    private RoomConfig[] buildRoomConfigs() {
        if (serverConfig == null) {
            return ROOM_CONFIGS;
        }
        return new RoomConfig[]{
                new RoomConfig("PHÒNG SƠ CẤP", "NEWBIE ROOM", serverConfig.getNewbieRoomCount(), 0, 1000, (byte) 0, (byte) 29),
                new RoomConfig("PHÒNG TRUNG CẤP", "INTERMEDIATE ROOM", serverConfig.getIntermediateRoomCount(), 1000, 5000, (byte) 0, (byte) 29),
                new RoomConfig("PHÒNG VIP", "VIP ROOM", serverConfig.getVipRoomCount(), 5000, 10000, (byte) 0, (byte) 29),
                new RoomConfig("PHÒNG ĐẤU TRƯỜNG", "ARENA", serverConfig.getArenaRoomCount(), 2000, 5000, (byte) 0, (byte) 29),
                new RoomConfig("PHÒNG TỰ DO", "FREEDOM ROOM", serverConfig.getFreedomRoomCount(), 0, 10000, (byte) 0, (byte) 29),
                new RoomConfig("PHÒNG ĐẤU TRÙM", "BOSS ROOM", BOSS_ROOM_NAME.length, 100, 100, (byte) 30, (byte) 39),
                new RoomConfig("PHÒNG ĐẤU ĐỘI", "CLAN ROOM", serverConfig.getClanRoomCount(), 0, 100000000, (byte) 0, (byte) 29)
        };
    }

    public void init() {
        activeRoomConfigs = buildRoomConfigs();
        byte areasPerRoom = serverConfig != null ? serverConfig.getAreasPerRoom() : NUM_AREA;

        int totalRooms = 0;

        for (RoomConfig config : activeRoomConfigs) {
            totalRooms += config.getQuantity();
        }
        if (totalRooms > Byte.MAX_VALUE) {
            throw new IllegalStateException("Total rooms (" + totalRooms + ") exceeds max supported byte index (127).");
        }

        // Tính index bắt đầu boss room
        startMapBoss = 0;
        for (int i = 0; i < ROOM_BOSS_TYPE; i++) {
            startMapBoss += activeRoomConfigs[i].getQuantity();
        }

        rooms = new Room[totalRooms];

        byte index = 0;

        for (byte type = 0; type < activeRoomConfigs.length; type++) {

            RoomConfig config = activeRoomConfigs[type];

            for (byte roomCount = 0; roomCount < config.getQuantity(); roomCount++) {

                byte[] mapCanSelected = null;
                boolean isContinuous = false;// Đánh dấu map liên hoàn

                if (type == ROOM_BOSS_TYPE) {
                    mapCanSelected = BOSS_ROOM_MAP_LIMIT[roomCount];

                    if (roomCount == BOSS_ROOM_NAME.length - 1) {
                        isContinuous = true;
                    }
                }

                rooms[index] = new Room(
                        index,
                        type,
                        config.getMinXu(),
                        config.getMaxXu(),
                        config.getMinMap(),
                        config.getMaxMap(),
                        mapCanSelected,
                        isContinuous,
                        areasPerRoom,
                        MAX_PLAYER_FIGHT,
                        NUM_PLAYER_INIT_ROOM,
                        ROOM_ICON_TYPE
                );

                index++;
            }
        }

        log.info("Initialized {} rooms ({} areas/room, total {} boards).", totalRooms, areasPerRoom, totalRooms * areasPerRoom);
    }

    public FightWait findRandomFightWait(int type, int playerXu) {

        FightWait fightWait = null;

        switch (type) {

            case 5 -> {
                int start = startMapBoss;
                int end = start + activeRoomConfigs[5].getQuantity();

                outerLoop:
                for (int i = start; i < end; i++) {
                    Room room = rooms[i];

                    for (FightWait fight : room.getFightWaits()) {
                        if (!fight.isStarted()
                                && !fight.isPassSet()
                                && !fight.isContinuous()
                                && fight.getNumPlayers() < fight.getMaxSetPlayers()
                                && fight.getMoney() <= playerXu) {

                            fightWait = fight;
                            break outerLoop;
                        }
                    }
                }
            }

            case 4, 3, 2, 1 -> {
                int end = startMapBoss;
                int index = RandomUtil.nextInt(0, end - 1);

                Room room = rooms[index];

                for (FightWait fight : room.getFightWaits()) {
                    if (!fight.isStarted()
                            && !fight.isPassSet()
                            && fight.getNumPlayers() < fight.getMaxSetPlayers()
                            && fight.getMoney() <= playerXu
                            && fight.getMaxSetPlayers() == type * 2) {

                        fightWait = fight;
                        break;
                    }
                }
            }

            case 0 -> {
                int end = startMapBoss;
                int index = RandomUtil.nextInt(0, end - 1);

                Room room = rooms[index];

                for (FightWait fight : room.getFightWaits()) {
                    if (!fight.isStarted()
                            && !fight.isPassSet()
                            && fight.getMoney() <= playerXu
                            && fight.getNumPlayers() == 0) {

                        fightWait = fight;
                        break;
                    }
                }
            }

            case -1 -> {
                int end = startMapBoss;
                int index = RandomUtil.nextInt(0, end - 1);

                Room room = rooms[index];

                for (FightWait fight : room.getFightWaits()) {
                    if (!fight.isStarted()
                            && !fight.isPassSet()
                            && fight.getNumPlayers() < fight.getMaxSetPlayers()
                            && fight.getMoney() <= playerXu) {

                        fightWait = fight;
                        break;
                    }
                }
            }
        }

        return fightWait;
    }
}
