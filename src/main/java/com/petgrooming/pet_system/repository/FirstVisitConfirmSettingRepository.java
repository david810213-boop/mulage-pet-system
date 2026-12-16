package com.petgrooming.pet_system.repository;

import com.petgrooming.pet_system.model.FirstVisitConfirmSetting;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FirstVisitConfirmSettingRepository extends JpaRepository<FirstVisitConfirmSetting, Long> {

    Optional<FirstVisitConfirmSetting> findFirstByOrderByIdAsc();
}
