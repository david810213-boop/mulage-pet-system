package com.petgrooming.pet_system.repository;

import com.petgrooming.pet_system.model.Wallet;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface WalletRepository extends JpaRepository<Wallet, Long> {
    Optional<Wallet> findByUserId(Long userId);

    @Query("select w from Wallet w join fetch w.user where w.user.id in :userIds")
    List<Wallet> findByUserIds(@Param("userIds") Collection<Long> userIds);

    // 加鎖讀取（SELECT ... FOR UPDATE）。呼叫端須先移除快取中的同一實體，見 WalletService.lockWallet
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from Wallet w where w.user.id = :userId")
    Optional<Wallet> lockByUserId(@Param("userId") Long userId);

    /** 全店錢包餘額合計（店家尚未提供服務的預收款）。 */
    /** 有儲值餘額的會員，預收款餘額報表用。 */
    @Query("select w.user.id as userId, w.user.username as username, w.user.name as name, "
            + "cast(w.balance as long) as amount from Wallet w where w.balance > 0")
    List<MemberAmount> findPositiveBalances();

    @Query("select coalesce(sum(w.balance), 0) from Wallet w")
    long sumBalance();

    long countByCardTier(String cardTier);
}
