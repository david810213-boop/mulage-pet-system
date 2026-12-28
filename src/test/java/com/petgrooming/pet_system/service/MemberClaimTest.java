package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.MemberCardTier;
import com.petgrooming.pet_system.enums.PaymentMethod;
import com.petgrooming.pet_system.enums.WalletTransactionType;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.exception.MemberException;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.Transaction;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.model.Wallet;
import com.petgrooming.pet_system.model.WalletTransaction;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.PetRepository;
import com.petgrooming.pet_system.repository.TransactionRepository;
import com.petgrooming.pet_system.repository.UserRepository;
import com.petgrooming.pet_system.repository.WalletRepository;
import com.petgrooming.pet_system.repository.WalletTransactionRepository;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 既有會員自助認領：店家匯入的紙本會員資料，由顧客以 LINE 登入後輸入電話，
 * 再以毛孩名字（沒有毛孩則以姓名）確認身分後認領，資料連同錢包一併過戶。
 */
class MemberClaimTest extends IntegrationTestBase {
    @Autowired private MemberClaimService memberClaimService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PetRepository petRepository;

    @Autowired
    private WalletRepository walletRepository;

    @Autowired
    private TestData testData;

    @Autowired private AppointmentRepository appointmentRepository;
    @Autowired private TransactionRepository transactionRepository;
    @Autowired private WalletTransactionRepository walletTransactionRepository;

    @Test
    void manualMergeMovesCheckoutTransactionsAndWalletHistory() {
        String phone = randomPhone();
        User imported = importedMember("謝小姐", phone, true);
        imported.setUsername("imported_" + phone);
        userRepository.save(imported);
        Wallet importedWallet = walletRepository.findByUserId(imported.getId()).orElseThrow();
        walletTransactionRepository.save(WalletTransaction.builder()
                .wallet(importedWallet)
                .type(WalletTransactionType.DEPOSIT)
                .amount(3000)
                .balanceAfter(3000)
                .note("匯入儲值餘額")
                .build());
        Appointment appointment = appointmentRepository.save(Appointment.builder()
                .user(imported)
                .petName("弟古")
                .petType("DOG")
                .date(LocalDate.now().minusDays(7))
                .startTime(LocalTime.NOON)
                .endTime(LocalTime.of(14, 0))
                .totalAmount(800)
                .paid(true)
                .status(AppointmentStatus.COMPLETED)
                .finalCheckDone(true)
                .build());
        transactionRepository.save(Transaction.builder()
                .appointment(appointment)
                .user(imported)
                .paymentMethod(PaymentMethod.CASH)
                .baseAmount(800)
                .finalAmount(800)
                .paid(true)
                .paymentTime(LocalDateTime.now().minusDays(7))
                .build());

        User lineUser = newLineUser();
        lineUser.setPhone(randomPhone());
        userRepository.save(lineUser);
        walletRepository.save(Wallet.builder().user(lineUser).balance(0).build());

        memberClaimService.manualMerge(imported.getUsername(), lineUser.getUsername(), null);

        assertThat(userRepository.findById(imported.getId())).isEmpty();
        Wallet wallet = walletRepository.findByUserId(lineUser.getId()).orElseThrow();
        assertThat(wallet.getBalance()).isEqualTo(3000);
        assertThat(wallet.getCardTier()).isEqualTo(MemberCardTier.GOLD);
        assertThat(walletTransactionRepository.findByWalletIdOrderByCreatedAtDesc(wallet.getId())).hasSize(1);
        assertThat(transactionRepository.findByUserId(lineUser.getId())).hasSize(1);
        assertThat(appointmentRepository.findByUserId(lineUser.getId())).hasSize(1);
        assertThat(petRepository.findByOwnerId(lineUser.getId())).hasSize(1);
    }

    @Test
    void lookupShowsOnlyMaskedNameAndHowToVerify() {
        String phone = randomPhone();
        importedMember("王小明", phone, true);

        Map<String, Object> result = memberClaimService.lookupForClaim(newLineUser(), phone);

        assertThat(result).containsEntry("matched", true)
                .containsEntry("maskedName", "王○明")
                .containsEntry("verifyBy", "PET");
    }

