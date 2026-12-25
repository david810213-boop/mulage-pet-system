package com.petgrooming.pet_system.repository;

import com.petgrooming.pet_system.model.DogFirstVisitDiscountSetting;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DogFirstVisitDiscountSettingRepository extends JpaRepository<DogFirstVisitDiscountSetting, Long> {

    Optional<DogFirstVisitDiscountSetting> findFirstByOrderByIdAsc();
}
