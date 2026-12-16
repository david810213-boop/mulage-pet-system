package com.petgrooming.pet_system.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.petgrooming.pet_system.dto.DepositRequest;
import com.petgrooming.pet_system.dto.MemberTierRequest;
import com.petgrooming.pet_system.dto.WalletResponse;
import com.petgrooming.pet_system.exception.WalletException;
import com.petgrooming.pet_system.model.MemberTier;
import com.petgrooming.pet_system.model.MemberTiers;
import com.petgrooming.pet_system.model.RetailProduct;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.MemberTierRepository;
import com.petgrooming.pet_system.repository.WalletPolicyRepository;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** 店家自訂會員卡等級：贈點、折扣、期限、商品折扣與停用。用遠高於既有等級的門檻，測完刪掉自己建立的等級。 */
class MemberTierTest extends IntegrationTestBase {

    private static final int BASE = 100_000;

    @Autowired private MemberTierService memberTierService;
    @Autowired private MemberTierRepository memberTierRepository;
    @Autowired private WalletPolicyRepository walletPolicyRepository;
    @Autowired private WalletService walletService;
    @Autowired private RetailProductService retailProductService;
    @Autowired private TestData testData;

    private List<Long> existing;

    @BeforeEach
    void rememberExistingTiers() {
        existing = memberTierRepository.findAll().stream().map(MemberTier::getId).toList();
    }

    @AfterEach
    void restore() {
        memberTierRepository.deleteAll(memberTierRepository.findAll().stream()
                .filter(tier -> !existing.contains(tier.getId())).toList());
        walletPolicyRepository.deleteAll();
    }

    /** 試營運的做法：只贈點、不打折。每次儲值都送，有使用期限。 */
    @Test
    void bonusOnlyTierGivesBonusEveryTime() {
        memberTierService.create(tier("贈點卡", BASE, 100, 1200, 12, null));
        User user = testData.customer();

        deposit(user, BASE);
        WalletResponse wallet = deposit(user, BASE);

        assertThat(wallet.getBalance()).isEqualTo(2 * (BASE + 1200));
        assertThat(wallet.getCardTierLabel()).isEqualTo("贈點卡");
        assertThat(wallet.getDiscount()).isEqualTo(1.0);
        assertThat(wallet.getCardExpiresAt()).isEqualTo(LocalDate.now().plusYears(1).minusDays(1));
        assertThat(walletService.getTransactions(user.getUsername())).extracting("note").contains("贈點卡贈點 $1200");
    }

    @Test
    void tierCanGiveBothBonusAndDiscount() {
        memberTierService.create(tier("折扣贈點卡", BASE, 92, 500, 6, null));

        WalletResponse wallet = deposit(testData.customer(), BASE + 1);

        assertThat(wallet.getBalance()).isEqualTo(BASE + 1 + 500);
        assertThat(wallet.getDiscount()).isEqualTo(0.92);
        assertThat(wallet.getCardExpiresAt()).isEqualTo(LocalDate.now().plusMonths(6).minusDays(1));
    }

    /** 已經有更高等級的折扣卡時不另贈，跟既有店家的規則相同。 */
    @Test
    void lowerTierGivesNoBonusWhileBetterDiscountCardIsActive() {
        memberTierService.create(tier("贈點卡", BASE, 100, 1200, 12, null));
        memberTierService.create(tier("頂級卡", BASE * 2, 80, 0, 12, null));
        User user = testData.customer();
        deposit(user, BASE * 2);

        WalletResponse wallet = deposit(user, BASE);

        assertThat(wallet.getBalance()).isEqualTo(BASE * 3);
        assertThat(wallet.getCardTierLabel()).isEqualTo("頂級卡");
    }

    /** 換規則的做法：停用舊等級、新增新等級，原本的會員維持原本的折扣。 */
    @Test
    void closedTierKeepsItsHoldersButIsNoLongerGranted() {
        MemberTier old = memberTierService.create(tier("試營運卡", BASE, 85, 0, 12, null));
        User early = testData.customer();
        deposit(early, BASE);

        memberTierService.update(old.getId(), new MemberTierRequest("試營運卡", BASE, 85, 0, 12, false, null, false));
        memberTierService.create(tier("正式卡", BASE, 95, 0, 12, null));

        assertThat(walletService.getWallet(early.getUsername()).getDiscount()).isEqualTo(0.85);
        assertThat(deposit(testData.customer(), BASE).getDiscount()).isEqualTo(0.95);
        assertThat(deposit(early, BASE).getCardTierLabel()).as("再儲值就換成現在開放的等級").isEqualTo("正式卡");
    }

