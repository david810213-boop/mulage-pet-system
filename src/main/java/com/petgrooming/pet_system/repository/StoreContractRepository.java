package com.petgrooming.pet_system.repository;

import com.petgrooming.pet_system.model.StoreContract;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StoreContractRepository extends JpaRepository<StoreContract, Long> {

    /** 目前使用的版本。 */
    Optional<StoreContract> findFirstByOrderByIdDesc();

    Optional<StoreContract> findByVersion(String version);

    boolean existsByVersion(String version);

    List<StoreContract> findAllByOrderByIdDesc();
}
