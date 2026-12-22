package com.tuyenngoc.gameserver.network;

import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.constant.UserState;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.network.handler.*;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

@Slf4j
public class MessageRouter {
    static final int MAX_MALFORMED_PACKETS = 5;

    private static final Set<UserState> ANY_STATE = null;
    private static final Set<UserState> WAITING_ONLY = EnumSet.of(UserState.WAITING);
    private static final Set<UserState> WAIT_FIGHT_ONLY = EnumSet.of(UserState.WAIT_FIGHT);
    private static final Set<UserState> FIGHTING_ONLY = EnumSet.of(UserState.FIGHTING);
    private static final Set<UserState> TRAINING_ONLY = EnumSet.of(UserState.TRAINING);
    private static final Set<UserState> WAITING_OR_WAIT_FIGHT = EnumSet.of(UserState.WAITING, UserState.WAIT_FIGHT);
    private static final Set<UserState> IN_BOARD = EnumSet.of(UserState.WAIT_FIGHT, UserState.FIGHTING);
    private static final Set<UserState> WAITING_OR_TRAINING = EnumSet.of(UserState.WAITING, UserState.TRAINING);

    @FunctionalInterface
    public interface CommandHandler {
        void handle(Session session, Message ms) throws IOException;
    }

    public record RouteEntry(CommandHandler handler, Set<UserState> allowedStates) {
        public boolean isStateAllowed(Session session) {
            if (allowedStates == null || session == null) {
                return true;
            }
            User user = session.getUser();
            return user != null && allowedStates.contains(user.getState());
        }
    }

    @Getter
    private final AuthMessageHandler authMessageHandler;
    private final Map<Byte, RouteEntry> routes;

