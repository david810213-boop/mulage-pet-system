package com.petgrooming.pet_system.repository;

import com.petgrooming.pet_system.model.OnlineBookingSetting;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OnlineBookingSettingRepository extends JpaRepository<OnlineBookingSetting, Long> {

    Optional<OnlineBookingSetting> findFirstByOrderByIdAsc();
}
