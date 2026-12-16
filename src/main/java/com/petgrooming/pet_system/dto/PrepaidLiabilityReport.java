package com.petgrooming.pet_system.dto;

import java.time.LocalDateTime;
import java.util.List;

/** 預收款餘額報表：店家已收、顧客還沒消費的錢。 */
public record PrepaidLiabilityReport(LocalDateTime generatedAt, long walletTotal, long depositTotal,
                                     long pendingRefundTotal, int guaranteeThreshold, int membersOverThreshold,
                                     long amountOverThreshold, List<Row> rows) {

    public PrepaidLiabilityReport {
        rows = List.copyOf(rows);
    }

    public long total() {
        return walletTotal + depositTotal + pendingRefundTotal;
    }

    /** 達門檻會員的未消費金額的一半，供評估履約保障額度參考。 */
    public long halfOfAmountOverThreshold() {
        return (amountOverThreshold + 1) / 2;
    }

    public record Row(String username, String name, long wallet, long deposit, long pendingRefund,
                      boolean overThreshold) {
        public long total() {
            return wallet + deposit + pendingRefund;
        }
    }
}
