package com.petgrooming.pet_system.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 財務報表頁（ADMIN）：所選期間的業績、付款方式、每日走勢、儲值流向與明細。
 * 業績只算已結帳的預約、現場單與取消扣款；儲值是預收款，另列不計入業績。
 */
@Data
@Builder
public class FinancialPeriodReport {

    private String period;          // today / week / month / lastMonth / custom
    private String periodLabel;     // 例如「本月（12/1–12/7）」
    private LocalDate from;
    private LocalDate to;
    private LocalDateTime generatedAt;

    private int revenueTotal;
    private int revenueWallet;
    private int revenueNonWallet;
    private int orderCount;         // 結帳筆數（不含取消扣款）
    private int averageTicket;      // 客單價：（業績 − 取消扣款）÷ 結帳筆數
    private int topupCollected;     // 期間內核准的儲值（預收款，不計入業績）
    private int retailRevenue;      // 已含在業績裡
    private int cancellationIncome; // 已含在業績裡

    private int tailRoundingTotal;  // 尾數折讓合計，業績已扣除

    private int retailCostEstimate;
    private int supplyCost;
    private int totalCost;
    private int estimatedProfit;    // 業績 − 成本（未含房租、人事）

    private long outstandingWalletBalance; // 目前全店錢包餘額合計：店家欠顧客的預收款

    private String seriesUnit;             // 「日」或「月」（期間超過兩個月改用月）
    private List<SeriesPoint> series;      // 業績走勢，依時間排
    private List<Slice> paymentMethods;    // 依付款方式，金額大的在前
    private List<Slice> sources;           // 依業績來源，金額大的在前
    private List<WalletFlow> walletFlows;  // 最近幾個月的儲值收進與儲值金用掉

    private List<FinancialReportResponse.DiscountSummary> discounts;
    private List<FinancialReportResponse.RevenueDetailLine> details;

    public record SeriesPoint(String label, int wallet, int nonWallet) {
        public int total() {
            return wallet + nonWallet;
        }
    }

    public record Slice(String label, int amount) {
    }

    public record WalletFlow(String label, int topup, int used) {
    }
}
