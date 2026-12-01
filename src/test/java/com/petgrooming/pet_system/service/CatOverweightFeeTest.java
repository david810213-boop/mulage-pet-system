package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.PetRequest;
import com.petgrooming.pet_system.dto.WalkInOrderCreateRequest;
import com.petgrooming.pet_system.dto.WalkInOrderResponse;
import com.petgrooming.pet_system.dto.WalkInOrderResponse.ItemLine;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.AppointmentItem;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.AppointmentItemRepository;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.GroomingItemRepository;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CatOverweightFeeTest extends IntegrationTestBase {

    @Autowired private WalkInOrderService walkInOrderService;
    @Autowired private AppointmentCheckInService appointmentCheckInService;
    @Autowired private PetService petService;
    @Autowired private GroomingItemRepository groomingItemRepository;
    @Autowired private AppointmentRepository appointmentRepository;
    @Autowired private AppointmentItemRepository appointmentItemRepository;
    @Autowired private TestData testData;

    @Test
    void thresholds() {
        assertThat(CatOverweightFeeService.feeCodeFor(null)).isEmpty();
        assertThat(CatOverweightFeeService.feeCodeFor(5.8)).isEmpty();
        assertThat(CatOverweightFeeService.feeCodeFor(5.9)).contains("CATW01");
        assertThat(CatOverweightFeeService.feeCodeFor(7.9)).contains("CATW01");
        assertThat(CatOverweightFeeService.feeCodeFor(8.0)).contains("CATW02");
    }

    @Test
    void walkInForOverweightCatAddsFixedFeeWithoutPointsOrDiscount() {
        User member = testData.customer();
        String cat = addPet(member, PetType.CAT, 6.5);
        GroomingItem bath = item(PetType.CAT, 1500);

        WalkInOrderResponse order = walkInOrderService.create(
                request(member.getUsername(), cat, bath), testData.staff().getUsername());

        ItemLine fee = feeLine(order);
        assertThat(fee.getItemName()).contains("5.9～7.9");
        assertThat(fee.getPrice()).isEqualTo(200);
        assertThat(fee.getPoints()).isZero();
        assertThat(fee.isDiscountEligible()).isFalse();
        assertThat(order.getTotalAmount()).isEqualTo(1700);
    }

    @Test
    void walkInForHeavyCatAdds400() {
        User member = testData.customer();
        String cat = addPet(member, PetType.CAT, 8.2);

        WalkInOrderResponse order = walkInOrderService.create(
                request(member.getUsername(), cat, item(PetType.CAT, 1500)), testData.staff().getUsername());

        assertThat(feeLine(order).getPrice()).isEqualTo(400);
        assertThat(order.getTotalAmount()).isEqualTo(1900);
    }

    @Test
    void lightCatAndDogGetNoFee() {
        User member = testData.customer();
        String lightCat = addPet(member, PetType.CAT, 5.0);
        String heavyDog = addPet(member, PetType.DOG, 9.0);

        WalkInOrderResponse catOrder = walkInOrderService.create(
                request(member.getUsername(), lightCat, item(PetType.CAT, 1500)), testData.staff().getUsername());
        WalkInOrderResponse dogOrder = walkInOrderService.create(
                request(member.getUsername(), heavyDog, item(PetType.DOG, 1200)), testData.staff().getUsername());

        assertThat(catOrder.getItems()).noneMatch(i -> i.getItemName().contains("超重加價"));
        assertThat(dogOrder.getItems()).noneMatch(i -> i.getItemName().contains("超重加價"));
    }

    @Test
    void checkInOrderForOverweightCatAddsFee() {
        User member = testData.customer();
        String cat = addPet(member, PetType.CAT, 9.0);
        GroomingItem bath = item(PetType.CAT, 1500);
        Appointment appointment = appointmentRepository.save(Appointment.builder()
                .user(member).petName(cat).petType("CAT")
                .date(LocalDate.now()).startTime(LocalTime.of(11, 0)).endTime(LocalTime.of(14, 0))
                .totalAmount(1500).status(AppointmentStatus.CONFIRMED).build());

        appointmentCheckInService.confirmCheckinOrder(appointment.getId(), List.of(bath.getItemCode()),
                testData.staff().getUsername());

        List<AppointmentItem> items = appointmentItemRepository.findByAppointmentId(appointment.getId());
        assertThat(items).anyMatch(i -> i.getItemName().contains("8 公斤以上") && i.getPrice() == 400);
        assertThat(appointmentRepository.findById(appointment.getId()).orElseThrow().getTotalAmount())
                .isEqualTo(1900);
    }

    private ItemLine feeLine(WalkInOrderResponse order) {
        return order.getItems().stream().filter(i -> i.getItemName().contains("超重加價")).findFirst().orElseThrow();
    }

    private String addPet(User owner, PetType type, double weight) {
        PetRequest req = new PetRequest();
        req.setName("胖胖" + UUID.randomUUID().toString().substring(0, 6));
        req.setPetType(type);
        req.setBreed(type == PetType.CAT ? "米克斯" : "柴犬");
        req.setWeight(weight);
        req.setAge(3.0);
        return petService.addPet(owner.getUsername(), req).getName();
    }

    private GroomingItem item(PetType type, int price) {
        String code = "OW" + UUID.randomUUID().toString().substring(0, 8);
        return groomingItemRepository.save(GroomingItem.builder()
                .itemCode(code).name("超重測試洗澡" + code).price((double) price).points(1.0)
                .performanceCategory(type == PetType.CAT ? PerformanceCategory.BATH_CAT_S : PerformanceCategory.BATH_SMALL)
                .applicablePetType(type).discountEligible(true).build());
    }

    private static WalkInOrderCreateRequest request(String member, String petName, GroomingItem item) {
        WalkInOrderCreateRequest.Item line = new WalkInOrderCreateRequest.Item();
        line.setItemCode(item.getItemCode());
        WalkInOrderCreateRequest req = new WalkInOrderCreateRequest();
        req.setMemberUsername(member);
        req.setPetName(petName);
        req.setItems(new ArrayList<>(List.of(line)));
        req.setRetailItems(new ArrayList<>());
        return req;
    }
}
