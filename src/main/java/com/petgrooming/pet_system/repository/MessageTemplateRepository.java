package com.petgrooming.pet_system.repository;

import com.petgrooming.pet_system.enums.NotificationType;
import com.petgrooming.pet_system.model.MessageTemplate;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MessageTemplateRepository extends JpaRepository<MessageTemplate, Long> {

    Optional<MessageTemplate> findByType(NotificationType type);
}
