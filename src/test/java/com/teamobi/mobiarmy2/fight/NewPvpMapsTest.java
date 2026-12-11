package com.teamobi.mobiarmy2.fight;

import com.teamobi.mobiarmy2.app.ApplicationContext;
import com.teamobi.mobiarmy2.constant.Cmd;
import com.teamobi.mobiarmy2.constant.GameConstants;
import com.teamobi.mobiarmy2.entity.ArmyMap;
import com.teamobi.mobiarmy2.entity.Room;
import com.teamobi.mobiarmy2.entity.User;
import com.teamobi.mobiarmy2.network.Message;
import com.teamobi.mobiarmy2.network.MessageSender;
import com.teamobi.mobiarmy2.network.handler.ResourceMessageHandler;
import com.teamobi.mobiarmy2.server.MapManager;
import com.teamobi.mobiarmy2.service.ClanService;
import com.teamobi.mobiarmy2.service.GameDataService;
import com.teamobi.mobiarmy2.util.Utils;
import org.junit.jupiter.api.Test;

import java.io.DataInputStream;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NewPvpMapsTest {

    @Test
    void mattroiPvpMapsAndAllBricksAndIconsLoadCleanly() {
        String[][] maps = {
                {"51", "Trung thu", "52_trungthu.map"},
                {"52", "Đêm trăng", "53_demtrang.map"},
                {"53", "Rừng ma", "54_rungma.map"},
                {"54", "Đền cổ sa mạc", "58_dencosamac.map"}
        };

        for (String[] entry : maps) {
            byte mapId = Byte.parseByte(entry[0]);
            String name = entry[1];
            String fileName = entry[2];

            byte[] data = Utils.getFile(GameConstants.MAP_PATH + "/" + fileName);
            assertNotNull(data, "Missing map binary: " + fileName);

            File iconFile = new File(GameConstants.MAP_LOGO_PATH + "/" + fileName + ".png");
            assertTrue(iconFile.exists(), "Missing map thumbnail icon: " + iconFile.getPath());

            ArmyMap map = new ArmyMap();
            map.setId(mapId);
            map.setName(name);
            map.setFileName(fileName);
            map.setData(data);
            MapManager.addMap(map);

            FightMapManager fm = new FightMapManager();
            fm.loadMapId(mapId);
            assertTrue(fm.getWidth() > 0 && fm.getHeight() > 0);
            assertTrue(fm.getMapTiles().size() > 0);
            // Số tile ghi bằng 1 byte và server đọc unsigned (& 0xFF)
            assertTrue(fm.getMapTiles().size() <= 255,
                    "Map " + fileName + " has " + fm.getMapTiles().size() + " tiles (> 255 overflows tile-count byte)");
            for (MapTile tile : fm.getMapTiles()) {
                assertNotNull(tile.getImage(), "Missing brick image for brickId=" + tile.getBrickId() + " in " + fileName);
            }
            List<short[]> spawns = fm.getRandomPlayerPositions(8);
            assertEquals(8, spawns.size());
            for (short[] pos : spawns) {
                assertTrue(!fm.isCollision(pos[0], pos[1]),
                        "Spawn (" + pos[0] + "," + pos[1] + ") in " + fileName + " must not be embedded in terrain");
                boolean hasGround = false;
                for (int dy = 1; dy <= 15; dy++) {
                    if (fm.isCollision(pos[0], (short) (pos[1] + dy))) {
                        hasGround = true;
                        break;
                    }
                }
                assertTrue(hasGround, "Spawn (" + pos[0] + "," + pos[1] + ") in " + fileName + " must have solid ground below");
            }
        }
    }

    @Test
    void cacheOrderPlacesAllPvpMapsBeforeBossMaps() {
        MapManager.ARMY_MAPS.clear();
        addStubMap((byte) 0, "PvP 0");
        addStubMap((byte) 29, "PvP 29");
        addStubMap((byte) 30, "Bom 1");
        addStubMap((byte) 40, "Pháo đài băng");
        addStubMap((byte) 51, "Trung thu");
        addStubMap((byte) 52, "Đêm trăng");
        addStubMap((byte) 53, "Rừng ma");
        addStubMap((byte) 54, "Đền cổ sa mạc");

        List<ArmyMap> ordered = GameDataService.getOrderedMapsForCache();
        List<Byte> ids = ordered.stream().map(ArmyMap::getId).toList();
        assertEquals(List.of((byte) 0, (byte) 29, (byte) 51, (byte) 52, (byte) 53, (byte) 54, (byte) 30, (byte) 40), ids);
    }

    @Test
    void pvpRoomAcceptsExtraMapsAndTranslatesLegacyIndices() {
        ApplicationContext ctx = ApplicationContext.getInstance();
        ctx.registerBean(MessageSender.class, new MessageSender(null));
        ctx.registerBean(ClanService.class, new ClanService(null, null, null));
        try {
            Room pvpRoom = new Room((byte) 0, (byte) 0, 0, 1000, (byte) 0, (byte) 29,
                    null, false, (byte) 1, (byte) 8, (byte) 8, (byte) 0);
            FightWait fw = pvpRoom.getFightWaits()[0];

            User owner = new User(null, null);
            owner.setUserId(101);
            fw.getUsers()[0] = owner;

            // Set bossIndex = 0 (room owner)
            try {
                var f = FightWait.class.getDeclaredField("bossIndex");
                f.setAccessible(true);
                f.set(fw, 0);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }

            // Direct v245 IDs 51..54
            fw.setMap(101, (byte) 51);
            assertEquals(51, fw.getMapId());
            fw.setMap(101, (byte) 52);
            assertEquals(52, fw.getMapId());
            fw.setMap(101, (byte) 53);
            assertEquals(53, fw.getMapId());
            fw.setMap(101, (byte) 54);
            assertEquals(54, fw.getMapId());

            // Legacy JAR indices 30..33 auto-translated to 51..54
            fw.setMap(101, (byte) 30);
            assertEquals(51, fw.getMapId());
            fw.setMap(101, (byte) 31);
            assertEquals(52, fw.getMapId());
            fw.setMap(101, (byte) 32);
            assertEquals(53, fw.getMapId());
            fw.setMap(101, (byte) 33);
            assertEquals(54, fw.getMapId());
        } finally {
            ctx.clearDependencies();
        }
    }

    @Test
    void materialIconHandlerSupportsIdsGreaterThan126() throws Exception {
        ApplicationContext ctx = ApplicationContext.getInstance();
        ctx.registerBean(MessageSender.class, new MessageSender(null));
        try {
            List<Message> sent = new ArrayList<>();
            ResourceMessageHandler handler = new ResourceMessageHandler(null, null) {
                @Override
                protected void sendMessage(Message ms) {
                    sent.add(ms);
                }
            };

            for (int brickId : new int[]{127, 128, 132}) {
                sent.clear();
                Message req = new Message(Cmd.MATERIAL_ICON);
                req.writer().writeByte(2);
                req.writer().writeByte(brickId);
                req.writer().flush();

                Message inbound = new Message(Cmd.MATERIAL_ICON, req.getData());
                handler.getMaterialIconMessage(inbound);

                assertEquals(1, sent.size());
                Message resp = new Message(Cmd.MATERIAL_ICON, sent.get(0).getData());
                DataInputStream dis = resp.reader();
                assertEquals(2, dis.readByte());
                assertEquals(brickId, dis.readUnsignedByte());
                int len = dis.readUnsignedShort();
                assertTrue(len > 0, "Expected non-empty PNG for brick " + brickId);
            }
        } finally {
            ctx.clearDependencies();
        }
    }

    private static void addStubMap(byte id, String name) {
        ArmyMap m = new ArmyMap();
        m.setId(id);
        m.setName(name);
        m.setFileName(id + ".map");
        m.setData(new byte[0]);
        MapManager.addMap(m);
    }
}
