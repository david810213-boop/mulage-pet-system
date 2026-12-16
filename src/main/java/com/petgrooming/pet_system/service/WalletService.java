package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.config.StoreRules;
import com.petgrooming.pet_system.dto.DepositRequest;
import com.petgrooming.pet_system.dto.WalletResponse;
import com.petgrooming.pet_system.dto.WalletTransactionResponse;
import com.petgrooming.pet_system.enums.MemberCardTier;
import com.petgrooming.pet_system.enums.WalletTransactionType;
import com.petgrooming.pet_system.exception.ErrorCode;
import com.petgrooming.pet_system.exception.WalletException;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.model.Wallet;
import com.petgrooming.pet_system.model.WalletTransaction;
import com.petgrooming.pet_system.repository.WalletRepository;
import com.petgrooming.pet_system.repository.WalletTransactionRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class WalletService {

    private final WalletRepository walletRepository;
    private final WalletTransactionRepository txRepository;
    private final UserService userService;
    private final EntityManager entityManager;
    private final IdempotencyService idempotencyService;

    // ── 查詢錢包 ────────────────────────────────────────────────────────────
    public WalletResponse getWallet(String username) {
        Wallet wallet = getOrCreateWallet(username);
        return WalletResponse.from(wallet);
    }

    /** 一次查好多位會員的錢包（key 為會員帳號）；還沒有錢包的以餘額 0、無會員卡顯示，不在清單頁建立資料。 */
    @Transactional(readOnly = true)
    public Map<String, WalletResponse> getWallets(Collection<User> members) {
        Map<String, WalletResponse> wallets = new HashMap<>();
        for (User member : members) {
            wallets.put(member.getUsername(), WalletResponse.from(Wallet.builder().build()));
        }
        if (!members.isEmpty()) {
            walletRepository.findByUserIds(members.stream().map(User::getId).toList())
                    .forEach(w -> wallets.put(w.getUser().getUsername(), WalletResponse.from(w)));
        }
        return wallets;
    }

    // ── 查詢異動紀錄 ────────────────────────────────────────────────────────
    public List<WalletTransactionResponse> getTransactions(String username) {
        Wallet wallet = getOrCreateWallet(username);
        return txRepository.findByWalletIdOrderByCreatedAtDesc(wallet.getId())
                .stream().map(WalletTransactionResponse::from).toList();
    }

    // ── 儲值（店家操作）────────────────────────────────────────────────────
    // 由店家後台幫顧客儲值，顧客自己不能直接操作（避免繞過實體金流）。
    // 店家人工儲值不限金額（2026-12-02 店家決定，例如補匯入差額）；未滿 5,000 時 fromAmount 是 NONE，
    // 不會改會員等級、也不送村民贈點。顧客 LINE 儲值申請仍在 TopUpService 檢查最低 5,000。
    @Transactional
    public WalletResponse deposit(String username, DepositRequest req) {
        int amount = req.getAmount() != null ? req.getAmount() : 0;
        if (amount <= 0) {
            throw new WalletException("儲值金額要大於 0");
        }
        idempotencyService.claim("DEPOSIT", req.getIdempotencyKey());
        Wallet wallet = lockWallet(username);

        // 1. 加入儲值金額
        wallet.setBalance(wallet.getBalance() + amount);

        // 2. 記錄儲值交易
        recordTransaction(wallet, WalletTransactionType.DEPOSIT, amount,
                req.getNote() != null ? req.getNote() : "儲值 $" + amount);

        // 3. 村民優惠方案：單筆儲值落在村民級距（5,000～7,999）時贈點；
        //    普卡以上的會員卡還在有效期內就不送，店家認定已有折扣不再重複優惠
        MemberCardTier newTier = MemberCardTier.fromAmount(amount);
        if (newTier == MemberCardTier.VILLAGE && !hasActiveDiscountCard(wallet)) {
            wallet.setBalance(wallet.getBalance() + StoreRules.VILLAGE_DEPOSIT_BONUS);
            recordTransaction(wallet, WalletTransactionType.DEPOSIT_BONUS, StoreRules.VILLAGE_DEPOSIT_BONUS,
                    "村民優惠方案贈點 $" + StoreRules.VILLAGE_DEPOSIT_BONUS);
            log.info("使用者 {} 單筆儲值村民方案，贈送 {} 元", username, StoreRules.VILLAGE_DEPOSIT_BONUS);
        }

        // 4. 依本次單筆儲值金額更新會員卡等級與有效期限
        applyTierRule(wallet, newTier);

        walletRepository.save(wallet);
        return WalletResponse.from(wallet);
    }

    // ── 消費扣款（結帳時由 PaymentService 呼叫）──────────────────────────
    // 以悲觀鎖鎖住錢包列，杜絕並發超扣（餘額存於 Wallet.balance 欄位）。
    @Transactional
    public void deduct(String username, int amount, Long appointmentId) {
        deduct(username, amount, appointmentId, "預約 #" + appointmentId + " 消費扣款");
    }

    // 現場開單結帳也走這裡扣款，但沒有 appointmentId，改用自訂備註文字
    // （例如「現場單 #5 消費扣款」），避免顯示成看起來像 bug 的「預約 #null」。
    @Transactional
    public void deduct(String username, int amount, Long appointmentId, String note) {
        Wallet wallet = lockWallet(username);

        if (wallet.getBalance() < amount) {
            throw new WalletException("儲值金餘額不足，目前餘額：$" + wallet.getBalance());
        }
        wallet.setBalance(wallet.getBalance() - amount);

        WalletTransaction tx = WalletTransaction.builder()
                .wallet(wallet)
                .type(WalletTransactionType.DEDUCT)
                .amount(-amount)
                .balanceAfter(wallet.getBalance())
                .note(note)
                .appointmentId(appointmentId)
                .build();
        txRepository.save(tx);
        walletRepository.save(wallet);
    }

    /**
     * 儲值金＋其他付款：扣光目前餘額，回傳扣掉的金額，差額由呼叫端用其他付款方式收。
     * 餘額足夠付全額時不走這條路，請改用儲值金付款（才有會員折扣）。
     */
    @Transactional
    public int deductRemainingBalance(String username, int due, Long appointmentId, String note) {
        Wallet wallet = lockWallet(username);
        int balance = wallet.getBalance();
        if (balance <= 0) {
            throw new WalletException("這位會員沒有儲值金餘額可以使用");
        }
        if (balance >= due) {
            throw new WalletException("儲值金餘額足夠支付全額，請直接選「儲值金」付款");
        }
        deduct(username, balance, appointmentId, note);
        return balance;
    }

    // ── 退款補回儲值金（僅限原本用儲值金付款的訂單退款時呼叫）──────────────
    @Transactional
    public void refund(String username, int amount, Long appointmentId, String note) {
        Wallet wallet = lockWallet(username);

        wallet.setBalance(wallet.getBalance() + amount);

        WalletTransaction tx = WalletTransaction.builder()
                .wallet(wallet)
                .type(WalletTransactionType.REFUND)
                .amount(amount)
                .balanceAfter(wallet.getBalance())
                .note(note)
                .appointmentId(appointmentId)
                .build();
        txRepository.save(tx);
        walletRepository.save(wallet);
    }

    /**
     * 管理員手動加扣儲值金（更正錯帳、補登漏記的儲值等）。正數加、負數扣，必須附原因，
     * 記成一筆「店家調整」異動，不影響會員卡等級；扣款不能扣到負數。
     */
    @Transactional
    public WalletResponse adjustBalance(String username, int amount, String reason) {
        if (amount == 0) {
            throw new WalletException("調整金額不能是 0");
        }
        if (reason == null || reason.isBlank()) {
            throw new WalletException("請填寫調整原因");
        }
        Wallet wallet = lockWallet(username);
        int after = wallet.getBalance() + amount;
        if (after < 0) {
            throw new WalletException("扣除後餘額會變成負數，目前餘額：$" + wallet.getBalance());
        }
        wallet.setBalance(after);
        recordTransaction(wallet, WalletTransactionType.ADJUST, amount, "店家調整：" + reason.trim());
        walletRepository.save(wallet);
        log.info("[錢包] 會員 {} 店家調整 {}{}，調整後餘額 {}，原因：{}",
                username, amount > 0 ? "+" : "", amount, after, reason.trim());
        return WalletResponse.from(wallet);
    }

    /**
     * 管理員直接修改會員卡等級與期限（更正匯入錯誤、店家特別處理）。不動餘額。
     * 村民優惠方案沒有期限，到期日一律清空；改成「無」時起算日與到期日都清空。
     */
    @Transactional
    public WalletResponse updateCard(String username, MemberCardTier tier, LocalDate activatedAt,
                                     LocalDate expiresAt) {
        if (tier == null) {
            throw new WalletException("請選擇會員卡等級");
        }
        Wallet wallet = lockWallet(username);
        if (tier == MemberCardTier.NONE) {
            activatedAt = null;
            expiresAt = null;
        } else if (tier == MemberCardTier.VILLAGE) {
            expiresAt = null;
        } else {
            if (expiresAt == null) {
                throw new WalletException("請填寫到期日（村民優惠方案以外的會員卡都有期限）");
            }
            if (activatedAt != null && expiresAt.isBefore(activatedAt)) {
                throw new WalletException("到期日不能早於起算日");
            }
        }
        wallet.setCardTier(tier);
        wallet.setCardActivatedAt(activatedAt);
        wallet.setCardExpiresAt(expiresAt);
        walletRepository.save(wallet);
        return WalletResponse.from(wallet);
    }

    /**
     * 取得錢包並加悲觀寫鎖，鎖持有到本交易 commit，讓同一錢包的儲值／扣款／退款依序執行。
     * 錢包可能已在本交易被讀取過（例如結帳時先讀取會員等級計算折扣）。
     *
     * 做法：先 flush 本交易尚未寫入的修改、把快取中的舊實體移除，再以 SELECT ... FOR UPDATE 讀取。
     * 鎖定讀取永遠讀最新已提交資料（含本交易自己的寫入），也不會拿到快取中的舊值。
     * 不可改用 refresh：實體已持有鎖時 Hibernate 會改發一般查詢，在 MySQL 可重複讀隔離層級下
     * 只讀到交易開始時的快照；也不可只用鎖定查詢：實體已在快取中時 Hibernate 會回傳舊值。
     * 時段名額、零售庫存同一套做法，見 docs/adr/0002-pessimistic-locking.md。
     */
    private Wallet lockWallet(String username) {
        Wallet cached = getOrCreateWallet(username);
        Long userId = cached.getUser().getId();
        entityManager.flush();
        entityManager.detach(cached);
        return walletRepository.lockByUserId(userId)
                .orElseThrow(() -> new WalletException(ErrorCode.NOT_FOUND, "找不到錢包"));
    }

    // ── 取得或建立錢包（加 @Transactional 防止並發重複建立）──────────────
    @Transactional
    public Wallet getOrCreateWallet(String username) {
        User user = userService.getUserEntityByUsername(username);
        return walletRepository.findByUserId(user.getId())
                .orElseGet(() -> {
                    // 再查一次，避免並發時重複 insert（double-checked）
                    return walletRepository.findByUserId(user.getId())
                            .orElseGet(() -> {
                                Wallet newWallet = Wallet.builder().user(user).build();
                                return walletRepository.save(newWallet);
                            });
                });
    }

    // ── 私有：會員卡等級規則─────────────────
    // 規則：
    //   ① 單筆未滿 5,000（NONE）：不影響等級與期限。
    //   ② 目前沒有卡、或卡已過期：等級直接改成本次單筆金額對應的等級（可能比以前低），
    //      有效期限從今天重新算一年。
    //   ③ 卡還有效、本次等級 ≥ 目前等級：升級（或同級續卡），有效期限從今天重新算一年。
    //   ④ 卡還有效、本次等級 < 目前等級：等級與期限都不變（不會因為小額儲值被降級，
    //      也不會用小額儲值延長高等級的期限）。
    // 例：2026-09-30 儲值 15,000 → 金卡 9 折，到 2027-09-29
    //     2026-10-30 再儲 5,000 → 維持金卡 9 折，期限仍是 2027-09-29（④），不另贈 200 元
    //     2026-10-30 改儲 50,000 → 升 VIP 85 折，期限重算到 2027-10-29（③）
    //   ⑤ 村民優惠方案沒有折扣，所以「沒有期限」（到期日留空）；
    //      到期日是「起算日＋1 年－1 天」（9/30 儲值 → 隔年 9/29）。
    private static boolean hasActiveDiscountCard(Wallet wallet) {
        return wallet.isCardActive() && wallet.getCardTier().ordinal() > MemberCardTier.VILLAGE.ordinal();
    }

    private void applyTierRule(Wallet wallet, MemberCardTier newTier) {
        if (newTier == MemberCardTier.NONE) return;

        MemberCardTier oldTier = wallet.getCardTier();
        boolean active = wallet.isCardActive();
        if (active && newTier.ordinal() < oldTier.ordinal()) {
            log.info("使用者 {} 本次儲值等級 {} 低於目前有效等級 {}，等級與期限不變",
                    wallet.getUser().getUsername(), newTier.getLabel(), oldTier.getLabel());
            return;
        }

        LocalDate today = LocalDate.now();
        wallet.setCardTier(newTier);
        wallet.setCardActivatedAt(today);
        wallet.setCardExpiresAt(newTier == MemberCardTier.VILLAGE ? null : cardExpiryFrom(today));
        log.info("使用者 {} 會員卡：{} → {}（{}），到期日：{}", wallet.getUser().getUsername(),
                oldTier.getLabel(), newTier.getLabel(), active ? "有效期內" : "新開卡／過期重辦",
                wallet.getCardExpiresAt());
    }

    // 2026-09-30 → 2027-09-29（起算日＋1 年－1 天；閏年 2/29 起算會落在隔年 2/27）
    public static LocalDate cardExpiryFrom(LocalDate start) {
        return start.plusYears(1).minusDays(1);
    }

    // ── 私有：記錄交易（帶餘額快照）────────────────────────────────────
    private void recordTransaction(Wallet wallet, WalletTransactionType type, int amount, String note) {
        WalletTransaction tx = WalletTransaction.builder()
                .wallet(wallet)
                .type(type)
                .amount(amount)
                .balanceAfter(wallet.getBalance())
                .note(note)
                .build();
        txRepository.save(tx);
    }
}
