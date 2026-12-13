package com.teamobi.mobiarmy2.fight;

import com.teamobi.mobiarmy2.constant.Cmd;
import com.teamobi.mobiarmy2.constant.DailyMissionType;
import com.teamobi.mobiarmy2.constant.GameConstants;
import com.teamobi.mobiarmy2.constant.GameString;
import com.teamobi.mobiarmy2.constant.MatchResult;
import com.teamobi.mobiarmy2.constant.UserState;
import com.teamobi.mobiarmy2.entity.Equipment;
import com.teamobi.mobiarmy2.entity.SpecialItemChest;
import com.teamobi.mobiarmy2.entity.User;
import com.teamobi.mobiarmy2.fight.aim.AimRequest;
import com.teamobi.mobiarmy2.fight.aim.AimSolver;
import com.teamobi.mobiarmy2.fight.aim.BulletProfile;
import com.teamobi.mobiarmy2.fight.aim.ShotSolution;
import com.teamobi.mobiarmy2.fight.aim.TerrainCollider;
import com.teamobi.mobiarmy2.fight.boss.*;
import com.teamobi.mobiarmy2.fight.bot.BotBrain;
import com.teamobi.mobiarmy2.network.Message;
import com.teamobi.mobiarmy2.network.MessageSender;
import com.teamobi.mobiarmy2.server.ClanItemManager;
import com.teamobi.mobiarmy2.server.FightItemManager;
import com.teamobi.mobiarmy2.server.SpecialItemManager;
import com.teamobi.mobiarmy2.service.ClanService;
import com.teamobi.mobiarmy2.util.MapTileExporter;
import com.teamobi.mobiarmy2.util.RandomUtil;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.*;
import java.util.function.Predicate;

@Slf4j
public class FightManager implements IFightManager {
    private static final int MAX_ELEMENT_FIGHT = 100;
    private static final int MAX_USER_FIGHT = 8;
    private static final int MAX_PLAY_TIME = 30;
    public static final byte ICE_FORTRESS_MAP_ID = 40;
    public static final int ICE_FORTRESS_MAX_WAVES = 3;
    public static final byte CURSED_ISLAND_MAP_ID = 41;
    public static final int CURSED_ISLAND_SUMMON_INTERVAL = 4;
    public static final int CURSED_ISLAND_MAX_ALIVE_BOSSES = 6;
    public static final byte NUCLEAR_CORE_MAP_ID = 42;
    public static final int NUCLEAR_CORE_ENERGY_LEAK_INTERVAL = 4;
    public static final int NUCLEAR_CORE_ENERGY_LEAK_ANGRY = 20;
    public static final byte VOLCANIC_CORE_MAP_ID = 43;
    public static final int VOLCANIC_POISON_INTERVAL = 4;
    public static final short VOLCANIC_HIGH_GROUND_MAX_Y = 220;
    public static final int VOLCANIC_HIGH_GROUND_BONUS_ANGRY = 10;
    public static final double BOSS_HP_SCALE_DIVISOR = 100.0;
    public static final double BOSS_HP_MAX_MULTIPLIER = 12.0;
    private static final byte[][] BOSS_COUNTS = {
            {4, 6, 6, 8, 8, 8, 10, 10},
            {4, 6, 6, 6, 8, 8, 10, 10},
            {4, 6, 6, 8, 8, 8, 10, 10},
            {2, 2, 3, 3, 4, 4, 5, 5},
            {4, 5, 5, 6, 6, 7, 7, 8},
            {4, 5, 5, 6, 8, 8, 9, 9},
            null,
            {4, 5, 5, 6, 8, 8, 9, 9},
            {4, 5, 5, 6, 8, 8, 9, 9},
            {4, 5, 5, 6, 8, 8, 9, 9},
    };

    // Danh sách id boss không có lượt chơi
    private static final Set<Byte> INVALID_CHARACTER_IDS = new HashSet<>(
            Set.of((byte) 18, (byte) 19, (byte) 20, (byte) 21, (byte) 23, (byte) 24));
    private static final Set<Byte> UNAUTHORIZED_ITEMS = Set.of((byte) 9, (byte) 27, (byte) 28, (byte) 30, (byte) 31);
    public static final int MAX_SKIP_TURNS = 2;
    public static final int MAX_INACTIVE_TURNS = 2;
    public static final int MAX_NO_DAMAGE_TURNS = 10;
    public static final int MAX_PVP_TURNS = 40;
    public static final int POISON_DAMAGE_PER_TURN = 150;
    public static final long MIN_VALID_MATCH_DURATION_MS = 5_000L;
    public static final long MIN_GIFT_BOX_DURATION_MS = 60_000L;
    public static final int MIN_GIFT_BOX_SHOTS_PER_TEAM = 2;
    public static final int MAX_GIFT_BOXES_PER_MATCH = 2;
    public static final int GIFT_BOX_MIN_TURN = 3;
    public static final int GIFT_BOX_SPAWN_COOLDOWN_TURNS = 3;
    public static final int GIFT_BOX_SPAWN_CHANCE_PERCENT = 25;
    private static final int GIFT_BOX_SPAWN_MAX_ATTEMPTS = 24;
    private static final int GIFT_BOX_MIN_MAP_SIZE = 160;

    private final FightWait fightWait;

    @Getter
    private final FightMapManager fightMapManager;
    private final BulletManager bulletManager;
    private final ScheduledExecutorService fightLoop;
    private final TurnTimer turnTimer;
    private final List<Boss> pendingBosses = new ArrayList<>();
    private final ClanService clanService;
    private final MessageSender messageSender;

    @Getter
    private Player[] players;
    @Getter
    private int totalPlayers;
    @Getter
    private int turnCount;
    private boolean isBossTurn;
    private int playerTurn = -1;
    private int bossTurn = -1;
    @Getter
    private byte windX;
    @Getter
    private byte windY;
    private long startTime;
    private int nextBossId = -10;

    // userId → số hố server đã ghi nhận ở lần ack gần nhất cho client đó
    private final Map<Integer, Integer> holeAckIndex = new HashMap<>();

    private boolean initialAfkDraw = false;
    private boolean hasActionInTurn = false;
    private boolean turnSkipped = false;
    private int noDamageTurns = 0;
    private int blueShotCount = 0;
    private int redShotCount = 0;
    private int giftBoxSpawnedCount = 0;
    private int lastGiftBoxSpawnTurn = 0;
    @Getter
    private int bossWave = 1;
    @Getter
    private double bossHpMultiplier = 1.0;
    private final int[] previousPlayerHp = new int[MAX_USER_FIGHT];
    @Getter
    private FightPhase phase = FightPhase.NOT_STARTED;
    private MatchStartSnapshot currentMatch;

    public FightManager(FightWait fightWait, ClanService clanService, MessageSender messageSender) {
        this(fightWait, clanService, messageSender, FightLoopExecutor.next());
    }

    FightManager(FightWait fightWait, ClanService clanService, MessageSender messageSender,
                 ScheduledExecutorService fightLoop) {
        this.fightWait = fightWait;
        this.clanService = clanService;
        this.messageSender = messageSender;
        this.fightLoop = fightLoop;
        this.turnTimer = new TurnTimer(fightLoop);
        this.players = new Player[MAX_ELEMENT_FIGHT];
        this.fightMapManager = new FightMapManager();
        this.bulletManager = new BulletManager(this, fightMapManager);
    }

    /**
     * Khởi tạo và bắt đầu một ván chơi mới.
     */
    @Override
    public void startGame() {
        startGame(fightWait.createMatchStartSnapshot(0L));
    }

    /**
     * Khởi tạo và bắt đầu một ván chơi mới từ ảnh chụp bất biến {@link MatchStartSnapshot} do {@link FightWait} cấp.
     */
    @Override
    public void startGame(MatchStartSnapshot snapshot) {
        if (snapshot == null) {
            return;
        }
        fightLoop.submit(wrap(() -> {
            if (phase != FightPhase.NOT_STARTED) {
                return;
            }
            this.currentMatch = snapshot;

            // Tính toán điểm đồng đội
            int totalTeamPointsBlue = 0;
            int totalTeamPointsRed = 0;
            boolean bossRoom = snapshot.isBossRoom();
            byte numPlayers = snapshot.numPlayers();

            // Cache danh sách item clan theo clanId để tránh query DB lặp lại nhiều lần
            Map<Short, boolean[]> clanItemsCache = new HashMap<>();
            boolean[] emptyClanItems = new boolean[ClanItemManager.getClanItemArraySize()];

            for (byte i = 0; i < MAX_USER_FIGHT; i++) {
                User user = snapshot.userAt(i);
                if (user == null) {
                    continue;
                }

                // Lấy danh sách items của clan
                boolean[] clanItems = user.hasClan()
                        ? clanItemsCache.computeIfAbsent(user.getClanId(), clanService::getClanItems)
                        : emptyClanItems;

                byte teamPointsPercentBonus = 0; // Phần trăm bonus điểm đồng đội từ clan items, nếu có
                if (clanItems.length > 2 && clanItems[2]) {
                    teamPointsPercentBonus += 5;
                }
                if (clanItems.length > 9 && clanItems[9]) {
                    teamPointsPercentBonus += 10;
                }

                if (bossRoom) {
                    if (numPlayers > 1) {
                        totalTeamPointsBlue += user.calculateTeamPoints(teamPointsPercentBonus);
                    }
                } else {
                    if (i % 2 == 0) {
                        if (numPlayers > 3) {
                            totalTeamPointsBlue += user.calculateTeamPoints(teamPointsPercentBonus);
                        }
                    } else {
                        if (numPlayers > 3) {
                            totalTeamPointsRed += user.calculateTeamPoints(teamPointsPercentBonus);
                        }
                    }
                }
            }

            short teamPointsBlue = (short) (totalTeamPointsBlue / 200);
            short teamPointsRed = (short) (totalTeamPointsRed / 200);

            log.info("Team points - Blue: {}, Red: {}", teamPointsBlue, teamPointsRed);

            // Tải dữ liệu bản đồ
            fightMapManager.loadMapId(snapshot.mapId());

            // Tải dữ liệu vị trí
            List<short[]> randomPositions = fightMapManager.getRandomPlayerPositions(MAX_USER_FIGHT);

            for (byte i = 0; i < MAX_USER_FIGHT; i++) {
                User user = snapshot.userAt(i);
                if (user == null) {
                    continue;
                }

                // Lấy ra vị trí
                short x = randomPositions.get(i)[0];
                short y = randomPositions.get(i)[1];

                // Lấy điểm đồng đội
                short teamPoints;
                boolean isTeamBlue = false;
                if (bossRoom || i % 2 == 0) {
                    teamPoints = teamPointsBlue;
                    isTeamBlue = true;
                } else {
                    teamPoints = teamPointsRed;
                }

                // Lấy ra chỉ số
                int[] abilities = user.calculateCharacterAbilities(teamPoints);

                // Lấy danh sách items của clan (từ cache đã tải ở vòng lặp trên)
                boolean[] clanItems = user.hasClan()
                        ? clanItemsCache.getOrDefault(user.getClanId(), emptyClanItems)
                        : emptyClanItems;

                // Xóa túi đựng item nếu sử dụng
                byte[] items = snapshot.itemsAt(i);
                deductUsedBagItems(user, items);

                // Trừ xu cược
                user.updateXu(-snapshot.money());

                // Cập nhật trạng thái người chơi
                user.setState(UserState.FIGHTING);

                players[i] = new Player(this, user, i, isTeamBlue, x, y, items, abilities, clanItems);
                log.info("Player [{}]: Hp={}/{}, DamePt={}, Def={}, Luck={}", user.getUsername(), players[i].getHp(),
                        players[i].getMaxHp(), players[i].getDamagePercent(), players[i].getDefense(),
                        players[i].getLuck());
            }

            // Cập nhật trang thái game
            startTime = System.currentTimeMillis();
            totalPlayers = MAX_USER_FIGHT;

            if (snapshot.money() > 0) {
                updateMoneyPlayers(-snapshot.money());
            }

            for (int i = 0; i < MAX_USER_FIGHT; i++) {
                Player player = players[i];
                if (player == null || player.getUser() == null) {
                    continue;
                }
                sendFightInfo(player, (player.isTeamBlue() ? teamPointsBlue : teamPointsRed));
            }

            // Client chỉ xóa MM.vHoleInfo khi nhận ack (-92 action 1), kể cả khi sang trận mới
            holeAckIndex.clear();
            sendHoleAck(null);

            // Tạo boss nếu là chế độ đấu trùm
            if (bossRoom) {
                initMapBosses();
            }

            // Bắt đầu lượt chơi đầu tiên
            advanceTurn();
        }));
    }

    @Override
    public void abortGame() {
        fightLoop.submit(wrap(this::refreshFightManager));
    }

    public Future<?> leaveGame(int userId) {
        return fightLoop.submit(wrap(() -> {
            if (!phase.isInMatch()) {
                return;
            }
            int index = getPlayerIndexByUserId(userId);
            if (index == -1) {
                return;
            }

            // Cập nhật thông tin người chơi
            Player player = players[index];
            player.die();
            player.getUser().updateCup(-5);
            player.setUser(null);

            // Gửi thẳng gói chat để không phụ thuộc danh sách phòng (người chơi có thể đã rời FightWait trước)
            sendChatToBoard(userId, GameString.ESCAPED_GAME);

            // Chuyển lượt ngay nếu người thoát đang giữ lượt (chưa bắn), hoặc phe của họ vừa hết người
            // Đang ở SHOT_IN_FLIGHT thì để hẹn giờ chờ đạn kết thúc lượt, tránh cắt ngang animation.
            // Không gửi NEXT_TURN khi người thoát không giữ lượt (client đã xử lý SOMEONE_LEAVEBOARD và giữ nguyên timer/lượt hiện tại).
            if (phase != FightPhase.SHOT_IN_FLIGHT
                    && ((index == getCurrentTurn() && phase == FightPhase.PLAYER_ACTION) || getMatchResult() != null)) {
                if (index == getCurrentTurn() && phase == FightPhase.PLAYER_ACTION) {
                    hasActionInTurn = true;
                }
                doNextTurn();
            }
        }));
    }

