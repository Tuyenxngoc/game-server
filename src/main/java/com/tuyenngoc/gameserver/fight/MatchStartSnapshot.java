package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.entity.User;

import java.util.Arrays;
import java.util.Map;

/**
 * Immutable snapshot of room configuration and participants captured by {@link FightWait}
 * at the moment a match starts, so {@link FightManager} does not read mutable room state across threads.
 *
 * @param clanItemsByClanId active clan items of every member clan, loaded from the database before the match
 *                          reaches the fight loop; a clan missing from the map is treated as having no items
 */
public record MatchStartSnapshot(
        long matchId,
        byte roomType,
        byte mapId,
        int money,
        byte numPlayers,
        boolean continuous,
        User[] users,
        byte[][] items,
        Map<Short, boolean[]> clanItemsByClanId
) {
    public MatchStartSnapshot {
        users = users != null ? Arrays.copyOf(users, users.length) : new User[0];
        if (items != null) {
            byte[][] copied = new byte[items.length][];
            for (int i = 0; i < items.length; i++) {
                copied[i] = items[i] != null ? Arrays.copyOf(items[i], items[i].length) : null;
            }
            items = copied;
        } else {
            items = new byte[0][];
        }
        clanItemsByClanId = clanItemsByClanId != null ? Map.copyOf(clanItemsByClanId) : Map.of();
    }

    public MatchStartSnapshot(long matchId, byte roomType, byte mapId, int money, byte numPlayers,
                              boolean continuous, User[] users, byte[][] items) {
        this(matchId, roomType, mapId, money, numPlayers, continuous, users, items, Map.of());
    }

    public boolean isBossRoom() {
        return roomType == 5;
    }

    public User userAt(int slot) {
        return slot >= 0 && slot < users.length ? users[slot] : null;
    }

    public byte[] itemsAt(int slot) {
        if (slot < 0 || slot >= items.length || items[slot] == null) {
            return null;
        }
        return Arrays.copyOf(items[slot], items[slot].length);
    }
}
