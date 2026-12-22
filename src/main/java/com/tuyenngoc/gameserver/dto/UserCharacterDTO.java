package com.tuyenngoc.gameserver.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class UserCharacterDTO {
    private long userCharacterId;
    private short[] additionalPoints;
    private int[] data;
    private int level;
    private int points;
    private int xp;
    private byte characterId;
    private int userId;
}
