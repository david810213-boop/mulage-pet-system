package com.petgrooming.pet_system.repository;

import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.model.PriceSheet;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PriceSheetRepository extends JpaRepository<PriceSheet, Long> {

    List<PriceSheet> findAllByOrderByPetTypeDescSortOrderAscIdAsc();

    List<PriceSheet> findByPetTypeOrderBySortOrderAscIdAsc(PetType petType);

    Optional<PriceSheet> findByPetTypeAndName(PetType petType, String name);
}
