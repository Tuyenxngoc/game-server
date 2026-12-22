package com.tuyenngoc.gameserver.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ClanMemDTO {
    private int userId;
    private String username;
    private int point;
    private byte activeCharacter;
    private byte online;
    private byte level;
    private byte levelPt;
    private byte index;
    private int cup;
    private short[] dataEquip;
    private String contributeText;
    private String contributeCount;
}