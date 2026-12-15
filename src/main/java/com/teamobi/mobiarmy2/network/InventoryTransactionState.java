package com.teamobi.mobiarmy2.network;

import com.teamobi.mobiarmy2.constant.UserAction;
import com.teamobi.mobiarmy2.entity.EquipmentChest;
import com.teamobi.mobiarmy2.entity.FabricateItem;
import com.teamobi.mobiarmy2.entity.SpecialItemChest;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/**
 * Per-session pending inventory transaction state (gem imbue/upgrade/sell, equipment sell/remove gem).
 * Accessed exclusively from the owning Session's single virtual thread.
 */
@Getter
@Setter
public class InventoryTransactionState {
    private UserAction userAction;
    private int totalTransactionAmount;
    private FabricateItem fabricateItem;
    private int fabricateBatchCount = 1;
    private final List<EquipmentChest> selectedEquips = new ArrayList<>();
    private final List<SpecialItemChest> selectedSpecialItems = new ArrayList<>();
}