    @Test
    void lookupWithUnknownPhoneFindsNothingAndKeepsThePhone() {
        User lineUser = newLineUser();
        String phone = randomPhone();

        Map<String, Object> result = memberClaimService.lookupForClaim(lineUser, phone);

        assertThat(result).containsEntry("matched", false);
        assertThat(userRepository.findById(lineUser.getId()).orElseThrow().getPhone()).isEqualTo(phone);
    }

    @Test
    void lookupDoesNotTakeAPhoneAnotherAccountUses() {
        String phone = randomPhone();
        User other = newLineUser();
        other.setPhone(phone);
        userRepository.save(other);
        User lineUser = newLineUser();

        memberClaimService.lookupForClaim(lineUser, phone);

        assertThat(userRepository.findById(lineUser.getId()).orElseThrow().getPhone()).isNull();
    }

    @Test
    void wrongPetNameIsRejectedAndImportedDataStays() {
        String phone = randomPhone();
        User imported = importedMember("王小明", phone, true);

        assertThatThrownBy(() -> memberClaimService.claimByPhone(newLineUser(), phone, "不是這隻"))
                .isInstanceOf(MemberException.class);
        assertThat(userRepository.findById(imported.getId())).isPresent();
    }

    /** 換 LINE 帳號一直試也不行：同一筆會員資料一天的確認次數有上限，之後就算猜對也擋下。 */
    @Test
    void guessingFromManyLineAccountsIsBlocked() {
        String phone = randomPhone();
        User imported = importedMember("王小明", phone, true);
        String petName = petRepository.findByOwnerId(imported.getId()).get(0).getName();
        for (int i = 0; i < MemberClaimService.MAX_CLAIMS_PER_MEMBER_PER_DAY; i++) {
            assertThatThrownBy(() -> memberClaimService.claimByPhone(newLineUser(), phone, "猜錯"))
                    .hasMessageContaining("毛孩名字不符");
        }
        assertThatThrownBy(() -> memberClaimService.claimByPhone(newLineUser(), phone, petName))
                .hasMessageContaining("次數太多");
        assertThat(userRepository.findById(imported.getId())).isPresent();
    }

    @Test
    void emailMembersCannotBeClaimed() {
        String phone = randomPhone();
        User email = testData.customer();
        email.setPhone(phone);
        userRepository.save(email);

        assertThatThrownBy(() -> memberClaimService.claimByPhone(newLineUser(), phone, email.getName()))
                .hasMessageContaining("查無");
        assertThat(userRepository.findById(email.getId())).isPresent();
    }

    @Test
    void correctPetNameTransfersPetsWalletAndCardThenRemovesImportedAccount() {
        String phone = randomPhone();
        User imported = importedMember("王小明", phone, true);
        String petName = petRepository.findByOwnerId(imported.getId()).get(0).getName();
        User lineUser = newLineUser();

        User claimed = memberClaimService.claimByPhone(lineUser, "  " + phone.substring(0, 4) + "-" + phone.substring(4) + " ", petName);

        assertThat(claimed.getName()).isEqualTo("王小明");
        assertThat(claimed.getPhone()).isEqualTo(phone);
        assertThat(petRepository.findByOwnerId(lineUser.getId())).hasSize(1);
        Wallet wallet = walletRepository.findByUserId(lineUser.getId()).orElseThrow();
        assertThat(wallet.getBalance()).isEqualTo(3000);
        assertThat(wallet.getCardTier()).isEqualTo(MemberCardTier.GOLD);
        assertThat(userRepository.findById(imported.getId())).isEmpty();
    }

    @Test
    void accountWithoutLineIdentityCannotLookUpOrClaim() {
        String phone = randomPhone();
        importedMember("王小明", phone, false);
        User emailAccount = testData.customer();

        assertThatThrownBy(() -> memberClaimService.lookupForClaim(emailAccount, phone))
                .hasMessageContaining("請從官方 LINE 進入");
        assertThatThrownBy(() -> memberClaimService.claimByPhone(emailAccount, phone, "王小明"))
                .hasMessageContaining("請從官方 LINE 進入");
    }

