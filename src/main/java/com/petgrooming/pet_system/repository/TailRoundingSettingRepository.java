package com.petgrooming.pet_system.repository;

import com.petgrooming.pet_system.model.TailRoundingSetting;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TailRoundingSettingRepository extends JpaRepository<TailRoundingSetting, Long> {

    Optional<TailRoundingSetting> findFirstByOrderByIdAsc();
}
