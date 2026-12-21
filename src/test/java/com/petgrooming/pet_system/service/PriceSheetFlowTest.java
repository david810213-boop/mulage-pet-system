package com.petgrooming.pet_system.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.petgrooming.pet_system.dto.AppointmentRequest;
import com.petgrooming.pet_system.dto.GroomingItemResponse;
import com.petgrooming.pet_system.dto.PetRequest;
import com.petgrooming.pet_system.dto.PetResponse;
import com.petgrooming.pet_system.dto.PriceSheetForm;
import com.petgrooming.pet_system.dto.PriceSheetForm.Cell;
import com.petgrooming.pet_system.dto.PriceSheetForm.Row;
import com.petgrooming.pet_system.dto.PriceSheetForm.Service;
import com.petgrooming.pet_system.dto.WalkInOrderCreateRequest;
import com.petgrooming.pet_system.dto.WalkInOrderResponse;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.PaymentMethod;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.enums.ServiceKind;
import com.petgrooming.pet_system.exception.BusinessException;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.AppointmentItemRepository;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.GroomingItemRepository;
import com.petgrooming.pet_system.service.interfaces.GroomingService;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** 品種價目表從設定、選單、預約、開單到改價結帳。品種名稱用測試專用的，不影響其他測試的毛孩。 */
class PriceSheetFlowTest extends IntegrationTestBase {

    private static final String BREED = "測試捲毛犬種";
    private static final String BATH = "測試洗澡";
    private static final String TRIM = "測試洗剪";

    @Autowired private PriceSheetService priceSheetService;
    @Autowired private GroomingService groomingService;
    @Autowired private PetService petService;
    @Autowired private PetComboLockService petComboLockService;
    @Autowired private GroomingItemRepository groomingItemRepository;
    @Autowired private AppointmentService appointmentService;
    @Autowired private AppointmentCheckInService appointmentCheckInService;
    @Autowired private AppointmentItemService appointmentItemService;
    @Autowired private AppointmentRepository appointmentRepository;
    @Autowired private AppointmentItemRepository appointmentItemRepository;
    @Autowired private WalkInOrderService walkInOrderService;
    @Autowired private WalkInOrderCheckService walkInOrderCheckService;
    @Autowired private WalkInPaymentService walkInPaymentService;
    @Autowired private TestData testData;

    private final List<Long> created = new ArrayList<>();
    private final Map<Long, String> owners = new HashMap<>();

    /** 測試共用同一個資料庫，價目表會出現在所有毛孩的選單，用完要刪掉。 */
    @AfterEach
    void cleanUp() {
        created.forEach(priceSheetService::delete);
    }

    @Test
    void petSeesThePriceOfItsBreedAndWeight() {
        Long sheetId = create(sheet("捲毛", 500, 700));
        User owner = testData.customer();

        assertThat(menu(dog(owner, BREED, 4))).extracting(GroomingItemResponse::getName, GroomingItemResponse::getPriceLabel)
                .containsExactly(tuple(BATH + "（捲毛 5kg 以下）", "$500"),
                        tuple(TRIM + "（捲毛 5kg 以下）", "$900–1000"));
        assertThat(menu(dog(owner, BREED, 8))).extracting(GroomingItemResponse::getPriceLabel).containsExactly("$700", "$1200");
        assertThat(menu(dog(owner, BREED, 30))).extracting(GroomingItemResponse::getName)
                .containsExactly(BATH + "（現場評估）", TRIM + "（現場評估）");
        assertThat(priceSheetService.breedNames(PetType.DOG)).contains(BREED);
        assertThat(priceSheetService.get(sheetId).rows()).hasSize(2);
    }

    @Test
    void breedGroupsFollowThePriceSheets() {
        create(sheet("捲毛", 500, 700));
        create(new PriceSheetForm(PetType.DOG, "測試不分品種", true, List.of(),
                List.of(new Service("測試剪指甲", ServiceKind.BATH, null, true, true, null)),
                List.of(new Row(10.0, List.of(new Cell(200, null))))));

        assertThat(priceSheetService.breedGroups(PetType.DOG))
                .anySatisfy(g -> {
                    assertThat(g.name()).isEqualTo("捲毛");
                    assertThat(g.breeds()).containsExactly(BREED);
                })
                .noneMatch(g -> g.name().equals("測試不分品種"));
    }

    @Test
    void changingPriceKeepsTheItemAndRemovedCellIsRetired() {
        Long sheetId = create(sheet("捲毛", 500, 700));
        GroomingItem before = cell(sheetId, 5.0);

        String changes = priceSheetService.update(sheetId, sheet("捲毛", 550, null), "tester");

        assertThat(changes).contains("$500 → $550", "$700 → 無");
        GroomingItem after = groomingItemRepository.findById(before.getId()).orElseThrow();
        assertThat(after.getPrice()).isEqualTo(550);
        assertThat(after.getItemCode()).isEqualTo(before.getItemCode()).startsWith("PS");
        assertThat(cell(sheetId, 10.0).isDeleted()).isTrue();
        // 洗澡超過 5 公斤沒有價格了，改由現場評估
        assertThat(menu(dog(testData.customer(), BREED, 8))).extracting(GroomingItemResponse::getPriceLabel)
                .containsExactlyInAnyOrder("現場評估", "$1200");
    }

