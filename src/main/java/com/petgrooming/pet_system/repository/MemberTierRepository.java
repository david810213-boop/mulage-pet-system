package com.petgrooming.pet_system.repository;

import com.petgrooming.pet_system.model.MemberTier;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MemberTierRepository extends JpaRepository<MemberTier, Long> {
}
