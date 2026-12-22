package com.petgrooming.pet_system.repository;

import com.petgrooming.pet_system.model.RetailBonusSetting;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RetailBonusSettingRepository extends JpaRepository<RetailBonusSetting, Long> {

    Optional<RetailBonusSetting> findFirstByOrderByIdAsc();
}