    @Test
    void sameBreedAndServiceCannotBePricedTwice() {
        create(sheet("捲毛", 500, 700));

        assertThatThrownBy(() -> create(sheet("捲毛二", 500, 700)))
                .isInstanceOf(BusinessException.class).hasMessageContainingAll(BREED, "捲毛", "捲毛二");
        assertThat(priceSheetService.list()).extracting("name").doesNotContain("捲毛二");
    }

    @Test
    void wrongTiersAreRejected() {
        PriceSheetForm valid = sheet("捲毛", 500, 700);
        List<Row> reversed = List.of(valid.rows().get(1), valid.rows().get(0));

        assertThatThrownBy(() -> create(new PriceSheetForm(PetType.DOG, "捲毛", false, valid.breeds(), valid.services(), reversed)))
                .isInstanceOf(BusinessException.class).hasMessageContaining("由小到大");
        assertThatThrownBy(() -> create(new PriceSheetForm(PetType.DOG, "捲毛", false, List.of(), valid.services(), valid.rows())))
                .isInstanceOf(BusinessException.class).hasMessageContaining("品種");
    }

    @Test
    void priceSheetItemsCannotBeEditedAsSingleItems() {
        GroomingItem item = cell(create(sheet("捲毛", 500, 700)), 5.0);

        assertThatThrownBy(() -> groomingService.deleteItem(item.getId()))
                .isInstanceOf(BusinessException.class).hasMessageContaining("品種價目表");
    }

    @Test
    void customerCannotBookAnItemOfAnotherTier() {
        Long sheetId = create(sheet("捲毛", 500, 700));
        User owner = testData.customer();
        PetResponse pet = dog(owner, BREED, 4);
        paidVisit(owner, pet);
        LocalDate date = testData.openFutureDate();

        assertThatThrownBy(() -> appointmentService.book(request(pet, date, cell(sheetId, 10.0)), owner.getUsername()))
                .isInstanceOf(BusinessException.class).hasMessageContaining("不適用");
        assertThat(appointmentService.book(request(pet, date, cell(sheetId, 5.0)), owner.getUsername()).getTotalAmount())
                .isEqualTo(500);
    }

    @Test
    void walkInOrderWithOnsiteQuoteMustBePricedBeforeFinalCheck() {
        create(sheet("捲毛", 500, 700));
        User owner = testData.customer();
        String staff = testData.staff().getUsername();
        PetResponse pet = dog(owner, BREED, 30);
        WalkInOrderResponse order = walkInOrderService.create(order(owner, pet, menu(pet).get(0)), staff);
        walkInOrderCheckService.endService(order.getId(), staff);
        Long itemId = order.getItems().get(0).getItemId();
        assertThat(order.getTotalAmount()).isZero();

        assertThatThrownBy(() -> walkInOrderCheckService.finalCheck(order.getId(), "正常", TestData.SIGNATURE, staff, List.of(), List.of()))
                .isInstanceOf(BusinessException.class).hasMessageContaining("還沒填評估金額");
        assertThatThrownBy(() -> walkInOrderService.adjustPrice(order.getId(), itemId, 0))
                .isInstanceOf(BusinessException.class);

        assertThat(walkInOrderService.adjustPrice(order.getId(), itemId, 1800)).endsWith("$0 → $1800");
        walkInOrderCheckService.finalCheck(order.getId(), "正常", TestData.SIGNATURE, staff, List.of(), List.of());
        walkInOrderService.adjustPrice(order.getId(), itemId, 2000); // 結帳前都還能改

        WalkInOrderResponse paid = walkInPaymentService.checkout(order.getId(), PaymentMethod.CASH, false, staff);
        assertThat(paid.isPaid()).isTrue();
        assertThat(paid.getTotalAmount()).isEqualTo(2000);
        assertThatThrownBy(() -> walkInOrderService.adjustPrice(order.getId(), itemId, 100))
                .isInstanceOf(BusinessException.class).hasMessageContaining("已結帳");
    }

