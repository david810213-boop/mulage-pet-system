package com.petgrooming.pet_system.golden;

import static org.assertj.core.api.Assertions.assertThat;

import com.petgrooming.pet_system.dto.CheckoutRequest;
import com.petgrooming.pet_system.dto.PetResponse;
import com.petgrooming.pet_system.dto.TransactionResponse;
import com.petgrooming.pet_system.dto.WalkInOrderCreateRequest;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.MemberCardTier;
import com.petgrooming.pet_system.enums.PaymentMethod;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.model.Wallet;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.GroomingItemRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import com.petgrooming.pet_system.repository.WalletRepository;
import com.petgrooming.pet_system.service.PaymentService;
import com.petgrooming.pet_system.service.WalkInOrderService;
import com.petgrooming.pet_system.service.WalkInPaymentService;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 金額對照測試：會員等級 × 優惠 × 付款方式的結帳金額，預期值寫死。
 *
 * 用途是重構安全網：多店家版把會員卡、優惠、訂金改成可設定後，這裡的數字一個都不能變。
 * 測試失敗代表現有店家的結帳金額被改到了，要修的是程式，不是這裡的預期值。
 *
 * 購物車刻意用除不盡的價格，折扣順序或四捨五入的位置一變就會差一元：
 * 狗＝洗澡 1250、依體型加購 450、大美容加購 999、單項 333、不可打會員折扣的項目 200（合計 3232）；
 * 貓＝洗澡 1250、單項 333、不可打會員折扣的項目 200（合計 1783）。
 */
class CheckoutAmountGoldenTest extends IntegrationTestBase {

    private static final int BALANCE = 100_000;

    enum Offer { DOG_RETURNING, DOG_FIRST_VISIT, CAT_RETURNING, CAT_FIRST_VISIT, CAT_REWASH, CAT_MULTI }

    /** 會員卡狀態；EXPIRED_VIP 是已過期的 VIP。 */
    enum Card { NONE, VILLAGE, NORMAL, GOLD, DIAMOND, VIP, EXPIRED_VIP }

    @Autowired private PaymentService paymentService;
    @Autowired private WalkInPaymentService walkInPaymentService;
    @Autowired private WalkInOrderService walkInOrderService;
    @Autowired private AppointmentRepository appointmentRepository;
    @Autowired private WalkInOrderRepository walkInOrderRepository;
    @Autowired private GroomingItemRepository groomingItemRepository;
    @Autowired private WalletRepository walletRepository;
    @Autowired private TestData testData;

    private final List<GroomingItem> createdItems = new ArrayList<>();

    @ParameterizedTest(name = "儲值金付款 {0} × {1} → {2}")
    @CsvSource({
        "DOG_RETURNING, NONE, 3232",
        "DOG_RETURNING, VILLAGE, 3232",
        "DOG_RETURNING, NORMAL, 3080",
        "DOG_RETURNING, GOLD, 2929",
        "DOG_RETURNING, DIAMOND, 2868",
        "DOG_RETURNING, VIP, 2777",
        "DOG_RETURNING, EXPIRED_VIP, 3232",
        "DOG_FIRST_VISIT, NONE, 3062",
        "DOG_FIRST_VISIT, VILLAGE, 3062",
        "DOG_FIRST_VISIT, NORMAL, 2995",
        "DOG_FIRST_VISIT, GOLD, 2929",
        "DOG_FIRST_VISIT, DIAMOND, 2868",
        "DOG_FIRST_VISIT, VIP, 2777",
        "DOG_FIRST_VISIT, EXPIRED_VIP, 3062",
        "CAT_RETURNING, NONE, 1783",
        "CAT_RETURNING, VILLAGE, 1783",
        "CAT_RETURNING, NORMAL, 1704",
        "CAT_RETURNING, GOLD, 1625",
        "CAT_RETURNING, DIAMOND, 1593",
        "CAT_RETURNING, VIP, 1546",
        "CAT_RETURNING, EXPIRED_VIP, 1783",
        "CAT_FIRST_VISIT, NONE, 1658",
        "CAT_FIRST_VISIT, VILLAGE, 1658",
        "CAT_FIRST_VISIT, NORMAL, 1641",
        "CAT_FIRST_VISIT, GOLD, 1625",
        "CAT_FIRST_VISIT, DIAMOND, 1593",
        "CAT_FIRST_VISIT, VIP, 1546",
        "CAT_FIRST_VISIT, EXPIRED_VIP, 1658",
        "CAT_REWASH, NONE, 1658",
        "CAT_REWASH, VILLAGE, 1658",
        "CAT_REWASH, NORMAL, 1641",
        "CAT_REWASH, GOLD, 1625",
        "CAT_REWASH, DIAMOND, 1593",
        "CAT_REWASH, VIP, 1546",
        "CAT_REWASH, EXPIRED_VIP, 1658",
        "CAT_MULTI, NONE, 1658",
        "CAT_MULTI, VILLAGE, 1658",
        "CAT_MULTI, NORMAL, 1641",
        "CAT_MULTI, GOLD, 1625",
        "CAT_MULTI, DIAMOND, 1593",
        "CAT_MULTI, VIP, 1546",
        "CAT_MULTI, EXPIRED_VIP, 1658",
    })
    void walletPayment(Offer offer, Card card, int expected) {
        User owner = member(card, BALANCE);
        Appointment appointment = appointment(owner, offer);
        assertThat(paymentService.previewWalletAmount(appointment.getId())).as("預約結帳預覽").isEqualTo(expected);
        assertThat(payAppointment(appointment, PaymentMethod.WALLET, false).getFinalAmount())
                .as("預約實收").isEqualTo(expected);
        assertThat(balance(owner)).as("預約扣款後餘額").isEqualTo(BALANCE - expected);

        User walkInOwner = member(card, BALANCE);
        Long orderId = walkIn(walkInOwner, offer);
        assertThat(walkInPaymentService.previewWalletAmount(orderId)).as("現場單結帳預覽").isEqualTo(expected);
        assertThat(walkInPaymentService.checkout(orderId, PaymentMethod.WALLET, staff()).getChargedAmount())
                .as("現場單實收").isEqualTo(expected);
        assertThat(balance(walkInOwner)).as("現場單扣款後餘額").isEqualTo(BALANCE - expected);
    }

