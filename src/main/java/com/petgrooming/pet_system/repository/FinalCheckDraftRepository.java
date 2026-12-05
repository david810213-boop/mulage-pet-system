package com.petgrooming.pet_system.repository;

import com.petgrooming.pet_system.model.FinalCheckDraft;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface FinalCheckDraftRepository extends JpaRepository<FinalCheckDraft, Long> {

    Optional<FinalCheckDraft> findByOrderTypeAndOrderId(String orderType, Long orderId);

    List<FinalCheckDraft> findByOrderTypeAndOrderIdIn(String orderType, Collection<Long> orderIds);

    void deleteByOrderTypeAndOrderId(String orderType, Long orderId);
}
