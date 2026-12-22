package com.tuyenngoc.gameserver.server;

import com.tuyenngoc.gameserver.entity.Payment;

import java.util.LinkedHashMap;
import java.util.Map;

public class PaymentManager {
    public static final Map<String, Payment> PAYMENT_MAP = new LinkedHashMap<>();

    static {
        register(new Payment("-10000", "Nhập mã quà tặng", "napthe: giftcode", "", ""));
        register(new Payment("112", "Nạp xu bằng thẻ cào", "Team napthe: allxu", "", ""));
        register(new Payment("113", "Nạp lượng bằng thẻ cào", "TEAM napthe: allluong", "", ""));
    }

    private static void register(Payment payment) {
        PAYMENT_MAP.put(payment.getId(), payment);
    }
}
