package com.tuyenngoc.gameserver.fight;

import java.util.List;
import java.util.concurrent.Future;
import java.util.function.Predicate;

public interface IFightManager extends IFightBase {

    void startGame(MatchStartSnapshot snapshot);

    void abortGame();

    Future<?> leaveGame(int userId);

    void handlePlayerMove(int userId, short x, short y);

    void skipTurn(int userId);

    void updatePlayerCoordinates(int userId, short x, short y);

    default void checkClientHoles(int userId, List<MapHole> clientHoles) {
    }

    void useItem(int userId, byte itemIndex);

    void addPendingBoss(Boss player);

    default int scaleBossHp(int baseHp) {
        return baseHp;
    }

    default byte getMatchMapId() {
        return -1;
    }

    void sendUpdateCoordinates(byte index);

    void sendCapture(byte index, byte toIndex);

    void sendBulletHit(byte index, byte toIndex);

    void sendPlayerFlyPosition(byte index);

    void sendGhostAttackInfo(byte index, byte toIndex);

    short[] getForceArgXY(int idGun, boolean isXuyenMap, short X, short Y, short toX, short toY, short Mx, short My, int arg, int force, int msg, int g100);

    void nextTurn();

    void giveXpToTeammates(boolean isTeamBlue, int addXP, Player sharer);

    void createShoot(Player player, byte bullId, short angle, byte force, byte force2, byte numShoot);

    void createShoot(Player player, byte bullId, short angle, byte force, byte force2, byte numShoot, boolean isNextTurn);

    Player getRandomPlayer(Predicate<Player> condition);

    Player findClosestPlayer(short targetX, short targetY);

    Player getRandomPlayer();

    void collisionPlayers(short x, short y, Bullet bullet);

    void onBulletExplode(short bx, short by, Bullet bullet);

    default void sendBombPlaced(int bombId, int x, int y) {
    }

    default void sendBombExplode(int bombId) {
    }
}
