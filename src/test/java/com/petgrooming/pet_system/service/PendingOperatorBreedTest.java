package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.PetResponse;
import com.petgrooming.pet_system.dto.WalkInOrderCreateRequest;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.GroomingItemRepository;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PendingOperatorBreedTest extends IntegrationTestBase {

    @Autowired private WalkInOrderService walkInOrderService;
    @Autowired private PendingOperatorMatrixService pendingOperatorMatrixService;
    @Autowired private GroomingItemRepository groomingItemRepository;
    @Autowired private TestData testData;
    @Autowired private SecondOperatorService secondOperatorService;
    @Autowired private PerformanceSplitService performanceSplitService;

    @Test
    void pendingOperatorRowsShowBreedAfterPetName() {
        User member = testData.customer();
        PetResponse dog = testData.dog(member);
        String code = "PB" + UUID.randomUUID().toString().substring(0, 8);
        groomingItemRepository.save(GroomingItem.builder()
                .itemCode(code).name("待補測試洗澡" + code).price(800.0).points(10.0)
                .performanceCategory(PerformanceCategory.BATH_SMALL)
                .applicablePetType(PetType.DOG).discountEligible(true).build());
        WalkInOrderCreateRequest.Item line = new WalkInOrderCreateRequest.Item();
        line.setItemCode(code);
        WalkInOrderCreateRequest req = new WalkInOrderCreateRequest();
        req.setMemberUsername(member.getUsername());
        req.setPetName(dog.getName());
        req.setItems(new ArrayList<>(List.of(line)));
        req.setRetailItems(new ArrayList<>());
        long orderId = walkInOrderService.create(req, testData.staff().getUsername()).getId();
        String expected = dog.getName() + "（" + dog.getBreed() + "）";

        assertThat(pendingOperatorMatrixService.buildWalkInMatrix())
                .filteredOn(r -> r.getCode().equals("現場單#" + orderId))
                .singleElement()
                .satisfies(r -> assertThat(r.getPetName()).isEqualTo(expected));
        assertThat(pendingOperatorMatrixService.buildMobileGroups())
                .filteredOn(g -> g.getCode().equals("現場單#" + orderId))
                .singleElement()
                .satisfies(g -> assertThat(g.getPetName()).isEqualTo(expected));
    }

    @Test
    void secondOperatorAndSplitListsShowBreedAfterPetName() {
        User member = testData.customer();
        User staff = testData.staff();
        PetResponse dog = testData.dog(member);
        String code = "SB" + UUID.randomUUID().toString().substring(0, 8);
        groomingItemRepository.save(GroomingItem.builder()
                .itemCode(code).name("拆分測試洗澡" + code).price(800.0).points(10.0)
                .performanceCategory(PerformanceCategory.BATH_SMALL)
                .applicablePetType(PetType.DOG).discountEligible(true).build());
        WalkInOrderCreateRequest.Item line = new WalkInOrderCreateRequest.Item();
        line.setItemCode(code);
        line.setOperatorStaffId(staff.getId());
        WalkInOrderCreateRequest req = new WalkInOrderCreateRequest();
        req.setMemberUsername(member.getUsername());
        req.setPetName(dog.getName());
        req.setItems(new ArrayList<>(List.of(line)));
        req.setRetailItems(new ArrayList<>());
        long orderId = walkInOrderService.create(req, staff.getUsername()).getId();
        String expected = dog.getName() + "（" + dog.getBreed() + "）";

        assertThat(secondOperatorService.candidates(java.time.LocalDate.now()))
                .filteredOn(c -> c.orderId().equals(orderId) && "W".equals(c.kind()))
                .isNotEmpty()
                .allSatisfy(c -> assertThat(c.petName()).isEqualTo(expected));
        assertThat(performanceSplitService.getSplitCandidates(null, null, dog.getName(), staff.getId()))
                .isNotEmpty()
                .allSatisfy(c -> assertThat(c.getPetName()).isEqualTo(expected));
    }
}
