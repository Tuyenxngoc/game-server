package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.app.ApplicationContext;
import com.tuyenngoc.gameserver.constant.GameString;
import com.tuyenngoc.gameserver.constant.UserState;
import com.tuyenngoc.gameserver.entity.EquipmentChest;
import com.tuyenngoc.gameserver.entity.Room;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.fight.FightManager;
import com.tuyenngoc.gameserver.fight.FightPhase;
import com.tuyenngoc.gameserver.fight.FightWait;
import com.tuyenngoc.gameserver.fight.Player;
import com.tuyenngoc.gameserver.fight.bot.BotFactory;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.MessageSender;
import com.tuyenngoc.gameserver.service.ClanService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class FightWaitKickRaceTest {

    private MessageSender noopSender;

    @BeforeEach
    void setUp() {
        noopSender = new MessageSender(null) {
            @Override
            public void sendTo(User user, Message ms) {
            }
        };
        ApplicationContext.getInstance().registerBean(MessageSender.class, noopSender);
        ApplicationContext.getInstance().registerBean(ClanService.class, new ClanService(null, null, null));
    }

    @AfterEach
    void tearDown() {
        ApplicationContext.getInstance().clearDependencies();
    }

    @Test
    void handleKickPlayerIgnoresAlreadyLeftSlotAndWrongUser() throws Exception {
        Room room = createContinuousBossRoom();
        FightWait fw = room.getFightWaits()[0];

        User u1 = createUser(1);
        User u2 = createUser(2);
        fw.addUser(u1);
        fw.addUser(u2);
        setField(fw, "started", true);
        setField(fw, "currentMatchId", 10L);

        // Người chơi u2 tự rời phòng trước khi FightManager.fightComplete() kịp chạy
        fw.leaveTeam(u2.getUserId());
        assertEquals(1, fw.getNumPlayers());
        assertNull(fw.getUsers()[1]);

        // fightComplete gọi handleKickPlayer cho slot 1 đã trống -> không được NPE và không trừ numPlayers
        assertDoesNotThrow(() -> fw.handleKickPlayer(10L, u2.getUserId(), 1, GameString.PLAYER_ELIMINATED));
        assertEquals(1, fw.getNumPlayers());
        assertNotNull(fw.getUsers()[0]);

        // Gọi handleKickPlayer với sai targetUserId tại slot 0 đang có u1 -> phải bỏ qua, không kick nhầm u1
        assertDoesNotThrow(() -> fw.handleKickPlayer(10L, 999, 0, GameString.PLAYER_ELIMINATED));
        assertEquals(1, fw.getNumPlayers());
        assertEquals(u1, fw.getUsers()[0]);

        fw.leaveTeam(u1.getUserId());
    }

    @Test
    void staleMatchIdDoesNotPoisonContinuousLevelOrKickNewOccupant() throws Exception {
        Room room = createContinuousBossRoom();
        FightWait fw = room.getFightWaits()[0];

        User u1 = createUser(1);
        fw.addUser(u1);
        setField(fw, "started", true);
        setField(fw, "currentMatchId", 5L);

        // Người chơi cuối rời phòng -> refreshFightWait() tăng currentMatchId lên 6, reset started=false, continuousLevel=0
        fw.leaveTeam(u1.getUserId());
        assertFalse(fw.isStarted());
        assertFalse(fw.isFightWaitInvalid(), "Empty continuous room must remain joinable after reset");

        // Callback muộn từ matchId = 5 không được tăng continuousLevel hay kick người mới vào
        User newcomer = createUser(2);
        fw.addUser(newcomer);

        fw.nextContinuousLevel(5L);
        fw.handleKickPlayer(5L, newcomer.getUserId(), 0, GameString.PLAYER_ELIMINATED);

        assertEquals(FightWait.CONTINUOUS_MAPS[0], fw.getMapId(), "Stale matchId must not advance continuousLevel");
        assertEquals(1, fw.getNumPlayers(), "Stale matchId must not kick newcomer");
        assertEquals(newcomer, fw.getUsers()[0]);

        fw.leaveTeam(newcomer.getUserId());
    }

    @Test
    void continuousRedWinWithHumanAndBotDoesNotThrowOnSecondKick() throws Exception {
        Room room = createContinuousBossRoom();
        FightWait fw = room.getFightWaits()[0];

        User human = createUser(1);
        User bot = BotFactory.createBot(10, 0);
        fw.addUser(human);
        fw.addBot(bot);
        setField(fw, "started", true);
        setField(fw, "currentMatchId", 7L);

        // Giả lập vòng lặp RED_WIN đuổi toàn bộ người chơi:
        // Kick human ở slot 0 sẽ làm !hasHumanPlayer() -> gọi refreshFightWait() xóa luôn bot ở slot 1.
        // Lần gọi thứ 2 cho bot ở slot 1 không được NPE.
        assertDoesNotThrow(() -> {
            fw.handleKickPlayer(7L, human.getUserId(), 0, GameString.PLAYER_ELIMINATED);
            fw.handleKickPlayer(7L, bot.getUserId(), 1, GameString.PLAYER_ELIMINATED);
        });
        assertFalse(fw.isStarted());
        assertEquals(0, fw.getNumPlayers());
        assertFalse(fw.isFightWaitInvalid());
    }

    @Test
    void inviteToRoomRequiresRoomOwnerNotStartedAndNonNullOwner() throws Exception {
        Room room = createContinuousBossRoom();
        FightWait fw = room.getFightWaits()[0];

        // 1. Phòng trống (roomOwner == null) -> không được NPE và không tra ServerManager
        assertDoesNotThrow(() -> fw.inviteToRoom(1, 999));

        User owner = createUser(1);
        User guest = createUser(2);
        fw.addUser(owner);
        fw.addUser(guest);

        // 2. Khách (không phải chủ phòng) gọi inviteToRoom -> bị chặn trước khi đụng ServerManager (không đăng ký bean)
        assertDoesNotThrow(() -> fw.inviteToRoom(guest.getUserId(), 999));

        // 3. Trận đã bắt đầu -> kể cả chủ phòng gọi inviteToRoom cũng bị chặn sớm
        setField(fw, "started", true);
        assertDoesNotThrow(() -> fw.inviteToRoom(owner.getUserId(), 999));

        fw.leaveTeam(guest.getUserId());
        fw.leaveTeam(owner.getUserId());
    }

    @Test
    void roomOwnerCannotSelfKickAndBoardRemainsJoinable() throws Exception {
        Room room = createContinuousBossRoom();
        FightWait fw = room.getFightWaits()[0];

        User owner = createUser(1);
        User bot = BotFactory.createBot(10, 0);
        fw.addUser(owner);
        fw.addBot(bot);

        // Chủ phòng tự kick chính mình -> phải bị bỏ qua, không làm mất chủ phòng hay brick bàn
        assertDoesNotThrow(() -> fw.kickPlayer(owner.getUserId(), owner.getUserId()));
        assertEquals(owner, fw.getRoomOwner());
        assertEquals(2, fw.getNumPlayers());
        assertEquals(fw, owner.getFightWait());

        // Người chơi khác vẫn vào bàn bình thường, không NPE
        User newcomer = createUser(2);
        assertDoesNotThrow(() -> fw.addUser(newcomer));
        assertEquals(3, fw.getNumPlayers());
        assertEquals(owner, fw.getRoomOwner());

        fw.leaveTeam(newcomer.getUserId());
        fw.leaveTeam(owner.getUserId());
    }

    @Test
    void addUserRecoversRoomOwnerIfBossSlotWasEmpty() throws Exception {
        Room room = createContinuousBossRoom();
        FightWait fw = room.getFightWaits()[0];

        User owner = createUser(1);
        User bot = BotFactory.createBot(10, 0);
        fw.addUser(owner);
        fw.addBot(bot);

        // Phòng thủ: giả lập trạng thái xấu khi slot chủ phòng bị null nhưng bàn vẫn còn bot
        fw.getUsers()[0] = null;
        setField(fw, "numPlayers", (byte) 1);
        assertNull(fw.getRoomOwner());

        User newcomer = createUser(2);
        assertDoesNotThrow(() -> fw.addUser(newcomer));
        assertEquals(newcomer, fw.getRoomOwner());
        assertEquals(2, fw.getNumPlayers());

        fw.leaveTeam(newcomer.getUserId());
    }

    @Test
    void leaveGameResetsStrandedFightingStateAndPreservesNewBoardState() throws Exception {
        Room room = createContinuousBossRoom();
        FightWait fw1 = room.getFightWaits()[0];
        FightManager fm = (FightManager) fw1.getFightManager();

        // Trường hợp 1: user bị kẹt FIGHTING với fightWait == null khi leaveGame chạy -> phải reset về WAITING
        User detached = createUser(101);
        detached.setFightWait(null);
        detached.setState(UserState.FIGHTING);
        Player p1 = new Player(fm, (byte) 0, (short) 100, (short) 100, (short) 24, (short) 24, 1000, 0);
        p1.setUser(detached);
        p1.setIndex((byte) 0);

        // Trường hợp 2: user đã rời bàn cũ và vào bàn mới (WAIT_FIGHT) -> leaveGame ở trận cũ không được phá state bàn mới
        Room room2 = createContinuousBossRoom();
        FightWait fw2 = room2.getFightWaits()[0];
        User moved = createUser(102);
        fw2.addUser(moved);
        assertEquals(UserState.WAIT_FIGHT, moved.getState());
        Player p2 = new Player(fm, (byte) 0, (short) 200, (short) 100, (short) 24, (short) 24, 1000, 0);
        p2.setUser(moved);
        p2.setIndex((byte) 1);

        fm.getPlayers()[0] = p1;
        fm.getPlayers()[1] = p2;
        setField(fm, "totalPlayers", 2);
        setField(fm, "phase", FightPhase.PLAYER_ACTION);
        setField(fm, "playerTurn", 1);

        fm.leaveGame(detached.getUserId()).get(5, java.util.concurrent.TimeUnit.SECONDS);
        assertEquals(UserState.WAITING, detached.getState(), "Detached user must be reset to WAITING, not stranded in FIGHTING");
        assertNull(p1.getUser());

        fm.leaveGame(moved.getUserId()).get(5, java.util.concurrent.TimeUnit.SECONDS);
        assertEquals(UserState.WAIT_FIGHT, moved.getState(), "User already in another board must keep WAIT_FIGHT state");
        assertEquals(fw2, moved.getFightWait());

        fw2.leaveTeam(moved.getUserId());
    }

    private Room createContinuousBossRoom() {
        return new Room((byte) 0, (byte) 5, 100, 100, (byte) 30, (byte) 39,
                null, true, (byte) 1, (byte) 8, (byte) 8, (byte) 0);
    }

    private User createUser(int id) {
        User u = new User(null, noopSender);
        u.setUserId(id);
        u.setUsername("player" + id);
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

    private static void setField(Object target, String fieldName, Object value) throws Exception {
        Field f = target.getClass().getDeclaredField(fieldName);
        f.setAccessible(true);
        f.set(target, value);
    }
}
