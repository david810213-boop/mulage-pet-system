package com.petgrooming.pet_system.repository;

import com.petgrooming.pet_system.model.PetGroomingNote;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface PetGroomingNoteRepository extends JpaRepository<PetGroomingNote, Long> {

    // 查詢某隻寵物的所有美容備註歷史，最新的排前面，供店家查詢客製化美容參考
    List<PetGroomingNote> findByPetIdOrderByServiceDateDescCreatedAtDesc(Long petId);

    /** 最近幾筆美容備註（筆數由 Pageable 指定），一併帶出填寫的員工。 */
    @Query("SELECT n FROM PetGroomingNote n JOIN FETCH n.staff WHERE n.pet.id = :petId "
            + "ORDER BY n.serviceDate DESC, n.createdAt DESC")
    List<PetGroomingNote> findRecentWithStaff(@Param("petId") Long petId, Pageable pageable);

    List<PetGroomingNote> findByAppointmentId(Long appointmentId);

    List<PetGroomingNote> findByAppointmentIdIn(Collection<Long> appointmentIds);
}
