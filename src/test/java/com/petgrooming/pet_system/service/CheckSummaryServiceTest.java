package com.petgrooming.pet_system.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.petgrooming.pet_system.dto.CheckSummaryView;
import com.petgrooming.pet_system.dto.WalletResponse;
import com.petgrooming.pet_system.enums.MemberCardTier;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** 核對頁會員等級文字與折扣後金額的選擇。 */
class CheckSummaryServiceTest {

    private static final LocalDate EXPIRES = LocalDate.of(2027, 3, 1);

    @Test
    void activeGoldCardUsesWalletAmount() {
        CheckSummaryView v = CheckSummaryService.build(wallet(MemberCardTier.GOLD, "金卡", 0.9, true), 2270, 2270, 2043, 0);

        assertThat(v.memberTier()).isEqualTo("金卡（儲值金付款享 9 折，到期 2027-03-01）");
        assertThat(v.total()).isEqualTo(2270);
        assertThat(v.discounted()).isEqualTo(2043);
        assertThat(v.discountedNote()).isEqualTo("用儲值金付款；現金／Line Pay／匯款為 $2,270");
    }

    @Test
    void expiredCardHasNoMemberDiscount() {
        CheckSummaryView v = CheckSummaryService.build(wallet(MemberCardTier.GOLD, "金卡", 0.9, false), 2270, 2270, 2270, 500);

        assertThat(v.memberTier()).isEqualTo("金卡（已到期，不適用會員折扣）");
        assertThat(v.discounted()).isEqualTo(2270);
        assertThat(v.discountedNote()).isNull();
        assertThat(v.depositCredit()).isEqualTo(500);
    }

    @Test
    void noCardKeepsOtherDiscounts() {
        // 沒有會員卡，但首次體驗等優惠照算（standard 已含）
        CheckSummaryView v = CheckSummaryService.build(wallet(MemberCardTier.NONE, "無", 1.0, false), 1000, 900, 900, 0);

        assertThat(v.memberTier()).isEqualTo("無會員卡");
        assertThat(v.discounted()).isEqualTo(900);
        assertThat(v.discountedNote()).isNull();
    }

    @Test
    void villagePlanHasNoDiscountText() {
        WalletResponse w = wallet(MemberCardTier.VILLAGE, "村民優惠方案", 1.0, true);
        w.setCardExpiresAt(null);

        assertThat(CheckSummaryService.tierLabel(w)).isEqualTo("村民優惠方案");
    }

    @Test
    void discountTextDropsTrailingZero() {
        assertThat(CheckSummaryService.discountText(0.9)).isEqualTo("9");
        assertThat(CheckSummaryService.discountText(0.95)).isEqualTo("95");
        assertThat(CheckSummaryService.discountText(0.88)).isEqualTo("88");
    }

    private static WalletResponse wallet(String tier, String label, double discount, boolean active) {
        return WalletResponse.builder()
                .balance(3000)
                .cardTier(tier)
                .cardTierLabel(label)
                .discount(active ? discount : 1.0)
                .cardActive(active)
                .cardExpiresAt(EXPIRES)
                .build();
    }
}
