package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.PetResponse;
import com.petgrooming.pet_system.dto.WalkInOrderCreateRequest;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.GroomingItemRepository;
import com.petgrooming.pet_system.repository.UserRepository;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InactiveStaffTest extends IntegrationTestBase {

    @Autowired private WalkInOrderService walkInOrderService;
    @Autowired private PerformanceSplitService performanceSplitService;
    @Autowired private UserService userService;
    @Autowired private UserRepository userRepository;
    @Autowired private GroomingItemRepository groomingItemRepository;
    @Autowired private TestData testData;

    @Test
    void inactiveStaffCannotBeChosenAsOperatorOrSplitTargetAndIsHiddenFromSplitOptions() {
        User active = testData.staff();
        User inactive = testData.staff();
        inactive.setIsActive(false);
        userRepository.save(inactive);
        User member = testData.customer();
        PetResponse dog = testData.dog(member);
        String code = "IS" + UUID.randomUUID().toString().substring(0, 8);
        groomingItemRepository.save(GroomingItem.builder()
                .itemCode(code).name("停用測試洗澡" + code).price(800.0).points(10.0)
                .performanceCategory(PerformanceCategory.BATH_SMALL)
                .applicablePetType(PetType.DOG).discountEligible(true).build());

        assertThatThrownBy(() -> walkInOrderService.create(request(member, dog, code, inactive.getId()),
                active.getUsername())).hasMessageContaining("已停用");

        walkInOrderService.create(request(member, dog, code, active.getId()), active.getUsername());
        var candidate = performanceSplitService.getSplitCandidates(null, null, dog.getName(), active.getId())
                .get(0);
        assertThatThrownBy(() -> performanceSplitService.splitRecord(candidate.getId(), inactive.getId(), null))
                .hasMessageContaining("已停用");

        assertThat(userService.activeStaffEntities()).extracting(User::getId)
                .contains(active.getId()).doesNotContain(inactive.getId());
    }

    private static WalkInOrderCreateRequest request(User member, PetResponse dog, String code, Long operatorId) {
        WalkInOrderCreateRequest.Item line = new WalkInOrderCreateRequest.Item();
        line.setItemCode(code);
        line.setOperatorStaffId(operatorId);
        WalkInOrderCreateRequest req = new WalkInOrderCreateRequest();
        req.setMemberUsername(member.getUsername());
        req.setPetName(dog.getName());
        req.setItems(new ArrayList<>(List.of(line)));
        req.setRetailItems(new ArrayList<>());
        return req;
    }
}
