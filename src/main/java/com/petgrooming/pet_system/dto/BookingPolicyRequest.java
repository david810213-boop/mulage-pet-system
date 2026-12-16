package com.petgrooming.pet_system.dto;

import com.petgrooming.pet_system.model.BookingPolicy;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 後台「預約與訂金規則」的表單；金額與間隔填 0 代表不啟用。 */
@Data
public class BookingPolicyRequest {

    private static final String REQUIRED = "還有欄位沒有填，不需要的規則請填 0";
    private static final String DEPOSIT_RANGE = "訂金要在 0 到 100000 之間";
    private static final String HOURS_RANGE = "時數要在 1 到 720 之間";
    private static final String PERCENT_RANGE = "比例要在 0 到 100 之間";
    private static final String KG_RANGE = "體重要在 1 到 100 公斤之間";

    @NotNull(message = REQUIRED)
    @Min(value = 0, message = "最早可預約天數要在 0 到 60 之間")
    @Max(value = 60, message = "最早可預約天數要在 0 到 60 之間")
    private Integer onlineMinDaysAhead;

    private boolean firstVisitAssessment;
    private boolean weekendPackagesOnly;

    @NotNull(message = REQUIRED)
    @Min(value = 0, message = "間隔要在 0 到 480 分鐘之間")
    @Max(value = 480, message = "間隔要在 0 到 480 分鐘之間")
    private Integer largeCoatedGapMinutes;

    @NotNull(message = REQUIRED)
    @Min(value = 0, message = DEPOSIT_RANGE)
    @Max(value = 100_000, message = DEPOSIT_RANGE)
    private Integer depositPerPet;

    @NotNull(message = REQUIRED)
    @Min(value = 0, message = DEPOSIT_RANGE)
    @Max(value = 100_000, message = DEPOSIT_RANGE)
    private Integer depositLargeDogFirstVisit;

    @NotNull(message = REQUIRED)
    @DecimalMin(value = "1", message = KG_RANGE)
    @DecimalMax(value = "100", message = KG_RANGE)
    private Double depositLargeDogMinKg;

    @NotNull(message = REQUIRED)
    @Min(value = 0, message = DEPOSIT_RANGE)
    @Max(value = 100_000, message = DEPOSIT_RANGE)
    private Integer depositAfterNoShow;

    private boolean depositWalletExempt;

    @NotNull(message = REQUIRED)
    @Min(value = 1, message = HOURS_RANGE)
    @Max(value = 720, message = HOURS_RANGE)
    private Integer depositPaymentHours;

    @NotNull(message = REQUIRED)
    @Min(value = 1, message = HOURS_RANGE)
    @Max(value = 720, message = HOURS_RANGE)
    private Integer fullRefundHours;

    @NotNull(message = REQUIRED)
    @Min(value = 0, message = "部分退款的時數要在 0 到 720 之間")
    @Max(value = 720, message = "部分退款的時數要在 0 到 720 之間")
    private Integer partialRefundHours;

    @NotNull(message = REQUIRED)
    @Min(value = 0, message = PERCENT_RANGE)
    @Max(value = 100, message = PERCENT_RANGE)
    private Integer partialRefundPercent;

    /** 留空是不限次數。 */
    @Min(value = 0, message = "改期次數要在 0 到 99 之間")
    @Max(value = 99, message = "改期次數要在 0 到 99 之間")
    private Integer maxReschedules;

    @NotNull(message = REQUIRED)
    @Min(value = 0, message = PERCENT_RANGE)
    @Max(value = 100, message = PERCENT_RANGE)
    private Integer lateCancelPercent;

    @NotNull(message = REQUIRED)
    @Min(value = 1, message = HOURS_RANGE)
    @Max(value = 720, message = HOURS_RANGE)
    private Integer lateCancelHours;

    @NotNull(message = REQUIRED)
    @Size(min = 1, max = 20, message = "扣款依據的名稱要在 1 到 20 個字之間")
    private String lateCancelBaseName;

    @NotNull(message = REQUIRED)
    @DecimalMin(value = "1", message = KG_RANGE)
    @DecimalMax(value = "100", message = KG_RANGE)
    private Double largeDogFromKg;

    @NotNull(message = REQUIRED)
    @DecimalMin(value = "1", message = KG_RANGE)
    @DecimalMax(value = "100", message = KG_RANGE)
    private Double largeCatFromKg;

    @Size(max = 1000, message = "補充說明最多 1000 個字")
    private String extraNotice;

    public static BookingPolicyRequest from(BookingPolicy policy) {
        BookingPolicyRequest form = new BookingPolicyRequest();
        form.setOnlineMinDaysAhead(policy.getOnlineMinDaysAhead());
        form.setFirstVisitAssessment(policy.isFirstVisitAssessment());
        form.setWeekendPackagesOnly(policy.isWeekendPackagesOnly());
        form.setLargeCoatedGapMinutes(policy.getLargeCoatedGapMinutes());
        form.setDepositPerPet(policy.getDepositPerPet());
        form.setDepositLargeDogFirstVisit(policy.getDepositLargeDogFirstVisit());
        form.setDepositLargeDogMinKg(policy.getDepositLargeDogMinKg());
        form.setDepositAfterNoShow(policy.getDepositAfterNoShow());
        form.setDepositWalletExempt(policy.isDepositWalletExempt());
        form.setDepositPaymentHours(policy.getDepositPaymentHours());
        form.setFullRefundHours(policy.getFullRefundHours());
        form.setPartialRefundHours(policy.getPartialRefundHours());
        form.setPartialRefundPercent(policy.getPartialRefundPercent());
        form.setMaxReschedules(policy.getMaxReschedules());
        form.setLateCancelPercent(policy.getLateCancelPercent());
        form.setLateCancelHours(policy.getLateCancelHours());
        form.setLateCancelBaseName(policy.getLateCancelBaseName());
        form.setLargeDogFromKg(policy.getLargeDogFromKg());
        form.setLargeCatFromKg(policy.getLargeCatFromKg());
        form.setExtraNotice(policy.getExtraNotice());
        return form;
    }
}
