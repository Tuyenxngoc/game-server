package com.tuyenngoc.gameserver.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class FriendDTO {
    private int userId;
    private String name;
    private int xu;
    private byte activeCharacterId;
    private short clanId;
    private byte online;
    private byte level;
    private byte levelPt;
    private short[] data;
}
