package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.model.Pet;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.PetRepository;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

class PetSameNameLookupTest extends IntegrationTestBase {

    @Autowired private PetRepository petRepository;
    @Autowired private TestData testData;

    @Test
    void sameNamePetsPreferActiveThenOldest() {
        User owner = testData.customer();
        Pet deleted = sameName(owner, true);
        Pet older = sameName(owner, false);
        sameName(owner, false);

        assertThat(petRepository.findByOwnerUsernameAndName(owner.getUsername(), "弟古"))
                .get().extracting(Pet::getId).isEqualTo(older.getId());
        assertThat(deleted.getId()).isLessThan(older.getId());
    }

    @Test
    void allDeletedFallsBackToOldest() {
        User owner = testData.customer();
        Pet first = sameName(owner, true);
        sameName(owner, true);

        assertThat(petRepository.findByOwnerUsernameAndName(owner.getUsername(), "弟古"))
                .get().extracting(Pet::getId).isEqualTo(first.getId());
        assertThat(petRepository.findByOwnerUsernameAndName(owner.getUsername(), "沒有這隻")).isEmpty();
    }

    private Pet sameName(User owner, boolean deleted) {
        Pet pet = petRepository.findById(testData.dog(owner).getId()).orElseThrow();
        pet.setName("弟古");
        pet.setDeleted(deleted);
        return petRepository.save(pet);
    }
}