    /** 非儲值金付款不打會員折扣，所以用折扣最多的 VIP 驗證：只有服務優惠會影響金額。 */
    @ParameterizedTest(name = "{1} 付款 {0} → {2}")
    @CsvSource({
        "DOG_RETURNING, CASH, 3232",
        "DOG_RETURNING, LINE_PAY, 3232",
        "DOG_RETURNING, WIRE_TRANSFER, 3232",
        "DOG_FIRST_VISIT, CASH, 3062",
        "DOG_FIRST_VISIT, LINE_PAY, 3062",
        "DOG_FIRST_VISIT, WIRE_TRANSFER, 3062",
        "CAT_RETURNING, CASH, 1783",
        "CAT_RETURNING, LINE_PAY, 1783",
        "CAT_RETURNING, WIRE_TRANSFER, 1783",
        "CAT_FIRST_VISIT, CASH, 1658",
        "CAT_FIRST_VISIT, LINE_PAY, 1658",
        "CAT_FIRST_VISIT, WIRE_TRANSFER, 1658",
        "CAT_REWASH, CASH, 1658",
        "CAT_REWASH, LINE_PAY, 1658",
        "CAT_REWASH, WIRE_TRANSFER, 1658",
        "CAT_MULTI, CASH, 1658",
        "CAT_MULTI, LINE_PAY, 1658",
        "CAT_MULTI, WIRE_TRANSFER, 1658",
    })
    void otherPaymentMethods(Offer offer, PaymentMethod method, int expected) {
        User owner = member(Card.VIP, BALANCE);
        Appointment appointment = appointment(owner, offer);
        assertThat(paymentService.previewStandardAmount(appointment.getId())).as("預約結帳預覽").isEqualTo(expected);
        assertThat(payAppointment(appointment, method, false).getFinalAmount()).as("預約實收").isEqualTo(expected);

        User walkInOwner = member(Card.VIP, BALANCE);
        Long orderId = walkIn(walkInOwner, offer);
        assertThat(walkInPaymentService.previewStandardAmount(orderId)).as("現場單結帳預覽").isEqualTo(expected);
        assertThat(walkInPaymentService.checkout(orderId, method, staff()).getChargedAmount())
                .as("現場單實收").isEqualTo(expected);

        assertThat(balance(owner)).as("儲值金不動").isEqualTo(BALANCE);
        assertThat(balance(walkInOwner)).as("儲值金不動").isEqualTo(BALANCE);
    }