    @Test
    void memberWithoutPetsIsVerifiedByName() {
        String phone = randomPhone();
        importedMember("陳大文", phone, false);
        User lineUser = newLineUser();

        assertThatThrownBy(() -> memberClaimService.claimByPhone(lineUser, phone, "陳小文"))
                .isInstanceOf(MemberException.class);

        User claimed = memberClaimService.claimByPhone(lineUser, phone, "陳大文");
        assertThat(claimed.getName()).isEqualTo("陳大文");
    }

    @Test
    void accountThatAlreadyFilledProfileCannotClaim() {
        String phone = randomPhone();
        importedMember("王小明", phone, false);
        User lineUser = newLineUser();
        lineUser.setProfileCompletedAt(LocalDateTime.now());
        userRepository.save(lineUser);

        assertThatThrownBy(() -> memberClaimService.claimByPhone(lineUser, phone, "王小明"))
                .isInstanceOf(MemberException.class)
                .hasMessageContaining("已經填過資料");
    }

    @Test
    void accountAlreadyLinkedToLineCannotBeClaimed() {
        String phone = randomPhone();
        User linked = importedMember("王小明", phone, false);
        linked.setLineUserId("U" + UUID.randomUUID().toString().replace("-", ""));
        userRepository.save(linked);

        assertThatThrownBy(() -> memberClaimService.claimByPhone(newLineUser(), phone, "王小明"))
                .isInstanceOf(MemberException.class)
                .hasMessageContaining("查無");
    }

    @Test
    void manualMergeCanSwitchToImportedPhone() {
        String phone = randomPhone();
        User imported = importedWithUsername("謝小姐", phone);
        User lineUser = lineUserWithPhone(randomPhone());

        memberClaimService.manualMerge(imported.getUsername(), lineUser.getUsername(), true);

        User merged = userRepository.findById(lineUser.getId()).orElseThrow();
        assertThat(merged.getPhone()).isEqualTo(phone);
        assertThat(merged.getName()).isEqualTo(lineUser.getName());
    }

    @Test
    void manualMergeKeepsTargetPhoneWhenChosen() {
        User imported = importedWithUsername("謝小姐", randomPhone());
        String linePhone = randomPhone();
        User lineUser = lineUserWithPhone(linePhone);

        memberClaimService.manualMerge(imported.getUsername(), lineUser.getUsername(), false);

        assertThat(userRepository.findById(lineUser.getId()).orElseThrow().getPhone()).isEqualTo(linePhone);
    }

    @Test
    void manualMergeWithoutChoiceKeepsExistingTargetPhone() {
        User imported = importedWithUsername("謝小姐", randomPhone());
        String linePhone = randomPhone();
        User lineUser = lineUserWithPhone(linePhone);

        memberClaimService.manualMerge(imported.getUsername(), lineUser.getUsername(), null);

        assertThat(userRepository.findById(lineUser.getId()).orElseThrow().getPhone()).isEqualTo(linePhone);
    }

    private User importedWithUsername(String name, String phone) {
        User imported = importedMember(name, phone, true);
        imported.setUsername("imported_" + phone);
        return userRepository.save(imported);
    }

    private User lineUserWithPhone(String phone) {
        User lineUser = newLineUser();
        lineUser.setPhone(phone);
        return userRepository.save(lineUser);
    }

    private User importedMember(String name, String phone, boolean withPet) {
        User imported = testData.customer();
        imported.setUsername("imported_" + phone);
        imported.setName(name);
        imported.setPhone(phone);
        userRepository.save(imported);
        if (withPet) {
            testData.dog(imported);
        }
        walletRepository.save(Wallet.builder()
                .user(imported)
                .balance(3000)
                .cardTier(MemberCardTier.GOLD)
                .cardActivatedAt(LocalDate.now())
                .cardExpiresAt(WalletService.cardExpiryFrom(LocalDate.now(), 12))
                .build());
        return imported;
    }

    private User newLineUser() {
        User user = testData.customer();
        user.setLineUserId("U" + UUID.randomUUID().toString().replace("-", ""));
        assertThat(user.getRole()).isEqualTo(UserRole.CUSTOMER);
        return userRepository.save(user);
    }

    private static String randomPhone() {
        return "09" + String.format("%08d", ThreadLocalRandom.current().nextInt(100_000_000));
    }
}
