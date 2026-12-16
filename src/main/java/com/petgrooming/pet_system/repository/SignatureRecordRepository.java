package com.petgrooming.pet_system.repository;

import com.petgrooming.pet_system.model.SignatureRecord;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.List;

/** 刻意不繼承 JpaRepository：只開放新增與查詢，刪除只有會員匿名化能用。 */
public interface SignatureRecordRepository extends Repository<SignatureRecord, Long> {

    SignatureRecord save(SignatureRecord signatureRecord);

    List<SignatureRecord> findByOrderTypeAndOrderIdOrderByIdAsc(String orderType, Long orderId);

    Page<SignatureRecord> findAllByOrderByIdDesc(Pageable pageable);

    @Query(value = """
            select a.id from appointments a
            where a.contract_signature_image is not null and a.contract_agreed_at is not null
              and not exists (select 1 from signature_records r
                              where r.kind = 'CONTRACT' and r.order_type = 'APPOINTMENT' and r.order_id = a.id)
            """, nativeQuery = true)
    List<Long> findAppointmentIdsMissingContract();

    @Query(value = """
            select a.id from appointments a
            where a.final_check_signature_image is not null and a.final_check_at is not null
              and not exists (select 1 from signature_records r
                              where r.kind = 'FINAL_CHECK' and r.order_type = 'APPOINTMENT' and r.order_id = a.id)
            """, nativeQuery = true)
    List<Long> findAppointmentIdsMissingFinalCheck();

    @Query(value = """
            select o.id from walk_in_orders o
            where o.final_check_signature_image is not null and o.final_check_at is not null
              and not exists (select 1 from signature_records r
                              where r.kind = 'FINAL_CHECK' and r.order_type = 'WALK_IN' and r.order_id = o.id)
            """, nativeQuery = true)
    List<Long> findWalkInIdsMissingFinalCheck();

    /** 匯入帳號的資料過戶給正式會員時，簽名跟著改歸屬；證據內容不變。 */
    @Modifying
    @Query(value = "update signature_records set member_id = :toId where member_id = :fromId", nativeQuery = true)
    int reassignMember(@Param("fromId") Long fromId, @Param("toId") Long toId);

    @Modifying
    @Query(value = "delete from signature_records where member_id = :memberId", nativeQuery = true)
    int deleteByMemberId(@Param("memberId") Long memberId);
}
