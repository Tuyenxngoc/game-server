package com.tuyenngoc.gameserver.server;

import com.tuyenngoc.gameserver.entity.FabricateItem;
import com.tuyenngoc.gameserver.entity.SpecialItemChest;
import lombok.extern.slf4j.Slf4j;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

@Slf4j
public class FabricateItemManager {
    public record MatchResult(FabricateItem recipe, int batchCount) {
    }

    public static final Map<Set<SpecialItemChest>, FabricateItem> FABRICATE_ITEMS = new LinkedHashMap<>();
    private static final Map<Set<Byte>, List<FabricateItem>> RECIPES_BY_ITEM_IDS = new HashMap<>();

    private static final Object LIMIT_RESET_LOCK = new Object();
    private static final AtomicReference<LocalDate> currentLimitDate = new AtomicReference<>(LocalDate.now());
    private static final ConcurrentHashMap<Integer, AtomicInteger> globalDailyUsage = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, AtomicInteger> userDailyUsage = new ConcurrentHashMap<>();

    public static synchronized boolean register(FabricateItem fabricateItem) {
        if (fabricateItem == null || fabricateItem.getItemRequire() == null || fabricateItem.getItemRequire().isEmpty()) {
            return false;
        }
        Set<SpecialItemChest> key = Set.copyOf(fabricateItem.getItemRequire());
        if (FABRICATE_ITEMS.containsKey(key)) {
            FabricateItem existing = FABRICATE_ITEMS.get(key);
            log.warn("Duplicate fabricate_item item_require detected: recipe {} conflicts with existing recipe {}",
                    fabricateItem.getId(), existing.getId());
            return false;
        }
        FABRICATE_ITEMS.put(key, fabricateItem);

        Set<Byte> itemIds = extractItemIds(key);
        RECIPES_BY_ITEM_IDS.computeIfAbsent(itemIds, ignored -> new ArrayList<>()).add(fabricateItem);
        return true;
    }

    public static synchronized void clear() {
        FABRICATE_ITEMS.clear();
        RECIPES_BY_ITEM_IDS.clear();
        resetLimits();
    }

    public static synchronized List<FabricateItem> snapshot() {
        return new ArrayList<>(FABRICATE_ITEMS.values());
    }

    public static synchronized void restore(Collection<FabricateItem> items) {
        clear();
        if (items != null) {
            for (FabricateItem item : items) {
                register(item);
            }
        }
    }

    public static FabricateItem getFabricateItem(List<SpecialItemChest> selectedSpecialItems) {
        MatchResult result = match(selectedSpecialItems, LocalDateTime.now());
        return result != null ? result.recipe() : null;
    }

    public static synchronized MatchResult match(List<SpecialItemChest> selectedSpecialItems, LocalDateTime now) {
        if (selectedSpecialItems == null || selectedSpecialItems.isEmpty()) {
            return null;
        }

        // 1. O(1) exact match
        Set<SpecialItemChest> selectedSet = new HashSet<>(selectedSpecialItems);
        FabricateItem exact = FABRICATE_ITEMS.get(selectedSet);
        if (exact != null && exact.isAvailableAt(now)) {
            return new MatchResult(exact, 1);
        }

        // 2. O(1) bucket lookup by item ID set for batch crafting (exact multiple k >= 1)
        Map<Byte, Short> selectedById = new HashMap<>(selectedSpecialItems.size() * 2);
        for (SpecialItemChest item : selectedSpecialItems) {
            if (item == null || item.getItem() == null || item.getQuantity() <= 0) {
                return null;
            }
            selectedById.put(item.getItem().getId(), item.getQuantity());
        }

        List<FabricateItem> candidates = RECIPES_BY_ITEM_IDS.getOrDefault(selectedById.keySet(), Collections.emptyList());
        for (FabricateItem candidate : candidates) {
            if (!candidate.isAvailableAt(now) || !candidate.isAllowBatch()) {
                continue;
            }
            int batchCount = computeBatchCount(candidate, selectedById);
            if (batchCount >= 1) {
                return new MatchResult(candidate, batchCount);
            }
        }
        return null;
    }

