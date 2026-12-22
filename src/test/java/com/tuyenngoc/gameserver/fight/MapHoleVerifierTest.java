package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.entity.ArmyMap;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.fight.*;
import com.tuyenngoc.gameserver.fight.boss.Robot;
import com.tuyenngoc.gameserver.fight.bullet.JumpOrFly;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.MessageSender;
import com.tuyenngoc.gameserver.server.MapManager;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MapHoleVerifierTest {

    @Test
    void verifyMatchesWhenExplosionCentersMatchAcrossDifferentTileCountsAndOrder() {
        List<MapHole> serverHoles = List.of(
                new MapHole((short) 0, (short) 120, (short) 300, (byte) 0),
                new MapHole((short) 1, (short) 120, (short) 300, (byte) 0),
                new MapHole((short) 2, (short) 450, (short) 210, (byte) 2)
        );
        // Client báo ngược thứ tự và chỉ báo 1 mảnh ở tâm (120, 300)
        List<MapHole> clientHoles = List.of(
                new MapHole((short) 2, (short) 450, (short) 210, (byte) 2),
                new MapHole((short) 0, (short) 120, (short) 300, (byte) 0)
        );

        MapHoleVerifier.VerificationResult result = MapHoleVerifier.verify(serverHoles, clientHoles, 5);

        assertTrue(result.isMatched());
        assertTrue(result.unknownClientHoles().isEmpty());
        assertTrue(result.missingServerHoles().isEmpty());
        assertTrue(result.tilesToResync().isEmpty());
    }

    @Test
    void verifyDetectsUnknownClientHoleAndMissingServerHoleAndCollectsValidTiles() {
        List<MapHole> serverHoles = List.of(
                new MapHole((short) 1, (short) 100, (short) 200, (byte) 0),
                new MapHole((short) 3, (short) 300, (short) 400, (byte) 0)
        );
        List<MapHole> clientHoles = List.of(
                new MapHole((short) 1, (short) 100, (short) 200, (byte) 0),
                new MapHole((short) 2, (short) 999, (short) 888, (byte) 0),
                // tileIndex ngoài biên (client gửi rác) không được đưa vào danh sách resync
                new MapHole((short) 99, (short) 777, (short) 666, (byte) 0),
                new MapHole((short) -1, (short) 555, (short) 444, (byte) 0)
        );

        MapHoleVerifier.VerificationResult result = MapHoleVerifier.verify(serverHoles, clientHoles, 5);

        assertFalse(result.isMatched());
        assertEquals(3, result.unknownClientHoles().size());
        assertEquals(1, result.missingServerHoles().size());
        assertEquals(List.of(2, 3), result.tilesToResync());
    }

    @Test
    void verifyHandlesNegativeCoordinatesWithoutKeyCollision() {
        List<MapHole> serverHoles = List.of(new MapHole((short) 0, (short) -10, (short) -5, (byte) 0));
        List<MapHole> clientHoles = List.of(new MapHole((short) 0, (short) -10, (short) -5, (byte) 0));

        assertTrue(MapHoleVerifier.verify(serverHoles, clientHoles, 1).isMatched());

        List<MapHole> shiftedClient = List.of(new MapHole((short) 0, (short) -9, (short) -5, (byte) 0));
        assertFalse(MapHoleVerifier.verify(serverHoles, shiftedClient, 1).isMatched());
    }

    @Test
    void verifyDistinguishesDifferentHoleMasksAtSameCenterAndMatchesSameMask() {
        // Cùng tâm (100, 200) nhưng khác kích thước lỗ: đạn 0 (mask 3) vs đạn 31 (mask 8) -> phải phát hiện lệch
        List<MapHole> serverHoles = List.of(new MapHole((short) 0, (short) 100, (short) 200, (byte) 0));
        List<MapHole> clientDiffMask = List.of(new MapHole((short) 0, (short) 100, (short) 200, (byte) 31));
        MapHoleVerifier.VerificationResult mismatch = MapHoleVerifier.verify(serverHoles, clientDiffMask, 1);
        assertFalse(mismatch.isMatched());
        assertEquals(List.of(0), mismatch.tilesToResync());

        // Cùng tâm và cùng mask: đạn 1 và đạn 27 đều dùng mask 1 (smallhole.png) -> khớp
        List<MapHole> serverSmall = List.of(new MapHole((short) 0, (short) 100, (short) 200, (byte) 1));
        List<MapHole> clientSmall = List.of(new MapHole((short) 0, (short) 100, (short) 200, (byte) 27));
        assertTrue(MapHoleVerifier.verify(serverSmall, clientSmall, 1).isMatched());
    }

    @Test
    void holeMaskIndexMatchesClientCMapGetHoleTypeForBoomBullets() {
        assertEquals(8, MapHole.holeMaskIndex((byte) 31), "BigBoom bullet 31 must use mask 8 (h14x12)");
        assertEquals(8, MapHole.holeMaskIndex((byte) 32), "SmallBoom bullet 32 must use mask 8 (h14x12)");
        assertEquals(8, MapHole.holeMaskIndex((byte) 25));
        assertEquals(8, MapHole.holeMaskIndex((byte) 47));
        assertEquals(3, MapHole.holeMaskIndex((byte) 0));
        assertEquals(7, MapHole.holeMaskIndex((byte) 7));
        assertEquals(9, MapHole.holeMaskIndex((byte) 3));
        assertEquals(0, MapHole.holeMaskIndex((byte) 99));
    }

    @Test
    void parseClientHolesHandlesByteWrapAbove255AndTruncatedPackets() throws Exception {
        // 260 bản ghi -> client ghi writeByte(260) = 4 nhưng vẫn ghi đủ 260 * 7 byte
        int total = 260;
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream dos = new DataOutputStream(baos);
        dos.writeByte(total);
        for (int i = 0; i < total; i++) {
            dos.writeShort(i % 5);
            dos.writeShort(100 + i);
            dos.writeShort(200);
            dos.writeByte(0);
        }
        dos.flush();

        List<MapHole> parsed = MapHoleVerifier.parseClientHoles(new DataInputStream(new ByteArrayInputStream(baos.toByteArray())));
        assertEquals(total, parsed.size());
        assertEquals(100, parsed.get(0).x());
        assertEquals(100 + 259, parsed.get(259).x());

        // Packet bị cắt cụt (khai báo 5 nhưng chỉ có 2 bản ghi đầy đủ) -> không ném EOFException
        ByteArrayOutputStream trunc = new ByteArrayOutputStream();
        DataOutputStream tdos = new DataOutputStream(trunc);
        tdos.writeByte(5);
        for (int i = 0; i < 2; i++) {
            tdos.writeShort(0);
            tdos.writeShort(10 + i);
            tdos.writeShort(20);
            tdos.writeByte(0);
        }
        tdos.writeShort(0); // 2 byte dở dang
        tdos.flush();

        List<MapHole> parsedTrunc = MapHoleVerifier.parseClientHoles(new DataInputStream(new ByteArrayInputStream(trunc.toByteArray())));
        assertEquals(2, parsedTrunc.size());
    }

    @Test
    void loadMapIdReadsUnsignedBrickIdAndPreservesTileIndicesWhenBrickMissing() throws Exception {
        byte testMapId = (byte) 126;
        int unsignedBrickId = 200; // >= 128 để kiểm tra đọc không dấu (& 0xFF)
        int missingBrickId = 254;
        ImageData brickImg = new ImageData(10, 10, new int[100]);
        Arrays.fill(brickImg.getPixelData(), 0xFF00FF00);

        MapManager.MAP_BRICKS.put(unsignedBrickId, new MapBrick(unsignedBrickId, brickImg));
        MapManager.MAP_BRICKS.remove(missingBrickId);

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream dos = new DataOutputStream(baos);
        dos.writeShort(400); // width
        dos.writeShort(300); // height
        dos.writeByte(2);    // 2 tiles
        // Tile 0: brick bị thiếu
        dos.writeByte(missingBrickId);
        dos.writeShort(10);
        dos.writeShort(20);
        // Tile 1: brickId = 200 (signed byte = -56)
        dos.writeByte(unsignedBrickId);
        dos.writeShort(50);
        dos.writeShort(60);
        // 1 vị trí spawn
        dos.writeByte(1);
        dos.writeShort(55);
        dos.writeShort(60);
        dos.flush();

        ArmyMap map = new ArmyMap();
        map.setId(testMapId);
        map.setData(baos.toByteArray());
        MapManager.addMap(map);

        try {
            FightMapManager mapManager = new FightMapManager();
            mapManager.loadMapId(testMapId);

            assertEquals(2, mapManager.getMapTiles().size(), "Missing brick must keep placeholder slot so tileIndex matches client");
            assertEquals(missingBrickId, mapManager.getMapTiles().get(0).getBrickId());
            assertFalse(mapManager.getMapTiles().get(0).isCollision((short) 15, (short) 25));

            MapTile second = mapManager.getMapTiles().get(1);
            assertEquals(unsignedBrickId, second.getBrickId());
            assertEquals(50, second.getX());
            assertEquals(60, second.getY());
            assertTrue(mapManager.isCollision((short) 55, (short) 65));
        } finally {
            MapManager.ARMY_MAPS.remove(testMapId);
            MapManager.MAP_BRICKS.remove(unsignedBrickId);
        }
    }

    @Test
    void buildResyncMessagesMatchesClientWireFormatAndRespectsPacketLimit() throws Exception {
        int[] pixels0 = {0xFF112233, 0x00000000, 0xFF000000, 0xFF445566};
        int[] pixels1 = {0xFFABCDEF, 0x00000000};
        MapTile tile0 = new MapTile(1, (short) 0, (short) 0, new ImageData(2, 2, pixels0), true);
        MapTile tile1 = new MapTile(2, (short) 10, (short) 0, new ImageData(2, 1, pixels1), true);
        List<MapTile> tiles = List.of(tile0, tile1);

        List<Message> messages = MapHoleVerifier.buildResyncMessages(List.of(0, 1), tiles);
        assertEquals(1, messages.size());

        Message ms = messages.get(0);
        assertEquals(Cmd.CHECK_MAKE_HOLE, ms.getCommand());
        assertTrue(ms.getData().length <= MapHoleVerifier.MAX_RESYNC_PACKET_BYTES);

        DataInputStream dis = readerOf(ms);
        assertEquals(0, dis.readByte(), "action must be 0 (resync)");
        assertEquals(2, dis.readByte(), "nMap must be 2");

        assertEquals(0, dis.readShort());
        int len0 = dis.readInt();
        assertEquals(pixels0.length, len0);
        int[] read0 = new int[len0];
        for (int i = 0; i < len0; i++) {
            read0[i] = dis.readInt();
        }
        assertArrayEquals(pixels0, read0);

        assertEquals(1, dis.readShort());
        int len1 = dis.readInt();
        assertEquals(pixels1.length, len1);
        int[] read1 = new int[len1];
        for (int i = 0; i < len1; i++) {
            read1[i] = dis.readInt();
        }
        assertArrayEquals(pixels1, read1);
        assertEquals(0, dis.available());
    }

    @Test
    void buildResyncMessagesSplitsLargeBatchesAndSkipsOversizedSingleTile() throws Exception {
        // Mỗi tile 10.000 pixel = 40.006 byte -> 2 tile không vừa 1 gói 65.535 byte, phải tách thành 2 gói
        int[] mediumPixels = new int[10_000];
        // Tile 20.000 pixel = 80.008 byte > 65.535 byte -> phải bỏ qua để không làm hỏng luồng TCP
        int[] oversizedPixels = new int[20_000];

        List<MapTile> tiles = List.of(
                new MapTile(1, (short) 0, (short) 0, new ImageData(100, 100, mediumPixels), true),
                new MapTile(2, (short) 100, (short) 0, new ImageData(200, 100, oversizedPixels), true),
                new MapTile(3, (short) 300, (short) 0, new ImageData(100, 100, mediumPixels), true)
        );

        List<Message> messages = MapHoleVerifier.buildResyncMessages(List.of(0, 1, 2), tiles);

        assertEquals(2, messages.size(), "Two medium tiles must be split across 2 packets, oversized skipped");
        for (Message ms : messages) {
            assertTrue(ms.getData().length <= MapHoleVerifier.MAX_RESYNC_PACKET_BYTES);
            DataInputStream dis = readerOf(ms);
            assertEquals(0, dis.readByte());
            assertEquals(1, dis.readByte());
            short mapIdx = dis.readShort();
            assertTrue(mapIdx == 0 || mapIdx == 2, "Oversized tile 1 must be skipped");
            assertEquals(10_000, dis.readInt());
        }
    }

    @Test
    void buildAckMessageEncodesActionOne() throws Exception {
        Message ack = MapHoleVerifier.buildAckMessage();
        assertEquals(Cmd.CHECK_MAKE_HOLE, ack.getCommand());
        DataInputStream dis = readerOf(ack);
        assertEquals(1, dis.readByte());
        assertEquals(0, dis.available());
    }

    @Test
    void fightManagerCheckClientHolesSendsOnlyAckOnMatchAndResyncThenAckOnMismatch() throws Exception {
        RecordingMessageSender sender = new RecordingMessageSender();
        FightManager fm = new FightManager(null, null, sender);

        User u1 = new User(null, null);
        u1.setUserId(101);
        User u2 = new User(null, null);
        u2.setUserId(202);

        Player p1 = new Player(fm, (byte) 0, (short) 50, (short) 50, (short) 24, (short) 24, 1000, 0);
        p1.setUser(u1);
        p1.setIndex((byte) 0);
        Player p2 = new Player(fm, (byte) 0, (short) 150, (short) 50, (short) 24, (short) 24, 1000, 0);
        p2.setUser(u2);
        p2.setIndex((byte) 1);

        fm.getPlayers()[0] = p1;
        fm.getPlayers()[1] = p2;
        setField(fm, "totalPlayers", 2);
        setField(fm, "phase", FightPhase.PLAYER_ACTION);

        int[] tilePixels = {0xFF111111, 0x00000000, 0xFF222222, 0xFF333333};
        fm.getFightMapManager().addNewTiles(new MapTile(1, (short) 0, (short) 0, new ImageData(2, 2, tilePixels), true));
        fm.getFightMapManager().getHoles().add(new MapHole((short) 0, (short) 100, (short) 200, (byte) 0));

        // 1. User 101 báo khớp -> chỉ nhận đúng 1 gói ack (action = 1)
        fm.checkClientHoles(101, List.of(new MapHole((short) 0, (short) 100, (short) 200, (byte) 0)));
        flushLoop(fm);

        List<Message> u1Msgs = sender.messagesFor(101);
        assertEquals(1, u1Msgs.size());
        assertEquals(1, readerOf(u1Msgs.get(0)).readByte());

        // 2. Server đào thêm hố thứ 2; User 101 chỉ cần báo hố thứ 2 (con trỏ ack đã tiến lên)
        fm.getFightMapManager().getHoles().add(new MapHole((short) 0, (short) 250, (short) 300, (byte) 0));
        sender.clear();
        fm.checkClientHoles(101, List.of(new MapHole((short) 0, (short) 250, (short) 300, (byte) 0)));
        flushLoop(fm);

        u1Msgs = sender.messagesFor(101);
        assertEquals(1, u1Msgs.size(), "Cursor must advance after ack so only new holes are expected");
        assertEquals(1, readerOf(u1Msgs.get(0)).readByte());

        // 3. User 202 chưa từng ack nhưng lại gửi danh sách rỗng (thiếu cả 2 hố) -> phải nhận resync (action=0) rồi ack (action=1)
        sender.clear();
        fm.checkClientHoles(202, List.of());
        flushLoop(fm);

        List<Message> u2Msgs = sender.messagesFor(202);
        assertEquals(2, u2Msgs.size(), "Mismatch must send resync (action 0) followed by ack (action 1)");

        DataInputStream resyncDis = readerOf(u2Msgs.get(0));
        assertEquals(0, resyncDis.readByte());
        assertEquals(1, resyncDis.readByte());
        assertEquals(0, resyncDis.readShort());
        assertEquals(4, resyncDis.readInt());

        DataInputStream ackDis = readerOf(u2Msgs.get(1));
        assertEquals(1, ackDis.readByte());

        // 4. Khi trận đã kết thúc (SETTLING) -> bỏ qua an toàn, không gửi gói nào
        sender.clear();
        setField(fm, "phase", FightPhase.SETTLING);
        fm.checkClientHoles(101, List.of());
        flushLoop(fm);
        assertTrue(sender.messagesFor(101).isEmpty());
    }

    @Test
    void jumpOrFlyUpdatesBossPositionWithoutDiggingMapHole() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        FightMapManager map = fm.getFightMapManager();
        setField(map, "width", (short) 500);
        setField(map, "height", (short) 300);

        int[] groundPixels = new int[500 * 50];
        Arrays.fill(groundPixels, 0xFF00FF00);
        MapTile ground = new MapTile(1, (short) 0, (short) 200, new ImageData(500, 50, groundPixels), true);
        map.addNewTiles(ground);

        Robot robot = new Robot(fm, (short) 100, (short) 150, 1000);
        BulletManager bm = new BulletManager(fm, map);
        JumpOrFly jump = new JumpOrFly(bm, 0, robot, 100, 150, 5, -10);
        bm.addBullet(jump);
        bm.updateBullets();

        assertTrue(jump.isCollected(), "JumpOrFly must finish on ground collision");
        assertTrue(robot.getX() > 100, "Boss x must move to landing position");
        assertEquals(200, robot.getY(), "Boss y must update to landing surface");
        assertTrue(map.getHoles().isEmpty(), "JumpOrFly must not dig holes on the map");
        assertEquals(0xFF00FF00, ground.getARGB(robot.getX(), 0), "Ground pixels must remain intact");
    }

    private static final class RecordingMessageSender extends MessageSender {
        private final List<Sent> sent = new ArrayList<>();

        RecordingMessageSender() {
            super(null);
        }

        private record Sent(int userId, Message message) {
        }

        @Override
        public void sendTo(User user, Message message) {
            if (user != null) {
                sent.add(new Sent(user.getUserId(), message));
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
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static void flushLoop(FightManager fm) throws Exception {
        Field loopField = FightManager.class.getDeclaredField("fightLoop");
        loopField.setAccessible(true);
        ScheduledExecutorService loop = (ScheduledExecutorService) loopField.get(fm);
        loop.submit(() -> {
        }).get(5, TimeUnit.SECONDS);
    }
}
