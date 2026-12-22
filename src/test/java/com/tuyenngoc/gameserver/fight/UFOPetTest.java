package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.constant.GameString;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.fight.*;
import com.tuyenngoc.gameserver.fight.boss.UFOPet;
import com.tuyenngoc.gameserver.fight.bot.BotBrain;
import com.tuyenngoc.gameserver.fight.bot.BotFactory;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.MessageSender;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UFOPetTest {

    @Test
    void ufoItemIsRejectedInBossRoom() throws Exception {
        List<String> errorMessages = new ArrayList<>();
        MessageSender sender = new MessageSender(null) {
            @Override
            public void sendMoneyErrorMessage(User user, String message) {
                errorMessages.add(message);
            }
        };

        FightManager fm = createPvpOrBossFight(sender, true);
        Player blue = fm.getPlayers()[0];
        blue.setItems(new byte[]{27, -1, -1, -1, -1, -1, -1, -1});

        fm.useItem(blue.getUser().getUserId(), (byte) 27);
        flushLoop(fm);

        assertEquals(List.of(GameString.ITEM_UNAUTHORIZED), errorMessages);
        assertEquals(8, fm.getTotalPlayers(), "UFOPet must not be spawned in a boss room");
        assertFalse(blue.isItemUsed(), "Rejected item must not be consumed");
        assertEquals(27, blue.getItems()[0], "Slot must remain untouched");
        assertSame(blue, fm.getPlayerTurn(), "Player turn must remain active after rejection");
    }

    @Test
    void ufoItemInPvpSpawnsFixedHpPetTransitionsTurnAndSelfDestructsAfterThreeShots() throws Exception {
        List<Byte> flyEvents = new ArrayList<>();
        List<Byte> firedBullets = new ArrayList<>();

        FightManager fm = new FightManager(null, null, null) {
            @Override
            public void sendPlayerFlyPosition(byte index) {
                flyEvents.add(index);
            }

            @Override
            public void createShoot(Player player, byte bullId, short angle, byte force, byte force2, byte numShoot) {
                firedBullets.add(bullId);
                super.createShoot(player, bullId, angle, force, force2, numShoot, false);
                doNextTurn();
            }
        };

        setupTwoPlayerPvp(fm, 2000, 5000);
        Player blue = fm.getPlayers()[0];
        Player red = fm.getPlayers()[1];
        blue.setItems(new byte[]{27, -1, -1, -1, -1, -1, -1, -1});

        // Blue dùng item 27 -> spawn UFOPet ngay tại index 8 và chuyển lượt sang Red
        fm.useItem(blue.getUser().getUserId(), (byte) 27);
        flushLoop(fm);

        assertEquals(9, fm.getTotalPlayers());
        assertInstanceOf(UFOPet.class, fm.getPlayers()[8]);
        UFOPet ufo = (UFOPet) fm.getPlayers()[8];
        assertEquals(UFOPet.DEFAULT_HP, ufo.getMaxHp());
        assertEquals(UFOPet.DEFAULT_HP, ufo.getHp());
        assertEquals(UFOPet.DEFAULT_SHOTS, ufo.getRemainingShots());
        assertSame(blue, ufo.getOwner());
        assertTrue(ufo.isTeamBlue());
        assertEquals(-1, blue.getUsedItemId(), "usedItemId must reset to -1 so client cannot fire dead bullId 53");
        assertSame(red, fm.getPlayerTurn(), "Turn must move immediately to Red after summoning UFO");

        // Giả lập UFO bị bắn trúng mất 1 phần máu (pixel > 0) trước khi hết lượt bắn
        ufo.updateHP(-100);
        assertTrue(ufo.getPixel() > 0);

        // Thực hiện đủ 3 chu kỳ (bay -> bắn laser 42)
        int redHpBefore = red.getHp();
        for (int shot = 1; shot <= UFOPet.DEFAULT_SHOTS; shot++) {
            setField(fm, "hasActionInTurn", true);
            fm.doNextTurn();
            assertEquals(FightPhase.BOSS_ACTION, fm.getPhase());
            assertSame(ufo, fm.getPlayerTurn());

            // Pha 1: UFO bay tới trên đầu Red
            ufo.turnAction();
            assertEquals(shot, flyEvents.size());
            assertEquals(red.getX(), ufo.getX());
            assertTrue(ufo.getY() < red.getY());
            assertTrue(ufo.isReadyToShoot());
            assertSame(blue, fm.getPlayerTurn(), "After UFO flies, turn must advance back to Blue");

            // Blue kết thúc -> Red kết thúc -> UFO tới lượt bắn
            setField(fm, "hasActionInTurn", true);
            fm.doNextTurn();
            assertSame(red, fm.getPlayerTurn());
            setField(fm, "hasActionInTurn", true);
            fm.doNextTurn();
            assertEquals(FightPhase.BOSS_ACTION, fm.getPhase());
            assertSame(ufo, fm.getPlayerTurn());

            // Pha 2: UFO bắn laser (42)
            ufo.turnAction();
            assertEquals(shot, firedBullets.size());
            assertEquals((byte) 42, firedBullets.get(shot - 1));
            assertEquals(UFOPet.DEFAULT_SHOTS - shot, ufo.getRemainingShots());
            assertFalse(ufo.isReadyToShoot());
            assertSame(blue, fm.getPlayerTurn(), "After UFO shoots, turn must advance back to Blue");

            if (shot < UFOPet.DEFAULT_SHOTS) {
                assertFalse(ufo.isDead(), "UFOPet must stay alive before its 3rd shot");
                setField(fm, "hasActionInTurn", true);
                fm.doNextTurn();
                assertSame(red, fm.getPlayerTurn());
            }
        }

        assertTrue(red.getHp() < redHpBefore, "UFOPet laser must deal damage to enemy");
        // Sau phát bắn thứ 3, UFO tự hủy ngay (hp=0, pixel=0) và không chiếm thêm lượt nào nữa
        assertTrue(ufo.isDead(), "UFOPet must self-destruct immediately after its 3rd shot");
        assertEquals(0, ufo.getHp());
        assertEquals(0, ufo.getPixel(), "Dead UFOPet must reset HP bar pixel to 0");

        setField(fm, "hasActionInTurn", true);
        fm.doNextTurn();
        assertSame(red, fm.getPlayerTurn());
        setField(fm, "hasActionInTurn", true);
        fm.doNextTurn();
        assertSame(blue, fm.getPlayerTurn(), "Dead UFOPet must be skipped in subsequent PvP turns");

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void bothTeamsCanSummonUfoPetsWithIndependentTargetsAndTurnOrder() throws Exception {
        FightManager fm = new FightManager(null, null, null) {
            @Override
            public void createShoot(Player player, byte bullId, short angle, byte force, byte force2, byte numShoot) {
                super.createShoot(player, bullId, angle, force, force2, numShoot, false);
                doNextTurn();
            }
        };
        setupTwoPlayerPvp(fm, 5000, 5000);
        Player blue = fm.getPlayers()[0];
        Player red = fm.getPlayers()[1];
        blue.setItems(new byte[]{27, -1, -1, -1, -1, -1, -1, -1});
        red.setItems(new byte[]{27, -1, -1, -1, -1, -1, -1, -1});

        // Blue gọi UFO (index 8) -> tới lượt Red
        fm.useItem(blue.getUser().getUserId(), (byte) 27);
        flushLoop(fm);
        assertSame(red, fm.getPlayerTurn());

        // Red gọi UFO (index 9) -> tới lượt Blue UFO (index 8)
        fm.useItem(red.getUser().getUserId(), (byte) 27);
        flushLoop(fm);

        assertEquals(10, fm.getTotalPlayers());
        UFOPet blueUfo = (UFOPet) fm.getPlayers()[8];
        UFOPet redUfo = (UFOPet) fm.getPlayers()[9];
        assertTrue(blueUfo.isTeamBlue());
        assertFalse(redUfo.isTeamBlue());
        assertSame(blueUfo, fm.getPlayerTurn());

        // Blue UFO bay tới đầu Red (x=300) -> tới lượt Red UFO (index 9)
        blueUfo.turnAction();
        assertEquals(red.getX(), blueUfo.getX());
        assertSame(redUfo, fm.getPlayerTurn());

        // Red UFO bay tới đầu Blue (x=100) -> quay lại lượt Blue (index 0)
        redUfo.turnAction();
        assertEquals(blue.getX(), redUfo.getX());
        assertSame(blue, fm.getPlayerTurn());

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void ufoPacketsMatchClientProtocolByteForByte() throws Exception {
        List<Message> sent = new ArrayList<>();
        FightManager fm = new FightManager(null, null, null) {
            @Override
            void broadcastToTeam(Message ms) {
                sent.add(ms);
            }
        };
        setupTwoPlayerPvp(fm, 3000, 3000);
        Player blue = fm.getPlayers()[0];
        blue.setItems(new byte[]{27, -1, -1, -1, -1, -1, -1, -1});

        // 1. Dùng item 27 -> phải gửi USE_ITEM(0, 27), GET_BOSS(1, ..., gun=16, 140, 0), WIND, NEXT_TURN(1)
        fm.useItem(blue.getUser().getUserId(), (byte) 27);
        flushLoop(fm);

        Message useItemMsg = findFirst(sent, Cmd.USE_ITEM);
        DataInputStream disUse = readPayload(useItemMsg);
        assertEquals(0, disUse.readByte());
        assertEquals(27, disUse.readByte());

        Message getBossMsg = findFirst(sent, Cmd.GET_BOSS);
        DataInputStream disBoss = readPayload(getBossMsg);
        assertEquals(1, disBoss.readByte());
        assertTrue(disBoss.readInt() < 0, "Boss IDDB must be negative");
        assertEquals("UFO", disBoss.readUTF());
        assertEquals(UFOPet.DEFAULT_HP, disBoss.readInt());
        assertEquals(16, disBoss.readByte(), "Client gun ID for UFO must be 16");
        assertEquals(140, disBoss.readShort());
        assertEquals(0, disBoss.readShort());

        Message nextTurnAfterSummon = findLast(sent, Cmd.NEXT_TURN);
        assertEquals(1, readPayload(nextTurnAfterSummon).readByte());

        // 2. Tới lượt UFO bay -> phải gửi Cmd.FLY(index=8, x=300, y<200)
        sent.clear();
        setField(fm, "hasActionInTurn", true);
        fm.doNextTurn();
        UFOPet ufo = (UFOPet) fm.getPlayers()[8];
        ufo.turnAction();

        Message flyMsg = findFirst(sent, Cmd.FLY);
        DataInputStream disFly = readPayload(flyMsg);
        assertEquals(8, disFly.readByte());
        assertEquals(300, disFly.readShort());
        assertTrue(disFly.readShort() < 200);

        // 3. Tới lượt UFO bắn -> phải gửi Cmd.FIRE_ARMY với whoFire=8, bullId=42, nBullet=1, trajectory>=2
        sent.clear();
        setField(fm, "hasActionInTurn", true);
        fm.doNextTurn(); // Red
        setField(fm, "hasActionInTurn", true);
        fm.doNextTurn(); // UFO
        ufo.turnAction();

        Message fireMsg = findFirst(sent, Cmd.FIRE_ARMY);
        DataInputStream disFire = readPayload(fireMsg);
        assertEquals(0, disFire.readByte(), "typeShoot");
        assertEquals(0, disFire.readByte(), "critical/pow");
        assertEquals(8, disFire.readByte(), "whoFire must be UFO index 8");
        assertEquals(42, disFire.readByte(), "bullId must be 42 (UFO laser)");
        disFire.readShort(); // xS
        disFire.readShort(); // yS
        assertEquals(270, disFire.readShort(), "angle must be 270 (straight down)");
        assertEquals(1, disFire.readByte(), "numShoot");
        assertEquals(1, disFire.readByte(), "bullet count");
        assertTrue(disFire.readShort() >= 2, "trajectory must have at least 2 points");

        // 4. Sau khi hết 3 phát bắn và chuyển lượt -> phải gửi UPDATE_HP(index=8, hp=0, pixel=0)
        sent.clear();
        setField(ufo, "remainingShots", (byte) 1);
        setField(ufo, "readyToShoot", true);
        ufo.turnAction();
        setField(fm, "hasActionInTurn", true);
        fm.doNextTurn();

        Message ufoDeathHp = sent.stream()
                .filter(m -> m.getCommand() == Cmd.UPDATE_HP)
                .filter(m -> {
                    try {
                        return readPayload(m).readByte() == 8;
                    } catch (Exception e) {
                        return false;
                    }
                })
                .findFirst()
                .orElseThrow(() -> new AssertionError("Expected UPDATE_HP for dead UFOPet index 8"));
        DataInputStream disHp = readPayload(ufoDeathHp);
        assertEquals(8, disHp.readByte());
        assertEquals(0, disHp.readShort());
        assertEquals(0, disHp.readByte());

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void ufoPetRepositionsInsteadOfShootingIntoVoidWhenGroundBelowIsGone() throws Exception {
        List<Byte> flyEvents = new ArrayList<>();
        List<Byte> firedBullets = new ArrayList<>();

        FightManager fm = new FightManager(null, null, null) {
            @Override
            public void sendPlayerFlyPosition(byte index) {
                flyEvents.add(index);
            }

            @Override
            public void createShoot(Player player, byte bullId, short angle, byte force, byte force2, byte numShoot) {
                firedBullets.add(bullId);
            }
        };

        setupTwoPlayerPvp(fm, 1000, 1000);
        Player blue = fm.getPlayers()[0];
        Player red = fm.getPlayers()[1];
        // Chỉ đặt nền đất ở x=[200..400], không có đất ở x=50 (nơi UFO đang treo)
        setupMap(fm, 500, 300, 200, 200, 200, 50);
        blue.setX((short) 220);
        blue.setY((short) 200);
        red.setX((short) 300);
        red.setY((short) 200);

        UFOPet ufo = new UFOPet(fm, blue, (short) 50, (short) 60);
        ufo.setIndex((byte) 8);
        setField(ufo, "readyToShoot", true);
        fm.getPlayers()[8] = ufo;
        setField(fm, "totalPlayers", 9);
        setField(fm, "bossTurn", 8);
        setField(fm, "isBossTurn", true);
        setField(fm, "phase", FightPhase.BOSS_ACTION);

        ufo.turnAction();

        assertTrue(firedBullets.isEmpty(), "UFO must not shoot when there is no terrain below");
        assertEquals(1, flyEvents.size(), "UFO must reposition over an enemy");
        assertEquals(300, ufo.getX());
        assertEquals(UFOPet.DEFAULT_SHOTS, ufo.getRemainingShots(), "Repositioning must not consume a shot");

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void ufoPetKillCreditsXpCupAndMissionToOwnerAndDoesNotRewardFriendlyFire() throws Exception {
        FightManager fm = createPvpOrBossFight(null, false);
        Player blue = fm.getPlayers()[0];
        Player red = fm.getPlayers()[1];
        // Red chơi Chicky (characterId = 6 -> mission 7 khi bị hạ) với HP thấp để 1 tia laser hạ gục
        red.setCharacterId((byte) 6);
        red.setHp(100);
        red.setMaxHp(1000);
        red.setXpExist(15);
        blue.getUser().setCup(1000);
        red.getUser().setCup(1000);
        blue.getUser().setMission(new int[20]);
        blue.getUser().setMissionLevel(new byte[20]);

        UFOPet ufo = new UFOPet(fm, blue, red.getX(), (short) (red.getY() - 160));
        ufo.setIndex((byte) 8);
        fm.getPlayers()[8] = ufo;
        setField(fm, "totalPlayers", 9);

        BulletManager bm = new BulletManager(fm, fm.getFightMapManager());
        bm.addShoot(ufo, (byte) 42, (short) 270, (byte) 20, (byte) 0, (byte) 1);
        bm.updateBullets();

        assertTrue(red.isDead(), "Enemy with 100 HP must be killed by UFOPet laser");
        assertEquals(15, blue.getAllXpUp(), "Owner must receive kill XP");
        assertEquals(30, blue.getAllCupUp(), "Owner must receive kill Cup");
        assertEquals(-30, red.getAllCupUp(), "Victim must lose Cup");
        assertEquals(1, blue.getUser().getMission()[7], "Owner must receive Chicky kill mission credit (type 7)");
        assertEquals(100, blue.getUser().getMission()[1], "Owner must receive actual HP damage mission credit (type 1)");

        // Nếu UFO lỡ bắn chết chính chủ (owner đi vào vùng nổ) -> không cộng thêm XP/Cup
        int xpBeforeSelfHit = blue.getAllXpUp();
        int cupBeforeSelfHit = blue.getAllCupUp();
        blue.setHp(100);
        ufo.setX(blue.getX());
        ufo.setY((short) (blue.getY() - 160));
        bm.resetBullets();
        bm.addShoot(ufo, (byte) 42, (short) 270, (byte) 20, (byte) 0, (byte) 1);
        bm.updateBullets();
        assertTrue(blue.isDead());
        assertEquals(xpBeforeSelfHit, blue.getAllXpUp(), "Self-kill by own UFO must not grant XP");
        assertEquals(cupBeforeSelfHit, blue.getAllCupUp(), "Self-kill by own UFO must not grant Cup");

        // Trường hợp chủ UFO đã rời trận (user == null) -> không được ném NPE
        blue.setUser(null);
        red.setDead(false);
        red.setHp(100);
        ufo.setX(red.getX());
        ufo.setY((short) (red.getY() - 160));
        bm.resetBullets();
        bm.addShoot(ufo, (byte) 42, (short) 270, (byte) 20, (byte) 0, (byte) 1);
        bm.updateBullets();
        assertTrue(red.isDead());

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void ufoPetIgnoresOwnLaserButCanBeShotDownForZeroXp() throws Exception {
        FightManager fm = createPvpOrBossFight(null, false);
        Player blue = fm.getPlayers()[0];
        Player red = fm.getPlayers()[1];

        UFOPet ufo = new UFOPet(fm, blue, (short) 200, (short) 100, 100, (byte) 3);
        ufo.setIndex((byte) 8);
        fm.getPlayers()[8] = ufo;
        setField(fm, "totalPlayers", 9);

        BulletManager bm = new BulletManager(fm, fm.getFightMapManager());
        Bullet ownLaser = new Bullet(bm, (byte) 42, 600, ufo, 200, 100, 0, 20, 0, 0);
        assertFalse(ufo.shouldCollideWith(ownLaser), "UFOPet must not collide with its own laser");

        // Đạn của đối thủ bắn trúng và hạ gục UFOPet -> không cộng XP/Cup
        Bullet enemyShot = new Bullet(bm, (byte) 0, 300, red, 200, 100, 0, 0, 0, 0);
        assertTrue(ufo.shouldCollideWith(enemyShot), "Enemy bullets must collide with UFOPet");
        ufo.collision((short) 200, (short) 80, enemyShot);

        assertTrue(ufo.isDead(), "Enemy shot must be able to destroy UFOPet");
        assertEquals(0, red.getAllXpUp(), "Destroying UFOPet must not grant XP");
        assertEquals(0, red.getAllCupUp(), "Destroying UFOPet must not grant Cup");

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void botAndLeaveGameHandleActiveUfoPetTurnSafely() throws Exception {
        FightManager fm = createPvpOrBossFight(null, false);
        Player blue = fm.getPlayers()[0];
        Player redBot = fm.getPlayers()[1];
        User botUser = BotFactory.createBot(99, 0);
        redBot.setUser(botUser);

        UFOPet ufo = new UFOPet(fm, blue, (short) 300, (short) 40);
        ufo.setIndex((byte) 8);
        fm.getPlayers()[8] = ufo;
        setField(fm, "totalPlayers", 9);

        // Bot gặp đội có cả Blue và Blue's UFOPet vẫn hành động an toàn không lỗi
        setField(fm, "playerTurn", 1);
        setField(fm, "isBossTurn", false);
        setField(fm, "phase", FightPhase.PLAYER_ACTION);
        assertDoesNotThrow(() -> BotBrain.takeTurn(fm, redBot, false));

        // Khi đang là lượt UFO trong PvP 2v2, 1 người thoát không làm văng lỗi và giữ pha hợp lệ
        Player blue2 = new Player(fm, 2, 150, 200, 1000, 1000, (short) 0, (byte) 0, true);
        User blue2User = new User(null, null);
        blue2User.setUserId(3);
        blue2.setUser(blue2User);
        fm.getPlayers()[2] = blue2;

        setField(fm, "bossTurn", 8);
        setField(fm, "isBossTurn", true);
        setField(fm, "phase", FightPhase.BOSS_ACTION);

        fm.leaveGame(3);
        flushLoop(fm);

        assertTrue(blue2.isDead());
        assertEquals(FightPhase.BOSS_ACTION, fm.getPhase());
        assertSame(ufo, fm.getPlayerTurn());

        fm.abortGame();
        flushLoop(fm);
    }

    private static Message findFirst(List<Message> messages, byte cmd) {
        return messages.stream()
                .filter(m -> m.getCommand() == cmd)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Expected message with cmd=" + cmd));
    }

    private static Message findLast(List<Message> messages, byte cmd) {
        for (int i = messages.size() - 1; i >= 0; i--) {
            if (messages.get(i).getCommand() == cmd) {
                return messages.get(i);
            }
        }
        throw new AssertionError("Expected message with cmd=" + cmd);
    }

    private static DataInputStream readPayload(Message msg) {
        return new DataInputStream(new ByteArrayInputStream(msg.getData()));
    }

    private static FightManager createPvpOrBossFight(MessageSender sender, boolean bossRoom) throws Exception {
        FightManager fm = new FightManager(null, null, sender);
        setupTwoPlayerPvp(fm, 1000, 1000);
        MatchStartSnapshot snapshot = new MatchStartSnapshot(
                1L, (byte) (bossRoom ? 5 : 0), (byte) (bossRoom ? 30 : 1), 0, (byte) 2, false,
                new User[8], new byte[8][8]);
        setField(fm, "currentMatch", snapshot);
        return fm;
    }

    private static void setupTwoPlayerPvp(FightManager fm, int blueHp, int redHp) throws Exception {
        setupMap(fm, 500, 300, 0, 200, 500, 50);

        User blueUser = new User(null, null);
        blueUser.setUserId(1);
        byte[] blueFightItems = new byte[36];
        Arrays.fill(blueFightItems, (byte) 5);
        blueUser.setFightItems(blueFightItems);

        User redUser = new User(null, null);
        redUser.setUserId(2);
        byte[] redFightItems = new byte[36];
        Arrays.fill(redFightItems, (byte) 5);
        redUser.setFightItems(redFightItems);

        Player blue = new Player(fm, 0, 100, 200, blueHp, blueHp, (short) 0, (byte) 0, true);
        blue.setUser(blueUser);
        blue.setClanItems(new boolean[20]);
        blue.setXpExist(10);

        Player red = new Player(fm, 1, 300, 200, redHp, redHp, (short) 0, (byte) 0, false);
        red.setUser(redUser);
        red.setClanItems(new boolean[20]);
        red.setXpExist(10);

        fm.getPlayers()[0] = blue;
        fm.getPlayers()[1] = red;
        setField(fm, "totalPlayers", 8);
        setField(fm, "playerTurn", 0);
        setField(fm, "isBossTurn", false);
        setField(fm, "turnCount", 2);
        setField(fm, "giftBoxSpawnedCount", FightManager.MAX_GIFT_BOXES_PER_MATCH);
        setField(fm, "phase", FightPhase.PLAYER_ACTION);
        MatchStartSnapshot snapshot = new MatchStartSnapshot(
                1L, (byte) 0, (byte) 1, 0, (byte) 2, false, new User[8], new byte[8][8]);
        setField(fm, "currentMatch", snapshot);
    }

    private static FightMapManager setupMap(FightManager fm, int width, int height,
                                            int tileX, int tileY, int tileW, int tileH) throws Exception {
        FightMapManager map = fm.getFightMapManager();
        map.getMapTiles().clear();
        map.getHoles().clear();
        setField(map, "width", (short) width);
        setField(map, "height", (short) height);

        int[] pixels = new int[tileW * tileH];
        Arrays.fill(pixels, 0xff808080);
        ImageData imageData = new ImageData(tileW, tileH, pixels);
        map.addNewTiles(new MapTile(1, (short) tileX, (short) tileY, imageData, true));
        return map;
    }

    private static void setField(Object target, String fieldName, Object value) throws Exception {
        Class<?> cls = target.getClass();
        while (cls != null) {
            try {
                Field f = cls.getDeclaredField(fieldName);
                f.setAccessible(true);
                f.set(target, value);
                return;
            } catch (NoSuchFieldException e) {
                cls = cls.getSuperclass();
            }
        }
        throw new NoSuchFieldException(fieldName);
    }

    private static void flushLoop(FightManager fm) throws Exception {
        Field f = FightManager.class.getDeclaredField("fightLoop");
        f.setAccessible(true);
        ScheduledExecutorService loop = (ScheduledExecutorService) f.get(fm);
        CountDownLatch latch = new CountDownLatch(1);
        loop.submit(latch::countDown);
        assertTrue(latch.await(5, TimeUnit.SECONDS), "fightLoop did not finish in time");
    }
}
