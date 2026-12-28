package com.petgrooming.pet_system.repository;

import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.model.WalkInOrder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface WalkInOrderRepository extends JpaRepository<WalkInOrder, Long> {

    // 所有現場單（新到舊）— 交易紀錄列表
    List<WalkInOrder> findAllByOrderByCreatedAtDesc();

    // 交易紀錄依開單日期篩選：from（含）～to（不含）
    List<WalkInOrder> findByCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtDesc(
            LocalDateTime from, LocalDateTime to);

    // 查某會員名下、某寵物名稱的所有已結帳現場單（現場開單有會員時，同樣列入回洗優惠歷史計算）
    List<WalkInOrder> findByMemberIdAndPetNameAndPaidTrue(Long memberId, String petName);

    /** 某會員某段時間內開的現場單（多貓優惠判斷同一天帶了幾位貓咪）。 */
    List<WalkInOrder> findByMemberIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(
            Long memberId, LocalDateTime from, LocalDateTime to);

    // 某會員的現場單
    List<WalkInOrder> findByMemberUsernameOrderByCreatedAtDesc(String username);

    // 手動綁定既有匯入資料——過戶這個會員名下所有現場單
    List<WalkInOrder> findByMemberId(Long memberId);

    // 首頁今日營收：只查付款時間在指定區間內的已付款現場單，不撈全部歷史
    List<WalkInOrder> findByPaidTrueAndPaymentTimeGreaterThanEqualAndPaymentTimeLessThan(LocalDateTime from, LocalDateTime to);

    // 加鎖讀取（SELECT ... FOR UPDATE）：同一筆的結帳／確認收款／退款依序執行。
    // 只讀回判斷用的欄位：鎖定讀取一定讀到最新已提交的值，不受快取中的舊實體與交易快照影響（見 docs/adr/0008）。
    @Query(value = "select paid from walk_in_orders where id = :id for update", nativeQuery = true)
    Optional<Boolean> lockPaidById(@Param("id") Long id);

    /** 洗劑配方歷史：這位會員所有填過配方的現場單。 */
    @Query("select o from WalkInOrder o where o.member.username = :username "
            + "and o.shampooFormula is not null and o.shampooFormula <> '' order by o.createdAt desc, o.id desc")
    List<WalkInOrder> findWithShampooFormulaByUsername(@Param("username") String username);

    /** 員工 KPI：一張初體驗的單。 */
    interface FirstVisitSale {
        Long getOrderId();

        LocalDateTime getPaidAt();

        String getMemberName();

        String getPetName();

        PetType getPetType();

        Integer getAmount();

        Long getStaffId();
    }

    /** 毛孩刪除後又用同名重建時，同一張單會出現多列，由呼叫端依單號合併。 */
    @Query("""
            select o.id as orderId, o.paymentTime as paidAt, m.name as memberName, o.petName as petName,
                   p.petType as petType, coalesce(o.chargedAmount, o.totalAmount) as amount,
                   o.createdByStaff.id as staffId
            from WalkInOrder o join o.member m left join Pet p on p.owner = m and p.name = o.petName
            where o.firstVisit = true and o.paid = true and o.paymentTime >= :from and o.paymentTime < :to
            """)
    List<FirstVisitSale> findFirstVisitSales(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);
}
