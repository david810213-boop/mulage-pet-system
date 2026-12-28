package com.petgrooming.pet_system.repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.query.Param;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.DepositRefundStatus;
import com.petgrooming.pet_system.model.Appointment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

@Repository
public interface AppointmentRepository extends JpaRepository<Appointment, Long> {

    // 查某使用者的所有預約
    List<Appointment> findByUserUsername(String username);

    // 手動綁定既有匯入資料——過戶這個會員名下所有預約
    List<Appointment> findByUserId(Long userId);

    // 查某天的所有預約（用來計算已佔用時段）
    List<Appointment> findByDate(LocalDate date);

    // 查某天已結帳的預約（績效日報下拉選單用）
    List<Appointment> findByDateAndPaidTrue(LocalDate date);

    // 查未付款的預約（結帳用）
    List<Appointment> findByUserUsernameAndPaidFalse(String username);

    // 確認時段是否已被預約（避免重疊）
    /** 這位會員被標記為未到的預約。 */
    List<Appointment> findByUserIdAndNoShowTrue(Long userId);

    boolean existsByUserIdAndNoShowTrue(Long userId);

    long countByUserIdAndNoShowTrue(Long userId);

    boolean existsByDateAndStartTimeLessThanAndEndTimeGreaterThan(
        LocalDate date, LocalTime endTime, LocalTime startTime
    );

    // 查某天尚未發送過提醒、且已確認的預約（排程用）
    List<Appointment> findByDateAndReminderSentFalseAndStatus(
        LocalDate date, AppointmentStatus status
    );

    // 查某會員名下、某寵物名稱的所有已結帳預約（用來回溯上次洗澡日期）
    // 注意：Appointment 沒有直接關聯 Pet 實體（只存 petName 快照），
    // 沿用既有的「(會員, 寵物名) 配對識別同一隻寵物」慣例。
    List<Appointment> findByUserIdAndPetNameAndPaidTrue(Long userId, String petName);

    // 同一隻毛孩是否已經有一筆還沒完成的「初次・現場評估」預約
    List<Appointment> findByUserIdAndPetNameAndFirstVisitAssessmentTrueAndPaidFalse(Long userId, String petName);

    List<Appointment> findByUserIdAndPetNameAndDepositLargeFirstVisitTrueAndPaidFalse(Long userId, String petName);

    // 用 JOIN FETCH 把 user、selectedItems 併進同一條查詢（避免 N+1）。selectedItems 是多對多，
    // JOIN 之後同一筆預約在 SQL 結果會重複出現，Hibernate 6 以後會自動合併回一筆，不要加 DISTINCT：
    // SQL 的 DISTINCT 會讓 MySQL 把整列（含簽名圖片的 LONGTEXT 欄位）放進暫存表比對，
    // 歷史預約一多就超過暫存表上限，整頁 500（The table '/tmp/#sql…' is full）。
    @Query(
            "SELECT a FROM Appointment a " +
            "LEFT JOIN FETCH a.user " +
            "LEFT JOIN FETCH a.selectedItems " +
            "ORDER BY a.id DESC")
    List<Appointment> findAllWithUserAndItems();

    // 後台只需要一部分預約時（某段日期、待確認、單筆），不要撈全部歷史再在記憶體篩選；
    // 跟 findAllWithUserAndItems() 一樣 JOIN FETCH 使用者與選擇項目，一條 SQL 查完。
    @Query(
            "SELECT a FROM Appointment a " +
            "LEFT JOIN FETCH a.user " +
            "LEFT JOIN FETCH a.selectedItems " +
            "WHERE a.date BETWEEN :from AND :to " +
            "ORDER BY a.id DESC")
    List<Appointment> findWithUserAndItemsByDateBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query(
            "SELECT a FROM Appointment a " +
            "LEFT JOIN FETCH a.user " +
            "LEFT JOIN FETCH a.selectedItems " +
            "WHERE a.status = :status AND a.date >= :from " +
            "ORDER BY a.id DESC")
    List<Appointment> findWithUserAndItemsByStatusFrom(@Param("status") AppointmentStatus status,
                                                       @Param("from") LocalDate from);

    @Query(
            "SELECT a FROM Appointment a " +
            "LEFT JOIN FETCH a.user " +
            "LEFT JOIN FETCH a.selectedItems " +
            "WHERE a.id = :id")
    Optional<Appointment> findWithUserAndItemsById(@Param("id") Long id);

