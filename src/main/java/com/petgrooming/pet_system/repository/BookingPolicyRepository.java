package com.petgrooming.pet_system.repository;

import com.petgrooming.pet_system.model.BookingPolicy;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BookingPolicyRepository extends JpaRepository<BookingPolicy, Long> {
}