    /** 儲值金扣光＋其他付款補差額：不打會員折扣，服務優惠照算。 */
    @ParameterizedTest(name = "儲值金 1000＋{1} 付款 {0} → {2}")
    @CsvSource({
        "DOG_RETURNING, CASH, 3232",
        "DOG_FIRST_VISIT, LINE_PAY, 3062",
        "CAT_REWASH, CASH, 1658",
    })
    void walletBalancePlusOtherPayment(Offer offer, PaymentMethod method, int expected) {
        User owner = member(Card.GOLD, 1000);
        TransactionResponse paid = payAppointment(appointment(owner, offer), method, true);
        assertThat(paid.getFinalAmount()).isEqualTo(expected);
        assertThat(paid.getWalletPortion()).isEqualTo(1000);
        assertThat(balance(owner)).isZero();

        User walkInOwner = member(Card.GOLD, 1000);
        Long orderId = walkIn(walkInOwner, offer);
        assertThat(walkInPaymentService.checkout(orderId, method, true, staff()).getChargedAmount()).isEqualTo(expected);
        assertThat(walkInOrderRepository.findById(orderId).orElseThrow().getWalletPortion()).isEqualTo(1000);
        assertThat(balance(walkInOwner)).isZero();
    }

    /** 已付訂金折抵：營收仍是折扣後的全額，只少扣儲值金。 */
    @Test
    void paidDepositIsCreditedAfterDiscount() {
        User owner = member(Card.GOLD, BALANCE);
        Appointment appointment = appointment(owner, Offer.CAT_REWASH);
        appointment.setDepositShare(500);
        appointment.setDepositPaid(500);
        appointmentRepository.save(appointment);

        assertThat(payAppointment(appointment, PaymentMethod.WALLET, false).getFinalAmount()).isEqualTo(1625);
        assertThat(balance(owner)).isEqualTo(BALANCE - (1625 - 500));
        assertThat(appointmentRepository.findById(appointment.getId()).orElseThrow().getDepositApplied()).isEqualTo(500);
    }

    @Test
    void walkInWithoutMemberPaysFullPrice() {
        Long orderId = createWalkIn(null, "路過的狗", cart(Offer.DOG_FIRST_VISIT));

        assertThat(walkInPaymentService.checkout(orderId, PaymentMethod.CASH, staff()).getChargedAmount()).isEqualTo(3232);
    }

    // ── 準備資料 ─────────────────────────────────────────────────────────

    private User member(Card card, int balance) {
        User user = testData.customer();
        boolean expired = card == Card.EXPIRED_VIP;
        MemberCardTier tier = expired ? MemberCardTier.VIP : MemberCardTier.valueOf(card.name());
        boolean hasExpiry = tier != MemberCardTier.NONE && tier != MemberCardTier.VILLAGE;
        LocalDate today = LocalDate.now();
        walletRepository.save(Wallet.builder().user(user).balance(balance).cardTier(tier)
                .cardActivatedAt(hasExpiry ? today.minusMonths(6) : null)
                .cardExpiresAt(hasExpiry ? (expired ? today.minusDays(1) : today.plusMonths(6)) : null)
                .build());
        return user;
    }

    private Appointment appointment(User owner, Offer offer) {
        LocalDate day = TestData.uniqueFutureDate();
        PetResponse pet = isDog(offer) ? testData.dog(owner) : testData.cat(owner);
        history(owner, pet, offer, day);
        if (offer == Offer.CAT_MULTI) {
            PetResponse other = testData.cat(owner);
            history(owner, other, offer, day);
            saveAppointment(owner, other, "CAT", day, cart(offer));
        }
        return saveAppointment(owner, pet, isDog(offer) ? "DOG" : "CAT", day, cart(offer));
    }

    private Long walkIn(User owner, Offer offer) {
        LocalDate today = LocalDate.now();
        PetResponse pet = isDog(offer) ? testData.dog(owner) : testData.cat(owner);
        history(owner, pet, offer, today);
        if (offer == Offer.CAT_MULTI) {
            PetResponse other = testData.cat(owner);
            history(owner, other, offer, today);
            createWalkIn(owner, other.getName(), cart(offer));
        }
        return createWalkIn(owner, pet.getName(), cart(offer));
    }