    @Query(
            "SELECT a FROM Appointment a " +
            "LEFT JOIN FETCH a.user " +
            "LEFT JOIN FETCH a.selectedItems " +
            "WHERE a.id IN :ids")
    List<Appointment> findWithUserAndItemsByIdIn(@Param("ids") Collection<Long> ids);

    String ADMIN_FILTER =
            "WHERE (:from IS NULL OR a.date >= :from) AND (:to IS NULL OR a.date <= :to) " +
            "AND (:status IS NULL OR a.status = :status) AND (:paid IS NULL OR a.paid = :paid) " +
            "AND (:kw IS NULL OR LOWER(a.petName) LIKE :kw OR LOWER(u.name) LIKE :kw OR a.id = :kwId)";

    // 預約列表分頁：先在資料庫依條件查出這一頁的預約 id（不帶 JOIN FETCH，資料庫才能只取這一頁），
    // 再用 findWithUserAndItemsByIdIn 帶出內容。條件是 null 就不限；排序由 Pageable 指定。
    // kw 是已轉小寫、前後加 % 的關鍵字，比對毛孩名字與飼主名字；kwId 是關鍵字當成預約編號解析出的 id。
    @Query(
            value = "SELECT a.id FROM Appointment a JOIN a.user u " + ADMIN_FILTER,
            countQuery = "SELECT COUNT(a) FROM Appointment a JOIN a.user u " + ADMIN_FILTER)
    Page<Long> findIdsForAdmin(@Param("from") LocalDate from, @Param("to") LocalDate to,
                               @Param("status") AppointmentStatus status, @Param("paid") Boolean paid,
                               @Param("kw") String keyword, @Param("kwId") Long keywordId, Pageable pageable);

    // 網頁版預約列表：條件同 findIdsForAdmin，依日期分組顯示，所以排序寫在查詢裡（Pageable 不能帶排序）：
    // 今天起由近到遠排在前面，過去的接在後面由近到遠；同一天依開始時間早到晚。
    @Query(
            value = "SELECT a.id FROM Appointment a JOIN a.user u " + ADMIN_FILTER
                    + " ORDER BY CASE WHEN a.date >= :today THEN 0 ELSE 1 END, "
                    + "CASE WHEN a.date >= :today THEN a.date END ASC, a.date DESC, a.startTime ASC, a.id ASC",
            countQuery = "SELECT COUNT(a) FROM Appointment a JOIN a.user u " + ADMIN_FILTER)
    Page<Long> findIdsForAdminByDay(@Param("from") LocalDate from, @Param("to") LocalDate to,
                                    @Param("status") AppointmentStatus status, @Param("paid") Boolean paid,
                                    @Param("kw") String keyword, @Param("kwId") Long keywordId,
                                    @Param("today") LocalDate today, Pageable pageable);

    /** 日期區間內、狀態不是 excluded 的預約 id；排序與筆數由 Pageable 指定。 */
    @Query("SELECT a.id FROM Appointment a WHERE a.date BETWEEN :from AND :to AND a.status <> :excluded")
    List<Long> findIdsByDateBetweenAndStatusNot(@Param("from") LocalDate from, @Param("to") LocalDate to,
                                                @Param("excluded") AppointmentStatus excluded, Pageable pageable);

    /** 日期區間內每天的預約數（不含 excluded 狀態），每列是 [日期, 筆數]。 */
    @Query("SELECT a.date, COUNT(a) FROM Appointment a WHERE a.date BETWEEN :from AND :to AND a.status <> :excluded "
            + "GROUP BY a.date")
    List<Object[]> countPerDayBetween(@Param("from") LocalDate from, @Param("to") LocalDate to,
                                      @Param("excluded") AppointmentStatus excluded);

    long countByStatus(AppointmentStatus status);

    long countByStatusAndDateGreaterThanEqual(AppointmentStatus status, LocalDate date);

    /** 每個時段未取消的預約數：[日期, 開始時間, 筆數]。 */
    @Query("select a.date, a.startTime, count(a) from Appointment a where a.status <> :cancelled group by a.date, a.startTime")
    List<Object[]> countActiveBySlot(@Param("cancelled") AppointmentStatus cancelled);

