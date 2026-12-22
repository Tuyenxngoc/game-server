package com.tuyenngoc.gameserver.fight.bot;

import com.tuyenngoc.gameserver.fight.*;
import com.tuyenngoc.gameserver.fight.boss.GiftBox;
import com.tuyenngoc.gameserver.fight.boss.GiftBoxFalling;
import com.tuyenngoc.gameserver.fight.aim.AimRequest;
import com.tuyenngoc.gameserver.fight.aim.AimSolver;
import com.tuyenngoc.gameserver.fight.aim.BulletProfile;
import com.tuyenngoc.gameserver.fight.aim.ShotSolution;
import com.tuyenngoc.gameserver.fight.aim.TerrainCollider;
import com.tuyenngoc.gameserver.server.CharacterManager;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Bộ não AI điều khiển lượt bắn của Bot trong {@link IFightManager}.
 *
 * <p>Hỗ trợ cả 2 chế độ:
 * <ul>
 *   <li><b>PvP:</b> nhắm người chơi phe đối thủ.</li>
 *   <li><b>Co-op Boss ({@code isBossRoom = true}):</b> đồng hành cùng người chơi bắn Boss.</li>
 * </ul>
 */
@Slf4j
public final class BotBrain {

    private BotBrain() {
    }

    /**
     * Thực thi 1 lượt của Bot (được gọi trên luồng {@code fightLoop} của {@link FightManager}).
     */
    public static void takeTurn(IFightManager fightManager, Player bot, boolean isBossRoom) {
        if (bot == null || bot.isDead() || fightManager.getPlayerTurn() != bot) {
            return;
        }

        int bullId = BulletFactory.getDefaultBulletId(bot.getCharacterId());
        if (bullId < 0) {
            fightManager.doNextTurn();
            return;
        }

        List<Player> enemies = findEnemiesSorted(fightManager, bot, isBossRoom);
        if (enemies.isEmpty()) {
            fightManager.doNextTurn();
            return;
        }

        FightMapManager map = fightManager.getFightMapManager();
        BulletProfile profile = BulletProfile.forBulletId(bullId, false);
        int minAngle = CharacterManager.getMinAngle(bot.getCharacterId());

        // Thử lần lượt từng mục tiêu ưu tiên (gần nhất / ít máu nhất) cho tới khi tìm được đường bắn
        for (Player target : enemies) {
            TerrainCollider collider = buildObstacleCollider(fightManager, map, bot, target);
            AimRequest req = AimRequest.builder()
                    .shooter(bot.getX(), bot.getY())
                    .target(
                            target.getX(),
                            target.getY() - target.getHeight() / 2,
                            Math.max(1, target.getWidth() / 2 - 1),
                            Math.max(1, target.getHeight() / 2 - 1)
                    )
                    .wind(fightManager.getWindX(), fightManager.getWindY())
                    .terrain(collider, false)
                    .mapSize(map.getWidth(), map.getHeight())
                    .minAngle(minAngle)
                    .build();

            ShotSolution sol = AimSolver.solveExact(req, profile);
            if (sol != null) {
                log.debug("Bot [{}] shooting bullId={} angle={} force={} force2={} hits={}",
                        bot.getUser() != null ? bot.getUser().getUsername() : bot.getIndex(),
                        bullId, sol.angle(), sol.force(), sol.force2(), sol.hitCount());
                fightManager.createShoot(
                        bot,
                        (byte) bullId,
                        (short) sol.angle(),
                        (byte) sol.force(),
                        (byte) sol.force2(),
                        (byte) 1
                );
                return;
            }
        }

        // Không tìm thấy đường bắn tới bất kỳ mục tiêu nào -> bỏ lượt an toàn
        fightManager.doNextTurn();
    }

    /**
     * Tìm danh sách kẻ địch còn sống, sắp xếp ưu tiên: ít máu + gần nhất.
     */
    static List<Player> findEnemiesSorted(IFightManager fightManager, Player bot, boolean isBossRoom) {
        Player[] players = fightManager.getPlayers();
        int total = fightManager.getTotalPlayers();
        List<Player> candidates = new ArrayList<>();

        for (int i = 0; i < total; i++) {
            Player p = players[i];
            if (p == null || p == bot || p.isDead() || p instanceof GiftBox || p instanceof GiftBoxFalling) {
                continue;
            }
            if (isBossRoom) {
                if (!(p instanceof Boss) || !p.shouldCollide() || p.getWidth() <= 0 || p.getHeight() <= 0) {
                    continue;
                }
            } else {
                if (p.isTeamBlue() == bot.isTeamBlue()) {
                    continue;
                }
            }
            candidates.add(p);
        }

        // Ưu tiên mục tiêu yếu máu (HP thấp) và ở gần
        candidates.sort(Comparator.comparingInt(p -> {
            int dx = p.getX() - bot.getX();
            int dy = p.getY() - bot.getY();
            int dist = (int) Math.hypot(dx, dy);
            return p.getHp() + dist;
        }));
        return candidates;
    }

    /**
     * Builds a collider combining map terrain with every other collidable player (including corpses
     * and allies) so the bot arcs over obstacles instead of hitting them.
     */
    static TerrainCollider buildObstacleCollider(
            IFightManager fightManager, FightMapManager map, Player shooter, Player target) {
        Player[] players = fightManager.getPlayers();
        int total = Math.min(fightManager.getTotalPlayers(), players != null ? players.length : 0);
        List<Player> blockers = new ArrayList<>();
        for (int i = 0; i < total; i++) {
            Player p = players[i];
            if (p == null || p == shooter || p == target) {
                continue;
            }
            if (p.shouldCollide() && p.getInvisibleCount() <= 0 && p.getWidth() > 0 && p.getHeight() > 0) {
                blockers.add(p);
            }
        }
        if (blockers.isEmpty()) {
            return (px, py) -> map.isCollision((short) px, (short) py);
        }
        Player[] blockerArr = blockers.toArray(new Player[0]);
        return (px, py) -> {
            short sx = (short) px;
            short sy = (short) py;
            if (map.isCollision(sx, sy)) {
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
}