    @Test
    void appointmentPriceRangeLimitsTheAdjustment() {
        create(sheet("捲毛", 500, 700));
        User owner = testData.customer();
        String staff = testData.staff().getUsername();
        PetResponse pet = dog(owner, BREED, 4);
        Appointment appointment = appointment(owner, pet, AppointmentStatus.CONFIRMED, false);
        List<String> codes = menu(pet).stream().map(GroomingItemResponse::getItemCode).toList();

        appointmentCheckInService.confirmCheckinOrder(appointment.getId(), codes, staff);

        var items = appointmentItemRepository.findByAppointmentId(appointment.getId());
        assertThat(total(appointment)).isEqualTo(1400);
        assertThatThrownBy(() -> appointmentItemService.adjustPrice(appointment.getId(), items.get(0).getId(), 400))
                .isInstanceOf(BusinessException.class).hasMessageContaining("固定價格");
        assertThatThrownBy(() -> appointmentItemService.adjustPrice(appointment.getId(), items.get(1).getId(), 1001))
                .isInstanceOf(BusinessException.class).hasMessageContaining("$900 到 $1000");
        appointmentItemService.adjustPrice(appointment.getId(), items.get(1).getId(), 950);
        assertThat(total(appointment)).isEqualTo(1450);
    }

    @Test
    void mainServiceCanBeLockedAsFixedCombo() {
        Long sheetId = create(sheet("捲毛", 500, 700));
        PetResponse pet = dog(testData.customer(), BREED, 4);

        PetResponse locked = petComboLockService.lockSingle(pet.getId(), cell(sheetId, 5.0).getId());

        assertThat(locked.getMenuItemIds()).containsExactly(cell(sheetId, 5.0).getId());
        assertThat(locked.getLockedItemPrice()).isEqualTo(500);
        petComboLockService.unlock(pet.getId());
    }

    // ── 資料 ─────────────────────────────────────────────────────────────

    /** 5 公斤以下與 5～10 公斤兩級；洗澡價格由參數決定，洗剪固定 900–1000 與 1200。 */
    private static PriceSheetForm sheet(String name, Integer smallBath, Integer mediumBath) {
        return new PriceSheetForm(PetType.DOG, name, false, List.of(BREED),
                List.of(new Service(BATH, ServiceKind.BATH, null, true, true, "含剪指甲"),
                        new Service(TRIM, ServiceKind.TRIM, null, true, true, null)),
                List.of(new Row(5.0, List.of(new Cell(smallBath, null), new Cell(900, 1000))),
                        new Row(10.0, List.of(new Cell(mediumBath, null), new Cell(1200, null)))));
    }

    private Long create(PriceSheetForm form) {
        Long id = priceSheetService.create(form, "tester").getId();
        created.add(id);
        return id;
    }

    private GroomingItem cell(Long sheetId, double maxKg) {
        return groomingItemRepository.findByPriceSheetId(sheetId).stream()
                .filter(item -> item.getServiceName().equals(BATH) && item.getMaxWeightKg() == maxKg)
                .findFirst().orElseThrow();
    }

    private List<GroomingItemResponse> menu(PetResponse pet) {
        PetResponse current = petService.getMyPets(owners.get(pet.getId())).stream()
                .filter(p -> p.getId().equals(pet.getId())).findFirst().orElseThrow();
        return groomingService.getAllItems().stream()
                .filter(item -> current.getMenuItemIds().contains(item.getId())).toList();
    }

    private PetResponse dog(User owner, String breed, double weight) {
        PetRequest req = new PetRequest();
        req.setName("毛孩" + UUID.randomUUID().toString().substring(0, 6));
        req.setPetType(PetType.DOG);
        req.setBreed(breed);
        req.setWeight(weight);
        req.setAge(3.0);
        PetResponse pet = petService.addPet(owner.getUsername(), req);
        owners.put(pet.getId(), owner.getUsername());
        return pet;
    }

    private static AppointmentRequest request(PetResponse pet, LocalDate date, GroomingItem item) {
        AppointmentRequest req = TestData.bookingRequest(pet.getId(), date, LocalTime.of(14, 0));
        req.setSelectedItems(List.of(item.getItemCode()));
        return req;
    }

    private static WalkInOrderCreateRequest order(User owner, PetResponse pet, GroomingItemResponse item) {
        WalkInOrderCreateRequest.Item line = new WalkInOrderCreateRequest.Item();
        line.setItemCode(item.getItemCode());
        WalkInOrderCreateRequest req = new WalkInOrderCreateRequest();
        req.setMemberUsername(owner.getUsername());
        req.setPetName(pet.getName());
        req.setItems(List.of(line));
        return req;
    }

    /** 有一筆已付款的消費，之後的預約才不會走「初次到店評估」。 */
    private void paidVisit(User owner, PetResponse pet) {
        appointment(owner, pet, AppointmentStatus.COMPLETED, true);
    }

    private Appointment appointment(User owner, PetResponse pet, AppointmentStatus status, boolean paid) {
        return appointmentRepository.save(Appointment.builder()
                .user(owner).petName(pet.getName()).petType(PetType.DOG.name())
                .date(paid ? LocalDate.now().minusDays(30) : LocalDate.now())
                .startTime(LocalTime.of(14, 0)).endTime(LocalTime.of(16, 0))
                .totalAmount(paid ? 1000 : 0).paid(paid).status(status).build());
    }

    private int total(Appointment appointment) {
        return appointmentRepository.findById(appointment.getId()).orElseThrow().getTotalAmount();
    }
}