    public void handlePlayerShoot(int userId, byte bullId, short x, short y, short angle, byte force, byte force2,
                                  byte numShoot) {
        fightLoop.submit(wrap(() -> {
            Player player = acceptTurnCommand(userId, FightPhase.PLAYER_ACTION);
            if (player == null) {
                return;
            }

            // Chặn sớm bullId không khớp nhân vật/item trước khi chuyển pha hay broadcast FIRE_ARMY rỗng
            if (!BulletFactory.isValidPlayerBullet(player, bullId)) {
                log.warn("Rejected invalid shot: userId={}, characterId={}, usedItemId={}, bullId={}",
                        userId, player.getCharacterId(), player.getUsedItemId(), bullId);
                return;
            }

            // Chuyển pha ngay để chặn gói bắn lặp (lag, bấm đúp, client gian lận)
            // trong khoảng chờ chuyển lượt sau phát bắn đầu tiên
            phase = FightPhase.SHOT_IN_FLIGHT;

            // Cập nhật vị trí người chơi
            player.updateXY(x, y);

            // Nếu tọa độ gửi kèm gói bắn khiến người chơi rơi vực chết, không bắn đạn mà chuyển lượt ngay
            if (player.isDead()) {
                player.setActedInMatch(true);
                sendMessageUpdateXY(player.getIndex());
                hasActionInTurn = true;
                doNextTurn();
                return;
            }

            // Tạo đạn bắn
            createShoot(player, bullId, angle, force, force2, numShoot);
        }));
    }

    public void handlePlayerMove(int userId, short x, short y) {
        fightLoop.submit(wrap(() -> {
            Player player = acceptTurnCommand(userId, FightPhase.PLAYER_ACTION);
            if (player == null) {
                return;
            }

            // Lưu lại vị trí ban đầu
            int preX = player.getX();
            int preY = player.getY();

            // Cập nhật vị trí mới
            player.updateXY(x, y);

            // Nếu bước đi bị chặn (tường, hết stamina, đóng băng, lệch bước x2) hoặc server đã rơi xuống đất trước client,
            // gửi Cmd.UPDATE_XY (53) kéo riêng client gửi TRƯỚC Cmd.MOVE_ARMY (21) để khi client nhận MOVE_ARMY,
            // tọa độ đã khớp và không bật cờ isMove=true gây giật ngược sau 200 frame
            if (!player.isDead() && (player.getX() != x || player.getY() != y)) {
                sendUpdateCoordinatesTo(player.getUser(), player.getIndex());
            }

            // Gửi thông báo nếu vị trí thay đổi
            if (preX != player.getX() || preY != player.getY()) {
                player.setActedInMatch(true);
                sendMessageUpdateXY(player.getIndex());
            }

            // Nếu người chơi chết trong lượt của mình (rơi vực), chuyển lượt ngay lập tức
            if (player.isDead()) {
                hasActionInTurn = true;
                doNextTurn();
            }
        }));
    }

    public void skipTurn(int userId) {
        fightLoop.submit(wrap(() -> {
            Player player = acceptTurnCommand(userId, FightPhase.PLAYER_ACTION);
            if (player == null) {
                return;
            }

            if (player.getSkippedTurns() < MAX_SKIP_TURNS) {
                player.incrementSkippedTurns();
                player.setActedInMatch(true);
                turnSkipped = true;
                doNextTurn();
            }
        }));
    }

    public void updatePlayerCoordinates(int userId, short x, short y) {
        fightLoop.submit(wrap(() -> {
            if (!phase.isInMatch()) {
                return;
            }
            int index = getPlayerIndexByUserId(userId);
            if (index == -1) {
                return;
            }
            Player player = players[index];
            if (player == null || player.getUser() == null || player.isDead()) {
                return;
            }

            // Cmd 53 (UPDATE_XY) chỉ đồng bộ rơi thẳng đứng (Y), không cho di chuyển ngang ngoài lượt
            player.updateYPosition();

            // Gửi message cập nhật tọa độ thực tế trên server để kéo client về đúng vị trí
            sendUpdateCoordinates(player.getIndex());

            // Nếu người chơi chết trong lượt của mình (rơi vực), chuyển lượt ngay lập tức
            // Đang ở SHOT_IN_FLIGHT thì để hẹn giờ chờ đạn kết thúc lượt, tránh cắt ngang animation
            if (player.isDead() && player.getIndex() == getCurrentTurn() && phase == FightPhase.PLAYER_ACTION) {
                hasActionInTurn = true;
                doNextTurn();
            }
        }));
    }

    public void useItem(int userId, byte itemIndex) {
        fightLoop.submit(wrap(() -> {
            Player player = acceptTurnCommand(userId, FightPhase.PLAYER_ACTION);
            if (player == null) {
                return;
            }

            if (player.isItemUsed() || player.isUsePow()) {
                return;
            }

            // Khi đấu boss thì cấm dùng 1 số item
            if (isBossRoom() && UNAUTHORIZED_ITEMS.contains(itemIndex)) {
                if (messageSender != null) {
                    messageSender.sendMoneyErrorMessage(player.getUser(), GameString.ITEM_UNAUTHORIZED);
                }
                return;
            }

            // Map Nghĩa trang 1 (map 38) cấm dùng item bay (itemIndex == 1)
            if (getMatchMapId() == 38 && itemIndex == 1) {
                if (messageSender != null) {
                    messageSender.sendMoneyErrorMessage(player.getUser(), GameString.ITEM_UNAUTHORIZED);
                }
                return;
            }

            if (itemIndex == 100) {// Nếu là pow thì kiểm tra angry
                if (player.getAngry() < 100) {
                    return;
                } else {
                    player.updateAngry(-100);
                    player.setUsePow(true);
                }
            } else { // Kiểm tra người chơi có mang theo item hay không
                int slot = -1;
                byte[] items = player.getItems();
                for (byte i = 0; i < items.length; i++) {
                    if (items[i] == itemIndex) {
                        slot = i;
                    }
                }
                if (slot == -1) {
                    return;
                }

                player.usedItem(slot);
                player.getUser().updateFightItems(itemIndex, (byte) -1);
                player.getUser().updateDailyMission(DailyMissionType.USE_FIGHT_ITEM, 1);
            }

            sendUseItemMessage(itemIndex, player.getIndex());
            if (player.isUpdateAngry()) {
                sendAngryUpdate(player.getIndex());
            }

            // Xử lý khi dùng item (không đặt hasActionInTurn để tránh dùng item/Pow rồi ngồi chờ hết giờ câu giờ;
            // riêng item Tự sát gọi createShoot() và item UFO gọi doNextTurn() nên tự đặt hasActionInTurn = true)
            player.setActedInMatch(true);
            handleItem(player, itemIndex);
        }));
    }

    public void addPendingBoss(Boss player) {
        pendingBosses.add(player);
    }

    private void refreshFightManager() {
        players = new Player[MAX_ELEMENT_FIGHT];
        totalPlayers = MAX_USER_FIGHT;
        turnCount = 0;
        isBossTurn = false;
        playerTurn = -1;
        bossTurn = -1;
        windX = 0;
        windY = 0;
        startTime = 0;
        nextBossId = -10;
        initialAfkDraw = false;
        hasActionInTurn = false;
        turnSkipped = false;
        noDamageTurns = 0;
        blueShotCount = 0;
        redShotCount = 0;
        giftBoxSpawnedCount = 0;
        lastGiftBoxSpawnTurn = 0;
        bossWave = 1;
        bossHpMultiplier = 1.0;
        Arrays.fill(previousPlayerHp, -1);
        phase = FightPhase.NOT_STARTED;
        currentMatch = null;
        pendingBosses.clear();
        holeAckIndex.clear();
        turnTimer.cancel();
        bulletManager.resetBullets();
        bulletManager.clearMatchState();
    }

    private boolean isBossRoom() {
        return currentMatch != null && currentMatch.isBossRoom();
    }

    private boolean isOneVsOnePvp() {
        return currentMatch != null && !currentMatch.isBossRoom() && currentMatch.numPlayers() == 2;
    }

    void processTurnInactivity() {
        if (!isBossTurn && playerTurn != -1 && players[playerTurn] != null) {
            Player p = players[playerTurn];
            if (hasActionInTurn) {
                p.setInactiveTurns((byte) 0);
            } else if (!turnSkipped && !p.isDead()) {
                p.setInactiveTurns((byte) (p.getInactiveTurns() + 1));
                log.info("Player {} inactive for {} turns", p.getIndex(), p.getInactiveTurns());
                if (p.getInactiveTurns() >= MAX_INACTIVE_TURNS) {
                    if (isOneVsOnePvp() && !p.isActedInMatch()) {
                        log.info("1v1 PvP draw: player {} was AFK from match start for {} turns",
                                p.getIndex(), p.getInactiveTurns());
                        initialAfkDraw = true;
                    } else {
                        log.info("Player {} died due to inactivity", p.getIndex());
                        p.die();
                    }
                }
            }
        }
        hasActionInTurn = false;
        turnSkipped = false;
    }

    void updateNoDamageTurns() {
        boolean anyDamageDealt = false;
        for (int i = 0; i < MAX_USER_FIGHT; i++) {
            Player player = players[i];
            int currentHp = (player == null || player.isDead()) ? 0 : player.getHp();
            if (previousPlayerHp[i] > 0 && currentHp < previousPlayerHp[i]) {
                anyDamageDealt = true;
            }
            previousPlayerHp[i] = currentHp;
        }
        if (!isBossRoom() && turnCount > 0) {
            if (anyDamageDealt) {
                noDamageTurns = 0;
            } else {
                noDamageTurns++;
            }
        }
    }

    static void deductUsedBagItems(User user, byte[] items) {
        if (user == null || items == null) {
            return;
        }
        for (int j = 4; j < items.length; j++) {
            if (items[j] >= 0) {
                user.updateFightItems((byte) (12 + j - 4), (byte) -1);
            }
        }
    }

    int getFreeGiftBoxCount() {
        return (currentMatch != null && currentMatch.numPlayers() > 2) ? 3 : 2;
    }

    boolean shouldOpenGiftBox(MatchResult result, long durationMs) {
        return result != null
                && result != MatchResult.DRAW
                && !isBossRoom()
                && turnCount > 5
                && durationMs >= MIN_GIFT_BOX_DURATION_MS
                && blueShotCount >= MIN_GIFT_BOX_SHOTS_PER_TEAM
                && redShotCount >= MIN_GIFT_BOX_SHOTS_PER_TEAM;
    }

    @Override
    public byte getMatchMapId() {
        if (currentMatch != null) {
            return currentMatch.mapId();
        }
        return fightWait != null ? fightWait.getEffectiveMapId() : -1;
    }

    private int getMatchMoney() {
        return currentMatch != null ? currentMatch.money() : 0;
    }

    private long getCurrentMatchId() {
        return currentMatch != null ? currentMatch.matchId() : 0L;
    }

    private boolean isMatchContinuous() {
        return currentMatch != null && currentMatch.continuous();
    }

    /**
     * Validates that the match is in one of the allowed phases and the given user owns the current turn.
     *
     * @return the active {@link Player} if accepted, or {@code null} if rejected.
     */
    Player acceptTurnCommand(int userId, FightPhase... allowedPhases) {
        if (!isPhaseAllowed(allowedPhases)) {
            return null;
        }
        Player player = getPlayerTurn();
        if (player == null || player.getUser() == null || player.isDead() || player.isBot()) {
            return null;
        }
        if (player.getUser().getUserId() != userId) {
            return null;
        }
        return player;
    }

    private boolean isPhaseAllowed(FightPhase... allowedPhases) {
        for (FightPhase allowed : allowedPhases) {
            if (phase == allowed) {
                return true;
            }
        }
        return false;
    }

    void broadcastToTeam(Message ms) {
        if (fightWait != null) {
            fightWait.sendToTeam(ms);
        }
    }