    public MessageRouter(AuthMessageHandler authMessageHandler,
                         ClanMessageHandler clanMessageHandler,
                         FriendMessageHandler friendMessageHandler,
                         ShopMessageHandler shopMessageHandler,
                         ResourceMessageHandler resourceMessageHandler,
                         MissionMessageHandler missionMessageHandler,
                         FormulaMessageHandler formulaMessageHandler,
                         RoomMessageHandler roomMessageHandler,
                         FightWaitMessageHandler fightWaitMessageHandler,
                         FightManagerMessageHandler fightManagerMessageHandler,
                         InventoryMessageHandler inventoryMessageHandler,
                         LeaderboardMessageHandler leaderboardMessageHandler,
                         SpinMessageHandler spinMessageHandler,
                         PaymentMessageHandler paymentMessageHandler,
                         CharacterMessageHandler characterMessageHandler) {
        this.authMessageHandler = authMessageHandler;
        Map<Byte, RouteEntry> table = new HashMap<>();

        // Auth & connection metadata (any state)
        register(table, Cmd.LOGIN, ANY_STATE, authMessageHandler::handleLogin);
        register(table, Cmd.REGISTER_2, ANY_STATE, authMessageHandler::handleRegister);
        register(table, Cmd.SIGN_OUT, ANY_STATE, (s, ms) -> authMessageHandler.handleLogout(s));
        register(table, Cmd.PING, ANY_STATE, authMessageHandler::ping);
        register(table, Cmd.SET_PROVIDER, ANY_STATE, authMessageHandler::getProvider);
        register(table, Cmd.VERSION_CODE, ANY_STATE, authMessageHandler::getVersionCode);
        register(table, Cmd.GET_STRING, ANY_STATE, authMessageHandler::getAgent);
        register(table, Cmd.GET_AGENT_PROVIDER, ANY_STATE, (s, ms) -> authMessageHandler.handleSendAgentAndProviders(s));
        register(table, Cmd.CHANGE_PASS, ANY_STATE, authMessageHandler::handleChangePassword);

        // Resources & static info (any state)
        register(table, Cmd.MORE_GAME, ANY_STATE, (s, ms) -> resourceMessageHandler.getMoreGame(s));
        register(table, Cmd.GET_FILEPACK, ANY_STATE, resourceMessageHandler::getFilePack);
        register(table, Cmd.GET_BIG_IMAGE, ANY_STATE, resourceMessageHandler::getBigImage);
        register(table, Cmd.MATERIAL_ICON, ANY_STATE, resourceMessageHandler::getMaterialIconMessage);
        register(table, Cmd.CHANGE_ROOM_NAME, ANY_STATE, (s, ms) -> roomMessageHandler.sendRoomName(s));

        // Social, leaderboard, clan view, character info (any state)
        register(table, Cmd.CHAT_TO, ANY_STATE, friendMessageHandler::handleSendMessage);
        register(table, Cmd.REQUEST_FRIENDLIST, ANY_STATE, (s, ms) -> friendMessageHandler.handleViewFriendList(s));
        register(table, Cmd.ADD_FRIEND, ANY_STATE, friendMessageHandler::handleAddFriend);
        register(table, Cmd.DELETE_FRIEND, ANY_STATE, friendMessageHandler::handleRemoveFriend);
        register(table, Cmd.SEARCH, ANY_STATE, friendMessageHandler::handleFindPlayer);
        register(table, Cmd.PLAYER_DETAIL, ANY_STATE, fightWaitMessageHandler::handleGetFlayerDetail);
        register(table, Cmd.BANGTHANHTICH, ANY_STATE, leaderboardMessageHandler::viewLeaderboard);
        register(table, Cmd.CLAN_ICON, ANY_STATE, clanMessageHandler::getClanIcon);
        register(table, Cmd.TOP_CLAN, ANY_STATE, clanMessageHandler::getTopClan);
        register(table, Cmd.CLAN_INFO, ANY_STATE, clanMessageHandler::getInfoClan);
        register(table, Cmd.CLAN_MEMBER, ANY_STATE, clanMessageHandler::getClanMember);
        register(table, Cmd.CHARACTOR_INFO, ANY_STATE, (s, ms) -> characterMessageHandler.handleGetCharacterInfo(s));
        register(table, Cmd.CHARGE_MONEY_2, ANY_STATE, paymentMessageHandler::rechargeMoney);

        // Lobby / Room browsing / Economy / Equipment / Character management (WAITING only)
        register(table, Cmd.ROOM_LIST, WAITING_ONLY, (s, ms) -> roomMessageHandler.handleSendRoomList(s));
        register(table, Cmd.BOARD_LIST, WAITING_ONLY, roomMessageHandler::handleEnteringRoom);
        register(table, Cmd.JOIN_BOARD, WAITING_ONLY, roomMessageHandler::handleJoinBoard);
        register(table, Cmd.JOIN_ANY_BOARD, WAITING_ONLY, roomMessageHandler::handleJoinAnyBoard);
        register(table, Cmd.TRAINING_MAP, WAITING_ONLY, (s, ms) -> fightManagerMessageHandler.enterTrainingMap(s));
        register(table, Cmd.MISSISON, WAITING_ONLY, missionMessageHandler::handleGetMissions);
        register(table, Cmd.CLAN_MONEY, WAITING_ONLY, clanMessageHandler::contributeToClan);
        register(table, Cmd.SHOP_BIETDOI, WAITING_ONLY, clanMessageHandler::handlePurchaseClanItem);
        register(table, Cmd.SHOP_LINHTINH, WAITING_ONLY, shopMessageHandler::handleSpecialItemShop);
        register(table, Cmd.SHOP_EQUIP, WAITING_ONLY, (s, ms) -> shopMessageHandler.handleSendShopEquipments(s));
        register(table, Cmd.BUY_EQUIP, WAITING_ONLY, inventoryMessageHandler::handleEquipmentTransactions);
        register(table, Cmd.BUY_GUN, WAITING_ONLY, shopMessageHandler::handleBuyCharacter);
        register(table, Cmd.CHOOSE_GUN, WAITING_ONLY, characterMessageHandler::handleChoseCharacter);
        register(table, Cmd.ADD_POINT, WAITING_ONLY, characterMessageHandler::handleAddPoints);
        register(table, Cmd.IMBUE, WAITING_ONLY, inventoryMessageHandler::imbueGem);
        register(table, Cmd.VIP_EQUIP, WAITING_ONLY, inventoryMessageHandler::equipVipItems);
        register(table, Cmd.GET_MORE_DAY, WAITING_ONLY, inventoryMessageHandler::extendItemDuration);
        register(table, Cmd.CHANGE_EQUIP, WAITING_ONLY, inventoryMessageHandler::handleChangeEquipment);
        register(table, Cmd.FOMULA, WAITING_ONLY, formulaMessageHandler::handleMergeEquipments);
        register(table, Cmd.RULET, WAITING_ONLY, spinMessageHandler::handleSpinWheel);
        register(table, Cmd.LOAD_CARD, WAITING_ONLY, paymentMessageHandler::handleCardRecharge);

        // Fight items can be purchased from both lobby and waiting room
        register(table, Cmd.BUY_ITEM, WAITING_OR_WAIT_FIGHT, shopMessageHandler::handlePurchaseItem);

        // Waiting room controls (WAIT_FIGHT only)
        register(table, Cmd.KICK, WAIT_FIGHT_ONLY, fightWaitMessageHandler::handleKickPlayer);
        register(table, Cmd.READY, WAIT_FIGHT_ONLY, fightWaitMessageHandler::setReady);
        register(table, Cmd.SET_PASS, WAIT_FIGHT_ONLY, fightWaitMessageHandler::handleSetPasswordFightWait);
        register(table, Cmd.SET_MONEY, WAIT_FIGHT_ONLY, fightWaitMessageHandler::handleSetMoneyFightWait);
        register(table, Cmd.START_ARMY, WAIT_FIGHT_ONLY, (s, ms) -> fightWaitMessageHandler.handleStartGame(s));
        register(table, Cmd.SET_BOARD_NAME, WAIT_FIGHT_ONLY, fightWaitMessageHandler::handleSetFightWaitName);
        register(table, Cmd.SET_MAX_PLAYER, WAIT_FIGHT_ONLY, fightWaitMessageHandler::handleSetMaxPlayerFightWait);
        register(table, Cmd.CHOOSE_ITEM, WAIT_FIGHT_ONLY, fightWaitMessageHandler::handleChoseItemFight);
        register(table, Cmd.CHANGE_TEAM, WAIT_FIGHT_ONLY, (s, ms) -> fightWaitMessageHandler.handleChangeTeam(s));
        register(table, Cmd.MAP_SELECT, WAIT_FIGHT_ONLY, fightWaitMessageHandler::handleSelectMap);
        register(table, Cmd.FIND_PLAYER, WAIT_FIGHT_ONLY, fightWaitMessageHandler::handleFindPlayerWait);

        // Board-wide actions (WAIT_FIGHT or FIGHTING)
        register(table, Cmd.CHAT_TO_BOARD, IN_BOARD, fightWaitMessageHandler::handleChatMessage);
        register(table, Cmd.LEAVE_BOARD, IN_BOARD, (s, ms) -> roomMessageHandler.handleLeaveBoard(s));
        register(table, Cmd.GET_LUCKYGIFT, IN_BOARD, fightWaitMessageHandler::openLuckyGift);

        // Active match combat actions (FIGHTING only)
        register(table, Cmd.MOVE_ARMY, FIGHTING_ONLY, fightManagerMessageHandler::movePlayer);
        register(table, Cmd.FIRE_ARMY, FIGHTING_ONLY, fightManagerMessageHandler::handleShot);
        register(table, Cmd.SHOOT_RESULT, ANY_STATE, (s, ms) -> {
            // Server tự quyết thời điểm chuyển lượt (ShotTiming); bỏ qua để không log "not supported"
        });
        register(table, Cmd.CHECK_MAKE_HOLE, FIGHTING_ONLY, fightManagerMessageHandler::handleCheckMakeHole);
        register(table, Cmd.USE_ITEM, FIGHTING_ONLY, fightManagerMessageHandler::handleUseItem);
        register(table, Cmd.SKIP, FIGHTING_ONLY, (s, ms) -> fightManagerMessageHandler.skipTurn(s));
        register(table, Cmd.UPDATE_XY, FIGHTING_ONLY, fightManagerMessageHandler::updateCoordinates);
        register(table, Cmd.CHECK_CROSS, FIGHTING_ONLY, fightManagerMessageHandler::handleCheckCross);

        // Training mode
        register(table, Cmd.TRAINING, WAITING_OR_TRAINING, fightManagerMessageHandler::startTraining);
        register(table, Cmd.TRAININGSHOOT, TRAINING_ONLY, fightManagerMessageHandler::trainShooting);

        this.routes = Map.copyOf(table);
    }

