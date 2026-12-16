package com.petgrooming.pet_system.repository;

import com.petgrooming.pet_system.model.DiscountRule;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DiscountRuleRepository extends JpaRepository<DiscountRule, Long> {
}
