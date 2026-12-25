package com.petgrooming.pet_system.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.petgrooming.pet_system.dto.CheckoutRequest;
import com.petgrooming.pet_system.dto.DiscountRuleRequest;
import com.petgrooming.pet_system.dto.PetDiscountStatusResponse;
import com.petgrooming.pet_system.dto.PetResponse;
import com.petgrooming.pet_system.dto.WalkInOrderCreateRequest;
import com.petgrooming.pet_system.dto.WalkInOrderResponse;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.DiscountScope;
import com.petgrooming.pet_system.enums.DiscountType;
import com.petgrooming.pet_system.enums.PaymentMethod;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.exception.BusinessException;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.DiscountRule;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.DiscountRuleRepository;
import com.petgrooming.pet_system.repository.GroomingItemRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import com.petgrooming.pet_system.support.DiscountRules;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** 店家自己設定的優惠：限期活動、折固定金額、狗狗回洗與多寵，以及期間與刪除的限制。 */
class DiscountRuleTest extends IntegrationTestBase {

    private static final String PREFIX = "測試";

    @Autowired private DiscountRuleService discountRuleService;
    @Autowired private DiscountRuleRepository discountRuleRepository;
    @Autowired private PaymentService paymentService;
    @Autowired private WalkInOrderService walkInOrderService;
    @Autowired private WalkInPaymentService walkInPaymentService;
    @Autowired private PetDiscountStatusService petDiscountStatusService;
    @Autowired private AppointmentRepository appointmentRepository;
    @Autowired private WalkInOrderRepository walkInOrderRepository;
    @Autowired private GroomingItemRepository groomingItemRepository;
    @Autowired private TestData testData;

    private final List<GroomingItem> createdItems = new ArrayList<>();

    /** 優惠會影響其他測試的結帳金額，服務項目會出現在其他測試的菜單，測完都要清掉。 */
    @AfterEach
    void cleanUp() {
        discountRuleRepository.findAll().stream().filter(rule -> rule.getName().startsWith(PREFIX))
                .forEach(discountRuleRepository::delete);
        createdItems.forEach(item -> item.setDeleted(true));
        groomingItemRepository.saveAll(createdItems);
    }

    @Test
    void existingStoreKeepsItsFourOffers() {
        assertThat(discountRuleService.listAll()).usingRecursiveFieldByFieldElementComparatorIgnoringFields("id")
                .containsExactly(DiscountRules.dogFirstVisit(), DiscountRules.catFirstVisit(), DiscountRules.catRewash(),
                        DiscountRules.multiCat());
    }

    @Test
    void campaignAppliesOnlyToServiceDatesInThePeriod() {
        LocalDate day = TestData.uniqueFutureDate();
        create(DiscountType.CAMPAIGN, null, 80, null, DiscountScope.ALL, day, day);
        User owner = testData.customer();

        Appointment inside = returningDog(owner, day, item(1000, PerformanceCategory.BATH_SMALL), item(200, PerformanceCategory.OTHER));
        Appointment outside = returningDog(owner, day.plusDays(1), item(1000, PerformanceCategory.BATH_SMALL));

        assertThat(paymentService.previewStandardAmount(inside.getId())).isEqualTo(960);
        assertThat(checkout(inside)).isEqualTo(960);
        assertThat(checkout(outside)).isEqualTo(1000);
    }

    @Test
    void campaignAlsoAppliesToWalkInsWithoutMember() {
        create(DiscountType.CAMPAIGN, PetType.DOG, 80, null, DiscountScope.ALL, null, LocalDate.now());

        assertThat(walkInCheckout(null, "路過的狗", item(1000, PerformanceCategory.BATH_SMALL, PetType.DOG)).getChargedAmount())
                .isEqualTo(800);
        assertThat(walkInCheckout(null, "路過的貓", item(1000, PerformanceCategory.BATH_CAT_S, PetType.CAT)).getChargedAmount())
                .isEqualTo(1000);
    }