    @Test
    void tierInUseCannotBeDeletedOrLoseItsTerm() {
        MemberTier tier = memberTierService.create(tier("使用中", BASE, 90, 0, 12, null));
        deposit(testData.customer(), BASE);

        assertThatThrownBy(() -> memberTierService.delete(tier.getId()))
                .isInstanceOf(WalletException.class).hasMessageContaining("停用");
        assertThatThrownBy(() -> memberTierService.update(tier.getId(), tier("使用中", BASE, 90, 0, null, null)))
                .isInstanceOf(WalletException.class).hasMessageContaining("無期限");
        assertThat(memberTierService.update(tier.getId(), tier("使用中", BASE, 88, 0, 12, null)))
                .contains("90%", "88%");
    }

    @Test
    void availableTiersCannotShareNameOrThreshold() {
        memberTierService.create(tier("甲", BASE, 90, 0, 12, null));

        assertThatThrownBy(() -> memberTierService.create(tier("甲", BASE + 1, 90, 0, 12, null)))
                .isInstanceOf(WalletException.class).hasMessageContaining("已經有");
        assertThatThrownBy(() -> memberTierService.create(tier("乙", BASE, 90, 0, 12, null)))
                .isInstanceOf(WalletException.class).hasMessageContaining("門檻");
    }

    @Test
    void retailDiscountAppliesToEveryProduct() {
        memberTierService.create(tier("商品折扣卡", BASE, 90, 0, 12, 95));
        User member = testData.customer();
        deposit(member, BASE);
        RetailProduct product = retailProductService.create("折扣商品" + UUID.randomUUID().toString().substring(0, 8),
                450, 10, null, 0, null, 300);

        var price = retailProductService.priceFor(product, member);

        assertThat(price.amount()).as("這個等級沒有勾會員價，用 95 折：427.5 四捨五入").isEqualTo(428);
        assertThat(price.member()).isTrue();
        assertThat(retailProductService.priceFor(product, testData.customer()).amount()).isEqualTo(450);
    }

    @Test
    void minimumTopUpDefaultsToCurrentRuleAndCanBeChanged() {
        assertThat(memberTierService.minTopUp()).isEqualTo(5000);

        assertThat(memberTierService.updateMinTopUp(3000)).isEqualTo(5000);

        assertThat(memberTierService.topUpRules().minTopUp()).isEqualTo(3000);
    }

    /** 匯入紙本資料時，舊的簡稱寫法都要看得懂；可能指到兩個等級的不猜。 */
    @Test
    void importTextMatchesNameCodeOrAbbreviation() {
        MemberTiers tiers = memberTierService.tiers();

        assertThat(tiers.codeFromText(" ")).contains("NONE");
        assertThat(tiers.codeFromText("無")).contains("NONE");
        assertThat(tiers.codeFromText("村民")).contains("VILLAGE");
        assertThat(tiers.codeFromText("村民方案")).contains("VILLAGE");
        assertThat(tiers.codeFromText("村民 優惠方案")).contains("VILLAGE");
        assertThat(tiers.codeFromText("鑽卡")).contains("DIAMOND");
        assertThat(tiers.codeFromText("vip")).contains("VIP");
        assertThat(tiers.codeFromText("慕沐村VIP")).contains("VIP");
        assertThat(tiers.codeFromText("卡")).isEmpty();
        assertThat(tiers.codeFromText("白金卡")).isEmpty();
    }

    private static MemberTierRequest tier(String name, int minAmount, int discount, int bonus, Integer months,
                                          Integer retailPercent) {
        return new MemberTierRequest(name, minAmount, discount, bonus, months, false, retailPercent, true);
    }

    private WalletResponse deposit(User user, int amount) {
        DepositRequest req = new DepositRequest();
        req.setAmount(amount);
        return walletService.deposit(user.getUsername(), req);
    }
}