    private static int computeBatchCount(FabricateItem recipe, Map<Byte, Short> selectedById) {
        int batchCount = -1;
        for (SpecialItemChest req : recipe.getItemRequire()) {
            short reqQty = req.getQuantity();
            if (reqQty <= 0 || req.getItem() == null) {
                return -1;
            }
            Short selQty = selectedById.get(req.getItem().getId());
            if (selQty == null || selQty < reqQty || selQty % reqQty != 0) {
                return -1;
            }
            int multiplier = selQty / reqQty;
            if (batchCount == -1) {
                batchCount = multiplier;
            } else if (batchCount != multiplier) {
                return -1;
            }
        }
        return batchCount;
    }

    private static Set<Byte> extractItemIds(Set<SpecialItemChest> items) {
        Set<Byte> ids = new HashSet<>(items.size() * 2);
        for (SpecialItemChest item : items) {
            if (item != null && item.getItem() != null) {
                ids.add(item.getItem().getId());
            }
        }
        return Set.copyOf(ids);
    }

    public static boolean isWithinLimits(FabricateItem recipe, int userId, int count, LocalDate today) {
        if (recipe == null || count <= 0) {
            return false;
        }
        ensureLimitDate(today);
        if (recipe.getGlobalLimit() > 0) {
            AtomicInteger globalCounter = globalDailyUsage.get(recipe.getId());
            int used = globalCounter != null ? globalCounter.get() : 0;
            if ((long) used + count > recipe.getGlobalLimit()) {
                return false;
            }
        }
        if (recipe.getDailyLimit() > 0) {
            AtomicInteger userCounter = userDailyUsage.get(userRecipeKey(userId, recipe.getId()));
            int used = userCounter != null ? userCounter.get() : 0;
            if ((long) used + count > recipe.getDailyLimit()) {
                return false;
            }
        }
        return true;
    }

    public static boolean tryAcquireLimits(FabricateItem recipe, int userId, int count, LocalDate today) {
        if (recipe == null || count <= 0) {
            return false;
        }
        ensureLimitDate(today);

        boolean acquiredGlobal = false;
        if (recipe.getGlobalLimit() > 0) {
            AtomicInteger globalCounter = globalDailyUsage.computeIfAbsent(recipe.getId(), ignored -> new AtomicInteger());
            if (!tryIncrement(globalCounter, count, recipe.getGlobalLimit())) {
                return false;
            }
            acquiredGlobal = true;
        }

        if (recipe.getDailyLimit() > 0) {
            AtomicInteger userCounter = userDailyUsage.computeIfAbsent(
                    userRecipeKey(userId, recipe.getId()), ignored -> new AtomicInteger());
            if (!tryIncrement(userCounter, count, recipe.getDailyLimit())) {
                if (acquiredGlobal) {
                    AtomicInteger globalCounter = globalDailyUsage.get(recipe.getId());
                    if (globalCounter != null) {
                        globalCounter.addAndGet(-count);
                    }
                }
                return false;
            }
        }
        return true;
    }

    public static void resetLimits() {
        synchronized (LIMIT_RESET_LOCK) {
            globalDailyUsage.clear();
            userDailyUsage.clear();
            currentLimitDate.set(LocalDate.now());
        }
    }

    private static void ensureLimitDate(LocalDate today) {
        LocalDate effectiveDate = today != null ? today : LocalDate.now();
        if (!effectiveDate.equals(currentLimitDate.get())) {
            synchronized (LIMIT_RESET_LOCK) {
                if (!effectiveDate.equals(currentLimitDate.get())) {
                    globalDailyUsage.clear();
                    userDailyUsage.clear();
                    currentLimitDate.set(effectiveDate);
                }
            }
        }
    }

    private static boolean tryIncrement(AtomicInteger counter, int delta, int limit) {
        while (true) {
            int current = counter.get();
            if ((long) current + delta > limit) {
                return false;
            }
            if (counter.compareAndSet(current, current + delta)) {
                return true;
            }
        }
    }

    private static long userRecipeKey(int userId, int recipeId) {
        return (((long) userId) << 32) | (recipeId & 0xFFFFFFFFL);
    }
}