    /** 首次洗澡加 SPA 才打 66 折：只有洗澡、只有 SPA 都不算，其他項目照原價。 */
    @Test
    void comboOfferNeedsBathAndTheChosenService() {
        LocalDate day = TestData.uniqueFutureDate();
        GroomingItem bath = item(1000, PerformanceCategory.BATH_SMALL);
        GroomingItem spa = item(500, PerformanceCategory.OTHER);
        GroomingItem brush = item(100, PerformanceCategory.OTHER);
        comboCampaign(DiscountScope.BATH, day, spa.getName());
        User owner = testData.customer();

        assertThat(checkout(returningDog(owner, day, bath))).isEqualTo(1000);
        assertThat(checkout(returningDog(owner, day, spa, brush))).isEqualTo(600);
        Appointment both = returningDog(owner, day, bath, spa, brush);
        assertThat(paymentService.previewStandardAmount(both.getId())).isEqualTo(660 + 330 + 100);
        assertThat(checkout(both)).isEqualTo(660 + 330 + 100);
    }

    /** 適用「全部服務項目」時，仍然要有洗澡，不能用 SPA 加別的加購湊成一起消費。 */
    @Test
    void comboOfferForAllServicesStillNeedsABath() {
        LocalDate day = TestData.uniqueFutureDate();
        GroomingItem spa = item(500, PerformanceCategory.OTHER);
        GroomingItem brush = item(100, PerformanceCategory.OTHER);
        comboCampaign(DiscountScope.ALL, day, spa.getName());
        User owner = testData.customer();

        assertThat(checkout(returningDog(owner, day, spa, brush))).isEqualTo(600);
        assertThat(checkout(returningDog(owner, day, item(1000, PerformanceCategory.BATH_SMALL), brush))).isEqualTo(1100);
        assertThat(checkout(returningDog(owner, day, item(1000, PerformanceCategory.BATH_SMALL), spa, brush)))
                .isEqualTo(1056);
    }

    @Test
    void comboOfferAlsoChecksWalkInsAndIsOnlyANoticeWhenBooking() {
        LocalDate today = LocalDate.now();
        comboCampaign(DiscountScope.BATH, today, item(500, PerformanceCategory.OTHER).getName());
        assertThat(walkInCheckout(null, "路過的狗", item(1000, PerformanceCategory.BATH_SMALL, PetType.DOG)).getChargedAmount())
                .isEqualTo(1000);

        User owner = testData.customer();
        Long petId = testData.dog(owner).getId();
        assertThat(petDiscountStatusService.statusFor(petId, owner.getUsername(), today).getFixedDiscountNotice())
                .contains("66 折", "一起消費");
        assertThat(discountRuleService.comboChoices()).doesNotHaveDuplicates().isNotEmpty();
    }

    private void comboCampaign(DiscountScope scope, LocalDate day, String service) {
        discountRuleService.create(new DiscountRuleRequest(DiscountType.CAMPAIGN, PREFIX + "一起消費", null, null, 66, null,
                scope, null, null, false, false, day, day, List.of(service)));
    }

    @Test
    void fixedAmountForFirstVisitIsTakenOnce() {
        LocalDate day = TestData.uniqueFutureDate();
        create(DiscountType.FIRST_VISIT, null, null, 300, DiscountScope.ALL, day, day);
        User owner = testData.customer();
        // 首次 9 折只便宜 100 元，整張單折 300 元比較便宜
        Appointment first = appointment(owner, testData.dog(owner).getName(), day,
                item(1000, PerformanceCategory.BATH_SMALL), item(400, PerformanceCategory.OTHER));
        Appointment returning = returningDog(owner, day, item(1000, PerformanceCategory.BATH_SMALL));

        assertThat(checkout(first)).isEqualTo(1100);
        assertThat(checkout(returning)).isEqualTo(1000);
    }

    @Test
    void rewashOfferCanBeSetForDogs() {
        LocalDate day = TestData.uniqueFutureDate();
        discountRuleService.create(request(DiscountType.REWASH, PetType.DOG, 85, null, DiscountScope.MAIN, 40, null, day, day));
        User owner = testData.customer();
        PetResponse dog = testData.dog(owner);
        paid(owner, dog.getName(), day.minusDays(39));
        PetResponse late = testData.dog(owner);
        paid(owner, late.getName(), day.minusDays(40));

        assertThat(checkout(appointment(owner, dog.getName(), day, item(1000, PerformanceCategory.BATH_SMALL)))).isEqualTo(850);
        assertThat(checkout(appointment(owner, late.getName(), day, item(1000, PerformanceCategory.BATH_SMALL)))).isEqualTo(1000);
    }

