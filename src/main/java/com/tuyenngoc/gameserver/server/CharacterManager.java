package com.tuyenngoc.gameserver.server;

import com.tuyenngoc.gameserver.entity.Character;

import java.util.ArrayList;
import java.util.List;

public class CharacterManager {
    public static final List<Character> CHARACTERS = new ArrayList<>();

    /**
     * Returns the configured minimum firing angle for a character, reading from DB-loaded
     * {@link #CHARACTERS} with fallback defaults matching the {@code characters} table.
     */
    public static int getMinAngle(int characterId) {
        for (Character character : CHARACTERS) {
            if (character != null && character.getId() == characterId) {
                return character.getMinAngle();
            }
        }
        return switch (characterId) {
            case 3, 5 -> 30;  // King Kong, Granos
            case 4, 9 -> 20;  // Rocketer, Magenta
            case 7 -> 1;      // Tarzan
            default -> -45;   // Gunner, Aka, 3 tia, Chicky, Apache
        };
    }
}