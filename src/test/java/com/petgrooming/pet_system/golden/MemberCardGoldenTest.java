package com.petgrooming.pet_system.golden;

import static org.assertj.core.api.Assertions.assertThat;

import com.petgrooming.pet_system.dto.DepositRequest;
import com.petgrooming.pet_system.dto.WalletResponse;
import com.petgrooming.pet_system.enums.MemberCardTier;
import com.petgrooming.pet_system.model.RetailProduct;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.model.Wallet;
import com.petgrooming.pet_system.repository.WalletRepository;
import com.petgrooming.pet_system.service.RetailProductService;
import com.petgrooming.pet_system.service.WalletService;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 會員卡對照測試：儲值門檻、折數、贈點、期限與會員價資格，預期值寫死。
 * 用途見 {@link CheckoutAmountGoldenTest}：會員卡改成可設定後，現有店家的結果不能變。
 */
class MemberCardGoldenTest extends IntegrationTestBase {

    @Autowired private WalletService walletService;
    @Autowired private WalletRepository walletRepository;
    @Autowired private RetailProductService retailProductService;
    @Autowired private TestData testData;

    /** 每個門檻的前一元與剛好到門檻都測，門檻差一元就會失敗。 */
    @ParameterizedTest(name = "新會員儲值 {0} → {1}，餘額 {4}")
    @CsvSource({
        "1, NONE, 無, 1.0, 1, false",
        "4999, NONE, 無, 1.0, 4999, false",
        "5000, VILLAGE, 村民優惠方案, 1.0, 5200, false",
        "7999, VILLAGE, 村民優惠方案, 1.0, 8199, false",
        "8000, NORMAL, 普卡, 0.95, 8000, true",
        "14999, NORMAL, 普卡, 0.95, 14999, true",
        "15000, GOLD, 金卡, 0.90, 15000, true",
        "29999, GOLD, 金卡, 0.90, 29999, true",
        "30000, DIAMOND, 鑽石卡, 0.88, 30000, true",
        "49999, DIAMOND, 鑽石卡, 0.88, 49999, true",
        "50000, VIP, 慕沐村VIP, 0.85, 50000, true",
    })
    void depositDecidesTier(int amount, MemberCardTier tier, String label, double discount, int balance,
                            boolean hasExpiry) {
        User user = testData.customer();

        WalletResponse wallet = deposit(user, amount);

        assertThat(wallet.getCardTier()).isEqualTo(tier);
        assertThat(wallet.getCardTierLabel()).isEqualTo(label);
        assertThat(wallet.getDiscount()).isEqualTo(discount);
        assertThat(wallet.getBalance()).isEqualTo(balance);
        LocalDate today = LocalDate.now();
        assertThat(wallet.getCardActivatedAt()).isEqualTo(tier == MemberCardTier.NONE ? null : today);
        assertThat(wallet.getCardExpiresAt()).isEqualTo(hasExpiry ? today.plusYears(1).minusDays(1) : null);
    }

    /** 已有卡再儲值：升級或同級重算期限，低於目前等級則等級與期限都不變；過期後依本次金額重新決定。 */
    @ParameterizedTest(name = "{0}（有效 {1}）再儲 {2} → {3}")
    @CsvSource({
        "GOLD, true, 50000, VIP, true, 50000",
        "GOLD, true, 15000, GOLD, true, 15000",
        "GOLD, true, 8000, GOLD, false, 8000",
        "GOLD, true, 5000, GOLD, false, 5000",
        "GOLD, true, 100, GOLD, false, 100",
        "VIP, false, 8000, NORMAL, true, 8000",
        "VIP, false, 100, VIP, false, 100",
    })
    void laterDeposits(MemberCardTier current, boolean active, int amount, MemberCardTier expected,
                       boolean renewed, int balance) {
        User user = testData.customer();
        LocalDate today = LocalDate.now();
        LocalDate oldExpiry = active ? today.plusDays(100) : today.minusDays(1);
        saveWallet(user, current, oldExpiry);

        WalletResponse wallet = deposit(user, amount);

        assertThat(wallet.getCardTier()).isEqualTo(expected);
        assertThat(wallet.getBalance()).isEqualTo(balance);
        assertThat(wallet.getCardExpiresAt()).isEqualTo(renewed ? today.plusYears(1).minusDays(1) : oldExpiry);
    }

    /**
     * 村民優惠方案沒有期限，一律算有效，所以目前適用零售會員價（手冊 4-26）；
     * 但手冊的等級表寫村民沒有會員價，以哪個為準待店家確認，確認前先維持現行結果。
     */
    @ParameterizedTest(name = "{0}（有效 {1}）零售會員價：{2}")
    @CsvSource({
        "NONE, true, false",
        "VILLAGE, true, true",
        "NORMAL, true, true",
        "GOLD, true, true",
        "DIAMOND, true, true",
        "VIP, true, true",
        "NORMAL, false, false",
        "VIP, false, false",
    })
    void retailMemberPrice(MemberCardTier tier, boolean active, boolean applies) {
        User user = testData.customer();
        boolean hasExpiry = tier != MemberCardTier.NONE && tier != MemberCardTier.VILLAGE;
        LocalDate today = LocalDate.now();
        saveWallet(user, tier, hasExpiry ? (active ? today : today.minusDays(1)) : null);
        RetailProduct product = retailProductService.create("對照商品" + UUID.randomUUID().toString().substring(0, 8),
                450, 10, null, 0, null, 400);

        assertThat(retailProductService.memberPriceApplies(product, user)).isEqualTo(applies);
    }

    private void saveWallet(User user, MemberCardTier tier, LocalDate expiresAt) {
        walletRepository.save(Wallet.builder().user(user).balance(0).cardTier(tier)
                .cardActivatedAt(expiresAt == null ? null : expiresAt.minusYears(1).plusDays(1))
                .cardExpiresAt(expiresAt).build());
    }

    private WalletResponse deposit(User user, int amount) {
        DepositRequest req = new DepositRequest();
        req.setAmount(amount);
        return walletService.deposit(user.getUsername(), req);
    }
}