    @Test
    void multiPetOfferCountsDogsWithAnyServiceInScope() {
        LocalDate day = TestData.uniqueFutureDate();
        discountRuleService.create(request(DiscountType.MULTI_CAT, PetType.DOG, 90, null, DiscountScope.MAIN, null, 2, day, day));
        User owner = testData.customer();
        Appointment first = returningDog(owner, day, item(1000, PerformanceCategory.BATH_SMALL));
        assertThat(paymentService.previewStandardAmount(first.getId())).isEqualTo(1000);

        returningDog(owner, day, item(1500, PerformanceCategory.TRIM));
        assertThat(paymentService.previewStandardAmount(first.getId())).isEqualTo(900);
    }

    @Test
    void bookingPageShowsCampaignTogetherWithFirstVisit() {
        LocalDate day = TestData.uniqueFutureDate();
        create(DiscountType.CAMPAIGN, null, 80, null, DiscountScope.ALL, day, day);
        User owner = testData.customer();
        PetResponse dog = testData.dog(owner);

        PetDiscountStatusResponse status = petDiscountStatusService.statusFor(dog.getId(), owner.getUsername(), day);
        assertThat(status.getSpecialDiscountLabel()).isEqualTo("首次體驗優惠");
        assertThat(status.getOtherPromotions()).singleElement()
                .matches(p -> p.rate() == 0.8 && p.allServices() && p.label().startsWith(PREFIX));
        assertThat(petDiscountStatusService.statusFor(dog.getId(), owner.getUsername(), day.plusDays(1)).getOtherPromotions())
                .isEmpty();
    }

    @Test
    void startedOfferCanOnlyBeEnded() {
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        DiscountRule waiting = create(DiscountType.CAMPAIGN, null, 80, null, DiscountScope.ALL, tomorrow, tomorrow);
        assertThatThrownBy(() -> discountRuleService.endToday(waiting.getId())).isInstanceOf(BusinessException.class);
        discountRuleService.delete(waiting.getId());
        assertThat(discountRuleRepository.findById(waiting.getId())).isEmpty();

        DiscountRule running = create(DiscountType.CAMPAIGN, null, 80, null, DiscountScope.ALL, null, tomorrow);
        assertThatThrownBy(() -> discountRuleService.delete(running.getId())).hasMessageContaining("不能刪除");
        assertThat(discountRuleService.endToday(running.getId()).isActiveOn(tomorrow)).isFalse();
        assertThat(discountRuleService.activeOn(LocalDate.now())).extracting(DiscountRule::getId).contains(running.getId());
    }

    @Test
    void incompleteRulesAreRejected() {
        LocalDate today = LocalDate.now();
        assertRejected(request(DiscountType.CAMPAIGN, null, null, null, DiscountScope.ALL, null, null, null, today), "其中一種");
        assertRejected(request(DiscountType.CAMPAIGN, null, 80, 50, DiscountScope.ALL, null, null, null, today), "其中一種");
        assertRejected(request(DiscountType.CAMPAIGN, null, 80, null, DiscountScope.ALL, null, null, null, null), "結束日期");
        assertRejected(request(DiscountType.CAMPAIGN, null, 80, null, DiscountScope.ALL, null, null, today, today.minusDays(1)), "不能早於");
        assertRejected(request(DiscountType.REWASH, null, 80, null, DiscountScope.BATH, null, null, null, null), "未滿幾天");
        assertRejected(request(DiscountType.MULTI_CAT, null, 80, null, DiscountScope.BATH, null, null, null, null), "至少幾隻");
        assertRejected(request(DiscountType.MEMBER, null, 80, null, DiscountScope.BATH, null, null, null, null), "優惠種類");
    }

