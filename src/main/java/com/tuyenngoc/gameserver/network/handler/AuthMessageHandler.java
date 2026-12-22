package com.tuyenngoc.gameserver.network.handler;

import com.tuyenngoc.gameserver.config.RoomConfig;
import com.tuyenngoc.gameserver.config.ServerConfig;
import com.tuyenngoc.gameserver.constant.AccountStatus;
import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.constant.GameString;
import com.tuyenngoc.gameserver.constant.UserState;
import com.tuyenngoc.gameserver.dao.AccountDAO;
import com.tuyenngoc.gameserver.dao.UserCharacterDAO;
import com.tuyenngoc.gameserver.dao.UserDAO;
import com.tuyenngoc.gameserver.dao.UserMailDAO;
import com.tuyenngoc.gameserver.dto.AccountDTO;
import com.tuyenngoc.gameserver.dto.UserCharacterDTO;
import com.tuyenngoc.gameserver.dto.UserDTO;
import com.tuyenngoc.gameserver.dto.UserMailDTO;
import com.tuyenngoc.gameserver.entity.Character;
import com.tuyenngoc.gameserver.entity.EquipmentChest;
import com.tuyenngoc.gameserver.entity.FightItem;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.Session;
import com.tuyenngoc.gameserver.server.*;
import com.tuyenngoc.gameserver.service.LoginRateLimiterService;
import com.tuyenngoc.gameserver.service.UserPersistenceService;
import com.tuyenngoc.gameserver.util.RandomUtil;
import com.tuyenngoc.gameserver.util.Utils;
import lombok.extern.slf4j.Slf4j;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

@Slf4j
public class AuthMessageHandler extends BaseMessageHandler {
    private final LoginRateLimiterService loginRateLimiterService;

    private final UserDAO userDAO;
    private final AccountDAO accountDAO;
    private final UserCharacterDAO userCharacterDAO;
    private final UserMailDAO userMailDAO;

    private final ServerConfig serverConfig;
    private final ServerManager serverManager;
    private final HikariCPManager hikariCPManager;
    private final UserPersistenceService userPersistenceService;

    public AuthMessageHandler(LoginRateLimiterService loginRateLimiterService,
                              UserDAO userDAO,
                              AccountDAO accountDAO,
                              UserCharacterDAO userCharacterDAO,
                              ServerConfig serverConfig,
                              ServerManager serverManager,
                              HikariCPManager hikariCPManager,
                              UserPersistenceService userPersistenceService) {
        this(loginRateLimiterService, userDAO, accountDAO, userCharacterDAO, null,
                serverConfig, serverManager, hikariCPManager, userPersistenceService);
    }

    public AuthMessageHandler(LoginRateLimiterService loginRateLimiterService,
                              UserDAO userDAO,
                              AccountDAO accountDAO,
                              UserCharacterDAO userCharacterDAO,
                              UserMailDAO userMailDAO,
                              ServerConfig serverConfig,
                              ServerManager serverManager,
                              HikariCPManager hikariCPManager,
                              UserPersistenceService userPersistenceService) {
        super();
        this.loginRateLimiterService = loginRateLimiterService;
        this.userDAO = userDAO;
        this.accountDAO = accountDAO;
        this.userCharacterDAO = userCharacterDAO;
        this.userMailDAO = userMailDAO;
        this.serverConfig = serverConfig;
        this.serverManager = serverManager;
        this.hikariCPManager = hikariCPManager;
        this.userPersistenceService = userPersistenceService;
    }

    public void handleLogout(Session session) {
        session.closeChannel();
    }

    public void handleUserLogoutCleanup(Session session) {
        User user = us(session);
        if (user == null) {
            return;
        }
        try {
            if (user.getState() == UserState.FIGHTING || user.getState() == UserState.WAIT_FIGHT) {
                var fightWait = user.getFightWait();
                if (fightWait != null) {
                    Future<?> leaveFuture = fightWait.leaveTeam(user.getUserId());
                    if (leaveFuture != null) {
                        try {
                            // Đợi fightLoop hoàn tất leaveGame (trừ cup/tách user) ngoài lock FightWait trước khi lưu DB
                            leaveFuture.get(3, TimeUnit.SECONDS);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        } catch (Exception e) {
                            log.warn("Timed out or failed waiting for fight leaveGame on logout for user {}: {}",
                                    user.getUserId(), e.getMessage());
                        }
                    }
                }
            }

            boolean success = userPersistenceService.saveUser(user);
            user.setLogged(false);

            if (success) {
                // Lưu thời gian đăng xuất gần nhất
                loginRateLimiterService.saveLogoutTime(user.getUsername());
                log.debug("User data saved successfully on logout for user: {}", user.getUserId());
            } else {
                log.error("Failed to save user data on logout for user: {}", user.getUserId());
            }
        } finally {
            // Chỉ giải phóng quyền sở hữu userId sau khi đã lưu DB xong
            serverManager.releaseUser(user.getUserId(), session.getSessionId());
        }
    }

