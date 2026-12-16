package com.petgrooming.pet_system.repository;

import com.petgrooming.pet_system.enums.NotificationType;
import com.petgrooming.pet_system.model.NotificationSetting;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationSettingRepository extends JpaRepository<NotificationSetting, Long> {

    Optional<NotificationSetting> findByType(NotificationType type);
}
