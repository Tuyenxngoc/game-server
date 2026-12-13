package com.teamobi.mobiarmy2.network;

import com.teamobi.mobiarmy2.constant.Cmd;
import com.teamobi.mobiarmy2.constant.UserState;
import com.teamobi.mobiarmy2.entity.User;
import com.teamobi.mobiarmy2.network.handler.*;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

@Slf4j
public class MessageRouter {
    static final int MAX_MALFORMED_PACKETS = 5;

    private static final Map<Byte, Set<UserState>> ALLOWED_STATES = buildAllowedStates();

    private final Session session;
    @Getter
    private final AuthMessageHandler authMessageHandler;
    @Setter
    private ClanMessageHandler clanMessageHandler;
    @Setter
    private FriendMessageHandler friendMessageHandler;
    @Setter
    private ShopMessageHandler shopMessageHandler;
    @Setter
    private ResourceMessageHandler resourceMessageHandler;
    @Setter
    private MissionMessageHandler missionMessageHandler;
    @Setter
    private FormulaMessageHandler formulaMessageHandler;
    @Setter
    private RoomMessageHandler roomMessageHandler;
    @Setter
    private FightWaitMessageHandler fightWaitMessageHandler;
    @Setter
    private FightManagerMessageHandler fightManagerMessageHandler;
    @Setter
    private InventoryMessageHandler inventoryMessageHandler;
    @Setter
    private LeaderboardMessageHandler leaderboardMessageHandler;
    @Setter
    private SpinMessageHandler spinMessageHandler;
    @Setter
    private PaymentMessageHandler paymentMessageHandler;
    @Setter
    private CharacterMessageHandler characterMessageHandler;

    private int malformedPacketCount;

    public MessageRouter(AuthMessageHandler authMessageHandler) {
        this(null, authMessageHandler);
    }

    public MessageRouter(Session session, AuthMessageHandler authMessageHandler) {
        this.session = session;
        this.authMessageHandler = authMessageHandler;
    }

    private static Map<Byte, Set<UserState>> buildAllowedStates() {
        Set<UserState> waitingOnly = EnumSet.of(UserState.WAITING);
        Set<UserState> waitFightOnly = EnumSet.of(UserState.WAIT_FIGHT);
        Set<UserState> fightingOnly = EnumSet.of(UserState.FIGHTING);
        Set<UserState> trainingOnly = EnumSet.of(UserState.TRAINING);
        Set<UserState> waitingOrWaitFight = EnumSet.of(UserState.WAITING, UserState.WAIT_FIGHT);
        Set<UserState> inBoard = EnumSet.of(UserState.WAIT_FIGHT, UserState.FIGHTING);
        Set<UserState> waitingOrTraining = EnumSet.of(UserState.WAITING, UserState.TRAINING);

        Map<Byte, Set<UserState>> map = new HashMap<>();
        // Lobby / Room browsing / Economy / Equipment / Character management
        for (byte cmd : new byte[]{
                Cmd.ROOM_LIST, Cmd.BOARD_LIST, Cmd.JOIN_BOARD, Cmd.JOIN_ANY_BOARD, Cmd.TRAINING_MAP,
                Cmd.MISSISON, Cmd.CLAN_MONEY, Cmd.SHOP_BIETDOI, Cmd.SHOP_LINHTINH,
                Cmd.SHOP_EQUIP, Cmd.BUY_EQUIP, Cmd.BUY_GUN, Cmd.CHOOSE_GUN, Cmd.ADD_POINT,
                Cmd.IMBUE, Cmd.VIP_EQUIP, Cmd.GET_MORE_DAY, Cmd.CHANGE_EQUIP,
                Cmd.FOMULA, Cmd.RULET, Cmd.LOAD_CARD
        }) {
            map.put(cmd, waitingOnly);
        }

        // Fight items can be purchased from both lobby and waiting room
        map.put(Cmd.BUY_ITEM, waitingOrWaitFight);

        // Waiting room controls
        for (byte cmd : new byte[]{
                Cmd.KICK, Cmd.READY, Cmd.SET_PASS, Cmd.SET_MONEY, Cmd.START_ARMY,
                Cmd.SET_BOARD_NAME, Cmd.SET_MAX_PLAYER, Cmd.CHOOSE_ITEM,
                Cmd.CHANGE_TEAM, Cmd.MAP_SELECT, Cmd.FIND_PLAYER
        }) {
            map.put(cmd, waitFightOnly);
        }

        // Board-wide actions (waiting room or active match)
        for (byte cmd : new byte[]{
                Cmd.CHAT_TO_BOARD, Cmd.LEAVE_BOARD, Cmd.GET_LUCKYGIFT
        }) {
            map.put(cmd, inBoard);
        }

        // Active match combat actions
        for (byte cmd : new byte[]{
                Cmd.MOVE_ARMY, Cmd.FIRE_ARMY, Cmd.CHECK_MAKE_HOLE,
                Cmd.USE_ITEM, Cmd.SKIP, Cmd.UPDATE_XY, Cmd.CHECK_CROSS
        }) {
            map.put(cmd, fightingOnly);
        }

        // Training mode
        map.put(Cmd.TRAINING, waitingOrTraining);
        map.put(Cmd.TRAININGSHOOT, trainingOnly);

        return Map.copyOf(map);
    }

