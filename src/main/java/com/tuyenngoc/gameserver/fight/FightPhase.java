package com.tuyenngoc.gameserver.fight;

/**
 * Lifecycle phases of a match managed by {@link FightManager}.
 */
public enum FightPhase {
    /** Match has not started yet or has finished resetting. */
    NOT_STARTED,

    /** Waiting for the current player (or bot) to act in their turn. */
    PLAYER_ACTION,

    /** Waiting for the current boss to act in its turn. */
    BOSS_ACTION,

    /** A shot has been fired and the server is waiting for its estimated flight time. */
    SHOT_IN_FLIGHT,

    /** Match result has been decided and rewards are being settled before returning to the room. */
    SETTLING;

    /**
     * Returns {@code true} when a match is actively running (neither idle nor settling).
     */
    public boolean isInMatch() {
        return this != NOT_STARTED && this != SETTLING;
    }
}