    /**
     * Package-private constructor for unit tests supplying custom routes.
     */
    MessageRouter(AuthMessageHandler authMessageHandler, Map<Byte, RouteEntry> routes) {
        this.authMessageHandler = authMessageHandler;
        this.routes = Map.copyOf(routes);
    }

    private static void register(Map<Byte, RouteEntry> table, byte cmd, Set<UserState> allowedStates, CommandHandler handler) {
        if (table.put(cmd, new RouteEntry(handler, allowedStates)) != null) {
            throw new IllegalStateException("Duplicate route registered for command: " + cmd);
        }
    }

    public boolean isStateAllowed(Session session, byte cmd) {
        RouteEntry route = routes.get(cmd);
        return route == null || route.isStateAllowed(session);
    }

    public int getRegisteredRouteCount() {
        return routes.size();
    }

    public void onMessage(Session session, Message ms) {
        byte cmd = ms.getCommand();
        RouteEntry route = routes.get(cmd);
        if (route == null) {
            log.warn("Command {} is not supported", cmd);
            return;
        }

        if (!route.isStateAllowed(session)) {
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
            route.handler().handle(session, ms);
        } catch (IOException e) {
            long sessionId = session != null ? session.getSessionId() : -1;
            int malformedCount = session != null ? session.incrementMalformedPacketCount() : 1;
            log.warn("Malformed payload for command {} on session {} ({}/{}): {}",
                    cmd, sessionId, malformedCount, MAX_MALFORMED_PACKETS, e.getClass().getSimpleName());
            if (malformedCount >= MAX_MALFORMED_PACKETS && session != null) {
                log.warn("Session {} exceeded malformed packet threshold ({}), closing connection",
                        sessionId, MAX_MALFORMED_PACKETS);
                session.closeChannel();
            }
        } catch (Exception e) {
            log.error("Error processing command {}: {}", cmd, e.getMessage(), e);
        }
    }
}
