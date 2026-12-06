package com.petgrooming.pet_system.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

// 後台「會員資料分析」頁面用：新客／回流客總覽 + 年齡、職業、居住區域、來源分布
@Data
@Builder
public class CustomerAnalysisResponse {

    private long totalCustomers;         // 總會員數（角色為 CUSTOMER）
    private long newCustomers;           // 新客：僅有 0～1 筆有效預約
    private long returningCustomers;     // 回流客：有 2 筆以上有效預約
    private long neverBookedCustomers;   // 尚未預約過的會員
    private long profileCompletedCount;  // 已完整填寫基本資料的會員數
    private double profileCompletionRate; // 完整填寫率（%）

    private Map<String, Long> ageBreakdown;        // 年齡區間分布
    private Map<String, Long> occupationBreakdown; // 職業分布
    private Map<String, Long> areaBreakdown;       // 居住區域分布
    private Map<String, Long> sourceBreakdown;     // 得知來源分布

    private long newThisMonth;                     // 本月新加入的 LINE 會員（不含匯入的舊會員）
    private Map<String, Long> cardTierBreakdown;   // 持卡會員的卡別分布，過期的歸「已過期」
    private List<DormantMember> dormantHighBalance; // 餘額高但久未回訪
    private List<ExpiringCard> expiringCards;       // 會員卡即將到期

    /** 填寫了該項資料的人數（分布裡「未填寫」以外的加總），畫面顯示填寫率用。 */
    public long filled(Map<String, Long> breakdown) {
        return breakdown == null ? 0 : breakdown.entrySet().stream()
                .filter(e -> !"未填寫".equals(e.getKey())).mapToLong(Map.Entry::getValue).sum();
    }

    /** lastVisit 為 null 表示匯入後從未在系統消費。 */
    public record DormantMember(String username, String name, String pets, int balance, LocalDate lastVisit) {
    }

    public record ExpiringCard(String username, String name, String tier, LocalDate expiresAt) {
    }
}
