package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.AppointmentResponse;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.OperationLog;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.OperationLogRepository;
import com.petgrooming.pet_system.repository.UserRepository;
import com.petgrooming.pet_system.utils.PiiMasker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

// 操作紀錄服務：提供各業務 Service/Controller 呼叫的統一記錄方法，並負責每日清除逾期紀錄
@Slf4j
@Service
@RequiredArgsConstructor
public class OperationLogService {

    private final OperationLogRepository operationLogRepository;
    private final UserRepository userRepository;

    private static final int RETENTION_DAYS = 60;

    // ── 已有完整 User 物件時使用（例如後台 Controller 已經查過 getLoginUser）───
    /** 操作紀錄頁的「代客預約」篩選，也是代客預約紀錄的動作代碼。 */
    public static final String STAFF_BOOK = "STAFF_BOOK";

    private static final DateTimeFormatter BOOKING_DATE = DateTimeFormatter.ofPattern("yyyy/MM/dd（E）", Locale.TAIWAN);
    private static final DateTimeFormatter BOOKING_TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final int DETAIL_MAX = 500;
    private static final int TARGET_MAX = 255;

    /** 員工替會員建立預約：記下會員、毛孩、日期時段、項目與預約狀態。channel 例如「網頁版」「手機版」。 */
    public void logStaffBooking(User staff, AppointmentResponse res, String memberName, String channel) {
        StringBuilder detail = new StringBuilder("代客建立・會員：").append(memberName)
                .append("・毛孩：").append(res.getPetName());
        if (res.getDate() != null) {
            detail.append("・").append(res.getDate().format(BOOKING_DATE));
        }
        if (res.getStartTime() != null) {
            detail.append(" ").append(res.getStartTime().format(BOOKING_TIME));
            if (res.getEndTime() != null) {
                detail.append("–").append(res.getEndTime().format(BOOKING_TIME));
            }
        }
        if (res.getSelectedItems() != null && !res.getSelectedItems().isEmpty()) {
            detail.append("・項目：").append(res.getSelectedItems().stream()
                    .map(GroomingItem::getName).collect(Collectors.joining("、")));
        }
        if (res.getStatusLabel() != null) {
            detail.append("・").append(res.getStatusLabel());
        }
        detail.append("（").append(channel).append("）");
        String text = detail.length() > DETAIL_MAX ? detail.substring(0, DETAIL_MAX - 1) + "…" : detail.toString();
        log(staff, "APPOINTMENT", STAFF_BOOK, "預約 " + res.getAppointmentCode(), text);
    }

    /** 超過欄位長度時資料庫會拒絕整筆，操作就沒有留下紀錄，所以先截短。 */
    private static String limit(String text, int max) {
        return text == null || text.length() <= max ? text : text.substring(0, max - 1) + "…";
    }

    public void log(User actor, String category, String action, String targetDesc, String detail) {
        try {
            OperationLog entry = OperationLog.builder()
                    .actorUsername(actor != null ? actor.getUsername() : "system")
                    .actorName(actor != null ? actor.getName() : "系統")
                    .actorRole(actor != null && actor.getRole() != null ? actor.getRole().name() : null)
                    .category(category)
                    .action(action)
                    .targetDesc(limit(PiiMasker.mask(targetDesc), TARGET_MAX))
                    .detail(limit(PiiMasker.mask(detail), DETAIL_MAX))
                    .createdAt(LocalDateTime.now())
                    .build();
            operationLogRepository.save(entry);
        } catch (Exception e) {
            // 記錄失敗不應該影響主要業務流程，僅印出警告
            log.warn("寫入操作紀錄失敗：category={}, action={}, 原因={}", category, action, e.getMessage());
        }
    }

    // ── 只有 username（例如 REST API Controller 從 JWT 拿到的字串）時使用，
    //    內部自動查出姓名／角色，呼叫端不用自己多查一次 User ─────────────────
    public void logByUsername(String username, String category, String action, String targetDesc, String detail) {
        User actor = username != null ? userRepository.findByUsername(username).orElse(null) : null;
        log(actor, category, action, targetDesc, detail);
    }

    // ── 後台查詢 ──────────────────────────────────────────────────────
    public List<OperationLog> getAll() {
        return operationLogRepository.findAllByOrderByCreatedAtDesc();
    }

    public List<OperationLog> getByCategory(String category) {
        return operationLogRepository.findByCategoryOrderByCreatedAtDesc(category);
    }

    /** 後台操作紀錄頁：一頁 pageSize 筆，page 從 0 算起；category 空白表示全部。 */
    public Page<OperationLog> getPage(String category, int page, int pageSize) {
        PageRequest req = PageRequest.of(Math.max(page, 0), pageSize);
        if (STAFF_BOOK.equals(category)) {
            return operationLogRepository.findStaffBookings(req);
        }
        return (category == null || category.isBlank())
                ? operationLogRepository.findAllByOrderByCreatedAtDescIdDesc(req)
                : operationLogRepository.findByCategoryOrderByCreatedAtDescIdDesc(category, req);
    }

    // ── 每日凌晨 3 點自動清除超過 60 天的舊紀錄 ─────────────────────────
    @Transactional
    @Scheduled(cron = "0 0 3 * * *")
    public void cleanupOldLogs() {
        LocalDateTime cutoff = LocalDateTime.now().minusDays(RETENTION_DAYS);
        operationLogRepository.deleteByCreatedAtBefore(cutoff);
        log.info("已清除 {} 天前的操作紀錄（早於 {}）", RETENTION_DAYS, cutoff);
    }
}
