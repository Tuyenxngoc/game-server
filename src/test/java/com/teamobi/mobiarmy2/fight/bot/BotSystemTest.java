package com.teamobi.mobiarmy2.fight.bot;

import com.teamobi.mobiarmy2.entity.User;
import com.teamobi.mobiarmy2.fight.Boss;
import com.teamobi.mobiarmy2.fight.Bullet;
import com.teamobi.mobiarmy2.fight.FightMapManager;
import com.teamobi.mobiarmy2.fight.IFightManager;
import com.teamobi.mobiarmy2.fight.Player;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BotSystemTest {

    @Test
    void botFactoryInitializesSafeUserWithoutSessionOrDb() {
        User bot = BotFactory.createBot(25, 6);
        assertTrue(bot.isBot());
        assertEquals(6, bot.getActiveCharacterId());
        assertEquals(25, bot.getCurrentLevel());
        assertTrue(bot.getUserId() <= -10_000, "Bot userId must be <= -10000");

        int[] abilities = bot.calculateCharacterAbilities((short) 0);
        assertTrue(abilities[0] > 1000, "Scaled bot HP should exceed base 1000");
        assertTrue(abilities[1] > 100, "Scaled bot damage% should exceed base 100");
        assertNotNull(bot.getEquips());
        assertDoesNotThrow(bot::getGunId);

        int initialXu = bot.getXu();
        assertDoesNotThrow(() -> {
            bot.updateXu(-5000);
            bot.updateXp(100, true);
            bot.updateCup(20);
            bot.updateFightItems((byte) 0, (byte) -1);
            bot.updateMission(1, 1);
            bot.sendUpdateMoney();
            bot.sendUpdateCup(10);
            bot.sendUpdateXp(50, false);
        });
        assertEquals(initialXu, bot.getXu(), "Bot xu must remain immutable");
    }

    @Test
    void botBrainShootsEnemyInPvpAndSupportsTwoStageChicky() {
        FightMapManager map = mapWithSize((short) 1200, (short) 600);
        Player[] players = new Player[3];

        AtomicBoolean shotFired = new AtomicBoolean(false);
        AtomicInteger firedBullId = new AtomicInteger(-1);
        AtomicInteger firedForce2 = new AtomicInteger(-1);
        AtomicBoolean skipped = new AtomicBoolean(false);

        IFightManager fm = createStubFightManager(map, players, (byte) 10, (byte) 0,
                (p, bullId, angle, force, force2, numShoot) -> {
                    shotFired.set(true);
                    firedBullId.set(bullId);
                    firedForce2.set(force2);
                },
                () -> skipped.set(true));

        User botUser = BotFactory.createBot(10, 6); // Chicky
        Player bot = new Player(fm, botUser, (byte) 0, true, (short) 200, (short) 420,
                new byte[8], botUser.calculateCharacterAbilities((short) 0), new boolean[20]);
        Player ally = new Player(fm, (byte) 0, (short) 260, (short) 420, (short) 24, (short) 24, 1000, 0);
        ally.setTeamBlue(true);
        Player enemy = new Player(fm, (byte) 0, (short) 560, (short) 420, (short) 24, (short) 24, 800, 0);
        enemy.setTeamBlue(false);

        players[0] = bot;
        players[1] = ally;
        players[2] = enemy;

        BotBrain.takeTurn(fm, bot, false);

        assertTrue(shotFired.get(), "Bot Chicky must fire a shot at enemy");
        assertFalse(skipped.get(), "Bot should not skip when enemy is reachable");
        assertEquals(19, firedBullId.get(), "Chicky default bullet is 19");
        assertTrue(firedForce2.get() >= 1 && firedForce2.get() <= 30,
                "Chicky bot must compute valid force2 in [1..30], got " + firedForce2.get());
    }

    @Test
    void botBrainTargetsBossOnlyInCoopBossRoom() {
        FightMapManager map = mapWithSize((short) 1200, (short) 600);
        Player[] players = new Player[3];

        AtomicBoolean shotFired = new AtomicBoolean(false);
        IFightManager fm = createStubFightManager(map, players, (byte) 0, (byte) 0,
                (p, bullId, angle, force, force2, numShoot) -> shotFired.set(true),
                () -> {});

        User botUser = BotFactory.createBot(10, 0);
        Player bot = new Player(fm, botUser, (byte) 0, true, (short) 200, (short) 420,
                new byte[8], botUser.calculateCharacterAbilities((short) 0), new boolean[20]);
        Player humanAlly = new Player(fm, (byte) 0, (short) 300, (short) 420, (short) 24, (short) 24, 1000, 0);
        humanAlly.setTeamBlue(true);
        Boss boss = new Boss(fm, (byte) 14, "Robot", (short) 650, (short) 420, (short) 24, (short) 25, 3000, 4) {
            @Override
            public void turnAction() {}
        };

        players[0] = bot;
        players[1] = humanAlly;
        players[2] = boss;

        List<Player> targets = BotBrain.findEnemiesSorted(fm, bot, true);
        assertEquals(1, targets.size(), "In boss room, bot must only target Boss, never human ally");
        assertEquals(boss, targets.getFirst());

        BotBrain.takeTurn(fm, bot, true);
        assertTrue(shotFired.get(), "Bot must shoot Boss in Co-op boss room");
    }

    @Test
    void botBrainSkipsSafelyWhenNoEnemiesAlive() {
        FightMapManager map = mapWithSize((short) 1200, (short) 600);
        Player[] players = new Player[1];

        AtomicBoolean skipped = new AtomicBoolean(false);
        IFightManager fm = createStubFightManager(map, players, (byte) 0, (byte) 0,
                (p, bullId, angle, force, force2, numShoot) -> {},
                () -> skipped.set(true));

        User botUser = BotFactory.createBot(10, 0);
        Player bot = new Player(fm, botUser, (byte) 0, true, (short) 200, (short) 420,
                new byte[8], botUser.calculateCharacterAbilities((short) 0), new boolean[20]);
        players[0] = bot;

        BotBrain.takeTurn(fm, bot, false);
        assertTrue(skipped.get(), "Bot must call doNextTurn when no enemies are alive");
    }

    @Test
    void parseCharacterIdSupportsCommonNames() {
        assertEquals(0, BotFactory.parseCharacterId("gunner"));
        assertEquals(2, BotFactory.parseCharacterId("3tia"));
        assertEquals(6, BotFactory.parseCharacterId("chicky"));
        assertEquals(7, BotFactory.parseCharacterId("tazran"));
        assertEquals(8, BotFactory.parseCharacterId("apache"));
        assertEquals(9, BotFactory.parseCharacterId("magenta"));
        assertEquals(-1, BotFactory.parseCharacterId("3"));
        assertEquals(-1, BotFactory.parseCharacterId("unknown"));
    }

    @Test
    void botObstacleColliderBlocksCorpsesAndAlliesButNotShooterOrTarget() {
        FightMapManager map = mapWithSize((short) 1200, (short) 600);
        Player[] players = new Player[4];
        IFightManager fm = createStubFightManager(map, players, (byte) 0, (byte) 0,
                (p, bullId, angle, force, force2, numShoot) -> {}, () -> {});

        User botUser = BotFactory.createBot(10, 0);
        Player bot = new Player(fm, botUser, (byte) 0, true, (short) 200, (short) 420,
                new byte[8], botUser.calculateCharacterAbilities((short) 0), new boolean[20]);
        Player corpse = new Player(fm, (byte) 0, (short) 240, (short) 420, (short) 24, (short) 24, 1000, 0);
        corpse.die(); // xác chết vẫn chặn đạn
        Player ally = new Player(fm, (byte) 0, (short) 300, (short) 420, (short) 24, (short) 24, 1000, 0);
        ally.setTeamBlue(true);
        Player enemy = new Player(fm, (byte) 0, (short) 520, (short) 420, (short) 24, (short) 24, 1000, 0);
        enemy.setTeamBlue(false);

        players[0] = bot;
        players[1] = corpse;
        players[2] = ally;
        players[3] = enemy;

        var collider = BotBrain.buildObstacleCollider(fm, map, bot, enemy);

        assertTrue(collider.isBlocked(240, 408), "Corpse must be treated as an obstacle");
        assertTrue(collider.isBlocked(300, 408), "Ally in line of fire must be treated as an obstacle");
        assertFalse(collider.isBlocked(200, 408), "Shooter must not block itself");
        assertFalse(collider.isBlocked(520, 408), "Target must not be treated as a terrain blocker");
    }

    private static FightMapManager mapWithSize(short width, short height) {
        return new FightMapManager() {
            @Override
            public short getWidth() {
                return width;
            }

            @Override
            public short getHeight() {
                return height;
            }
        };
    }

    @FunctionalInterface
    private interface ShootCallback {
        void onShoot(Player player, byte bullId, short angle, byte force, byte force2, byte numShoot);
    }

    private static IFightManager createStubFightManager(
            FightMapManager map, Player[] players, byte windX, byte windY,
            ShootCallback onShoot, Runnable onNextTurn) {
        return new IFightManager() {
            public void startGame() {}
            public void startGame(com.teamobi.mobiarmy2.fight.MatchStartSnapshot snapshot) {}
            public void abortGame() {}
            public void handlePlayerShoot(int u, byte b, short x, short y, short a, byte f, byte f2, byte n) {}
            public void sendMessageUpdateXY(int index) {}
            public FightMapManager getFightMapManager() { return map; }
            public Player[] getPlayers() { return players; }
            public int getTotalPlayers() { return players.length; }
            public byte getWindX() { return windX; }
            public byte getWindY() { return windY; }
            public void doNextTurn() { onNextTurn.run(); }
            public Player getPlayerTurn() { return players[0]; }
            public java.util.concurrent.Future<?> leaveGame(int userId) { return java.util.concurrent.CompletableFuture.completedFuture(null); }
            public void handlePlayerMove(int userId, short x, short y) {}
            public void skipTurn(int userId) {}
            public void updatePlayerCoordinates(int userId, short x, short y) {}
            public void useItem(int userId, byte itemIndex) {}
            public void addPendingBoss(Boss player) {}
            public void sendUpdateCoordinates(byte index) {}
            public void sendCapture(byte index, byte toIndex) {}
            public void sendBulletHit(byte index, byte toIndex) {}
            public void sendPlayerFlyPosition(byte index) {}
            public void sendGhostAttackInfo(byte index, byte toIndex) {}
            public short[] getForceArgXY(int idGun, boolean isXuyenMap, short X, short Y, short toX, short toY,
                                         short Mx, short My, int arg, int force, int msg, int g100) { return null; }
            public void nextTurn() { onNextTurn.run(); }
            public void giveXpToTeammates(boolean isTeamBlue, int addXP, Player sharer) {}
            public void createShoot(Player p, byte b, short a, byte f, byte f2, byte n) {
                onShoot.onShoot(p, b, a, f, f2, n);
            }
            public void createShoot(Player p, byte b, short a, byte f, byte f2, byte n, boolean next) {
                onShoot.onShoot(p, b, a, f, f2, n);
            }
            public Player getRandomPlayer(Predicate<Player> condition) { return null; }
            public Player findClosestPlayer(short targetX, short targetY) { return null; }
            public Player getRandomPlayer() { return null; }
            public void collisionPlayers(short x, short y, Bullet bullet) {}
            public void onBulletExplode(short bx, short by, Bullet bullet) {}
        };
    }
}