    boolean isStateAllowed(byte cmd) {
        Set<UserState> allowed = ALLOWED_STATES.get(cmd);
        if (allowed == null || session == null) {
            return true;
        }
        User user = session.getUser();
        return user != null && allowed.contains(user.getState());
    }

    public void onMessage(Message ms) {
        byte cmd = ms.getCommand();
        if (!isStateAllowed(cmd)) {
            if (log.isDebugEnabled()) {
                User user = session != null ? session.getUser() : null;
                log.debug("Command {} rejected for session {} in state {}",
                        Cmd.getCmdNameByValue(cmd),
                        session != null ? session.getSessionId() : -1,
                        user != null ? user.getState() : "NO_USER");
            }
            return;
        }

        try {
            switch (cmd) {
                case Cmd.MORE_GAME -> resourceMessageHandler.getMoreGame();

                case Cmd.GET_AGENT_PROVIDER -> authMessageHandler.handleSendAgentAndProviders();

                case Cmd.GET_MORE_DAY -> inventoryMessageHandler.extendItemDuration(ms);

                case Cmd.MISSISON -> missionMessageHandler.handleGetMissions(ms);

                case Cmd.CLAN_MONEY -> clanMessageHandler.contributeToClan(ms);

                case Cmd.CHANGE_ROOM_NAME -> roomMessageHandler.sendRoomName();

                case Cmd.FOMULA -> formulaMessageHandler.handleMergeEquipments(ms);

                case Cmd.GET_LUCKYGIFT -> fightWaitMessageHandler.openLuckyGift(ms);

                case Cmd.BANGTHANHTICH -> leaderboardMessageHandler.viewLeaderboard(ms);

                case Cmd.SHOP_BIETDOI -> clanMessageHandler.handlePurchaseClanItem(ms);

                case Cmd.TRAINING_MAP -> fightManagerMessageHandler.enterTrainingMap();

                case Cmd.SIGN_OUT -> authMessageHandler.handleLogout();

                case Cmd.SHOP_LINHTINH -> shopMessageHandler.handleSpecialItemShop(ms);

                case Cmd.VIP_EQUIP -> inventoryMessageHandler.equipVipItems(ms);

                case Cmd.LOGIN -> authMessageHandler.handleLogin(ms);

                case Cmd.CHAT_TO -> friendMessageHandler.handleSendMessage(ms);

                case Cmd.ROOM_LIST -> roomMessageHandler.handleSendRoomList();

                case Cmd.BOARD_LIST -> roomMessageHandler.handleEnteringRoom(ms);

                case Cmd.JOIN_BOARD -> roomMessageHandler.handleJoinBoard(ms);

                case Cmd.CHAT_TO_BOARD -> fightWaitMessageHandler.handleChatMessage(ms);

                case Cmd.KICK -> fightWaitMessageHandler.handleKickPlayer(ms);

                case Cmd.LEAVE_BOARD -> roomMessageHandler.handleLeaveBoard();

                case Cmd.READY -> fightWaitMessageHandler.setReady(ms);

                case Cmd.IMBUE -> inventoryMessageHandler.imbueGem(ms);

                case Cmd.SET_PASS -> fightWaitMessageHandler.handleSetPasswordFightWait(ms);

                case Cmd.SET_MONEY -> fightWaitMessageHandler.handleSetMoneyFightWait(ms);

                case Cmd.START_ARMY -> fightWaitMessageHandler.handleStartGame();

                case Cmd.MOVE_ARMY -> fightManagerMessageHandler.movePlayer(ms);

                case Cmd.FIRE_ARMY -> fightManagerMessageHandler.handleShot(ms);

                case Cmd.SHOOT_RESULT -> {
                    // Server tự quyết thời điểm chuyển lượt (ShotTiming); bỏ qua để không log "not supported"
                }

                case Cmd.CHECK_MAKE_HOLE -> fightManagerMessageHandler.handleCheckMakeHole(ms);

                case Cmd.USE_ITEM -> fightManagerMessageHandler.handleUseItem(ms);

                case Cmd.JOIN_ANY_BOARD -> roomMessageHandler.handleJoinAnyBoard(ms);

                case Cmd.REQUEST_FRIENDLIST -> friendMessageHandler.handleViewFriendList();

                case Cmd.ADD_FRIEND -> friendMessageHandler.handleAddFriend(ms);

                case Cmd.DELETE_FRIEND -> friendMessageHandler.handleRemoveFriend(ms);

                case Cmd.PLAYER_DETAIL -> fightWaitMessageHandler.handleGetFlayerDetail(ms);

                case Cmd.SEARCH -> friendMessageHandler.handleFindPlayer(ms);

                case Cmd.PING -> authMessageHandler.ping(ms);

                case Cmd.SKIP -> fightManagerMessageHandler.skipTurn();

                case Cmd.UPDATE_XY -> fightManagerMessageHandler.updateCoordinates(ms);

                case Cmd.SET_BOARD_NAME -> fightWaitMessageHandler.handleSetFightWaitName(ms);

                case Cmd.SET_MAX_PLAYER -> fightWaitMessageHandler.handleSetMaxPlayerFightWait(ms);

                case Cmd.SET_PROVIDER -> authMessageHandler.getProvider(ms);

                case Cmd.CHOOSE_ITEM -> fightWaitMessageHandler.handleChoseItemFight(ms);

                case Cmd.CHOOSE_GUN -> characterMessageHandler.handleChoseCharacter(ms);

                case Cmd.CHANGE_TEAM -> fightWaitMessageHandler.handleChangeTeam();

                case Cmd.BUY_ITEM -> shopMessageHandler.handlePurchaseItem(ms);

                case Cmd.BUY_GUN -> shopMessageHandler.handleBuyCharacter(ms);

                case Cmd.MAP_SELECT -> fightWaitMessageHandler.handleSelectMap(ms);

                case Cmd.LOAD_CARD -> paymentMessageHandler.handleCardRecharge(ms);

                case Cmd.FIND_PLAYER -> fightWaitMessageHandler.handleFindPlayerWait(ms);

                case Cmd.CHECK_CROSS -> fightManagerMessageHandler.handleCheckCross(ms);

                case Cmd.CHANGE_PASS -> authMessageHandler.handleChangePassword(ms);

                case Cmd.TRAINING -> fightManagerMessageHandler.startTraining(ms);

                case Cmd.TRAININGSHOOT -> fightManagerMessageHandler.trainShooting(ms);

                case Cmd.GET_FILEPACK -> resourceMessageHandler.getFilePack(ms);

                case Cmd.ADD_POINT -> characterMessageHandler.handleAddPoints(ms);

                case Cmd.CHARACTOR_INFO -> characterMessageHandler.handleGetCharacterInfo();

                case Cmd.CHANGE_EQUIP -> inventoryMessageHandler.handleChangeEquipment(ms);

                case Cmd.SHOP_EQUIP -> shopMessageHandler.handleSendShopEquipments();

                case Cmd.BUY_EQUIP -> inventoryMessageHandler.handleEquipmentTransactions(ms);

                case Cmd.RULET -> spinMessageHandler.handleSpinWheel(ms);

                case Cmd.VERSION_CODE -> authMessageHandler.getVersionCode(ms);

                case Cmd.CLAN_ICON -> clanMessageHandler.getClanIcon(ms);

                case Cmd.TOP_CLAN -> clanMessageHandler.getTopClan(ms);

                case Cmd.CLAN_INFO -> clanMessageHandler.getInfoClan(ms);

                case Cmd.CLAN_MEMBER -> clanMessageHandler.getClanMember(ms);

                case Cmd.GET_BIG_IMAGE -> resourceMessageHandler.getBigImage(ms);

                case Cmd.REGISTER_2 -> authMessageHandler.handleRegister(ms);

                case Cmd.CHARGE_MONEY_2 -> paymentMessageHandler.rechargeMoney(ms);

                case Cmd.MATERIAL_ICON -> resourceMessageHandler.getMaterialIconMessage(ms);

                case Cmd.GET_STRING -> authMessageHandler.getAgent(ms);

                default -> log.warn("Command {} is not supported", cmd);
            }
        } catch (IOException e) {
            malformedPacketCount++;
            long sessionId = session != null ? session.getSessionId() : -1;
            log.warn("Malformed payload for command {} on session {} ({}/{}): {}",
                    cmd, sessionId, malformedPacketCount, MAX_MALFORMED_PACKETS, e.getClass().getSimpleName());
            if (malformedPacketCount >= MAX_MALFORMED_PACKETS && session != null) {
                log.warn("Session {} exceeded malformed packet threshold ({}), closing connection",
                        sessionId, MAX_MALFORMED_PACKETS);
                session.closeChannel();
            }
        } catch (Exception e) {
            log.error("Error processing command {}: {}", cmd, e.getMessage(), e);
        }
    }
}