    private void sendChatToBoard(int userId, String message) {
        try {
            Message ms = new Message(Cmd.CHAT_TO_BOARD);
            DataOutputStream ds = ms.writer();
            ds.writeInt(userId);
            ds.writeUTF(message);
            ds.flush();
            broadcastToTeam(ms);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void sendLuckyUpdate(byte index) {
        if (fightWait == null) {
            return;
        }
        try {
            Message ms = new Message(Cmd.LUCKY);
            DataOutputStream ds = ms.writer();
            ds.writeByte(index);
            ds.flush();
            fightWait.sendToTeam(ms);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void sendPoisonUpdate(byte index) {
        try {
            Message ms = new Message(Cmd.POISON);
            DataOutputStream ds = ms.writer();
            ds.writeByte(index);
            ds.flush();
            broadcastToTeam(ms);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void sendEyeSmokeUpdate(byte type, byte index) {
        try {
            Message ms = new Message(Cmd.EYE_SMOKE);
            DataOutputStream ds = ms.writer();
            ds.writeByte(type);// 0: add, 1: remove
            ds.writeByte(index);
            ds.flush();
            broadcastToTeam(ms);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void sendFreezeUpdate(byte type, byte index) {
        try {
            Message ms = new Message(Cmd.FREEZE);
            DataOutputStream ds = ms.writer();
            ds.writeByte(type);// 0: add, 1: remove
            ds.writeByte(index);
            ds.flush();
            broadcastToTeam(ms);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void sendEndInvisible(byte whoEnd) {
        try {
            Message ms = new Message(Cmd.END_INVISIBLE);
            DataOutputStream ds = ms.writer();
            ds.writeByte(whoEnd);
            ds.flush();
            broadcastToTeam(ms);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void sendEndVampire(byte index) {
        try {
            Message ms = new Message(Cmd.VAMPIRE);
            DataOutputStream ds = ms.writer();
            ds.writeByte(index);
            ds.flush();
            broadcastToTeam(ms);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void sendHpUpdate(byte index) {
        Player player = players[index];
        player.setUpdateHP(false);
        try {
            Message ms = new Message(Cmd.UPDATE_HP);
            DataOutputStream ds = ms.writer();
            ds.writeByte(index);
            ds.writeShort(player.getHp());
            ds.writeByte(player.getPixel());
            ds.flush();
            broadcastToTeam(ms);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public void sendUpdateCoordinates(byte index) {
        if (fightWait == null) {
            return;
        }
        try {
            fightWait.sendToTeam(buildUpdateCoordinatesMessage(index));
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void sendUpdateCoordinatesTo(User user, byte index) {
        if (user == null || messageSender == null) {
            return;
        }
        try {
            messageSender.sendTo(user, buildUpdateCoordinatesMessage(index));
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private Message buildUpdateCoordinatesMessage(byte index) throws IOException {
        Player player = players[index];
        Message ms = new Message(Cmd.UPDATE_XY);
        DataOutputStream ds = ms.writer();
        ds.writeByte(index);
        ds.writeShort(player.getX());
        ds.writeShort(player.getY());
        ds.flush();
        return ms;
    }

    private void sendAngryUpdate(byte index) {
        Player player = players[index];
        player.setUpdateAngry(false);
        try {
            Message ms = new Message(Cmd.ANGRY);
            DataOutputStream ds = ms.writer();
            ds.writeByte(index);
            ds.writeByte(player.getAngry());
            ds.flush();
            broadcastToTeam(ms);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void sendMoneyUpdate(Player player, int money) {
        try {
            User user = player.getUser();
            Message ms = new Message(Cmd.BONUS_MONEY);
            DataOutputStream ds = ms.writer();
            ds.writeInt(user.getUserId());
            ds.writeInt(money);
            ds.writeInt(user.getXu());
            ds.flush();
            broadcastToTeam(ms);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void sendMssAddBosses(List<Boss> bosses) {
        try {
            Message ms = new Message(Cmd.GET_BOSS);
            DataOutputStream ds = ms.writer();
            ds.writeByte(bosses.size());
            for (Boss boss : bosses) {
                ds.writeInt(nextBossId--);
                ds.writeUTF(boss.getName());
                ds.writeInt(boss.getMaxHp());
                ds.writeByte(boss.getCharacterId());
                ds.writeShort(boss.getX());
                ds.writeShort(boss.getY());
            }
            ds.flush();
            broadcastToTeam(ms);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void sendNextTurnMessage(int turn) {
        try {
            Message ms = new Message(Cmd.NEXT_TURN);
            DataOutputStream ds = ms.writer();
            ds.writeByte(turn);
            ds.flush();
            broadcastToTeam(ms);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public void sendCapture(byte index, byte toIndex) {
        try {
            Message ms = new Message(Cmd.CAPTURE);
            DataOutputStream ds = ms.writer();
            ds.writeByte(index);
            ds.writeByte(toIndex);
            ds.flush();
            fightWait.sendToTeam(ms);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public void sendBulletHit(byte index, byte toIndex) {
        try {
            Message ms = new Message(Cmd.BIT);
            DataOutputStream ds = ms.writer();
            ds.writeByte(index);
            ds.writeByte(toIndex);
            ds.flush();
            fightWait.sendToTeam(ms);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public void sendRewardMessage(Player player, Reward reward) {
        try {
            Message ms = new Message(Cmd.GIFT);
            DataOutputStream ds = ms.writer();
            ds.writeByte(0);// index gift
            ds.writeByte(player.getIndex());// player index
            ds.writeByte(reward.getType());// gift type
            switch (reward.getType()) {
                // xu
                case 0 -> ds.writeShort(reward.getXu());

                // item fight
                case 1 -> {
                    ds.writeByte(reward.getItemIndex());
                    ds.writeByte(reward.getQuantity());
                }

                // equip
                case 2 -> {
                    Equipment equip = reward.getEquip().getEquipment();
                    ds.writeByte(equip.getCharacterId());
                    ds.writeByte(equip.getEquipType());
                    ds.writeShort(equip.getEquipIndex());
                    ds.writeUTF(equip.getName());
                }

                // xp (client đọc signed byte nên clamp về <= 127)
                case 3 -> ds.writeByte((byte) Math.min(reward.getXp(), Byte.MAX_VALUE));

                // notification (client hiển thị "+ " + text, không tự ghép tên người chơi/số lượng)
                case 4 -> {
                    SpecialItemChest specialItem = reward.getSpecialItem();
                    String username = player.getUser() != null ? player.getUser().getUsername() : "";
                    String displayText = username.isEmpty()
                            ? String.format("%dx %s", specialItem.getQuantity(), specialItem.getItem().getName())
                            : String.format("%dx %s (%s)", specialItem.getQuantity(), specialItem.getItem().getName(), username);
                    ds.writeUTF(displayText);
                }
            }
            ds.flush();
            broadcastToTeam(ms);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public void sendPlayerFlyPosition(byte index) {
        Player player = players[index];
        try {
            Message ms = new Message(Cmd.FLY);
            DataOutputStream ds = ms.writer();
            ds.writeByte(index);
            ds.writeShort(player.getX());
            ds.writeShort(player.getY());
            ds.flush();
            broadcastToTeam(ms);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public void sendGhostAttackInfo(byte index, byte toIndex) {
        try {
            Message ms = new Message(Cmd.GHOST_BIT);
            DataOutputStream ds = ms.writer();
            ds.writeByte(index);
            ds.writeByte(toIndex);
            ds.flush();
            fightWait.sendToTeam(ms);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public void sendMessageUpdateXY(int index) {
        try {
            Player player = players[index];
            Message ms = new Message(Cmd.MOVE_ARMY);
            DataOutputStream ds = ms.writer();
            ds.writeByte(index);
            ds.writeShort(player.getX());
            ds.writeShort(player.getY());
            ds.flush();
            broadcastToTeam(ms);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void sendWindUpdate() {
        try {
            Message ms = new Message(Cmd.WIND);
            DataOutputStream ds = ms.writer();
            ds.writeByte(windX);
            ds.writeByte(windY);
            ds.flush();
            broadcastToTeam(ms);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void sendUseItemMessage(byte itemIndex, int index) {
        try {
            Message ms = new Message(Cmd.USE_ITEM);
            DataOutputStream ds = ms.writer();
            ds.writeByte(index);
            ds.writeByte(itemIndex);
            ds.flush();
            broadcastToTeam(ms);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void sendFightInfo(Player player, int teamPoints) {
        try {
            Message ms = new Message(Cmd.START_ARMY);
            DataOutputStream ds = ms.writer();
            ds.writeByte(getMatchMapId());
            ds.writeByte(MAX_PLAY_TIME);
            ds.writeShort(teamPoints);
            for (int j = 0; j < MAX_USER_FIGHT; j++) {
                Player pl = players[j];
                if (pl == null) {
                    ds.writeShort(-1);
                    continue;
                }
                ds.writeShort(pl.getX());
                ds.writeShort(pl.getY());
                ds.writeShort(pl.getMaxHp());
            }

            ds.flush();
            messageSender.sendTo(player.getUser(), ms);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void handleLuckUpdates() {
        for (byte i = 0; i < MAX_USER_FIGHT; i++) {
            Player player = players[i];
            if (player == null || player.getUser() == null || player.isDead()) {
                continue;
            }
            player.nextLuck();
        }
    }

    private void updateLuckyPlayers() {
        for (byte i = 0; i < MAX_USER_FIGHT; i++) {
            Player player = players[i];
            if (player == null || player.getUser() == null || player.isDead() || !player.isLucky()) {
                continue;
            }
            sendLuckyUpdate(i);
            player.setLucky(false);
        }
    }

    private void updatePlayerStatuses() {
        for (byte i = 0; i < totalPlayers; i++) {
            Player player = players[i];
            if (player == null) {
                continue;
            }
            if (player.isUpdateHP()) {
                sendHpUpdate(i);
            }
            if (player.isUpdateAngry()) {
                sendAngryUpdate(i);
            }
            if (player.isUpdatePoison()) {
                sendPoisonUpdate(i);
                player.setUpdatePoison(false);
            }
            if (player.isUpdateEyeSmoke()) {
                sendEyeSmokeUpdate((byte) 0, i);
                player.setUpdateEyeSmoke(false);
            }
            if (player.isUpdateFreeze()) {
                sendFreezeUpdate((byte) 0, i);
                player.setUpdateFreeze(false);
            }
        }
    }

    private void updateMoneyPlayers(int money) {
        for (int i = 0; i < MAX_USER_FIGHT; i++) {
            Player player = players[i];
            if (player == null || player.getUser() == null) {
                continue;
            }
            sendMoneyUpdate(player, money);
        }
    }

    private boolean isMatchDurationValid() {
        return System.currentTimeMillis() - startTime >= MIN_VALID_MATCH_DURATION_MS;
    }

    private void clearPendingMatchXpAndCup() {
        for (int i = 0; i < MAX_USER_FIGHT; i++) {
            Player player = players[i];
            if (player == null) {
                continue;
            }
            player.setXpUp(0);
            player.setAllXpUp(0);
            player.setUpdateXP(false);
            player.setCupUp(0);
            player.setAllCupUp(0);
            player.setUpdateCup(false);
        }
    }

    private void updateXpPlayers() {
        for (int i = 0; i < MAX_USER_FIGHT; i++) {
            Player player = players[i];
            if (player == null || player.getUser() == null || !player.isUpdateXP()) {
                continue;
            }
            int pendingXp = player.getXpUp();
            int appliedXp = player.getUser().applyPersonalXpMultiplier(pendingXp);
            player.getUser().updateXp(pendingXp, true);
            if (appliedXp > pendingXp) {
                player.addBonusAllXpUp(appliedXp - pendingXp);
            }

            player.setXpUp(0);
            player.setUpdateXP(false);
        }
    }

    private void updateCupPlayers() {
        for (int i = 0; i < MAX_USER_FIGHT; i++) {
            Player player = players[i];
            if (player == null || player.getUser() == null || !player.isUpdateCup()) {
                continue;
            }
            player.getUser().updateCup(player.getCupUp());

            player.setCupUp(0);
            player.setUpdateCup(false);
        }
    }

    private int getPlayerIndexByUserId(int userId) {
        for (int i = 0; i < MAX_USER_FIGHT; i++) {
            if (players[i] != null
                    && players[i].getUser() != null
                    && players[i].getUser().getUserId() == userId) {
                return i;
            }
        }
        return -1;
    }

    private void updateWind() {
        Player player = getPlayerTurn();
        if (player.getWindStopCount() > 0) {
            player.decreaseWindStopCount();

            windX = 0;
            windY = 0;
        } else if (RandomUtil.nextInt(0, 100) > 25) {
            int[] range = getWindRange(player.getCharacterId());

            windX = (byte) RandomUtil.nextInt(-range[0], range[0]);
            windY = (byte) RandomUtil.nextInt(-range[1], range[1]);
        }

        sendWindUpdate();
    }

    /**
     * Lấy phạm vi gió dựa trên ID nhân vật của người chơi.
     *
     * @param characterId ID nhân vật của người chơi.
     * @return mảng chứa phạm vi gió theo trục X và Y.
     */
    private int[] getWindRange(byte characterId) {
        if (characterId == 9) {
            return new int[]{60, 25};
        }
        return new int[]{70, 70};
    }

    private int getCurrentTurn() {
        if (isBossTurn) {
            return bossTurn;
        }
        return playerTurn;
    }

    /**
     * Khởi tạo ngẫu nhiên vị trí, số lượng và các loại chi tiết của Boss dựa theo
     * ID của bản đồ.
     * Số lượng Boss sẽ tự động co can (scale) theo số người chơi tham gia trong
     * phòng (sử dụng mảng BOSS_COUNTS).
     */
    static double calculateBossHpMultiplier(double avgTotalUpgradePoints) {
        if (avgTotalUpgradePoints <= 0) {
            return 1.0;
        }
        double multiplier = 1.0 + (avgTotalUpgradePoints / BOSS_HP_SCALE_DIVISOR);
        return Math.min(multiplier, BOSS_HP_MAX_MULTIPLIER);
    }

    double calculateRoomAverageUpgradePoints() {
        if (players == null) {
            return 0.0;
        }
        long totalPoints = 0;
        int countedPlayers = 0;
        for (int i = 0; i < MAX_USER_FIGHT; i++) {
            Player player = players[i];
            if (player == null || player.getUser() == null) {
                continue;
            }
            short[] addedPoints = player.getUser().getCurrentAddedPoints();
            if (addedPoints != null) {
                for (short p : addedPoints) {
                    if (p > 0) {
                        totalPoints += p;
                    }
                }
            }
            countedPlayers++;
        }
        return countedPlayers == 0 ? 0.0 : (double) totalPoints / countedPlayers;
    }

    @Override
    public int scaleBossHp(int baseHp) {
        if (baseHp <= 1) {
            return baseHp;
        }
        return Math.max(1, (int) Math.round(baseHp * bossHpMultiplier));
    }

    private void initMapBosses() {
        byte playerCount = currentMatch != null ? currentMatch.numPlayers() : 0;
        if (playerCount <= 0) {
            return;
        }
        bossHpMultiplier = calculateBossHpMultiplier(calculateRoomAverageUpgradePoints());
        int countIndex = Math.min(playerCount - 1, BOSS_COUNTS[0].length - 1);
        List<Boss> spawnBosses = new ArrayList<>();

        switch (getMatchMapId()) {
            case 30 -> {// Bom 1
                byte bossCount = BOSS_COUNTS[0][countIndex];
                for (byte i = 0; i < bossCount; i++) {
                    short bossX = (short) ((i % 2 == 0) ? RandomUtil.nextInt(95, 315) : RandomUtil.nextInt(890, 1070));
                    short bossY = (short) (50 + 40 * RandomUtil.nextInt(3));
                    Boss boss = new BigBoom(this, bossX, bossY, scaleBossHp(800));
                    spawnBosses.add(boss);
                }
            }

            case 31 -> {// Bom 2
                byte bossCount = BOSS_COUNTS[1][countIndex];
                for (byte i = 0; i < bossCount; i++) {
                    short bossX = (short) (RandomUtil.nextInt(445, 800) + i * 50);
                    short bossY = 180;
                    Boss boss = new BigBoom(this, bossX, bossY, scaleBossHp(1100));
                    spawnBosses.add(boss);
                }
            }

            case 32 -> {// Nhện máy
                short[] tempX = new short[]{505, 1010, 743, 425, 1068};
                short[] tempY = new short[]{221, 221, 198, 369, 369, 369};
                byte bossCount = BOSS_COUNTS[2][countIndex];
                for (byte i = 0; i < bossCount; i++) {
                    short x = tempX[i % tempX.length];
                    short y = tempY[i % tempY.length];
                    Boss boss = new RobotSpider(this, x, y, scaleBossHp(900));
                    spawnBosses.add(boss);
                }
            }

            case 33 -> {// Thành phố máy
                short[] tempX = new short[]{420, 580, 720, 240, 55, 900};
                byte bossCount = BOSS_COUNTS[3][countIndex];
                for (int i = 0; i < bossCount; i++) {
                    short X = tempX[i % tempX.length];
                    short Y = 200;
                    Boss boss = new Robot(this, X, Y, scaleBossHp(2750));
                    spawnBosses.add(boss);
                }
            }

            case 34 -> {// T. rex máy
                short X = 886;
                short Y = 428;
                Boss tRex = new TRex(this, X, Y, scaleBossHp(8000));
                spawnBosses.add(tRex);

                byte bossCount = BOSS_COUNTS[4][countIndex];
                for (byte i = 0; i < bossCount; i++) {
                    X = (short) (RandomUtil.nextInt(470, 755));
                    Boss bigBoom = new BigBoom(this, X, Y, scaleBossHp(600));
                    spawnBosses.add(bigBoom);
                }
            }

            case 35 -> {// Khu vực cấm
                byte bossCount = BOSS_COUNTS[5][countIndex];
                for (byte i = 0; i < bossCount; i++) {
                    short X = (short) (RandomUtil.nextInt(300, 800));
                    short Y = (short) RandomUtil.nextInt(-350, 100);
                    Boss boss = new UFO(this, X, Y, scaleBossHp(1650));
                    spawnBosses.add(boss);
                }
            }

            case 36 -> {// Đỉnh hi mã lạp sơn
                short X = (short) (RandomUtil.nextInt(300, 800));
                short Y = (short) RandomUtil.nextInt(-350, 100);

                Balloon balloon = new Balloon(this, X, Y);
                balloon.getBodyParts()[0] = balloon;
                spawnBosses.add(balloon);

                BalloonGun balloonGun = new BalloonGun(this, (short) (X + 51), (short) (Y + 19), scaleBossHp(2900));
                balloon.getBodyParts()[1] = balloonGun;
                spawnBosses.add(balloonGun);

                BalloonGunBig balloonGunBig = new BalloonGunBig(this, (short) (X - 5), (short) (Y + 30),
                        scaleBossHp(3700));
                balloon.getBodyParts()[2] = balloonGunBig;
                spawnBosses.add(balloonGunBig);

                BalloonFanBack balloonFanBack = new BalloonFanBack(this, (short) (X - 67), (short) (Y - 6),
                        scaleBossHp(1650));
                balloon.getBodyParts()[3] = balloonFanBack;
                spawnBosses.add(balloonFanBack);
            }

            case 37 -> {// Nhện độc
                byte bossCount = BOSS_COUNTS[7][countIndex];
                for (byte i = 0; i < bossCount; i++) {
                    short X = (short) RandomUtil.nextInt(20, fightMapManager.getWidth() - 20);
                    short Y = (short) 250;
                    Boss boss = new VenomousSpider(this, X, Y, scaleBossHp(1650));
                    spawnBosses.add(boss);
                }
            }

            case 38 -> {// Nghĩa trang 1
                byte bossCount = BOSS_COUNTS[8][countIndex];
                for (byte i = 0; i < bossCount; i++) {
                    short X = (short) ((short) 700 - i * 80);
                    short Y = (short) (RandomUtil.nextInt(30));
                    Boss boss = new Ghost(this, X, Y, scaleBossHp(1400));
                    spawnBosses.add(boss);
                }
            }

            case 39 -> {// Nghĩa trang 2
                byte bossCount = BOSS_COUNTS[9][countIndex];
                for (byte i = 0; i < bossCount; i++) {
                    short X = (short) (700 - i * 80);
                    short Y = (short) RandomUtil.nextInt(30);
                    Boss boss = new Ghost2(this, X, Y, scaleBossHp(1400));
                    spawnBosses.add(boss);
                }
            }

            case ICE_FORTRESS_MAP_ID -> {// Pháo đài băng - Đợt 1/3
                bossWave = 1;
                int pairCount = Math.min(2, 1 + (playerCount - 1) / 3);
                short[] boomX = {640, 810};
                short[] spiderX = {780, 880, 500};
                short[] spiderY = {285, 285, 250};
                for (int i = 0; i < pairCount; i++) {
                    spawnBosses.add(new BigBoom(this, boomX[i % boomX.length], (short) 410, scaleBossHp(1000)));
                    spawnBosses.add(new RobotSpider(this, spiderX[i % spiderX.length], spiderY[i % spiderY.length],
                            scaleBossHp(1100)));
                }
                if (playerCount >= 7) {
                    spawnBosses.add(new RobotSpider(this, spiderX[2], spiderY[2], scaleBossHp(1100)));
                }
            }

            case CURSED_ISLAND_MAP_ID -> {// Đảo nguyền rủa
                spawnBosses.add(new TRex(this, (short) 730, (short) 356, scaleBossHp(6500)));

                int spiderCount = playerCount >= 3 ? 2 : 1;
                short[] spiderX = {795, 890};
                for (int i = 0; i < spiderCount; i++) {
                    spawnBosses.add(new VenomousSpider(this, spiderX[i], (short) 220, scaleBossHp(1500)));
                }

                int ghostCount = playerCount >= 6 ? 3 : (playerCount >= 3 ? 2 : 1);
                short[] ghostX = {620, 820, 460};
                short[] ghostY = {90, 70, 80};
                for (int i = 0; i < ghostCount; i++) {
                    spawnBosses.add(new Ghost(this, ghostX[i], ghostY[i], scaleBossHp(1300)));
                }
            }

            case NUCLEAR_CORE_MAP_ID -> {// Lò phản ứng hạt nhân
                int robotCount = playerCount >= 3 ? 3 : 2;
                short[] robotX = {700, 885, 905};
                short[] robotY = {177, 303, 435};
                for (int i = 0; i < robotCount; i++) {
                    spawnBosses.add(new Robot(this, robotX[i], robotY[i], scaleBossHp(2600)));
                }

                int boomCount = playerCount >= 3 ? 3 : 2;
                short[] boomX = {545, 545, 810};
                short[] boomY = {435, 295, 435};
                for (int i = 0; i < boomCount; i++) {
                    spawnBosses.add(new BigBoom(this, boomX[i], boomY[i], scaleBossHp(1100)));
                }
            }

            case VOLCANIC_CORE_MAP_ID -> {// Núi lửa dung nham
                int robotSpiderCount = playerCount >= 3 ? 3 : 2;
                short[] rsX = {700, 875, 900};
                short[] rsY = {174, 306, 434};
                for (int i = 0; i < robotSpiderCount; i++) {
                    spawnBosses.add(new RobotSpider(this, rsX[i], rsY[i], scaleBossHp(1400)));
                }

                short[] vsX = {526, 536};
                short[] vsY = {290, 434};
                for (int i = 0; i < vsX.length; i++) {
                    spawnBosses.add(new VenomousSpider(this, vsX[i], vsY[i], scaleBossHp(1600)));
                }

                int boomCount = playerCount >= 4 ? 2 : 1;
                short[] bX = {805, 460};
                short[] bY = {434, 434};
                for (int i = 0; i < boomCount; i++) {
                    spawnBosses.add(new BigBoom(this, bX[i], bY[i], scaleBossHp(1200)));
                }
            }
        }

        // Thêm boss vào danh sách
        spawnBosses(spawnBosses);
    }

    public short[] getForceArgXY(int idGun, boolean isXuyenMap, short X, short Y, short toX, short toY, short Mx,
                                 short My, int arg, int force, int msg, int g100) {
        BulletProfile profile = (idGun == 15)
                ? BulletProfile.parabolic(msg, g100, 0, BulletProfile.DEFAULT_START_RADIUS, -20, -20)
                : BulletProfile.parabolic(msg, g100);

        TerrainCollider obstacleCollider = buildBossObstacleCollider(X, Y, toX, toY, Mx, My);

        // Luôn ưu tiên tìm đường đạn vòng qua vật cản (đất/tường + xác chết/người chơi cản đường) trước
        AimRequest clearShotRequest = AimRequest.builder()
                .shooter(X, Y)
                .target(toX, toY, Mx, My)
                .wind(windX, windY)
                .terrain(obstacleCollider, false)
                .mapSize(fightMapManager.getWidth(), fightMapManager.getHeight())
                .forceRange(force, AimRequest.DEFAULT_MAX_FORCE)
                .build();

        ShotSolution solution = AimSolver.solveExact(clearShotRequest, profile);

        // Chỉ fallback bỏ qua địa hình khi không tồn tại đường đạn nào vượt vật cản và boss được phép phá đất (isXuyenMap)
        if (solution == null && isXuyenMap) {
            AimRequest pierceRequest = AimRequest.builder()
                    .shooter(X, Y)
                    .target(toX, toY, Mx, My)
                    .wind(windX, windY)
                    .terrain(null, true)
                    .mapSize(fightMapManager.getWidth(), fightMapManager.getHeight())
                    .forceRange(force, AimRequest.DEFAULT_MAX_FORCE)
                    .build();
            solution = AimSolver.solveExact(pierceRequest, profile);
        }

        if (solution == null) {
            return null;
        }
        return new short[]{(short) solution.angle(), (short) solution.force()};
    }

    /**
     * Combines map terrain with collidable non-target players (including corpses and other bosses)
     * so boss shots arc over obstacles in the line of fire.
     */
    TerrainCollider buildBossObstacleCollider(short shooterX, short shooterY, short toX, short toY, short mx, short my) {
        List<Player> blockers = new ArrayList<>();
        int limit = Math.min(totalPlayers, players != null ? players.length : 0);
        for (int i = 0; i < limit; i++) {
            Player p = players[i];
            if (p == null || !p.shouldCollide() || p.getInvisibleCount() > 0 || p.getWidth() <= 0 || p.getHeight() <= 0) {
                continue;
            }
            if (p.getX() == shooterX && p.getY() == shooterY) {
                continue;
            }
            int pCenterY = p.getY() - p.getHeight() / 2;
            if (Math.abs(p.getX() - toX) <= mx && Math.abs(pCenterY - toY) <= my) {
                continue;
            }
            blockers.add(p);
        }
        if (blockers.isEmpty()) {
            return (px, py) -> fightMapManager.isCollision((short) px, (short) py);
        }
        Player[] blockerArr = blockers.toArray(new Player[0]);
        return (px, py) -> {
            short sx = (short) px;
            short sy = (short) py;
            if (fightMapManager.isCollision(sx, sy)) {
                return true;
            }
            for (Player blocker : blockerArr) {
                if (blocker.isCollision(sx, sy)) {
                    return true;
                }
            }
            return false;
        };
    }

    public void nextTurn() {
        fightLoop.submit(wrap(this::doNextTurn));
    }

    /**
     * Xử lý logic chuyển đổi sang lượt tiếp theo của trận đấu.
     */
    public void doNextTurn() {
        // Bỏ qua mọi lệnh chuyển lượt đến khi trận chưa bắt đầu hoặc đang quyết toán kết thúc
        if (!phase.isInMatch()) {
            return;
        }
        advanceTurn();
    }

    private void advanceTurn() {
        log.info("Turn {} complete. Processing next turn...", turnCount);

        // Mọi đường kết thúc lượt đều qua đây: hủy hẹn giờ cũ để không chuyển lượt hai lần
        turnTimer.cancel();

        if (turnCount > 0) {
            processTurnInactivity();

            // Cập nhật vòi rồng và bom hẹn giờ trước khi kiểm tra rơi vực và kết quả thắng/thua
            bulletManager.tickVoiRongs();
            bulletManager.tickAndFlushBombs(this);
        }

        // Cập nhật vị trí y của các player
        for (int i = 0; i < totalPlayers; i++) {
            Player player = players[i];
            if (player == null) {
                continue;
            }
            player.updateYPosition();
        }

        // Cập nhật trạng thái người chơi
        updatePlayerStatuses();

        // Chỉ cộng XP & Cúp ngay trong trận khi trận đã vượt mốc thời gian hợp lệ (tránh cộng trước cho ván < 5s)
        if (isMatchDurationValid()) {
            updateXpPlayers();
            updateCupPlayers();
        }

        // Trao quà hộp quà trong trận (chạy sau hiệu ứng đạn và trước khi kiểm tra kết thúc trận)
        processPlayerRewards();

        // Theo dõi số lượt liên tiếp không có sát thương (chống câu giờ trong PvP)
        updateNoDamageTurns();

        // Spawn boss phát sinh trong lượt (ví dụ Ghost2 phân tách ở map 39) trước khi kiểm tra thắng/thua
        flushPendingBosses();
        maybeSpawnNextBossWave();
        maybeSummonCursedIslandReinforcement();
        maybeTriggerNuclearEnergyLeak();
        maybeTriggerVolcanicAbyssPoison();

        // Kiểm tra kết quả trận đấu
        MatchResult result = getMatchResult();
        if (result != null) {
            phase = FightPhase.SETTLING;
            fightComplete(result);
            return;
        }

        // exportMap();

        turnCount++;

        // Chọn lượt tiếp theo và xử lý sát thương độc đầu lượt (nếu chết vì độc thì tính kết quả hoặc bỏ qua lượt)
        if (!selectNextTurnWithPoisonTick()) {
            return;
        }

        phase = isBossTurn ? FightPhase.BOSS_ACTION : FightPhase.PLAYER_ACTION;

        // Đặt lại giá trị của người chơi trong lượt mới như thể lực, ..., vv
        if (isBossTurn) {
            Boss boss = (Boss) players[bossTurn];
            boss.resetValueInNewTurn();
        } else {
            Player player = players[playerTurn];
            player.resetValueInNewTurn();
            int turnAngry = 10;
            if (isBossRoom() && getMatchMapId() == VOLCANIC_CORE_MAP_ID && player.getY() <= VOLCANIC_HIGH_GROUND_MAX_Y) {
                turnAngry += VOLCANIC_HIGH_GROUND_BONUS_ANGRY;
            }
            player.updateAngry(turnAngry);
            if (player.isUpdateAngry()) {
                sendAngryUpdate(player.getIndex());
            }

            // Giảm số lần hút máu
            if (player.getVampireCount() > 0) {
                player.setVampireCount((byte) (player.getVampireCount() - 1));
                if (player.getVampireCount() == 0) {
                    sendEndVampire(player.getIndex());
                }
            }

            // Giảm số lần vô hình
            if (player.getInvisibleCount() > 0) {
                player.setInvisibleCount((byte) (player.getInvisibleCount() - 1));
                if (player.getInvisibleCount() == 0) {
                    sendEndInvisible(player.getIndex());
                }
            }

            // Giảm số lần tàn hình
            if (player.getVanishCount() > 0) {
                player.setVanishCount((byte) (player.getVanishCount() - 1));
                if (player.getVanishCount() == 0) {
                    sendEndInvisible(player.getIndex());
                }
            }

            // Giảm số lần bom mù
            if (player.getEyeSmokeCount() > 0) {
                player.setEyeSmokeCount((byte) (player.getEyeSmokeCount() - 1));
                if (player.getEyeSmokeCount() == 0) {
                    sendEyeSmokeUpdate((byte) 1, player.getIndex());
                }
            }

            // Giảm số lần đóng băng
            if (player.getFreezeCount() > 0) {
                player.setFreezeCount((byte) (player.getFreezeCount() - 1));
                if (player.getFreezeCount() == 0) {
                    sendFreezeUpdate((byte) 1, player.getIndex());
                }
            }
        }

        // Spawn hộp quà ngẫu nhiên trong PvP (nếu đủ điều kiện)
        maybeSpawnGiftBox();

        // Spawn boss nếu có (ví dụ hộp quà PvP vừa được tạo)
        flushPendingBosses();

        // Random gió
        updateWind();

        // Gửi thông báo lượt chơi tiếp theo
        sendNextTurnMessage(isBossTurn ? bossTurn : playerTurn);

        if (isBossTurn) {
            Boss boss = (Boss) players[bossTurn];

            // Boss không giới hạn thời gian; đợi 2 giây rồi hành động
            turnTimer.schedule(2000, wrap(() -> {
                if (turnCount == 1) {
                    doNextTurn();
                } else {
                    boss.turnAction();
                }
            }));
        } else {
            Player currentPlayer = players[playerTurn];
            if (currentPlayer != null && currentPlayer.isBot()) {
                long delayMs = RandomUtil.nextInt(1500, 2500);
                turnTimer.schedule(delayMs, wrap(() ->
                        BotBrain.takeTurn(this, currentPlayer, isBossRoom())));
            } else {
                // Hết giờ mà người chơi chưa bắn thì tự chuyển lượt
                turnTimer.schedule((MAX_PLAY_TIME + 10) * 1000L, wrap(this::doNextTurn));
            }
        }
    }

    /**
     * Chọn người chơi/boss cho lượt kế tiếp và áp dụng sát thương độc nếu đối tượng đang bị trúng độc.
     * Nếu trúng độc dẫn tới chết: ghi nhận công hạ gục, gửi cập nhật HP/XP/Cup, kết thúc trận nếu đã phân thắng bại,
     * hoặc tiếp tục chuyển sang đối tượng còn sống kế tiếp.
     *
     * @return {@code true} nếu đã chọn được đối tượng còn sống để nhận lượt, {@code false} nếu trận đấu đã kết thúc/hủy.
     */
    private boolean selectNextTurnWithPoisonTick() {
        int maxAttempts = Math.max(1, totalPlayers);
        for (int attempt = 0; attempt < maxAttempts; attempt++) {
            if (playerTurn == -1) {
                if (!initFirstTurn()) {
                    refreshFightManager();
                    return false;
                }
            } else {
                calculateNextTurn();
            }

            Player current = getPlayerTurn();
            if (current == null || current.isDead()) {
                return false;
            }

            if (!current.isPoisoned()) {
                return true;
            }

            int oldHp = current.getHp();
            current.updateHP(-POISON_DAMAGE_PER_TURN);
            current.onDamagedBy(current.getPoisonSource(), oldHp - current.getHp());
            if (current.isDead()) {
                current.onKilledBy(current.getPoisonSource());
            }
            updatePlayerStatuses();
            if (isMatchDurationValid()) {
                updateXpPlayers();
                updateCupPlayers();
            }

            if (!current.isDead()) {
                return true;
            }

            flushPendingBosses();
            maybeSpawnNextBossWave();

            MatchResult result = getMatchResult();
            if (result != null) {
                phase = FightPhase.SETTLING;
                fightComplete(result);
                return false;
            }
        }
        return false;
    }

    private void exportMap() {
        try {
            MapTileExporter.export(
                    fightMapManager,
                    players,
                    getMatchMapId(),
                    turnCount);
            log.info("Exported map state successfully.");
        } catch (Exception e) {
            log.error("Failed to export map", e);
        }
    }

    /**
     * Chọn ngẫu nhiên một người chơi (hoặc Boss nếu là chế độ Boss) đáp ứng đủ yêu
     * cầu để trở thành người khai hỏa đi lượt đầu tiên của màn chơi.
     *
     * @return {@code true} nếu tìm được đối tượng hợp lệ, {@code false} nếu không có ứng viên nào.
     */
    boolean initFirstTurn() {
        boolean bossRoom = isBossRoom();
        int start = bossRoom ? MAX_USER_FIGHT : 0;
        int limit = bossRoom ? totalPlayers : Math.min(MAX_USER_FIGHT, players.length);

        List<Integer> candidates = new ArrayList<>();
        for (int i = start; i < limit; i++) {
            Player p = players[i];
            if (p != null && !p.isDead() && !INVALID_CHARACTER_IDS.contains(p.getCharacterId())) {
                candidates.add(i);
            }
        }
        if (candidates.isEmpty()) {
            log.warn("Cannot initialize first turn: no valid candidate in range [{}, {})", start, limit);
            return false;
        }

        int next = candidates.get(RandomUtil.nextInt(candidates.size()));
        if (next < MAX_USER_FIGHT) {
            playerTurn = next;
            bossTurn = MAX_USER_FIGHT;
            isBossTurn = false;
        } else {
            playerTurn = 0;
            bossTurn = next;
            isBossTurn = true;
        }
        return true;
    }

    private void calculateNextTurn() {
        if (isBossRoom()) {
            if (isBossTurn) {
                playerTurn = getNextValidTurn(playerTurn, 0, MAX_USER_FIGHT);
            } else {
                bossTurn = getNextValidTurn(bossTurn, MAX_USER_FIGHT, totalPlayers);
            }
            isBossTurn = !isBossTurn;
        } else {
            int nextTurn = getNextValidTurn(getCurrentTurn(), 0, totalPlayers);
            if (nextTurn >= MAX_USER_FIGHT) {
                bossTurn = nextTurn;
                isBossTurn = true;
            } else {
                playerTurn = nextTurn;
                isBossTurn = false;
            }
        }
    }

    private void flushPendingBosses() {
        if (pendingBosses.isEmpty()) {
            return;
        }
        spawnBosses(pendingBosses);
        pendingBosses.clear();
    }

    private void maybeSpawnNextBossWave() {
        if (!isBossRoom() || getMatchMapId() != ICE_FORTRESS_MAP_ID || bossWave >= ICE_FORTRESS_MAX_WAVES) {
            return;
        }
        if (!hasAlivePlayer() || hasAliveBoss()) {
            return;
        }

        bossWave++;
        byte playerCount = currentMatch != null ? currentMatch.numPlayers() : 1;
        List<Boss> waveBosses = new ArrayList<>();

        if (bossWave == 2) {
            int count = playerCount >= 4 ? 2 : 1;
            short[] robotX = {810, 720};
            short[] robotY = {285, 410};
            short[] ufoX = {640, 860};
            short[] ufoY = {90, 70};
            for (int i = 0; i < count; i++) {
                waveBosses.add(new Robot(this, robotX[i], robotY[i], scaleBossHp(2400)));
                waveBosses.add(new UFO(this, ufoX[i], ufoY[i], scaleBossHp(1600)));
            }
            sendWaveAnnouncement("Pháo đài băng - Đợt 2/3: Robot và UFO xuất hiện!");
        } else if (bossWave == 3) {
            waveBosses.add(new TRex(this, (short) 660, (short) 410, scaleBossHp(5500)));
            int ghostCount = playerCount >= 4 ? 3 : 2;
            short[] ghostX = {600, 780, 480};
            short[] ghostY = {80, 60, 50};
            for (int i = 0; i < ghostCount; i++) {
                waveBosses.add(new Ghost(this, ghostX[i], ghostY[i], scaleBossHp(1200)));
            }
            sendWaveAnnouncement("Pháo đài băng - Đợt 3/3 (Trùm cuối): T-Rex Máy và Ma Băng xuất hiện!");
        }

        spawnBosses(waveBosses);
    }

    private boolean hasAlivePlayer() {
        for (int i = 0; i < MAX_USER_FIGHT; i++) {
            Player player = players[i];
            if (player != null && !player.isDead()) {
                return true;
            }
        }
        return false;
    }

    private boolean hasAliveBoss() {
        return countAliveCombatBosses() > 0;
    }

    private int countAliveCombatBosses() {
        int count = 0;
        for (int i = MAX_USER_FIGHT; i < totalPlayers; i++) {
            Boss boss = (Boss) players[i];
            if (boss != null && !boss.isDead() && !(boss instanceof UFOPet)
                    && !INVALID_CHARACTER_IDS.contains(boss.getCharacterId())) {
                count++;
            }
        }
        return count;
    }

    private boolean hasAliveBossOfType(Class<? extends Boss> bossClass) {
        for (int i = MAX_USER_FIGHT; i < totalPlayers; i++) {
            if (bossClass.isInstance(players[i]) && !players[i].isDead()) {
                return true;
            }
        }
        return false;
    }

    private void maybeSummonCursedIslandReinforcement() {
        if (!isBossRoom() || getMatchMapId() != CURSED_ISLAND_MAP_ID) {
            return;
        }
        if (turnCount <= 0 || turnCount % CURSED_ISLAND_SUMMON_INTERVAL != 0) {
            return;
        }
        if (!hasAlivePlayer() || !hasAliveBossOfType(TRex.class)) {
            return;
        }
        if (countAliveCombatBosses() >= CURSED_ISLAND_MAX_ALIVE_BOSSES || totalPlayers >= MAX_ELEMENT_FIGHT) {
            return;
        }
        short spawnX = (short) RandomUtil.nextInt(450, 900);
        short spawnY = (short) RandomUtil.nextInt(40, 120);
        spawnBosses(List.of(new Ghost(this, spawnX, spawnY, scaleBossHp(1100))));
        sendWaveAnnouncement("Đảo nguyền rủa: T-Rex triệu hồi 1 Ma hộ vệ!");
    }

    private void maybeTriggerNuclearEnergyLeak() {
        if (!isBossRoom() || getMatchMapId() != NUCLEAR_CORE_MAP_ID) {
            return;
        }
        if (turnCount <= 0 || turnCount % NUCLEAR_CORE_ENERGY_LEAK_INTERVAL != 0) {
            return;
        }
        if (!hasAlivePlayer() || !hasAliveBoss()) {
            return;
        }
        for (int i = 0; i < MAX_USER_FIGHT; i++) {
            Player player = players[i];
            if (player == null || player.isDead()) {
                continue;
            }
            player.updateAngry(NUCLEAR_CORE_ENERGY_LEAK_ANGRY);
            if (player.isUpdateAngry()) {
                sendAngryUpdate((byte) i);
            }
        }
        sendWaveAnnouncement("Lò phản ứng rò rỉ năng lượng: Toàn đội +20 tức giận!");
    }

    private void maybeTriggerVolcanicAbyssPoison() {
        if (!isBossRoom() || getMatchMapId() != VOLCANIC_CORE_MAP_ID) {
            return;
        }
        if (turnCount <= 0 || turnCount % VOLCANIC_POISON_INTERVAL != 0) {
            return;
        }
        if (!hasAlivePlayer() || !hasAliveBoss()) {
            return;
        }
        byte lowestIndex = -1;
        Player lowestPlayer = null;
        for (byte i = 0; i < MAX_USER_FIGHT; i++) {
            Player player = players[i];
            if (player == null || player.isDead() || player.isPoisoned()) {
                continue;
            }
            if (lowestPlayer == null || player.getY() > lowestPlayer.getY()) {
                lowestPlayer = player;
                lowestIndex = i;
            }
        }
        if (lowestPlayer == null) {
            return;
        }
        Boss sourceBoss = null;
        for (int i = MAX_USER_FIGHT; i < totalPlayers; i++) {
            if (players[i] instanceof Boss boss && !boss.isDead()) {
                sourceBoss = boss;
                break;
            }
        }
        lowestPlayer.setPoisoned(true);
        lowestPlayer.setPoisonSource(sourceBoss);
        lowestPlayer.setUpdatePoison(false);
        sendPoisonUpdate(lowestIndex);
        String name = lowestPlayer.getUser() != null ? lowestPlayer.getUser().getUsername() : "Chiến binh";
        sendWaveAnnouncement("Núi lửa phun khí độc đáy vực: " + name + " bị trúng độc! Hãy chiếm tầng cao!");
    }

    private void sendWaveAnnouncement(String message) {
        if (fightWait == null || messageSender == null) {
            return;
        }
        for (User user : fightWait.getUsers()) {
            if (user != null && !user.isBot()) {
                messageSender.sendServerMessage(user, message);
            }
        }
    }

    private void spawnBosses(List<Boss> bosses) {
        List<Boss> addedBosses = new ArrayList<>();
        for (Boss boss : bosses) {
            if (totalPlayers >= MAX_ELEMENT_FIGHT) {
                break;
            }

            players[totalPlayers] = boss;
            boss.index = (byte) totalPlayers;
            totalPlayers++;

            addedBosses.add(boss);
        }

        if (addedBosses.isEmpty()) {
            return;
        }

        sendMssAddBosses(addedBosses);
    }

    /**
     * Trao phần thưởng hộp quà đang chờ cho người chơi và gửi thông báo {@link Cmd#GIFT}.
     */
    void processPlayerRewards() {
        for (int i = 0; i < MAX_USER_FIGHT; i++) {
            Player player = players[i];
            if (player == null) {
                continue;
            }
            List<Reward> rewards = player.getRewards();
            if (rewards == null || rewards.isEmpty()) {
                continue;
            }
            User user = player.getUser();
            if (user == null || player.isBot()) {
                rewards.clear();
                continue;
            }

            List<Reward> pending = new ArrayList<>(rewards);
            rewards.clear();
            for (Reward reward : pending) {
                if (reward == null) {
                    continue;
                }
                if (applyPlayerReward(player, user, reward)) {
                    sendRewardMessage(player, reward);
                }
            }
        }
    }

    private boolean applyPlayerReward(Player player, User user, Reward reward) {
        switch (reward.getType()) {
            case 0 -> {
                if (reward.getXu() <= 0) {
                    return false;
                }
                user.updateXu(reward.getXu());
                sendMoneyUpdate(player, reward.getXu());
                return true;
            }
            case 1 -> {
                if (reward.getQuantity() <= 0) {
                    return false;
                }
                user.updateFightItems(reward.getItemIndex(), (byte) reward.getQuantity());
                return true;
            }
            case 2 -> {
                if (reward.getEquip() == null || reward.getEquip().getEquipment() == null) {
                    return false;
                }
                if (user.getEquipmentChest().size() >= GameConstants.MAX_EQUIPMENT_SLOTS) {
                    messageSender.sendServerMessage(user, GameString.CHEST_NO_SPACE);
                    return false;
                }
                user.addEquipment(reward.getEquip());
                return true;
            }
            case 3 -> {
                if (reward.getXp() <= 0) {
                    return false;
                }
                user.updateXp(reward.getXp(), false);
                return true;
            }
            case 4 -> {
                if (reward.getSpecialItem() == null || reward.getSpecialItem().getItem() == null
                        || reward.getSpecialItem().getQuantity() <= 0) {
                    return false;
                }
                user.updateInventory(null, null, List.of(reward.getSpecialItem()), null);
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    /**
     * Spawn ngẫu nhiên 1 hộp quà ({@link GiftBox} hoặc {@link GiftBoxFalling}) trong chế độ PvP.
     * Quy tắc: chỉ PvP (gồm cả trận có Bot), tối đa {@link #MAX_GIFT_BOXES_PER_MATCH} hộp/trận,
     * mỗi lúc tối đa 1 hộp đang sống trên map, bắt đầu từ lượt {@link #GIFT_BOX_MIN_TURN},
     * cách lần spawn trước ít nhất {@link #GIFT_BOX_SPAWN_COOLDOWN_TURNS} lượt, xác suất
     * {@link #GIFT_BOX_SPAWN_CHANCE_PERCENT}% mỗi lượt.
     */
    void maybeSpawnGiftBox() {
        if (isBossRoom()) {
            return;
        }
        if (turnCount < GIFT_BOX_MIN_TURN || giftBoxSpawnedCount >= MAX_GIFT_BOXES_PER_MATCH) {
            return;
        }
        if (giftBoxSpawnedCount > 0 && (turnCount - lastGiftBoxSpawnTurn) < GIFT_BOX_SPAWN_COOLDOWN_TURNS) {
            return;
        }
        if (totalPlayers + pendingBosses.size() >= MAX_ELEMENT_FIGHT) {
            return;
        }
        if (hasAliveGiftBox()) {
            return;
        }
        if (fightMapManager.getWidth() < GIFT_BOX_MIN_MAP_SIZE || fightMapManager.getHeight() < GIFT_BOX_MIN_MAP_SIZE) {
            return;
        }
        if (!rollGiftBoxSpawnChance()) {
            return;
        }

        Boss giftBox = createRandomGiftBoxBoss();
        if (giftBox == null) {
            return;
        }
        pendingBosses.add(giftBox);
        giftBoxSpawnedCount++;
        lastGiftBoxSpawnTurn = turnCount;
    }

    boolean rollGiftBoxSpawnChance() {
        return RandomUtil.nextInt(100) < GIFT_BOX_SPAWN_CHANCE_PERCENT;
    }

    boolean pickFallingGiftBoxType() {
        return RandomUtil.nextBoolean();
    }

    private boolean hasAliveGiftBox() {
        for (int i = MAX_USER_FIGHT; i < totalPlayers; i++) {
            Player p = players[i];
            if (p != null && !p.isDead() && (p instanceof GiftBox || p instanceof GiftBoxFalling)) {
                return true;
            }
        }
        for (Boss pending : pendingBosses) {
            if (pending instanceof GiftBox || pending instanceof GiftBoxFalling) {
                return true;
            }
        }
        return false;
    }

    private Boss createRandomGiftBoxBoss() {
        boolean preferFalling = pickFallingGiftBoxType();
        if (preferFalling) {
            short[] pos = findFallingGiftBoxPosition();
            if (pos != null) {
                return new GiftBoxFalling(this, pos[0], pos[1]);
            }
            short[] flyingPos = findFlyingGiftBoxPosition();
            return flyingPos != null ? new GiftBox(this, flyingPos[0], flyingPos[1]) : null;
        } else {
            short[] pos = findFlyingGiftBoxPosition();
            if (pos != null) {
                return new GiftBox(this, pos[0], pos[1]);
            }
            short[] fallingPos = findFallingGiftBoxPosition();
            return fallingPos != null ? new GiftBoxFalling(this, fallingPos[0], fallingPos[1]) : null;
        }
    }

    private short[] findFallingGiftBoxPosition() {
        short mapWidth = fightMapManager.getWidth();
        short mapHeight = fightMapManager.getHeight();
        int minX = 60;
        int maxX = mapWidth - 60;
        if (minX >= maxX || mapHeight <= 60) {
            return null;
        }

        for (int attempt = 0; attempt < GIFT_BOX_SPAWN_MAX_ATTEMPTS; attempt++) {
            short x = (short) RandomUtil.nextInt(minX, maxX);
            for (short y = 35; y < mapHeight - 20; y++) {
                if (!fightMapManager.isCollision(x, y)) {
                    continue;
                }
                if (isClearAbove(x, y, 30) && !isNearAlivePlayer(x, y, 36)) {
                    return new short[]{x, y};
                }
                // Đụng khối đất không trống phía trên -> thử cột X khác
                break;
            }
        }
        return null;
    }

    private short[] findFlyingGiftBoxPosition() {
        short mapWidth = fightMapManager.getWidth();
        short mapHeight = fightMapManager.getHeight();
        int minX = 80;
        int maxX = mapWidth - 80;
        int minY = 60;
        int maxY = Math.max(minY, Math.min(220, mapHeight / 2));
        if (minX >= maxX) {
            return null;
        }

        for (int attempt = 0; attempt < GIFT_BOX_SPAWN_MAX_ATTEMPTS; attempt++) {
            short x = (short) RandomUtil.nextInt(minX, maxX);
            short y = (short) RandomUtil.nextInt(minY, maxY);
            if (isClearBoxRegion(x, y, 30, 30) && !isNearAlivePlayer(x, y, 40)) {
                return new short[]{x, y};
            }
        }
        return null;
    }

    private boolean isClearAbove(short x, short groundY, int clearanceHeight) {
        int topY = Math.max(0, groundY - clearanceHeight);
        for (int py = groundY - 1; py >= topY; py--) {
            if (fightMapManager.isCollision(x, (short) py)) {
                return false;
            }
        }
        return true;
    }

    private boolean isClearBoxRegion(short centerX, short bottomY, int width, int height) {
        int halfW = width / 2;
        for (int dx = -halfW; dx <= halfW; dx += 10) {
            for (int dy = 0; dy <= height; dy += 10) {
                if (fightMapManager.isCollision((short) (centerX + dx), (short) (bottomY - dy))) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean isNearAlivePlayer(short x, short y, int minDistance) {
        int minDistSq = minDistance * minDistance;
        for (int i = 0; i < MAX_USER_FIGHT; i++) {
            Player p = players[i];
            if (p == null || p.isDead()) {
                continue;
            }
            int dx = p.getX() - x;
            int dy = p.getY() - y;
            if (dx * dx + dy * dy < minDistSq) {
                return true;
            }
        }
        return false;
    }

    public void giveXpToTeammates(boolean isTeamBlue, int addXP, Player sharer) {
        int i = isTeamBlue ? 0 : 1;
        int step = isBossRoom() ? 1 : 2;

        for (; i < MAX_USER_FIGHT; i += step) {
            Player player = players[i];
            if (player != sharer
                    && player != null
                    && player.getUser() != null
                    && !player.isDead()) {
                player.updateXp(addXP, false);
            }
        }
    }

    int getNextValidTurn(int currentTurn, int min, int limit) {
        int range = limit - min;
        if (range <= 0) {
            return currentTurn;
        }
        int start = (currentTurn < min || currentTurn >= limit) ? min : currentTurn + 1;
        for (int offset = 0; offset < range; offset++) {
            int turn = min + ((start - min + offset) % range);
            Player player = players[turn];
            if (player != null && !player.isDead() && !INVALID_CHARACTER_IDS.contains(player.getCharacterId())) {
                return turn;
            }
        }
        return currentTurn;
    }

    /**
     * Kiểm tra kết quả trận đấu
     *
     * @return MatchResult nếu trận đấu đã kết thúc (DRAW/BLUE_WIN/RED_WIN),
     * null nếu trận đấu đang tiếp tục hoặc chưa bắt đầu
     */
    private MatchResult getMatchResult() {
        if (!phase.isInMatch()) {
            return null;
        }

        if (isBossRoom()) {
            int playerAliveCount = 0, bossAliveCount = 0, i = 0;
            while (i < MAX_USER_FIGHT) {
                Player player = players[i];
                if (player != null && !player.isDead()) {
                    playerAliveCount++;
                }
                i++;
            }
            while (i < totalPlayers) {
                Boss boss = (Boss) players[i];
                if (boss != null && !boss.isDead() && !(boss instanceof UFOPet) && !INVALID_CHARACTER_IDS.contains(boss.getCharacterId())) {
                    bossAliveCount++;
                }
                i++;
            }
            if (playerAliveCount == 0 || bossAliveCount == 0) {
                if (playerAliveCount == 0) {
                    return MatchResult.RED_WIN;
                } else {
                    return MatchResult.BLUE_WIN;
                }
            } else {
                return null;
            }
        } else {
            int redAliveCount = 0, blueAliveCount = 0;
            for (byte i = 0; i < MAX_USER_FIGHT; i++) {
                Player player = players[i];
                if (player == null) {
                    continue;
                }
                if (!player.isDead()) {
                    if (player.isTeamBlue()) {
                        blueAliveCount++;
                    } else {
                        redAliveCount++;
                    }
                }
            }
            if (redAliveCount == 0 || blueAliveCount == 0) {
                if (redAliveCount == blueAliveCount) {
                    return MatchResult.DRAW;
                } else if (redAliveCount == 0) {
                    return MatchResult.BLUE_WIN;
                } else {
                    return MatchResult.RED_WIN;
                }
            }
            if (initialAfkDraw || noDamageTurns >= MAX_NO_DAMAGE_TURNS || turnCount >= MAX_PVP_TURNS) {
                return MatchResult.DRAW;
            }
            return null;
        }
    }

    /**
     * Xử lý tất toán các thủ tục khi trận đấu kết thúc (có phe thắng/thua hoặc
     * hòa).
     */
    private void fightComplete(MatchResult result) {
        long duration = System.currentTimeMillis() - startTime;
        boolean fightInValid = duration < MIN_VALID_MATCH_DURATION_MS;
        if (fightInValid) {
            clearPendingMatchXpAndCup();
            for (byte i = 0; i < MAX_USER_FIGHT; i++) {
                Player player = players[i];
                if (player == null || player.getUser() == null) {
                    continue;
                }
                messageSender.sendMoneyErrorMessage(player.getUser(), GameString.MATCH_NOT_COUNTED);
            }
        } else {
            // Đảm bảo các điểm XP/Cúp tạm hoãn trong 5 giây đầu đều được cộng trước khi tổng kết Clan
            updateXpPlayers();
            updateCupPlayers();
        }

        int matchPlayerCount = getMatchPlayerCount();

        for (byte i = 0; i < MAX_USER_FIGHT; i++) {
            Player player = players[i];
            if (player == null || player.getUser() == null || player.isBot()) {
                continue;
            }
            User user = player.getUser();

            byte winStatus = 0;// Hòa
            if ((player.isTeamBlue() && result == MatchResult.BLUE_WIN) ||
                    (!player.isTeamBlue() && result == MatchResult.RED_WIN)) {
                winStatus = 1;// THắng
            } else if ((!player.isTeamBlue() && result == MatchResult.BLUE_WIN) ||
                    (player.isTeamBlue() && result == MatchResult.RED_WIN)) {
                winStatus = -1;// Thua
            }

            try {
                // Gửi thông báo kết thúc ván chơi
                Message ms = new Message(Cmd.STOP_GAME);
                DataOutputStream ds = ms.writer();
                ds.writeByte(winStatus);
                ds.writeByte(0);// exBonus
                int matchMoney = getMatchMoney();
                if (winStatus == 1 || winStatus == 0) {
                    ds.writeInt(matchMoney);
                } else {
                    ds.writeInt(-matchMoney);
                }
                ds.flush();
                messageSender.sendTo(user, ms);

                // Cộng thêm quà nếu trận đấu là hợp lệ (XP và Cúp đã được gửi đúng 1 lần qua user.updateXp / user.updateCup)
                if (!fightInValid) {
                    user.updateDailyMission(DailyMissionType.PLAY_MATCH, 1);
                    if (winStatus == 1) {
                        updateWinMissions(player, matchPlayerCount);
                    }

                    // Nếu chiến thắng trong đấu boss thì cộng thêm 10xp (áp dụng đủ x2/x3 clan + x2 cá nhân)
                    if (winStatus == 1 && isBossRoom()) {
                        int bossBonusXp = player.applyClanXpMultiplier(10);
                        int appliedBossXp = user.applyPersonalXpMultiplier(bossBonusXp);
                        user.updateXp(bossBonusXp, true);
                        player.addBonusAllXpUp(appliedBossXp);

                        int chance = RandomUtil.nextInt(100);
                        if (chance < 30) {// 30% nhận nguyên liệu
                            short quantity = (short) RandomUtil.nextInt(1, 5);
                            byte id = getRewardMaterialId();

                            SpecialItemChest newItem = new SpecialItemChest(quantity,
                                    SpecialItemManager.getSpecialItemById(id));
                            user.updateInventory(null, null, List.of(newItem), null);

                            String reward = String.format("Phần thưởng diệt trùm của bạn là %dx %s",
                                    newItem.getQuantity(), newItem.getItem().getName());
                            messageSender.sendServerMessage(user, reward);
                        } else {
                            StringBuilder reward = new StringBuilder("Phần thưởng diệt trùm của bạn là ");
                            int count = RandomUtil.nextInt(2, 3);
                            for (int k = 0; k < count; k++) {
                                byte indexItem = FightItemManager.getRandomItem();
                                byte quantity = 1;
                                user.updateFightItems(indexItem, quantity);
                                reward.append(quantity).append("x ");
                                reward.append(FightItemManager.FIGHT_ITEMS.get(indexItem).getName()).append(", ");
                            }
                            reward.deleteCharAt(reward.length() - 2);
                            messageSender.sendServerMessage(user, reward.toString());
                        }
                    }

                    // Cộng xp và cup cho clan
                    if (user.hasClan()) {
                        int clanXp = player.getAllXpUp() > 0 ? Math.max(1, player.getAllXpUp() / 10) : 0;
                        clanService.updateXp(user.getClanId(), user.getUserId(), clanXp);
                        clanService.updateCup(user.getClanId(), user.getUserId(), player.getAllCupUp());
                    }
                }

                // Cập nhật xu cuối trận
                int xuUp = getMatchMoney();
                if (xuUp > 0) {
                    switch (winStatus) {
                        // Thắng
                        case 1 -> {
                            xuUp = xuUp * 2;
                            user.updateXu(xuUp);
                            sendMoneyUpdate(player, xuUp);
                        }

                        // Hòa
                        case 0 -> {
                            user.updateXu(xuUp);
                            sendMoneyUpdate(player, xuUp);
                        }
                    }
                }
            } catch (IOException e) {
                e.printStackTrace();
            }
        }

        long completedMatchId = getCurrentMatchId();
        if (fightWait != null && isMatchContinuous()) {
            if (result == MatchResult.BLUE_WIN) {// Nếu là đấu liên hoàn và thắng thì đổi map
                fightWait.nextContinuousLevel(completedMatchId);

                // Xóa người chơi bị hạ khỏi phòng
                for (byte i = 0; i < MAX_USER_FIGHT; i++) {
                    Player player = players[i];
                    if (player == null || !player.isDead() || player.getUser() == null) {
                        continue;
                    }
                    User user = player.getUser();
                    fightWait.handleKickPlayer(completedMatchId, user.getUserId(), i, GameString.PLAYER_ELIMINATED);
                }
            } else if (result == MatchResult.RED_WIN) { // Nếu thua thì đuổi toàn bộ người chơi
                for (byte i = 0; i < MAX_USER_FIGHT; i++) {
                    Player player = players[i];
                    if (player == null || player.getUser() == null) {
                        continue;
                    }
                    User user = player.getUser();
                    fightWait.handleKickPlayer(completedMatchId, user.getUserId(), i, GameString.PLAYER_ELIMINATED);
                }
            }
        }

        boolean shouldOpenGiftBox = shouldOpenGiftBox(result, duration);
        int freeGiftBoxCount = getFreeGiftBoxCount();
        Set<Integer> winnerUserIds = new HashSet<>();
        if (shouldOpenGiftBox) {
            for (byte i = 0; i < MAX_USER_FIGHT; i++) {
                Player player = players[i];
                if (player == null || player.getUser() == null || player.isBot()) {
                    continue;
                }
                boolean isWinner = (player.isTeamBlue() && result == MatchResult.BLUE_WIN)
                        || (!player.isTeamBlue() && result == MatchResult.RED_WIN);
                if (isWinner) {
                    winnerUserIds.add(player.getUser().getUserId());
                }
            }
        }

        // Kết thúc ván đấu sau 8 giây (dùng TurnTimer để abortGame() có thể hủy nếu cả phòng đã thoát)
        turnTimer.schedule(8000, wrap(() -> {
            if (fightWait != null) {
                fightWait.fightComplete(completedMatchId,
                        shouldOpenGiftBox ? winnerUserIds : null,
                        freeGiftBoxCount);
            }
            refreshFightManager();
        }));
    }

    private int getMatchPlayerCount() {
        if (currentMatch != null) {
            return currentMatch.numPlayers();
        }
        int count = 0;
        for (byte i = 0; i < MAX_USER_FIGHT; i++) {
            if (players[i] != null) {
                count++;
            }
        }
        return count;
    }

    private void updateWinMissions(Player player, int matchPlayerCount) {
        User user = player.getUser();
        if (user == null || player.isBot()) {
            return;
        }
        user.updateDailyMission(DailyMissionType.WIN_MATCH, 1);
        if (isBossRoom()) {
            user.updateDailyMission(DailyMissionType.WIN_BOSS, 1);
            switch (getMatchMapId()) {
                case 35 -> user.updateMission(2, 1);     // Thắng ván đấu UFO
                case 36 -> user.updateMission(3, 1);     // Thắng ván đấu Khí Cầu
                case 38, 39 -> user.updateMission(4, 1); // Thắng ván đấu Ma
            }
        } else {
            user.updateDailyMission(DailyMissionType.WIN_PVP, 1);
            if (matchPlayerCount == 2) {
                user.updateMission(0, 1);  // Thắng ván solo
            } else if (matchPlayerCount >= 5) {
                user.updateMission(17, 1); // Thắng ván đấu trên 5 người chơi
            }
        }

        switch (player.getCharacterId()) {
            case 0 -> user.updateMission(13, 1); // Dùng Gunner thắng
            case 1 -> user.updateMission(14, 1); // Dùng Miss 6 thắng
            case 2 -> user.updateMission(15, 1); // Dùng Proton thắng
        }
    }

    private byte getRewardMaterialId() {
        switch (getMatchMapId()) {
            // Bom: Nhôm
            case 30, 31 -> {
                return 62;
            }

            // Nhện máy: Sắt
            case 32 -> {
                return 63;
            }

            // Người máy: Đồng
            case 33 -> {
                return 64;
            }

            // T-rex: Sắt
            case 34 -> {
                return 63;
            }

            // UFO: Gỗ
            case 35 -> {
                return 68;
            }

            // Khí cầu, Pháo đài băng, Đảo nguyền rủa, Lò phản ứng & Núi lửa dung nham: Vàng
            case 36, ICE_FORTRESS_MAP_ID, CURSED_ISLAND_MAP_ID, NUCLEAR_CORE_MAP_ID, VOLCANIC_CORE_MAP_ID -> {
                return 66;
            }

            // Nhện độc: Lông vũ
            case 37 -> {
                return 67;
            }

            // Nghĩa trang: Bạc
            default -> {
                return 65;
            }
        }
    }

    public void createShoot(Player player, byte bullId, short angle, byte force, byte force2, byte numShoot) {
        createShoot(player, bullId, angle, force, force2, numShoot, true);
    }

    public void createShoot(Player player, byte bullId, short angle, byte force, byte force2, byte numShoot,
                            boolean isNextTurn) {
        if (!phase.isInMatch()) {
            return;
        }
        if (isNextTurn) {
            phase = FightPhase.SHOT_IN_FLIGHT;
        }
        player.setActedInMatch(true);
        hasActionInTurn = true;
        if (!isBossRoom() && player.getIndex() < MAX_USER_FIGHT && bullId != 50) {
            if (player.isTeamBlue()) {
                blueShotCount++;
            } else {
                redShotCount++;
            }
        }
        if (player.isDoubleShoot()) {
            player.setDoubleShoot(false);
            numShoot = 2;
        } else {
            numShoot = 1;
        }

        // Tính toán người chơi nào rơi sao
        handleLuckUpdates();

        int xS = player.getX();
        int yS = player.getY();

        bulletManager.addShoot(player, bullId, angle, force, force2, numShoot);
        if (bulletManager.getBullets().isEmpty()) {
            log.warn("createShoot produced 0 bullets: index={}, characterId={}, usedItemId={}, bullId={}",
                    player.getIndex(), player.getCharacterId(), player.getUsedItemId(), bullId);
            bulletManager.resetBullets();
            if (isNextTurn) {
                doNextTurn();
            }
            return;
        }
        bulletManager.updateBullets();

        // Cập nhật nhiệm vụ bắn siêu cao / siêu xa (mỗi lượt bắn trúng địch cộng tối đa 1 lần)
        if (bulletManager.getSuperType() > 0 && bulletManager.isSuperHitEnemy()
                && !(player instanceof Boss) && player.getUser() != null) {
            player.getUser().updateMission(12, 1);
            player.getUser().updateDailyMission(DailyMissionType.SUPER_SHOT, 1);
        }

        // Gửi ms những người chơi may mắn
        updateLuckyPlayers();

        // Gủi ms bắn đạn
        sendFireArmyPacket(bullId, xS, yS, angle, force2, numShoot, player);

        int longestTrajectory = 0;
        for (Bullet bullet : bulletManager.getBullets()) {
            longestTrajectory = Math.max(longestTrajectory, bullet.getTrajectory().size());
        }

        // Xóa các đạn đã bắn
        bulletManager.resetBullets();

        // Server tự quyết thời điểm chuyển lượt theo ước lượng thời gian vẽ đạn, không chờ tín hiệu client
        if (isNextTurn) {
            turnTimer.schedule(ShotTiming.estimateMs(longestTrajectory, numShoot), wrap(this::doNextTurn));
        }
    }

    private void sendFireArmyPacket(byte bullId, int xS, int yS, short angle, byte force2, byte numShoot,
                                    Player player) {
        List<Bullet> bullets = bulletManager.getBullets();
        byte typeShoot = bulletManager.getTypeShoot();
        try {
            Message ms = new Message(Cmd.FIRE_ARMY);
            DataOutputStream ds = ms.writer();
            ds.writeByte(typeShoot);
            ds.writeByte(player.isUsePow() ? 1 : 0);
            ds.writeByte(player.getIndex());
            ds.writeByte(bullId);
            ds.writeShort(xS);
            ds.writeShort(yS);
            ds.writeShort(angle);
            if (bullId == 17 || bullId == 19) {
                ds.writeByte(force2);
            }
            if (bullId == 14 || bullId == 40) {
                ds.writeByte(0);// angle
                ds.writeByte(0);// force
            }
            if (bullId == 44 || bullId == 45 || bullId == 47) {
                ds.writeByte(0);// angle
            }
            ds.writeByte(numShoot);
            ds.writeByte(bullets.size());
            for (Bullet bullet : bullets) {
                List<Point> trajectory = bullet.getTrajectory();
                int size = trajectory.size();
                ds.writeShort(size);// Ghi độ dài quỹ đạo

                // if (log.isDebugEnabled()) {
                // log.debug("Bullet ID: {}, Trajectory Size: {}", bullId, size);
                // for (Point p : trajectory) {
                // log.debug("Bullet Trajectory Point: x={}, y={}", p.getX(), p.getY());
                // }
                // }

                if (typeShoot == 0) {// Ghi tọa độ theo dạng delta (chênh lệch)
                    for (int i = 0; i < size; i++) {
                        Point point = bullet.getTrajectory().get(i);

                        if (i == 0) {
                            // Điểm đầu tiên: ghi tọa độ tuyệt đối
                            ds.writeShort(point.getX());
                            ds.writeShort(point.getY());
                        } else {
                            if ((i == size - 1) && bullId == 49) {// Điểm cuối của laser Magenta
                                ds.writeShort(point.getX());
                                ds.writeShort(point.getY());
                                ds.writeByte(bullet.getDXLaser());
                                ds.writeByte(bullet.getDYLaser());
                            } else {
                                Point prevPoint = bullet.getTrajectory().get(i - 1);
                                ds.writeByte((byte) (point.getX() - prevPoint.getX()));
                                ds.writeByte((byte) (point.getY() - prevPoint.getY()));
                            }
                        }
                    }
                } else if (typeShoot == 1) { // Ghi tọa độ tuyệt đối cho mỗi điểm
                    for (Point point : bullet.getTrajectory()) {
                        ds.writeShort(point.getX());
                        ds.writeShort(point.getY());
                    }
                }

                if (bullId == 48) {
                    ds.writeByte(bullet.getHitPoints().size());
                    for (Point hit : bullet.getHitPoints()) {
                        ds.writeShort(hit.getX());
                        ds.writeShort(hit.getY());
                    }
                }
            }

            // Ghi thông tin nếu đạn siêu cao
            byte superType = bulletManager.getSuperType();
            ds.writeByte(superType);
            if (superType == 1 || superType == 2) {
                ds.writeShort(bulletManager.getSuperX());
                ds.writeShort(bulletManager.getSuperY());
            }
            ds.flush();
            broadcastToTeam(ms);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void handleItem(Player player, byte itemIndex) {
        switch (itemIndex) {
            // Hồi máu
            case 0 -> {
                player.updateHP((short) 350);
                sendHpUpdate(player.getIndex());
            }

            // Bắn x2
            case 2 -> player.setDoubleShoot(true);

            // Đi x2
            case 3 -> player.setDoubleSpeed(true);

            // Tàng hình
            case 4 -> player.setVanishCount((byte) 5);

            // Ngưng gió
            case 5 -> {
                player.setWindStopCount((byte) 5);
                updateWind();
            }

            // Hồi máu đồng đội
            case 10 -> {
                byte n = (byte) (isBossRoom() ? 1 : 2);
                byte i = (byte) (player.isTeamBlue() ? 0 : 1);
                for (; i < MAX_USER_FIGHT; i += n) {
                    Player pl = players[i];
                    if (pl == null || pl.isDead()) {
                        continue;
                    }
                    short hpUp = (short) (pl.getMaxHp() * 0.3);
                    pl.updateHP(hpUp);
                    sendHpUpdate(i);
                }
            }

            // Tự sát
            case 24 -> createShoot(player, (byte) 50, (short) 0, (byte) 0, (byte) 0, (byte) 1);

            // Ufo (chỉ dùng trong PvP, đã chặn ở phòng Boss qua UNAUTHORIZED_ITEMS)
            case 27 -> {
                UFOPet ufoPet = new UFOPet(this, player, (short) 140, (short) 0);
                spawnBosses(List.of(ufoPet));
                hasActionInTurn = true;
                doNextTurn();
            }

            // Hồi máu 50%
            case 32 -> {
                short hpUp = (short) (player.getMaxHp() / 2);
                player.updateHP(hpUp);
                sendHpUpdate(player.getIndex());
            }

            // Hồi máu 100%
            case 33 -> {
                player.updateHP(player.getMaxHp());
                sendHpUpdate(player.getIndex());
            }

            // Vô hình
            case 34 -> player.setInvisibleCount((byte) 10);

            // Hút máu
            case 35 -> player.setVampireCount((byte) 2);
        }
    }

    public Player getPlayerTurn() {
        int currentTurn = getCurrentTurn();
        if (currentTurn < 0 || currentTurn >= players.length) {
            return null;
        }
        return players[currentTurn];
    }

    public Player getRandomPlayer(Predicate<Player> condition) {
        List<Player> validPlayers = new ArrayList<>(MAX_USER_FIGHT);

        for (byte i = 0; i < MAX_USER_FIGHT; i++) {
            Player player = players[i];

            boolean isValid = player != null && player.getUser() != null && !player.isDead();

            if (isValid && (condition == null || condition.test(player))) {
                validPlayers.add(player);
            }
        }

        if (validPlayers.isEmpty()) {
            return null;
        }

        return validPlayers.get(RandomUtil.nextInt(validPlayers.size()));
    }

    public Player findClosestPlayer(short targetX, short targetY) {
        Player closestPlayer = null;
        int closestDistanceSquared = Integer.MAX_VALUE;

        for (byte index = 0; index < MAX_USER_FIGHT; index++) {
            Player player = this.players[index];
            if (player == null || player.getUser() == null || player.isDead()) {
                continue;
            }

            int deltaX = player.getX() - targetX;
            int deltaY = player.getY() - targetY;
            int distanceSquared = deltaX * deltaX + deltaY * deltaY;

            if (distanceSquared < closestDistanceSquared) {
                closestDistanceSquared = distanceSquared;
                closestPlayer = player;
            }
        }

        return closestPlayer;
    }

    public Player getRandomPlayer() {
        List<Player> validPlayers = new ArrayList<>();

        for (byte i = 0; i < MAX_USER_FIGHT; i++) {
            Player player = players[i];
            if (player == null || player.getUser() == null || player.isDead()) {
                continue;
            }
            validPlayers.add(player);
        }

        if (validPlayers.isEmpty()) {
            return null;
        }

        int randomIndex = RandomUtil.nextInt(0, validPlayers.size() - 1);
        return validPlayers.get(randomIndex);
    }

    public void collisionPlayers(short x, short y, Bullet bullet) {
        for (int i = 0; i < totalPlayers; i++) {
            Player player = players[i];
            if (player == null) {
                continue;
            }

            player.collision(x, y, bullet);
        }
    }

    public void onBulletExplode(short bx, short by, Bullet bullet) {
        int impactRadius = Bullet.getImpactRadiusByBullId(bullet.bullId);

        for (Player player : players) {
            if (player == null || player.isDead() || player.getInvisibleCount() > 0) {
                continue;
            }

            if (isInRange(player, bx, by, impactRadius)) {
                applyBulletEffect(bullet, player);
            }
        }
    }

    private void applyBulletEffect(Bullet bullet, Player player) {
        switch (bullet.getBullId()) {
            case 51 -> {// Bom mù
                if (player.getEyeSmokeCount() <= 0) {
                    player.setUpdateEyeSmoke(true);
                }
                player.setEyeSmokeCount((byte) 5);
            }

            case 54 -> {// Đóng băng
                if (player.getFreezeCount() <= 0) {
                    player.setUpdateFreeze(true);
                }
                player.setFreezeCount((byte) 5);
            }

            case 55 -> {// Khói độc
                if (player.getCharacterId() == 17 || INVALID_CHARACTER_IDS.contains(player.getCharacterId())) {
                    return;
                }
                if (!player.isPoisoned()) {
                    player.setPoisoned(true);
                    player.setPoisonSource(bullet.getPlayer());
                    player.setUpdatePoison(true);
                }
            }
        }
    }

    private boolean isInRange(Player pl, int bx, int by, int radius) {
        int dx = pl.getX() - bx;
        int dy = (pl.getY() - pl.height / 2) - by;

        int distanceSq = dx * dx + dy * dy;
        int hitRadius = radius + pl.width / 2;

        return distanceSq <= hitRadius * hitRadius;
    }

    /**
     * Compares the map holes reported by a client against the server's holes dug since that client's last ack.
     * Resyncs mismatched tiles ({@code action = 0}) when discrepancies are found, then sends an ack
     * ({@code action = 1}) so the client clears its accumulated {@code MM.vHoleInfo} list.
     */
    @Override
    public void checkClientHoles(int userId, List<MapHole> clientHoles) {
        fightLoop.submit(wrap(() -> {
            if (!phase.isInMatch()) {
                return;
            }
            int index = getPlayerIndexByUserId(userId);
            if (index == -1 || players[index] == null || players[index].getUser() == null) {
                return;
            }

            User user = players[index].getUser();
            List<MapHole> serverHoles = fightMapManager.getHoles();
            List<MapTile> mapTiles = fightMapManager.getMapTiles();
            int from = Math.min(holeAckIndex.getOrDefault(userId, 0), serverHoles.size());
            List<MapHole> expected = serverHoles.subList(from, serverHoles.size());

            MapHoleVerifier.VerificationResult result = MapHoleVerifier.verify(expected, clientHoles, mapTiles.size());
            if (result.isMatched()) {
                log.debug("Holes match user={} serverHoles={} clientHoles={}", userId, expected.size(), clientHoles.size());
            } else {
                log.warn("Hole mismatch user={} unknownClient={} missingServer={} resyncTiles={}",
                        userId, result.unknownClientHoles(), result.missingServerHoles(), result.tilesToResync());
                try {
                    for (Message resyncMs : MapHoleVerifier.buildResyncMessages(result.tilesToResync(), mapTiles)) {
                        messageSender.sendTo(user, resyncMs);
                    }
                } catch (IOException e) {
                    log.error("Failed to build map resync packet for user {}", userId, e);
                }
            }

            // Luôn gửi ack sau cùng (kể cả sau resync) vì client chỉ xóa MM.vHoleInfo khi nhận action = 1
            holeAckIndex.put(userId, serverHoles.size());
            sendHoleAck(user);
        }));
    }

    /**
     * Sends {@link Cmd#CHECK_MAKE_HOLE} with {@code action = 1} so clients clear {@code MM.vHoleInfo}.
     *
     * @param user target client, or {@code null} to broadcast to the whole room
     */
    private void sendHoleAck(User user) {
        try {
            Message ms = MapHoleVerifier.buildAckMessage();
            if (user == null) {
                fightWait.sendToTeam(ms);
            } else {
                messageSender.sendTo(user, ms);
            }
        } catch (IOException e) {
            log.error("Failed to send CHECK_MAKE_HOLE ack", e);
        }
    }

    @Override
    public void sendBombPlaced(int bombId, int x, int y) {
        try {
            Message ms = new Message(Cmd.TIME_BOMB);
            DataOutputStream ds = ms.writer();
            ds.writeByte(0);
            ds.writeByte(bombId);
            ds.writeInt(x);
            ds.writeInt(y);
            ds.flush();
            broadcastToTeam(ms);
        } catch (IOException e) {
            log.error("Failed to send TIME_BOMB placed packet", e);
        }
    }

    @Override
    public void sendBombExplode(int bombId) {
        try {
            Message ms = new Message(Cmd.TIME_BOMB);
            DataOutputStream ds = ms.writer();
            ds.writeByte(1);
            ds.writeByte(bombId);
            ds.flush();
            broadcastToTeam(ms);
        } catch (IOException e) {
            log.error("Failed to send TIME_BOMB explode packet", e);
        }
    }

    private Runnable wrap(Runnable task) {
        return () -> {
            try {
                task.run();
            } catch (Exception e) {
                log.error("Exception in fightLoop: ", e);
            }
        };
    }
}
