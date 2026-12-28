package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.config.StoreRules;
import com.petgrooming.pet_system.dto.DepositRequest;
import com.petgrooming.pet_system.dto.CreateTopUpRequest;
import com.petgrooming.pet_system.dto.TopUpRequestResponse;
import com.petgrooming.pet_system.enums.NotificationType;
import com.petgrooming.pet_system.enums.TopUpStatus;
import com.petgrooming.pet_system.exception.ErrorCode;
import com.petgrooming.pet_system.exception.WalletException;
import com.petgrooming.pet_system.model.TopUpRequest;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.TopUpRequestRepository;
import com.petgrooming.pet_system.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 線上儲值僅限轉帳。
 *
 * 流程：
 *   顧客 submit()  → 建立 PENDING 申請（餘額不動）
 *   店家 confirm() → 呼叫既有 WalletService.deposit() 真正加值 + 升卡 + 贈點
 *   店家 reject()  → 標記駁回，餘額仍不動
 *
 * 重點：加值邏輯完全複用 WalletService.deposit()，
 * 這樣「儲值贈點、會員卡升級」等既有規則不會有第二套實作導致行為分歧。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TopUpService {

    private final TopUpRequestRepository topUpRepository;
    private final UserRepository userRepository;
    private final WalletService walletService;
    private final MemberTierService memberTierService; // 最低儲值金額
    private final IdempotencyService idempotencyService;
    private final LineNotifier lineNotifier;

    // ── 顧客送出轉帳儲值申請 ────────────────────────────────────────────────
    @Transactional
    public TopUpRequestResponse submit(String username, CreateTopUpRequest req) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new WalletException(ErrorCode.NOT_FOUND, "找不到使用者"));
        int minTopUp = memberTierService.minTopUp();
        if (req.getAmount() == null || req.getAmount() < minTopUp) {
            throw new WalletException(String.format("單筆儲值最低 $%,d", minTopUp));
        }
        // 每筆申請都會發 LINE 通知店員，不限制的話可以把本月訊息額度用完
        if (topUpRepository.countByUserIdAndStatus(user.getId(), TopUpStatus.PENDING) >= StoreRules.MAX_PENDING_TOP_UPS) {
            throw new WalletException("您還有 " + StoreRules.MAX_PENDING_TOP_UPS + " 筆儲值申請等待店家確認，請等確認後再送出");
        }
        idempotencyService.claim("TOPUP_REQUEST", req.getIdempotencyKey());

        TopUpRequest topUp = TopUpRequest.builder()
                .user(user)
                .amount(req.getAmount())
                .lastFiveDigits(req.getLastFiveDigits())
                .remitNote(req.getRemitNote())
                .status(TopUpStatus.PENDING)
                .build();

        TopUpRequest saved = topUpRepository.save(topUp);
        log.info("顧客 {} 送出轉帳儲值申請 #{}，金額 {}", username, saved.getId(), req.getAmount());
        lineNotifier.toStaff(NotificationType.STAFF_TOP_UP_SUBMITTED, String.format(
                "【儲值申請待審核】%s%n金額：$%d%n匯款後五碼：%s",
                user.getName(), saved.getAmount(),
                saved.getLastFiveDigits() == null || saved.getLastFiveDigits().isBlank()
                        ? "未填寫" : saved.getLastFiveDigits()));
        return TopUpRequestResponse.from(saved);
    }

    // ── 顧客查自己的申請紀錄 ────────────────────────────────────────────────
    public List<TopUpRequestResponse> myRequests(String username) {
        return topUpRepository.findByUserUsernameOrderByCreatedAtDesc(username)
                .stream().map(TopUpRequestResponse::from).toList();
    }

    // ── 店家：待核帳清單 ────────────────────────────────────────────────────
    public List<TopUpRequestResponse> pending() {
        return topUpRepository.findByStatusOrderByCreatedAtAsc(TopUpStatus.PENDING)
                .stream().map(TopUpRequestResponse::from).toList();
    }

    /** 鎖住這筆申請並讀回最新狀態，連點或兩位員工同時處理時依序執行，避免重複入帳。 */
    private TopUpStatus lockStatus(Long id) {
        return topUpRepository.lockStatusById(id)
                .map(TopUpStatus::valueOf)
                .orElseThrow(() -> new WalletException(ErrorCode.NOT_FOUND, "找不到此儲值申請"));
    }

    // ── 店家：確認入帳 ──────────────────────────────────────────────────────
    @Transactional
    public TopUpRequestResponse confirm(Long id, String reviewerName) {
        TopUpStatus status = lockStatus(id);
        TopUpRequest topUp = topUpRepository.findById(id)
                .orElseThrow(() -> new WalletException(ErrorCode.NOT_FOUND, "找不到此儲值申請"));

        if (status != TopUpStatus.PENDING) {
            throw new WalletException("此申請已處理過，狀態：" + status.getLabel());
        }

        // 真正加值：複用既有錢包儲值邏輯（含贈點 / 升卡）
        DepositRequest deposit = new DepositRequest();
        deposit.setAmount(topUp.getAmount());
        deposit.setNote("轉帳儲值入帳 $" + topUp.getAmount()
                + (topUp.getLastFiveDigits() != null ? "（後五碼 " + topUp.getLastFiveDigits() + "）" : ""));
        walletService.deposit(topUp.getUser().getUsername(), deposit);

        topUp.setStatus(TopUpStatus.CONFIRMED);
        topUp.setReviewedAt(LocalDateTime.now());
        topUp.setReviewedBy(reviewerName);
        topUpRepository.save(topUp);

        log.info("儲值申請 #{} 已由 {} 確認入帳", id, reviewerName);
        return TopUpRequestResponse.from(topUp);
    }

    // ── 店家：駁回 ──────────────────────────────────────────────────────────
    @Transactional
    public TopUpRequestResponse reject(Long id, String reviewerName, String reason) {
        TopUpStatus status = lockStatus(id);
        TopUpRequest topUp = topUpRepository.findById(id)
                .orElseThrow(() -> new WalletException(ErrorCode.NOT_FOUND, "找不到此儲值申請"));

        if (status != TopUpStatus.PENDING) {
            throw new WalletException("此申請已處理過，狀態：" + status.getLabel());
        }

        topUp.setStatus(TopUpStatus.REJECTED);
        topUp.setReviewedAt(LocalDateTime.now());
        topUp.setReviewedBy(reviewerName);
        topUp.setRejectReason(reason);
        topUpRepository.save(topUp);

        log.info("儲值申請 #{} 已由 {} 駁回，原因：{}", id, reviewerName, reason);
        return TopUpRequestResponse.from(topUp);
    }

    // ── 店家：手動記錄一筆已入帳的儲值（現場收現金／匯款，不走 LIFF 申請流程）─
    // 供 WalletMvcController / CustomerWalletAdminController「幫顧客儲值」共用：
    // 錢包餘額已經由 WalletService.deposit() 加值完成，這裡只是「補登」一筆
    // 狀態直接是 CONFIRMED 的申請紀錄，讓財務報表「本月儲值金額」統計得到。
    @Transactional
    public void recordManualTopup(User user, int amount, String reviewedBy, String note) {
        TopUpRequest topUp = TopUpRequest.builder()
                .user(user)
                .amount(amount)
                .remitNote(note != null && !note.isBlank() ? note : "店家現場收款儲值")
                .status(TopUpStatus.CONFIRMED)
                .reviewedAt(LocalDateTime.now())
                .reviewedBy(reviewedBy)
                .build();
        topUpRepository.save(topUp);
    }
}
