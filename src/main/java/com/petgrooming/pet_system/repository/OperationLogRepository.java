package com.petgrooming.pet_system.repository;

import com.petgrooming.pet_system.model.OperationLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Modifying;

import java.time.LocalDateTime;
import java.util.List;

public interface OperationLogRepository extends JpaRepository<OperationLog, Long> {

    // 後台查詢用：依時間新到舊
    List<OperationLog> findAllByOrderByCreatedAtDesc();

    List<OperationLog> findByCategoryOrderByCreatedAtDesc(String category);

    // 後台操作紀錄頁分頁用
    Page<OperationLog> findAllByOrderByCreatedAtDescIdDesc(Pageable pageable);

    Page<OperationLog> findByCategoryOrderByCreatedAtDescIdDesc(String category, Pageable pageable);

    // 代客預約：新的紀錄是 STAFF_BOOK；之前記成 BOOK、備註以「代客建立」開頭的也算
    @Query(value = """
        select l from OperationLog l
        where l.action = 'STAFF_BOOK' or (l.action = 'BOOK' and l.detail like '代客建立%')
        order by l.createdAt desc, l.id desc
    """, countQuery = """
        select count(l) from OperationLog l
        where l.action = 'STAFF_BOOK' or (l.action = 'BOOK' and l.detail like '代客建立%')
    """)
    Page<OperationLog> findStaffBookings(Pageable pageable);

    List<OperationLog> findByActorUsernameOrderByCreatedAtDesc(String actorUsername);

    List<OperationLog> findByCreatedAtBetweenOrderByCreatedAtDesc(LocalDateTime start, LocalDateTime end);

    // 排程清除用：刪除超過保留期限（60 天）的舊紀錄
    void deleteByCreatedAtBefore(LocalDateTime cutoff);

    /** 這位會員自己的操作：帳號與姓名改成匿名代號；操作對象可能就是本人姓名，一併取代。 */
    @Modifying
    @Query("update OperationLog o set o.actorUsername = :newUsername, o.actorName = :newName, o.detail = null, "
            + "o.targetDesc = replace(o.targetDesc, :oldName, :newName) where o.actorUsername = :oldUsername")
    int renameActor(@Param("oldUsername") String oldUsername, @Param("oldName") String oldName,
                    @Param("newUsername") String newUsername, @Param("newName") String newName);

    /** 操作對象描述裡的會員帳號改成匿名代號，補充說明可能含備註、姓名，一併清掉。 */
    @Modifying
    @Query("update OperationLog o set o.targetDesc = replace(o.targetDesc, :oldUsername, :newUsername), o.detail = null "
            + "where locate(:oldUsername, o.targetDesc) > 0")
    int renameTarget(@Param("oldUsername") String oldUsername, @Param("newUsername") String newUsername);
}