    @Test
    void newItemsNamedFullGroomAreMarked() {
        assertThat(item(100, PerformanceCategory.BATH_CAT_S).getFullGroom()).isFalse();
        GroomingItem groom = groomingItemRepository.save(GroomingItem.builder().itemCode("F" + suffix())
                .name("大美容-測試" + suffix()).price(100.0).performanceCategory(PerformanceCategory.BATH_CAT_S).build());
        createdItems.add(groom);
        assertThat(groom.getFullGroom()).isTrue();
    }

    private void assertRejected(DiscountRuleRequest req, String message) {
        assertThatThrownBy(() -> discountRuleService.create(req)).isInstanceOf(BusinessException.class).hasMessageContaining(message);
    }

    private DiscountRule create(DiscountType type, PetType petType, Integer percent, Integer amountOff, DiscountScope scope,
                                LocalDate start, LocalDate end) {
        return discountRuleService.create(request(type, petType, percent, amountOff, scope, null, null, start, end));
    }

    private static DiscountRuleRequest request(DiscountType type, PetType petType, Integer percent, Integer amountOff,
            DiscountScope scope, Integer windowDays, Integer minPets, LocalDate start, LocalDate end) {
        return new DiscountRuleRequest(type, PREFIX + type.getLabel(), null, petType, percent, amountOff, scope, windowDays,
                minPets, false, false, start, end);
    }

    /** 一年前來過、沒有任何既有優惠的狗。 */
    private Appointment returningDog(User owner, LocalDate day, GroomingItem... items) {
        String name = testData.dog(owner).getName();
        paid(owner, name, LocalDate.now().minusYears(1));
        return appointment(owner, name, day, items);
    }

    private void paid(User owner, String petName, LocalDate day) {
        Appointment a = appointment(owner, petName, day, item(500, PerformanceCategory.BATH_SMALL));
        a.setPaid(true);
        a.setStatus(AppointmentStatus.COMPLETED);
        appointmentRepository.save(a);
    }

    private Appointment appointment(User owner, String petName, LocalDate day, GroomingItem... items) {
        return appointmentRepository.save(Appointment.builder()
                .user(owner).petName(petName).petType("DOG")
                .date(day).startTime(LocalTime.NOON).endTime(LocalTime.of(14, 0))
                .selectedItems(new ArrayList<>(List.of(items)))
                .totalAmount(List.of(items).stream().mapToInt(i -> i.getPrice().intValue()).sum())
                .paid(false).status(AppointmentStatus.IN_PROGRESS).finalCheckDone(true).build());
    }

    private int checkout(Appointment appointment) {
        CheckoutRequest req = new CheckoutRequest();
        req.setPaymentMethod(PaymentMethod.CASH);
        return paymentService.checkout(appointment.getId(), req, testData.staff().getUsername()).getFinalAmount();
    }

    private WalkInOrderResponse walkInCheckout(User owner, String petName, GroomingItem item) {
        WalkInOrderCreateRequest.Item line = new WalkInOrderCreateRequest.Item();
        line.setItemCode(item.getItemCode());
        WalkInOrderCreateRequest req = new WalkInOrderCreateRequest();
        req.setMemberUsername(owner == null ? null : owner.getUsername());
        req.setPetName(petName);
        req.setItems(new ArrayList<>(List.of(line)));
        req.setRetailItems(new ArrayList<>());
        String staff = testData.staff().getUsername();
        Long id = walkInOrderService.create(req, staff).getId();
        WalkInOrder order = walkInOrderRepository.findById(id).orElseThrow();
        order.setServiceEndedDone(true);
        order.setFinalCheckDone(true);
        walkInOrderRepository.save(order);
        return walkInPaymentService.checkout(id, PaymentMethod.CASH, staff);
    }

    private GroomingItem item(int price, PerformanceCategory category) {
        return item(price, category, null);
    }

    private GroomingItem item(int price, PerformanceCategory category, PetType petType) {
        GroomingItem saved = groomingItemRepository.save(GroomingItem.builder().itemCode("R" + suffix())
                .name("優惠測試項目" + suffix()).price((double) price).points(1.0).applicablePetType(petType)
                .performanceCategory(category).build());
        createdItems.add(saved);
        return saved;
    }

    private static String suffix() {
        return UUID.randomUUID().toString().substring(0, 8);
    }
}
