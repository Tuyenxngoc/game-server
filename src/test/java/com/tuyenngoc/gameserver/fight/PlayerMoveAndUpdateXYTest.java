package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.fight.*;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.MessageSender;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerMoveAndUpdateXYTest {

    @Test
    void doubleSpeedOddDistanceDoesNotOscillateOrDrainStamina() throws Exception {
        FightManager fm = createFlatGroundFight(500, 300, 200);
        Player p = createPlayer(fm, 1, (byte) 0, (short) 100, (short) 200);
        p.setDoubleSpeed(true);

        // Khoảng lẻ 1px: dừng ngay tại 100, tốn 0 step
        p.updateXY((short) 101, (short) 200);
        assertEquals(100, p.getX());
        assertEquals(200, p.getY());
        assertEquals(0, p.getSteps());

        // Khoảng lẻ 5px: đi 2 bước (100 -> 102 -> 104), dừng ở 104, chỉ tốn 2 step
        p.updateXY((short) 105, (short) 200);
        assertEquals(104, p.getX());
        assertEquals(200, p.getY());
        assertEquals(2, p.getSteps());

        // Khoảng chẵn 6px ngược lại: đi 3 bước (104 -> 98), tổng 5 step
        p.updateXY((short) 98, (short) 200);
        assertEquals(98, p.getX());
        assertEquals(200, p.getY());
        assertEquals(5, p.getSteps());
    }

    @Test
    void updateXYStopsImmediatelyAfterFallingIntoAbyss() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        FightMapManager map = fm.getFightMapManager();
        setField(map, "width", (short) 400);
        setField(map, "height", (short) 200);

        // Nền đất chỉ từ x = 0..100, sau x = 100 là vực thẳm
        int[] pixels = new int[101 * 20];
        Arrays.fill(pixels, 0xFF00FF00);
        map.addNewTiles(new MapTile(1, (short) 0, (short) 100, new ImageData(101, 20, pixels), true));

        Player p = createPlayer(fm, 1, (byte) 0, (short) 100, (short) 100);
        p.updateXY((short) 130, (short) 100);

        assertTrue(p.isDead(), "Player stepping into abyss must die");
        assertEquals(101, p.getX(), "Player must stop moving horizontally once dead in abyss");
        assertEquals(1, p.getSteps());
    }

    @Test
    void handlePlayerMoveSendsUpdateXYCorrectionOnlyWhenClientPositionRejected() throws Exception {
        RecordingMessageSender sender = new RecordingMessageSender();
        FightManager fm = createFlatGroundFight(500, 300, 200, sender);

        // Dựng tường cao chắn tại x = 105 (cao từ y = 180..200)
        int[] wallPixels = new int[10 * 25];
        Arrays.fill(wallPixels, 0xFF00FF00);
        fm.getFightMapManager().addNewTiles(new MapTile(2, (short) 105, (short) 180, new ImageData(10, 25, wallPixels), true));

        Player p = createPlayer(fm, 101, (byte) 0, (short) 100, (short) 200);
        attachActiveTurn(fm, p, 0);

        // 1. Di chuyển hợp lệ (100 -> 103): khớp đích nên không gửi Cmd.UPDATE_XY kéo lại
        fm.handlePlayerMove(101, (short) 103, (short) 200);
        flushLoop(fm);
        assertEquals(103, p.getX());
        assertTrue(sender.messagesFor(101).isEmpty(), "Valid move matching target needs no UPDATE_XY correction");

        // 2. Di chuyển xuyên tường (103 -> 120): bị chặn ở x = 104, phải gửi Cmd.UPDATE_XY kéo riêng client về 104
        fm.handlePlayerMove(101, (short) 120, (short) 200);
        flushLoop(fm);
        assertEquals(104, p.getX());
        assertEquals(1, sender.messagesFor(101).size());
        Message correction1 = sender.messagesFor(101).get(0);
        assertEquals(Cmd.UPDATE_XY, correction1.getCommand());
        DataInputStream dis1 = readerOf(correction1);
        assertEquals(0, dis1.readByte());
        assertEquals(104, dis1.readShort());
        assertEquals(200, dis1.readShort());

        // 3. Đang đóng băng gửi đi (104 -> 90): không dịch chuyển nhưng vẫn phải gửi Cmd.UPDATE_XY kéo về 104
        sender.clear();
        p.setFreezeCount((byte) 2);
        fm.handlePlayerMove(101, (short) 90, (short) 200);
        flushLoop(fm);
        assertEquals(104, p.getX());
        assertEquals(1, sender.messagesFor(101).size());
        DataInputStream dis2 = readerOf(sender.messagesFor(101).get(0));
        assertEquals(0, dis2.readByte());
        assertEquals(104, dis2.readShort());
        assertEquals(200, dis2.readShort());
    }

    @Test
    void updatePlayerCoordinatesOnlySyncsVerticalFallAndBlocksHorizontalMovementOutOfTurn() throws Exception {
        FightManager fm = createFlatGroundFight(500, 300, 200);
        Player p0 = createPlayer(fm, 101, (byte) 0, (short) 100, (short) 200);
        Player p1 = createPlayer(fm, 202, (byte) 1, (short) 250, (short) 150); // đang lơ lửng trên mặt đất y=200

        fm.getPlayers()[0] = p0;
        fm.getPlayers()[1] = p1;
        setField(fm, "totalPlayers", 2);
        setField(fm, "playerTurn", 0); // đang là lượt p0, không phải lượt p1
        setField(fm, "isBossTurn", false);
        setField(fm, "phase", FightPhase.PLAYER_ACTION);

        // p1 gửi Cmd 53 (UPDATE_XY) ngoài lượt với x gian lận (250 -> 300): chỉ được rơi thẳng đứng xuống y=200, giữ nguyên x=250
        fm.updatePlayerCoordinates(202, (short) 300, (short) 200);
        flushLoop(fm);

        assertEquals(250, p1.getX(), "Cmd 53 must never allow horizontal movement");
        assertEquals(200, p1.getY(), "Cmd 53 must still resolve vertical fall onto ground");
        assertEquals(0, p1.getSteps(), "Cmd 53 must not consume walking stamina");
        assertFalse(p1.isDead());

        // Ngay cả trong lượt p0, gửi Cmd 53 với x khác cũng không cho dịch ngang
        fm.updatePlayerCoordinates(101, (short) 150, (short) 200);
        flushLoop(fm);
        assertEquals(100, p0.getX());
        assertEquals(200, p0.getY());
    }

    @Test
    void handlePlayerMoveSendsUpdateXYBeforeMoveArmyOnPartialBlockAndMidAirRelease() throws Exception {
        List<Byte> timeline = new ArrayList<>();
        RecordingMessageSender sender = new RecordingMessageSender(timeline);
        FightManager fm = new FightManager(null, null, sender) {
            @Override
            void broadcastToTeam(Message ms) {
                timeline.add(ms.getCommand());
            }
        };
        FightMapManager map = fm.getFightMapManager();
        setField(map, "width", (short) 500);
        setField(map, "height", (short) 300);

        // Nền phẳng y = 200 toàn map
        int[] groundPixels = new int[500 * 40];
        Arrays.fill(groundPixels, 0xFF00FF00);
        map.addNewTiles(new MapTile(1, (short) 0, (short) 200, new ImageData(500, 40, groundPixels), true));

        // Bệ cao tại x = 50..100, y = 150 (bước sang 101 sẽ rơi xuống y = 200)
        int[] ledgePixels = new int[51 * 10];
        Arrays.fill(ledgePixels, 0xFF00FF00);
        map.addNewTiles(new MapTile(2, (short) 50, (short) 150, new ImageData(51, 10, ledgePixels), true));

        // Tường cao tại x = 110, y = 180..204
        int[] wallPixels = new int[10 * 25];
        Arrays.fill(wallPixels, 0xFF00FF00);
        map.addNewTiles(new MapTile(3, (short) 110, (short) 180, new ImageData(10, 25, wallPixels), true));

        Player p = createPlayer(fm, 101, (byte) 0, (short) 100, (short) 150);
        attachActiveTurn(fm, p, 0);

        // 1. Bước khỏi bệ (100 -> 101) và thả nút lúc đang rơi giữa không trung (y = 152):
        // Server rơi ngay xuống y = 200 và phải gửi Cmd.UPDATE_XY trước Cmd.MOVE_ARMY
        fm.handlePlayerMove(101, (short) 101, (short) 152);
        flushLoop(fm);
        assertEquals(101, p.getX());
        assertEquals(200, p.getY());
        assertEquals(List.of(Cmd.UPDATE_XY, Cmd.MOVE_ARMY), timeline,
                "Cmd.UPDATE_XY must be sent before Cmd.MOVE_ARMY when server settles Y ahead of client");

        // 2. Đi tiếp vào tường (101 -> 120): bị chặn ở x = 109, vẫn phải gửi Cmd.UPDATE_XY trước Cmd.MOVE_ARMY
        timeline.clear();
        sender.clear();
        fm.handlePlayerMove(101, (short) 120, (short) 200);
        flushLoop(fm);
        assertEquals(109, p.getX());
        assertEquals(200, p.getY());
        assertEquals(List.of(Cmd.UPDATE_XY, Cmd.MOVE_ARMY), timeline,
                "Cmd.UPDATE_XY must be sent before Cmd.MOVE_ARMY when move is partially blocked by wall");
    }

    @Test
    void handlePlayerShootAbortsAndAdvancesTurnWhenUpdateXYFallsIntoAbyss() throws Exception {
        List<Byte> broadcastCommands = new ArrayList<>();
        RecordingMessageSender sender = new RecordingMessageSender();
        FightManager fm = new FightManager(null, null, sender) {
            @Override
            void broadcastToTeam(Message ms) {
                broadcastCommands.add(ms.getCommand());
            }
        };
        FightMapManager map = fm.getFightMapManager();
        setField(map, "width", (short) 400);
        setField(map, "height", (short) 200);

        // Nền đất từ x = 0..100, sau x = 100 là vực thẳm
        int[] pixels = new int[101 * 20];
        Arrays.fill(pixels, 0xFF00FF00);
        map.addNewTiles(new MapTile(1, (short) 0, (short) 100, new ImageData(101, 20, pixels), true));

        Player p0 = createPlayer(fm, 101, (byte) 0, (short) 100, (short) 100);
        p0.setTeamBlue(true);
        Player p1 = createPlayer(fm, 202, (byte) 1, (short) 50, (short) 100);
        p1.setTeamBlue(false);
        Player p2 = createPlayer(fm, 303, (byte) 2, (short) 30, (short) 100);
        p2.setTeamBlue(true);

        fm.getPlayers()[0] = p0;
        fm.getPlayers()[1] = p1;
        fm.getPlayers()[2] = p2;
        setField(fm, "totalPlayers", 3);
        setField(fm, "playerTurn", 0);
        setField(fm, "isBossTurn", false);
        setField(fm, "phase", FightPhase.PLAYER_ACTION);

        // Gửi gói bắn kèm tọa độ bước qua mép vực (100 -> 120): rơi vực chết, không được bắn đạn
        fm.handlePlayerShoot(101, (byte) 0, (short) 120, (short) 100, (short) 45, (byte) 15, (byte) 0, (byte) 1);
        flushLoop(fm);

        assertTrue(p0.isDead(), "Player falling into abyss during shoot updateXY must die");
        assertEquals(101, p0.getX());
        assertFalse(broadcastCommands.contains(Cmd.FIRE_ARMY),
                "Dead player must not emit Cmd.FIRE_ARMY after falling into abyss");
        assertTrue(broadcastCommands.contains(Cmd.MOVE_ARMY),
                "Server should broadcast final abyss position before advancing turn");
        assertTrue(broadcastCommands.contains(Cmd.UPDATE_HP),
                "Server must broadcast HP=0 update for dead player");
        assertTrue(broadcastCommands.contains(Cmd.NEXT_TURN),
                "Server must advance to next turn immediately");
        assertEquals(p1, fm.getPlayerTurn(), "Turn must advance to next alive player");
        assertEquals(FightPhase.PLAYER_ACTION, fm.getPhase());

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void trainingStartGameSettlesPlayersOntoGroundBeforeFirstTurnMove() throws Exception {
        RecordingMessageSender sender = new RecordingMessageSender();
        User trainingUser = new User(null, null) {
            @Override
            public short[] getEquips() {
                return new short[5];
            }

            @Override
            public short getGunId() {
                return 0;
            }
        };
        trainingUser.setUserId(999);
        trainingUser.setActiveCharacterId((byte) 0);

        FightMapManager customMap = new FightMapManager() {
            @Override
            public void loadMapId(byte mapId) {
                try {
                    setField(this, "width", (short) 500);
                    setField(this, "height", (short) 300);
                    int[] ground = new int[500 * 40];
                    Arrays.fill(ground, 0xFF00FF00);
                    addNewTiles(new MapTile(1, (short) 0, (short) 200, new ImageData(500, 40, ground), true));

                    // Vật cản lơ lửng ngang độ cao spawn (y = 110..125) tại x = 105..110 để kiểm chứng
                    // nếu chưa rơi xuống đất thì đi ngang từ x=100 sẽ bị chặn nhầm
                    int[] midAirBlock = new int[6 * 16];
                    Arrays.fill(midAirBlock, 0xFF00FF00);
                    addNewTiles(new MapTile(2, (short) 105, (short) 110, new ImageData(6, 16, midAirBlock), true));

                    short[] spawnX = new short[]{100, 300, 120, 140, 160, 180, 200, 220};
                    short[] spawnY = new short[]{120, 120, 120, 120, 120, 120, 120, 120};
                    setField(this, "playerInitXPositions", spawnX);
                    setField(this, "playerInitYPositions", spawnY);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }

            @Override
            public List<short[]> getRandomPlayerPositions(int numPlayers) {
                return List.of(new short[]{100, 120}, new short[]{300, 120});
            }
        };

        TrainingManager tm = new TrainingManager(trainingUser, (byte) 0, customMap, sender);
        tm.startGame();

        // Gói START_ARMY vẫn gửi tọa độ spawn gốc (100, 120) và (300, 120) cho client rơi tự nhiên
        assertEquals(1, sender.messagesFor(999).size());
        Message startMsg = sender.messagesFor(999).get(0);
        assertEquals(Cmd.START_ARMY, startMsg.getCommand());
        DataInputStream dis = readerOf(startMsg);
        for (int i = 0; i < 5; i++) {
            dis.readShort(); // equips
        }
        dis.readByte();  // mapId
        dis.readByte();  // time
        dis.readShort(); // teamPoints
        assertEquals(100, dis.readShort());
        assertEquals(120, dis.readShort());
        dis.readShort(); // maxHp
        assertEquals(300, dis.readShort());
        assertEquals(120, dis.readShort());

        // Sau startGame(), cả 2 player trên server đã đứng trên mặt đất y = 200
        Player trainee = tm.getPlayers()[0];
        Player dummy = tm.getPlayers()[1];
        assertEquals(200, trainee.getY(), "Training player must settle onto ground after startGame");
        assertEquals(200, dummy.getY(), "Training dummy must settle onto ground after startGame");

        // Bước ngang lượt 1 đi dưới vật cản lơ lửng (y = 200) không bị chặn nhầm
        trainee.updateXY((short) 115, (short) 200);
        assertEquals(115, trainee.getX());
        assertEquals(200, trainee.getY());
    }

    private static FightManager createFlatGroundFight(int width, int height, int groundY) throws Exception {
        return createFlatGroundFight(width, height, groundY, null);
    }

    private static FightManager createFlatGroundFight(int width, int height, int groundY, MessageSender sender) throws Exception {
        FightManager fm = new FightManager(null, null, sender);
        FightMapManager map = fm.getFightMapManager();
        setField(map, "width", (short) width);
        setField(map, "height", (short) height);

        int[] pixels = new int[width * 40];
        Arrays.fill(pixels, 0xFF00FF00);
        map.addNewTiles(new MapTile(1, (short) 0, (short) groundY, new ImageData(width, 40, pixels), true));
        return fm;
    }

    private static Player createPlayer(FightManager fm, int userId, byte index, short x, short y) {
        User u = new User(null, null);
        u.setUserId(userId);
        Player p = new Player(fm, (byte) 0, x, y, (short) 24, (short) 24, 1000, 0);
        p.setUser(u);
        p.setIndex(index);
        p.setStamina((byte) 60);
        return p;
    }

    private static void attachActiveTurn(FightManager fm, Player p, int turnIndex) throws Exception {
        fm.getPlayers()[turnIndex] = p;
        setField(fm, "totalPlayers", turnIndex + 1);
        setField(fm, "playerTurn", turnIndex);
        setField(fm, "isBossTurn", false);
        setField(fm, "phase", FightPhase.PLAYER_ACTION);
    }

    private static final class RecordingMessageSender extends MessageSender {
        private final List<Sent> sent = new ArrayList<>();
        private final List<Byte> commandTimeline;

        RecordingMessageSender() {
            this(null);
        }

        RecordingMessageSender(List<Byte> commandTimeline) {
            super(null);
            this.commandTimeline = commandTimeline;
        }

        private record Sent(int userId, Message message) {
        }

        @Override
        public void sendTo(User user, Message message) {
            if (user != null) {
                sent.add(new Sent(user.getUserId(), message));
                if (commandTimeline != null) {
                    commandTimeline.add(message.getCommand());
                }
            }
        }

        List<Message> messagesFor(int userId) {
            List<Message> result = new ArrayList<>();
            for (Sent s : sent) {
                if (s.userId == userId) {
                    result.add(s.message);
                }
            }
            return result;
        }

        void clear() {
            sent.clear();
        }
    }

    private static DataInputStream readerOf(Message ms) {
        return new DataInputStream(new ByteArrayInputStream(ms.getData()));
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Class<?> cls = target.getClass();
        while (cls != null) {
            try {
                Field field = cls.getDeclaredField(name);
                field.setAccessible(true);
                field.set(target, value);
                return;
            } catch (NoSuchFieldException ignored) {
                cls = cls.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }

    private static void flushLoop(FightManager fm) throws Exception {
        Field loopField = FightManager.class.getDeclaredField("fightLoop");
        loopField.setAccessible(true);
        ScheduledExecutorService loop = (ScheduledExecutorService) loopField.get(fm);
        loop.submit(() -> {
        }).get(5, TimeUnit.SECONDS);
    }
}
