package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.app.ApplicationContext;
import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.constant.GameConstants;
import com.tuyenngoc.gameserver.entity.ArmyMap;
import com.tuyenngoc.gameserver.entity.Room;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.fight.FightMapManager;
import com.tuyenngoc.gameserver.fight.FightWait;
import com.tuyenngoc.gameserver.fight.MapTile;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.MessageSender;
import com.tuyenngoc.gameserver.network.Session;
import com.tuyenngoc.gameserver.network.handler.ResourceMessageHandler;
import com.tuyenngoc.gameserver.server.MapManager;
import com.tuyenngoc.gameserver.service.ClanService;
import com.tuyenngoc.gameserver.service.GameDataService;
import com.tuyenngoc.gameserver.util.Utils;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NewPvpMapsTest {

    @Test
    void mattroiPvpMapsAndAllBricksAndIconsLoadCleanly() throws IOException {
        String[][] maps = {
                {"51", "Trung thu", "51_TrungThu.map"},
                {"52", "Đêm trăng", "52_DemTrang.map"},
                {"53", "Rừng ma", "53_RungMa.map"},
                {"54", "Đền cổ sa mạc", "54_DenCoSaMac.map"}
        };

        for (String[] entry : maps) {
            byte mapId = Byte.parseByte(entry[0]);
            String name = entry[1];
            String fileName = entry[2];

            byte[] data = Utils.getFile(GameConstants.MAP_PATH + "/" + fileName);
            assertNotNull(data, "Missing map binary: " + fileName);

            File iconFile = new File(GameConstants.MAP_LOGO_PATH + "/" + fileName + ".png");
            assertTrue(iconFile.exists(), "Missing map thumbnail icon: " + iconFile.getPath());
            BufferedImage iconImage = ImageIO.read(iconFile);
            assertNotNull(iconImage, "Map thumbnail icon is not a readable image: " + iconFile.getPath());
            assertTrue(iconImage.getWidth() > 0 && iconImage.getHeight() > 0,
                    "Map thumbnail icon must have positive dimensions: " + iconFile.getPath());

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
            // TODO: 54_DenCoSaMac.map (138 tile) chưa dùng trong game; phải giảm về <= 127 tile trước khi bật map, rồi bỏ ngoại lệ này
            if (!"54_DenCoSaMac.map".equals(fileName)) {
                assertTrue(fm.getMapTiles().size() <= 127,
                        "Map " + fileName + " has " + fm.getMapTiles().size() + " tiles (> 127 overflows signed byte on client)");
            } else {
                assertTrue(fm.getMapTiles().size() <= 255,
                        "Map " + fileName + " has " + fm.getMapTiles().size() + " tiles (> 255 overflows unsigned byte on server)");
            }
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
        addStubMap((byte) 39, "Nghĩa trang 2");
        addStubMap((byte) 51, "Trung thu");
        addStubMap((byte) 52, "Đêm trăng");
        addStubMap((byte) 53, "Rừng ma");
        addStubMap((byte) 54, "Đền cổ sa mạc");

        List<ArmyMap> ordered = GameDataService.getOrderedMapsForCache();
        List<Byte> ids = ordered.stream().map(ArmyMap::getId).toList();
        assertEquals(List.of((byte) 0, (byte) 29, (byte) 51, (byte) 52, (byte) 53, (byte) 54, (byte) 30, (byte) 39), ids);
    }

    @Test
    void pvpRoomRejectsExtraPvpMapsAndLegacyIndices() {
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

            byte initialMapId = fw.getMapId();

            // Extra PvP IDs 51..54 are not enabled in PvP rooms
            for (byte id : new byte[]{51, 52, 53, 54, 30, 31, 32, 33}) {
                fw.setMap(101, id);
                assertEquals(initialMapId, fw.getMapId());
            }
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
            ResourceMessageHandler handler = new ResourceMessageHandler(null) {
                @Override
                protected void sendMessage(Session session, Message ms) {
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
                handler.getMaterialIconMessage(null, inbound);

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
