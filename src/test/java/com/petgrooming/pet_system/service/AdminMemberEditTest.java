package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.DepositRequest;
import com.petgrooming.pet_system.dto.WalletResponse;
import com.petgrooming.pet_system.enums.MemberCardTier;
import com.petgrooming.pet_system.enums.WalletTransactionType;
import com.petgrooming.pet_system.exception.MemberException;
import com.petgrooming.pet_system.exception.WalletException;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.UserRepository;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AdminMemberEditTest extends IntegrationTestBase {

    @Autowired private WalletService walletService;
    @Autowired private UserService userService;
    @Autowired private UserRepository userRepository;
    @Autowired private TestData testData;

    @Test
    void adjustBalanceAddsAndDeductsWithReasonAndRecordsAdjustment() {
        User customer = testData.customer();
        DepositRequest req = new DepositRequest();
        req.setAmount(15000);
        walletService.deposit(customer.getUsername(), req);

        walletService.adjustBalance(customer.getUsername(), 210, "退回現場單多扣");
        WalletResponse after = walletService.adjustBalance(customer.getUsername(), -500, "更正重複儲值");

        assertThat(after.getBalance()).isEqualTo(15000 + 210 - 500);
        assertThat(after.getCardTier()).isEqualTo(MemberCardTier.GOLD);
        assertThat(walletService.getTransactions(customer.getUsername()))
                .filteredOn(t -> t.getType() == WalletTransactionType.ADJUST)
                .hasSize(2);
    }

    @Test
    void adjustBalanceRejectsNegativeResultZeroAndMissingReason() {
        User customer = testData.customer();

        assertThatThrownBy(() -> walletService.adjustBalance(customer.getUsername(), -1, "測試"))
                .isInstanceOf(WalletException.class).hasMessageContaining("負數");
        assertThatThrownBy(() -> walletService.adjustBalance(customer.getUsername(), 0, "測試"))
                .isInstanceOf(WalletException.class);
        assertThatThrownBy(() -> walletService.adjustBalance(customer.getUsername(), 100, " "))
                .isInstanceOf(WalletException.class).hasMessageContaining("原因");
    }

    @Test
    void updateCardSetsTierAndDatesAndExpiredCardIsInactive() {
        User customer = testData.customer();
        LocalDate start = LocalDate.now().minusYears(1).minusDays(10);

        WalletResponse expired = walletService.updateCard(customer.getUsername(), MemberCardTier.GOLD,
                start, start.plusYears(1).minusDays(1));
        assertThat(expired.getCardTier()).isEqualTo(MemberCardTier.GOLD);
        assertThat(expired.isCardActive()).isFalse();
        assertThat(expired.getDiscount()).isEqualTo(1.0);

        WalletResponse village = walletService.updateCard(customer.getUsername(), MemberCardTier.VILLAGE,
                LocalDate.now(), LocalDate.now().plusYears(1));
        assertThat(village.getCardExpiresAt()).isNull();
        assertThat(village.isCardActive()).isTrue();

        assertThatThrownBy(() -> walletService.updateCard(customer.getUsername(), MemberCardTier.NORMAL,
                LocalDate.now(), null)).isInstanceOf(WalletException.class).hasMessageContaining("到期日");
        assertThatThrownBy(() -> walletService.updateCard(customer.getUsername(), MemberCardTier.NORMAL,
                LocalDate.now(), LocalDate.now().minusDays(1))).isInstanceOf(WalletException.class);
    }

    @Test
    void adminUpdatePhoneNormalizesAndBlocksPhoneOfAnotherMember() {
        User customer = testData.customer();
        User other = testData.customer();
        String otherPhone = randomPhone();
        other.setPhone(otherPhone);
        userRepository.save(other);
        String newPhone = randomPhone();

        userService.adminUpdatePhone(customer.getUsername(), newPhone.substring(1));

        assertThat(userRepository.findById(customer.getId()).orElseThrow().getPhone()).isEqualTo(newPhone);
        assertThatThrownBy(() -> userService.adminUpdatePhone(customer.getUsername(), otherPhone))
                .isInstanceOf(MemberException.class).hasMessageContaining("合併到這個帳號");
        assertThatThrownBy(() -> userService.adminUpdatePhone(customer.getUsername(), "12345"))
                .isInstanceOf(MemberException.class).hasMessageContaining("格式");
    }

    private static String randomPhone() {
        return "09" + String.format("%08d", ThreadLocalRandom.current().nextInt(100_000_000));
    }
}
