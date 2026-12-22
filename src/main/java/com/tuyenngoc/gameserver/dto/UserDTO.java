package com.tuyenngoc.gameserver.dto;

import com.tuyenngoc.gameserver.entity.DailyMissionState;
import com.tuyenngoc.gameserver.entity.EquipmentChest;
import com.tuyenngoc.gameserver.entity.SpecialItemChest;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

@Getter
@Setter
public class UserDTO {
    private int userId;
    private short clanId;
    private int xu;
    private int luong;
    private int cup;
    private boolean isChestLocked;
    private boolean isInvitationLocked;
    private byte activeCharacterId;
    private int eventPoint;
    private byte materialsPurchased;
    private short equipmentPurchased;
    private LocalDateTime xpX2Time;
    private LocalDateTime dailyRewardTime;
    private byte[] items;
    private int[] mission;
    private byte[] missionLevel;
    private DailyMissionState dailyMissionState;
    private Set<Integer> friends;
    private Map<Byte, SpecialItemChest> specialItemChest = new HashMap<>();
    private Map<Integer, EquipmentChest> equipmentChest = new HashMap<>();
}