    public void sendMessageLoginFail(Session session, String message) {
        try {
            Message ms = new Message(Cmd.LOGIN_FAIL);
            DataOutputStream ds = ms.writer();
            ds.writeUTF(message);
            ds.flush();
            sendMessage(session, ms);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public void handleLogin(Session session, Message ms) throws IOException {
        if (us(session) != null && us(session).isLogged()) {
            return;
        }

        if (serverManager.isMaintenanceMode()) {
            sendMessageLoginFail(session, GameString.MAINTENANCE_MODE);
            return;
        }

        if (serverManager.getUserCount() >= serverConfig.getMaxClients()) {
            sendMessageLoginFail(session, GameString.SERVER_FULL);
            return;
        }

        DataInputStream dis = ms.reader();
        String username = dis.readUTF().trim();
        String password = dis.readUTF().trim();
        String version = dis.readUTF().trim();

        if (Utils.isAlphanumeric(username) || Utils.isAlphanumeric(password)) {
            sendMessageLoginFail(session, GameString.INVALID_ACCOUNT_PASSWORD);
            return;
        }

        // Kiểm tra cooldown đăng xuất và rate-limit đăng nhập sai theo IP/username
        String ipAddress = session.getIpAddress();
        long remainingTime = loginRateLimiterService.getLoginBlockRemainingSeconds(ipAddress, username);
        if (remainingTime > 0) {
            sendMessageLoginFail(session, GameString.createLoginCooldownMessage(remainingTime));
            return;
        }

        AccountDTO accountDTO = accountDAO.findByUsernameAndPassword(username, password);
        if (accountDTO == null) {
            boolean blocked = loginRateLimiterService.recordLoginFailure(ipAddress, username);
            sendMessageLoginFail(session, GameString.LOGIN_FAILED);
            if (blocked) {
                session.closeChannel();
            }
            return;
        }
        loginRateLimiterService.clearLoginFailures(ipAddress, username);
        if (accountDTO.getStatus().equals(AccountStatus.LOCKED)) {
            sendMessageLoginFail(session, GameString.ACCOUNT_LOCKED);
            return;
        }
        if (!accountDTO.getStatus().equals(AccountStatus.ACTIVE)) {
            sendMessageLoginFail(session, GameString.ACCOUNT_INACTIVE);
            return;
        }

        // Tạo người dùng mới
        User user = new User(session, messageSender);
        user.setAccountId(accountDTO.getAccountId());

        // Đặt người dùng vào session
        session.setUser(user);
        session.setVersion(version);

        UserDTO userDTO = userDAO.findByAccountId(us(session).getAccountId());
        if (userDTO == null) {
            // Tạo mới người dùng và nhân vật mặc định
            boolean success = hikariCPManager.transaction(connection -> {
                int userId = userDAO.create(connection, us(session).getAccountId(), 1000, 0);
                long activeUserCharacterId = userCharacterDAO.create(connection, userId, CharacterManager.CHARACTERS.get(0).getId());
                userCharacterDAO.create(connection, userId, CharacterManager.CHARACTERS.get(1).getId());
                userCharacterDAO.create(connection, userId, CharacterManager.CHARACTERS.get(2).getId());
                userDAO.updateActiveUserCharacterId(connection, userId, activeUserCharacterId);
            });

            // Thử đọc lại kể cả khi transaction fail (trường hợp 2 kết nối cùng tạo lần đầu đụng UNIQUE account_id)
            userDTO = userDAO.findByAccountId(us(session).getAccountId());
            if (userDTO == null) {
                if (!success) {
                    log.error("Failed to initialize new user for accountId={}", us(session).getAccountId());
                }
                sendMessageLoginFail(session, GameString.LOGIN_FAILED);
                return;
            }
        }

        // Giành quyền sở hữu userId một cách atomic (chặn double-login & reconnect trước khi phiên cũ lưu DB xong)
        int claimedUserId = userDTO.getUserId();
        Long existingSessionId = serverManager.tryClaimUser(claimedUserId, session.getSessionId());
        if (existingSessionId != null) {
            Session existingSession = serverManager.getSessionById(existingSessionId);
            if (existingSession != null && existingSession.getUser() != null) {
                messageSender.sendMoneyErrorMessage(existingSession.getUser(), GameString.ACCOUNT_OTHER_LOGIN);
                existingSession.closeChannel();
            }

            sendMessageLoginFail(session, GameString.LOGIN_ANOTHER_DEVICE);
            return;
        }

        boolean loginCompleted = false;
        try {
            // Bản đọc trước khi giành quyền có thể đã cũ: phiên trước có thể vừa lưu DB và nhả userId.
            // Phải đọc lại ở đây, nếu không lần lưu sau sẽ ghi đè mất dữ liệu phiên đó vừa lưu.
            userDTO = userDAO.findByAccountId(us(session).getAccountId());
            if (userDTO == null) {
                sendMessageLoginFail(session, GameString.LOGIN_FAILED);
                return;
            }

            //Dữ liệu tài khoản
            updateUserFromDTO(session, userDTO);

            //Dữ liệu nhân vật
            List<UserCharacterDTO> userCharacterDTOS = userCharacterDAO.findAllByUserId(us(session).getUserId());
            if (userCharacterDTOS.isEmpty()) {
                sendMessageLoginFail(session, GameString.LOGIN_FAILED);
                return;
            }
            updateUserCharacters(session, userCharacterDTOS);

            us(session).setUsername(username);
            us(session).resetDirtyState();
            us(session).setLogged(true);
            loginCompleted = true;
        } finally {
            if (!loginCompleted) {
                serverManager.releaseUser(claimedUserId, session.getSessionId());
            }
        }

        //Tặng quà hằng ngày
        if (Utils.canReceiveDailyReward(userDTO.getDailyRewardTime())) {
            //Gửi item
            byte indexItem = FightItemManager.getRandomItem();
            byte quantity = 1;
            us(session).updateFightItems(indexItem, quantity);
            messageSender.sendAdminMessage(us(session), GameString.createDailyRewardMessage(quantity, FightItemManager.FIGHT_ITEMS.get(indexItem).getName()));

            //Tặng quà tết
            if (serverConfig.isTet()) {
                int luckyXu = RandomUtil.getNonLinearRandom(1000, 50999);
                int xuUp = (luckyXu / 1000) * 1000;
                us(session).updateXu(xuUp);
                messageSender.sendAdminMessage(us(session), GameString.createDailyRewardMessage(xuUp));
            }

            //Đặt lại số lần mua nguyên liệu
            us(session).setMaterialsPurchased((byte) 0);

            //Gửi message khi login
            for (String msg : serverConfig.getMessage()) {
                messageSender.sendAdminMessage(us(session), msg);
            }

            //Cập nhật nhiệm vụ đăng nhập
            us(session).updateMission(16, 1);

            // Cập nhật thời gian nhận quà
            userDAO.setDailyRewardTime(us(session).getUserId(), LocalDateTime.now());
        }

        // Nhận thưởng Top / thư quà chưa nhận (tách khỏi điều kiện quà hằng ngày)
        claimPendingRewards(us(session));

        // Khởi tạo / làm mới nhiệm vụ hằng ngày nếu chưa có hoặc đã sang ngày mới
        us(session).ensureDailyMissionsCurrent();

        //Đánh dấu trạng thái online
        userDAO.setOnline(userDTO.getUserId(), Boolean.TRUE);

        sendLoginSuccess(session);
        sendCharacterData(session);
        sendRoomCaption(session);
        sendUndestroyableTiles(session);
        messageSender.sendServerInfo(us(session), serverConfig.getMessageLogin(), false);
    }

    void claimPendingRewards(User user) {
        if (user == null || userMailDAO == null) {
            return;
        }
        List<UserMailDTO> unclaimedMails = userMailDAO.findUnclaimedByUserId(user.getUserId());
        for (UserMailDTO mail : unclaimedMails) {
            int amount = UserMailDAO.parseRewardAmount(mail.getRewardValue());
            // Thư lỗi được giữ ở trạng thái chưa nhận để admin sửa dữ liệu, lần đăng nhập sau sẽ nhận được
            if (amount <= 0) {
                log.warn("Skipped mail {} of user {}: invalid reward_value '{}'",
                        mail.getUserMailId(), user.getUserId(), mail.getRewardValue());
                continue;
            }
            String rewardType = mail.getRewardType();
            boolean isXu = UserMailDAO.REWARD_TYPE_XU.equalsIgnoreCase(rewardType);
            boolean isLuong = UserMailDAO.REWARD_TYPE_LUONG.equalsIgnoreCase(rewardType);
            boolean isXp = UserMailDAO.REWARD_TYPE_XP.equalsIgnoreCase(rewardType);
            if (!isXu && !isLuong && !isXp) {
                log.warn("Skipped mail {} of user {}: unsupported reward_type '{}'",
                        mail.getUserMailId(), user.getUserId(), rewardType);
                continue;
            }
            if (isXp && (user.getXps() == null || user.getLevels() == null || user.getPoints() == null)) {
                log.warn("Skipped mail {} of user {}: character data is not loaded for XP reward",
                        mail.getUserMailId(), user.getUserId());
                continue;
            }

            if (claimMailAtomically(user, mail.getUserMailId(), rewardType, amount)) {
                String msg = (mail.getContent() != null && !mail.getContent().isBlank())
                        ? mail.getContent()
                        : (isXu ? GameString.createDailyTopRewardMessage(amount) : mail.getTitle());
                if (messageSender != null && msg != null && !msg.isBlank()) {
                    messageSender.sendAdminMessage(user, msg);
                }
            }
        }
    }

    private boolean claimMailAtomically(User user, long mailId, String rewardType, int amount) {
        if (hikariCPManager != null && userPersistenceService != null) {
            synchronized (user) {
                int prevXu = user.getXu();
                int prevLuong = user.getLuong();
                byte activeCharId = user.getActiveCharacterId();
                int[] xps = user.getXps();
                int[] levels = user.getLevels();
                int[] points = user.getPoints();
                int prevXp = xps != null ? xps[activeCharId] : 0;
                int prevLevel = levels != null ? levels[activeCharId] : 0;
                int prevPoint = points != null ? points[activeCharId] : 0;

                applyReward(user, rewardType, amount);

                long versionBeforeSave = user.getMutationVersion();
                boolean[] claimedFlag = {false};
                boolean txOk = hikariCPManager.transaction(connection -> {
                    if (!userMailDAO.markClaimed(connection, mailId)) {
                        return;
                    }
                    userPersistenceService.saveUser(connection, user);
                    claimedFlag[0] = true;
                });
                if (txOk && claimedFlag[0]) {
                    user.markSaved(versionBeforeSave);
                    return true;
                }
                user.setXu(prevXu);
                user.setLuong(prevLuong);
                if (xps != null) {
                    xps[activeCharId] = prevXp;
                }
                if (levels != null) {
                    levels[activeCharId] = prevLevel;
                }
                if (points != null) {
                    points[activeCharId] = prevPoint;
                }
                return false;
            }
        }
        if (!userMailDAO.markClaimed(mailId)) {
            return false;
        }
        applyReward(user, rewardType, amount);
        return true;
    }

    private void applyReward(User user, String rewardType, int amount) {
        if (UserMailDAO.REWARD_TYPE_XU.equalsIgnoreCase(rewardType)) {
            user.updateXu(amount);
        } else if (UserMailDAO.REWARD_TYPE_LUONG.equalsIgnoreCase(rewardType)) {
            user.updateLuong(amount);
        } else if (UserMailDAO.REWARD_TYPE_XP.equalsIgnoreCase(rewardType)) {
            user.updateXp(amount);
        }
    }

    private void updateUserFromDTO(Session session, UserDTO userDTO) {
        User user = us(session);
        user.setUserId(userDTO.getUserId());
        user.setXu(userDTO.getXu());
        user.setLuong(userDTO.getLuong());
        user.setCup(userDTO.getCup());
        user.setEventPoint(userDTO.getEventPoint());
        user.setClanId(userDTO.getClanId());
        user.setActiveCharacterId(userDTO.getActiveCharacterId());
        user.setFriends(userDTO.getFriends());
        user.setMission(userDTO.getMission());
        user.setMissionLevel(userDTO.getMissionLevel());
        user.setDailyMissionState(userDTO.getDailyMissionState());
        user.setSpecialItemChest(userDTO.getSpecialItemChest());
        user.setEquipmentChest(userDTO.getEquipmentChest());
        user.setFightItems(userDTO.getItems());
        user.setXpX2Time(userDTO.getXpX2Time());
        user.setMaterialsPurchased(userDTO.getMaterialsPurchased());
        user.setEquipmentPurchased(userDTO.getEquipmentPurchased());
        user.setChestLocked(userDTO.isChestLocked());
        user.setInvitationLocked(userDTO.isInvitationLocked());
    }

    private void updateUserCharacters(Session session, List<UserCharacterDTO> userCharacterDTOS) {
        User user = us(session);
        int totalCharacter = CharacterManager.CHARACTERS.size();

        user.setUserCharacterIds(new long[totalCharacter]);
        user.setOwnedCharacters(new boolean[totalCharacter]);
        user.setLevels(new int[totalCharacter]);
        user.setXps(new int[totalCharacter]);
        user.setPoints(new int[totalCharacter]);
        user.setAddedPoints(new short[totalCharacter][5]);
        user.setCharacterEquips(new EquipmentChest[totalCharacter][6]);
        user.setEquipData(new int[totalCharacter][6]);

        for (UserCharacterDTO userCharacterDTO : userCharacterDTOS) {
            byte characterId = userCharacterDTO.getCharacterId();
            user.getUserCharacterIds()[characterId] = userCharacterDTO.getUserCharacterId();
            user.getOwnedCharacters()[characterId] = true;
            user.getLevels()[characterId] = userCharacterDTO.getLevel();
            user.getXps()[characterId] = userCharacterDTO.getXp();
            user.getPoints()[characterId] = userCharacterDTO.getPoints();
            user.getAddedPoints()[characterId] = userCharacterDTO.getAdditionalPoints();
            user.getEquipData()[characterId] = new int[]{-1, -1, -1, -1, -1, -1};

            int[] data = userCharacterDTO.getData();
            for (int j = 0; j < data.length; j++) {
                EquipmentChest equip = user.getEquipmentByKey(data[j]);
                if (equip == null) {
                    continue;
                }
                if (equip.isExpired()) {
                    equip.setInUse(false);
                } else {
                    user.getCharacterEquips()[characterId][j] = equip;
                    user.getEquipData()[characterId][j] = equip.getKey();
                }
            }
        }
    }

    public void sendLoginSuccess(Session session) throws IOException {
        User user = us(session);
        Message ms = new Message(Cmd.LOGIN_SUCESS);
        DataOutputStream ds = ms.writer();
        ds.writeInt(user.getUserId());
        ds.writeInt(user.getXu());
        ds.writeInt(user.getLuong());
        ds.writeByte(user.getActiveCharacterId());
        ds.writeShort(user.getClanId());
        ds.writeByte(0);//clan rights

        for (int i = 0; i < 10; i++) {
            EquipmentChest equip = user.getCharacterEquips()[i][5];
            if (equip != null) {
                ds.writeBoolean(true);
                for (short s : equip.getEquipment().getDisguiseEquippedIndexes()) {
                    ds.writeShort(s);
                }
            } else {
                ds.writeBoolean(false);
            }

            for (int j = 0; j < 5; j++) {
                if (user.getCharacterEquips()[i][j] != null) {
                    ds.writeShort(user.getCharacterEquips()[i][j].getEquipment().getEquipIndex());
                } else if (EquipmentManager.equipDefault[i][j] != null) {
                    ds.writeShort(EquipmentManager.equipDefault[i][j].getEquipIndex());
                } else {
                    ds.writeShort(-1);
                }
            }
        }

        for (int i = 0; i < FightItemManager.FIGHT_ITEMS.size(); i++) {
            ds.writeByte(user.getFightItems()[i]);
            FightItem fightItem = FightItemManager.FIGHT_ITEMS.get(i);
            ds.writeInt(fightItem.getBuyXu());
            ds.writeInt(fightItem.getBuyLuong());
        }

        for (int i = 0; i < 10; i++) {
            if (i > 2) {
                ds.writeByte(user.getOwnedCharacters()[i] ? 1 : 0);
                Character character = CharacterManager.CHARACTERS.get(i);
                ds.writeShort(character.getPriceXu() / 1000);
                ds.writeShort(character.getPriceLuong());
            }
        }

        ds.writeUTF(serverConfig.getAddInfo());
        ds.writeUTF(serverConfig.getAddInfoUrl());
        ds.writeUTF(serverConfig.getRegTeamUrl());
        ds.flush();
        sendMessage(session, ms);
    }

    public void sendCharacterData(Session session) throws IOException {
        List<Character> characterEntries = CharacterManager.CHARACTERS;
        int characterCount = characterEntries.size();
        Message ms = new Message(Cmd.SKIP_2);
        DataOutputStream ds = ms.writer();
        ds.writeByte(characterCount);
        for (Character character : characterEntries) {
            ds.writeByte(character.getWindResistance());
        }
        ds.writeByte(characterCount);
        for (Character character : characterEntries) {
            ds.writeShort(character.getMinAngle());
        }
        ds.writeByte(characterCount);
        for (Character character : characterEntries) {
            ds.writeByte(character.getBulletDamage());
        }
        ds.writeByte(characterCount);
        for (Character character : characterEntries) {
            ds.writeByte(character.getBulletCount());
        }
        ds.writeByte(RoomManager.MAX_ELEMENT_FIGHT);
        ds.writeByte(RoomManager.BOSS_ROOM_MAP_ID.length);
        for (byte mapId : RoomManager.BOSS_ROOM_MAP_ID) {
            ds.writeByte(mapId);
        }
        for (byte bossId : RoomManager.BOSS_ROOM_BOSS_ID) {
            ds.writeByte(bossId);
        }
        ds.writeByte(RoomManager.NUM_PLAYER_PER_ROOM);
        ds.flush();
        sendMessage(session, ms);
    }

    private void sendRoomCaption(Session session) throws IOException {
        RoomConfig[] configs = RoomManager.ROOM_CONFIGS;

        Message ms = new Message(Cmd.ROOM_CAPTION);
        DataOutputStream ds = ms.writer();
        ds.writeByte(configs.length);
        for (RoomConfig config : configs) {
            ds.writeUTF(config.getNameVi());
            ds.writeUTF(config.getNameEn());
        }
        ds.flush();
        sendMessage(session, ms);
    }

    public void sendUndestroyableTiles(Session session) throws IOException {
        Message ms = new Message(Cmd.UNDESTROYTILE);
        DataOutputStream ds = ms.writer();
        ds.writeShort(MapManager.UNDESTROYABLE_BRICK_IDS.size());
        for (int brickId : MapManager.UNDESTROYABLE_BRICK_IDS) {
            ds.writeShort(brickId);
        }
        ds.flush();
        sendMessage(session, ms);
    }

    public void handleSendAgentAndProviders(Session session) throws IOException {
        String agent = session.getAgent();
        if (agent == null || agent.isEmpty()) {
            return;
        }
        byte provider = session.getProvider();
        if (provider == -1) {
            return;
        }

        Message ms = new Message(Cmd.GET_AGENT_PROVIDER);
        DataOutputStream ds = ms.writer();
        ds.writeUTF(agent);
        ds.writeByte(provider);
        ds.flush();
        sendMessage(session, ms);
    }

    public void ping(Session session, Message ms) throws IOException {
        DataInputStream dis = ms.reader();
        int pingId = dis.readInt();

        Message response = new Message(Cmd.PING);
        DataOutputStream ds = response.writer();
        ds.writeInt(pingId);
        ds.flush();
        sendMessage(session, response);
    }

    public void getProvider(Session session, Message ms) throws IOException {
        byte provider = ms.reader().readByte();
        session.setProvider(provider);
    }

    public void getVersionCode(Session session, Message ms) throws IOException {
        String platform = ms.reader().readUTF();
        session.setPlatform(platform);
    }

    public void handleRegister(Session session, Message ms) {
        sendMessageLoginFail(session, GameString.REGISTRATION_REQUIRED);
    }

    public void handleChangePassword(Session session, Message ms) throws IOException {
        DataInputStream dis = ms.reader();

        String oldPass = dis.readUTF().trim();
        String newPass = dis.readUTF().trim();

        if (Utils.isAlphanumeric(oldPass) || Utils.isAlphanumeric(newPass)) {
            messageSender.sendServerMessage(us(session), GameString.PASSWORD_INVALID_CHARACTER);
            return;
        }

        if (!accountDAO.existsByAccountIdAndPassword(us(session).getAccountId(), oldPass)) {
            messageSender.sendServerMessage(us(session), GameString.PASSWORD_INCORRECT_OLD);
            return;
        }

        accountDAO.changePassword(us(session).getAccountId(), newPass);
        messageSender.sendServerMessage(us(session), GameString.PASSWORD_CHANGE_SUCCESS);
    }

    public void getAgent(Session session, Message ms) throws IOException {
        DataInputStream dis = ms.reader();
        String agent = dis.readUTF();
        if (agent.isEmpty()) {
            return;
        }
        session.setAgent(agent);
    }
}
