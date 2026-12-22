package com.tuyenngoc.gameserver.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ClanDTO {
    private short clanId;
    private String name;
    private byte memberCount;
    private byte maxMemberCount;
    private String masterName;
    private int xu;
    private int luong;
    private int cup;
    private byte level;
    private byte levelPercentage;
    private String description;
}