    /** 首次體驗沒有任何紀錄；回洗是 30 天前洗過澡；其他是一年前來過、已超過 90 天。 */
    private void history(User owner, PetResponse pet, Offer offer, LocalDate serviceDay) {
        if (offer == Offer.DOG_FIRST_VISIT || offer == Offer.CAT_FIRST_VISIT) {
            return;
        }
        LocalDate day = offer == Offer.CAT_REWASH ? serviceDay.minusDays(30) : LocalDate.now().minusYears(1);
        PerformanceCategory category = isDog(offer) ? PerformanceCategory.BATH_SMALL : PerformanceCategory.BATH_CAT_S;
        Appointment past = newAppointment(owner, pet, isDog(offer) ? "DOG" : "CAT", day,
                List.of(item("歷史洗澡", 1000, category, false, true)));
        past.setPaid(true);
        past.setStatus(AppointmentStatus.COMPLETED);
        appointmentRepository.save(past);
    }

    private List<GroomingItem> cart(Offer offer) {
        List<GroomingItem> items = new ArrayList<>();
        if (isDog(offer)) {
            items.add(item("洗澡", 1250, PerformanceCategory.BATH_SMALL, false, true));
            items.add(item("依體型加購", 450, PerformanceCategory.OTHER, true, true));
            items.add(item("剪毛加購", 999, PerformanceCategory.TRIM, true, true));
        } else {
            // 多貓優惠目前以項目名稱含「大美容」判斷
            items.add(item(offer == Offer.CAT_MULTI ? "大美容-對照" : "洗澡", 1250,
                    PerformanceCategory.BATH_CAT_S, false, true));
        }
        items.add(item("單項", 333, PerformanceCategory.OTHER, false, true));
        items.add(item("不打折單項", 200, PerformanceCategory.OTHER, false, false));
        return items;
    }

    private static boolean isDog(Offer offer) {
        return offer == Offer.DOG_RETURNING || offer == Offer.DOG_FIRST_VISIT;
    }

    private GroomingItem item(String name, int price, PerformanceCategory category, boolean tierAddon,
                              boolean discountEligible) {
        String code = "G" + UUID.randomUUID().toString().substring(0, 8);
        GroomingItem saved = groomingItemRepository.save(GroomingItem.builder()
                .itemCode(code).name(name + code).price((double) price).points(1.0)
                .performanceCategory(category).tierAddon(tierAddon).discountEligible(discountEligible).build());
        createdItems.add(saved);
        return saved;
    }

    /** 下架這次建立的項目，否則排在後面執行的測試會在菜單裡看到它們，項目數就對不上。 */
    @AfterEach
    void retireCreatedItems() {
        createdItems.forEach(item -> item.setDeleted(true));
        groomingItemRepository.saveAll(createdItems);
        createdItems.clear();
    }

    private Appointment saveAppointment(User owner, PetResponse pet, String petType, LocalDate day,
                                        List<GroomingItem> items) {
        return appointmentRepository.save(newAppointment(owner, pet, petType, day, items));
    }

    private static Appointment newAppointment(User owner, PetResponse pet, String petType, LocalDate day,
                                              List<GroomingItem> items) {
        return Appointment.builder()
                .user(owner).petName(pet.getName()).petType(petType)
                .date(day).startTime(LocalTime.NOON).endTime(LocalTime.of(14, 0))
                .selectedItems(new ArrayList<>(items))
                .totalAmount(items.stream().mapToInt(i -> i.getPrice().intValue()).sum())
                .paid(false).status(AppointmentStatus.IN_PROGRESS).finalCheckDone(true)
                .build();
    }

    private Long createWalkIn(User owner, String petName, List<GroomingItem> items) {
        WalkInOrderCreateRequest req = new WalkInOrderCreateRequest();
        req.setMemberUsername(owner == null ? null : owner.getUsername());
        req.setPetName(petName);
        req.setItems(new ArrayList<>(items.stream().map(i -> {
            WalkInOrderCreateRequest.Item line = new WalkInOrderCreateRequest.Item();
            line.setItemCode(i.getItemCode());
            return line;
        }).toList()));
        req.setRetailItems(new ArrayList<>());
        Long id = walkInOrderService.create(req, staff()).getId();
        WalkInOrder order = walkInOrderRepository.findById(id).orElseThrow();
        order.setServiceEndedDone(true);
        order.setFinalCheckDone(true);
        walkInOrderRepository.save(order);
        return id;
    }

    private TransactionResponse payAppointment(Appointment appointment, PaymentMethod method, boolean useBalance) {
        CheckoutRequest req = new CheckoutRequest();
        req.setPaymentMethod(method);
        req.setUseWalletBalance(useBalance);
        return paymentService.checkout(appointment.getId(), req, staff());
    }

    private int balance(User owner) {
        return walletRepository.findByUserId(owner.getId()).orElseThrow().getBalance();
    }

    private String staff() {
        return testData.staff().getUsername();
    }
}