    // 加鎖讀取（SELECT ... FOR UPDATE）：同一筆的結帳／確認收款／退款依序執行。
    // 只讀回判斷用的欄位：鎖定讀取一定讀到最新已提交的值，不受快取中的舊實體與交易快照影響（見 docs/adr/0008）。
    @Query(value = "select paid from appointments where id = :id for update", nativeQuery = true)
    Optional<Boolean> lockPaidById(@Param("id") Long id);

    // ── 預約訂金 ─────────────────────────────────────────────────────
    // 同一會員同一天的有效預約（訂金以這一組為單位計算）
    List<Appointment> findByUserIdAndDateAndStatusNotOrderByIdAsc(Long userId, LocalDate date, AppointmentStatus status);

    // 同上，但以 SELECT ... FOR UPDATE 讀取：要改寫份額時用，讀到其他交易剛提交的預約（見 docs/adr/0009）
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Appointment a WHERE a.user.id = :userId AND a.date = :date AND a.status <> :status ORDER BY a.id")
    List<Appointment> lockByUserIdAndDateAndStatusNot(@Param("userId") Long userId, @Param("date") LocalDate date,
                                                      @Param("status") AppointmentStatus status);

    // 待付訂金清單、逾期掃描（JOIN FETCH 使用者，避免逐筆查詢）
    @Query("SELECT a FROM Appointment a JOIN FETCH a.user WHERE a.status = :status ORDER BY a.date, a.startTime")
    List<Appointment> findWithUserByStatus(@Param("status") AppointmentStatus status);

    @Query("SELECT a FROM Appointment a JOIN FETCH a.user "
            + "WHERE a.depositRefundStatus = :status ORDER BY a.id")
    List<Appointment> findWithUserByDepositRefundStatus(@Param("status") DepositRefundStatus status);

    /** 取消時沒收的訂金或臨時取消扣的儲值金，以取消時間算進營收。 */
    @Query("""
            select a from Appointment a
            where a.status = com.petgrooming.pet_system.enums.AppointmentStatus.CANCELLED
              and a.cancelledAt >= :from and a.cancelledAt < :to
              and (a.depositForfeitedAmount > 0 or a.lateCancelCharge > 0)
            """)
    List<Appointment> findCancellationIncomeBetween(
            @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** 洗劑配方歷史：這位會員所有填過配方的預約。 */
    @Query("select a from Appointment a where a.user.username = :username "
            + "and a.shampooFormula is not null and a.shampooFormula <> '' order by a.date desc, a.id desc")
    List<Appointment> findWithShampooFormulaByUsername(@Param("username") String username);

    /** 各會員還保留著、尚未折抵或退還的訂金，算法同 {@link Appointment#depositCredit()}。 */
    @Query("""
            select a.user.id as userId, a.user.username as username, a.user.name as name,
                   sum(a.depositPaid - a.depositApplied - a.depositRefundAmount - a.depositForfeitedAmount) as amount
            from Appointment a
            where a.depositPaid - a.depositApplied - a.depositRefundAmount - a.depositForfeitedAmount > 0
            group by a.user.id, a.user.username, a.user.name
            """)
    List<MemberAmount> sumDepositCreditByMember();

    /** 各會員已取消、店家還沒退的訂金。 */
    @Query("""
            select a.user.id as userId, a.user.username as username, a.user.name as name,
                   sum(a.depositRefundAmount) as amount
            from Appointment a
            where a.depositRefundStatus = com.petgrooming.pet_system.enums.DepositRefundStatus.PENDING
            group by a.user.id, a.user.username, a.user.name
            """)
    List<MemberAmount> sumPendingRefundByMember();

    /** 員工 KPI：代客預約的一筆。只取需要的欄位，不載入存簽名圖片的 LONGTEXT。 */
    interface StaffBooking {
        Long getAppointmentId();

        Long getStaffId();

        LocalDateTime getBookedAt();

        LocalDate getBookingDate();

        LocalTime getBookingTime();

        String getMemberName();

        String getPetName();

        AppointmentStatus getStatus();

        Boolean getPaid();
    }

    @Query("""
            select a.id as appointmentId, a.bookedByStaff.id as staffId, a.bookedAt as bookedAt,
                   a.date as bookingDate, a.startTime as bookingTime,
                   u.name as memberName, a.petName as petName, a.status as status, a.paid as paid
            from Appointment a join a.user u
            where a.bookedByStaff is not null and a.bookedAt >= :start and a.bookedAt < :end
            order by a.bookedAt desc, a.id desc
            """)
    List<StaffBooking> findStaffBookings(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);
}
