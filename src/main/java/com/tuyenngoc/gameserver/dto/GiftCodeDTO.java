package com.tuyenngoc.gameserver.dto;

import com.tuyenngoc.gameserver.dto.json.EquipmentChestJson;
import com.tuyenngoc.gameserver.dto.json.SpecialItemChestJson;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
public class GiftCodeDTO {
    private long giftCodeId;
    private short limit;
    private LocalDateTime expiryDate;
    private int xu;
    private int luong;
    private int exp;
    private SpecialItemChestJson[] items;
    private EquipmentChestJson[] equips;
}
