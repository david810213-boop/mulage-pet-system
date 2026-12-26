package com.petgrooming.pet_system.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.petgrooming.pet_system.dto.PetRequest;
import com.petgrooming.pet_system.dto.PetResponse;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.exception.ErrorCode;
import com.petgrooming.pet_system.exception.PetException;
import com.petgrooming.pet_system.model.Pet;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** 同一位飼主不能重複新增同名、同種類的毛孩；已刪除的毛孩不列入各種類清單（貓咪回洗名單用）。 */
class DuplicatePetTest extends IntegrationTestBase {

    @Autowired private PetService petService;
    @Autowired private TestData testData;

    @Test
    void sameOwnerCannotAddTheSamePetTwice() {
        User owner = testData.customer();
        add(owner, "米糕", PetType.CAT);

        assertThatThrownBy(() -> add(owner, "米糕", PetType.CAT))
                .isInstanceOfSatisfying(PetException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CONFLICT))
                .hasMessageContaining("已經有「米糕」這隻毛孩");
    }

    @Test
    void differentOwnerOrTypeOrDeletedPetIsAllowed() {
        User owner = testData.customer();
        PetResponse cat = add(owner, "米糕", PetType.CAT);

        assertThat(add(testData.customer(), "米糕", PetType.CAT).getId()).isNotNull();
        assertThat(add(owner, "米糕", PetType.DOG).getId()).isNotNull();
        petService.deletePet(cat.getId());
        assertThat(add(owner, "米糕", PetType.CAT).getId()).isNotEqualTo(cat.getId());
    }

    @Test
    void deletedPetIsNotListedByType() {
        User owner = testData.customer();
        PetResponse kept = testData.cat(owner);
        PetResponse deleted = testData.cat(owner);
        petService.deletePet(deleted.getId());

        assertThat(petService.findAllByType(PetType.CAT)).extracting(Pet::getId)
                .contains(kept.getId()).doesNotContain(deleted.getId());
    }

    private PetResponse add(User owner, String name, PetType type) {
        PetRequest req = new PetRequest();
        req.setName(name);
        req.setPetType(type);
        req.setBreed("米克斯");
        req.setWeight(4.0);
        req.setAge(3.0);
        return petService.addPet(owner.getUsername(), req);
    }
}
