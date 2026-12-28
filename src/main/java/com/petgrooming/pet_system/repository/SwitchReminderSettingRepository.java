package com.petgrooming.pet_system.repository;

import com.petgrooming.pet_system.model.SwitchReminderSetting;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SwitchReminderSettingRepository extends JpaRepository<SwitchReminderSetting, Long> {

    Optional<SwitchReminderSetting> findFirstByOrderByIdAsc();
}
