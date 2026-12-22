package com.tuyenngoc.gameserver.entity;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class FabricateItem {
    private int id;
    private int xuRequire;
    private int luongRequire;
    private Set<SpecialItemChest> itemRequire = new HashSet<>();
    private int rewardXu;
    private int rewardLuong;
    private int rewardCup;
    private int rewardExp;
    private List<SpecialItemChest> rewardItem = new ArrayList<>();
    private String confirmationMessage;
    private String completionMessage;
    private boolean active = true;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private int successRate = 100;
    private boolean allowBatch = true;
    private int dailyLimit;
    private int globalLimit;

    public boolean isAvailableAt(LocalDateTime now) {
        if (!active) {
            return false;
        }
        if (now == null) {
            return true;
        }
        if (startTime != null && now.isBefore(startTime)) {
            return false;
        }
        if (endTime != null && now.isAfter(endTime)) {
            return false;
        }
        return true;
    }
}
