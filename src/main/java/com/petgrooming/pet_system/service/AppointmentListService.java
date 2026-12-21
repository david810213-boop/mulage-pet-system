package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.AppointmentAdminResponse;
import com.petgrooming.pet_system.dto.AppointmentResponse;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 預約列表頁的篩選與統計（網頁版預約列表、員工手機版預約頁）。
 * 員工看的列表一律在資料庫依條件與筆數查詢，不撈全部歷史再在記憶體篩選：
 * 預約會一直累積（每筆還帶簽名圖片），全部載入會越開越慢，資料量大到一定程度整頁 500。
 */
@Service
@RequiredArgsConstructor
public class AppointmentListService {

    private static final Comparator<AppointmentAdminResponse> BY_DATE_TIME =
            Comparator.comparing(AppointmentAdminResponse::getDate)
                    .thenComparing(AppointmentAdminResponse::getStartTime);
    private static final Sort LATEST_FIRST = Sort.by(Sort.Direction.DESC, "date", "startTime");
    private static final Sort EARLIEST_FIRST = Sort.by(Sort.Direction.ASC, "date", "startTime");
    /** 網頁版每頁筆數。 */
    public static final int STAFF_PAGE_SIZE = 50;
    /** 手機版各分頁最多列出的筆數，避免一次渲染太多卡片。 */
    private static final int MOBILE_KEYWORD_LIMIT = 100;
    private static final int MOBILE_LIST_LIMIT = 150;
    private static final int MOBILE_CANCELLED_LIMIT = 50;
    private static final int MOBILE_PAST_DAYS = 60;
    private static final LocalDate LATEST = LocalDate.of(2999, 12, 31);
    private final AppointmentQueryService appointmentQueryService;
    private final AppointmentRepository appointmentRepository;
    private final DashboardService dashboardService;

    /** 網頁版預約列表的篩選條件；空白代表不限。付款狀態 PAID＝已付款，其他值＝未付款。 */
    public record Filter(LocalDate dateFrom, LocalDate dateTo, String status, String paidStatus, String keyword) {

        boolean matches(LocalDate date, AppointmentStatus appointmentStatus, boolean paid,
                        String code, Long id, String ownerName, String petName) {
            return (dateFrom == null || !date.isBefore(dateFrom))
                    && (dateTo == null || !date.isAfter(dateTo))
                    && (isBlank(status) || appointmentStatus.name().equals(status))
                    && (isBlank(paidStatus) || paidStatus.equals("PAID") == paid)
                    && (isBlank(keyword) || matchesKeyword(keyword.trim().toLowerCase(), code, id, ownerName, petName));
        }
    }

    /**
     * 網頁版預約列表頂部的統計卡片：一律以「今天」為基準計算，不受篩選條件影響。
     * 今日營收與首頁相同，是當日已付款的實收金額（預約＋現場單），見 {@link DashboardService#todayRevenue}。
     */
    public record StaffSummary(long todayCount, long completedCount, int todayRevenue, long pendingCount) {
    }

    /** page 從 1 起算。 */
    public record StaffList(List<AppointmentAdminResponse> appointments, StaffSummary summary,
                            int page, int totalPages, long totalCount) {
    }

    /**
     * 店家後台看完整資訊（含內部備註、確認狀態），依條件分頁。
     * 畫面依日期分組：今天起由近到遠在前、過去的由近到遠在後，同一天依時間早到晚。
     */
    public StaffList forStaff(Filter filter, int page, LocalDate today) {
        int pageIndex = Math.max(page, 1) - 1;
        String keyword = isBlank(filter.keyword()) ? null : filter.keyword().trim();
        Boolean paid = isBlank(filter.paidStatus()) ? null : Boolean.valueOf("PAID".equals(filter.paidStatus()));
        Page<Long> ids = appointmentRepository.findIdsForAdminByDay(filter.dateFrom(), filter.dateTo(),
                parseStatus(filter.status()), paid, likePattern(keyword), keywordId(keyword), today,
                PageRequest.of(pageIndex, STAFF_PAGE_SIZE));
        // 統計卡片一律以今天為準，不受篩選影響
        List<AppointmentAdminResponse> todays = appointmentQueryService.getForAdminBetween(today, today);
        StaffSummary summary = new StaffSummary(
                todays.stream().filter(a -> !a.isCancelled()).count(),
                todays.stream().filter(a -> !a.isCancelled() && a.getStatus() == AppointmentStatus.COMPLETED).count(),
                dashboardService.todayRevenue(today),
                appointmentRepository.countByStatus(AppointmentStatus.PENDING_CONFIRM));
        return new StaffList(appointmentQueryService.getForAdminByIds(ids.getContent()), summary,
                pageIndex + 1, Math.max(ids.getTotalPages(), 1), ids.getTotalElements());
    }

    /** 會員自己的預約，排序同店家版（今天起由近到遠在前，過去的在後）。 */
    public List<AppointmentResponse> forCustomer(String username, Filter filter, LocalDate today) {
        return appointmentQueryService.getMyAppointments(username).stream()
                .filter(a -> filter.matches(a.getDate(), a.getStatus(), a.isPaid(),
                        a.getAppointmentCode(), a.getId(), a.getOwnerName(), a.getPetName()))
                .sorted(byDay(today, AppointmentResponse::getDate, AppointmentResponse::getStartTime))
                .toList();
    }

    /** 列表上每天的筆數（日期標題用），依清單順序。 */
    public static <T> Map<LocalDate, Long> countPerDay(List<T> list, Function<T, LocalDate> date) {
        return list.stream().collect(Collectors.groupingBy(date, LinkedHashMap::new, Collectors.counting()));
    }

    /** 今天起的日期由近到遠排前面，過去的日期由近到遠排後面；同一天依開始時間早到晚。 */
    static <T> Comparator<T> byDay(LocalDate today, Function<T, LocalDate> date, Function<T, LocalTime> start) {
        Comparator<T> upcomingFirst = Comparator.comparing(a -> date.apply(a).isBefore(today));
        Comparator<T> nearestDay = (a, b) -> {
            LocalDate da = date.apply(a);
            LocalDate db = date.apply(b);
            return da.isBefore(today) ? db.compareTo(da) : da.compareTo(db);
        };
        return upcomingFirst.thenComparing(nearestDay)
                .thenComparing(start, Comparator.nullsLast(Comparator.naturalOrder()));
    }

    /**
     * 員工手機版預約頁。
     *
     * @param picked     要列出的預約（已排序）
     * @param dayCounts  日期列：今天起 7 天，每天的預約數（不含已取消）
     */
    public record MobileList(List<AppointmentAdminResponse> picked, Map<LocalDate, Long> dayCounts,
                             long pendingCount, long servingCount) {
    }

    /**
     * 挑選順序：關鍵字（搜尋全部預約，新到舊最多 100 筆）優先，其次是指定日期（含已取消），
     * 最後才看分頁 f：upcoming 近期（預設）/ pending 待確認 / serving 服務中 / past 過去 60 天 / cancelled 已取消。
     */
    public MobileList forMobile(String f, LocalDate date, String keyword, LocalDate today) {
        String kw = keyword == null ? "" : keyword.trim();
        List<AppointmentAdminResponse> picked;
        if (!kw.isEmpty()) {
            picked = byIds(appointmentRepository.findIdsForAdmin(null, null, null, null, likePattern(kw), keywordId(kw),
                    PageRequest.of(0, MOBILE_KEYWORD_LIMIT, LATEST_FIRST)).getContent());
        } else if (date != null) {
            picked = appointmentQueryService.getForAdminBetween(date, date).stream().sorted(BY_DATE_TIME).toList();
        } else {
            picked = switch (f) {
                case "pending" -> appointmentQueryService.getPendingConfirmForAdminFrom(today).stream()
                        .sorted(BY_DATE_TIME).toList();
                case "serving" -> byIds(appointmentRepository.findIdsForAdmin(null, null, AppointmentStatus.IN_PROGRESS,
                        null, null, null, PageRequest.of(0, MOBILE_LIST_LIMIT, EARLIEST_FIRST)).getContent());
                case "past" -> byIds(appointmentRepository.findIdsByDateBetweenAndStatusNot(
                        today.minusDays(MOBILE_PAST_DAYS), today.minusDays(1), AppointmentStatus.CANCELLED,
                        PageRequest.of(0, MOBILE_LIST_LIMIT, LATEST_FIRST)));
                case "cancelled" -> byIds(appointmentRepository.findIdsForAdmin(null, null, AppointmentStatus.CANCELLED,
                        null, null, null, PageRequest.of(0, MOBILE_CANCELLED_LIMIT, LATEST_FIRST)).getContent());
                default -> byIds(appointmentRepository.findIdsByDateBetweenAndStatusNot(
                        today, LATEST, AppointmentStatus.CANCELLED, PageRequest.of(0, MOBILE_LIST_LIMIT, EARLIEST_FIRST)));
            };
        }

        Map<LocalDate, Long> dayCounts = new LinkedHashMap<>();
        for (int i = 0; i < 7; i++) {
            dayCounts.put(today.plusDays(i), 0L);
        }
        for (Object[] row : appointmentRepository.countPerDayBetween(today, today.plusDays(6), AppointmentStatus.CANCELLED)) {
            dayCounts.put((LocalDate) row[0], ((Number) row[1]).longValue());
        }
        return new MobileList(picked, dayCounts,
                appointmentRepository.countByStatusAndDateGreaterThanEqual(AppointmentStatus.PENDING_CONFIRM, today),
                appointmentRepository.countByStatus(AppointmentStatus.IN_PROGRESS));
    }

    private List<AppointmentAdminResponse> byIds(List<Long> ids) {
        return appointmentQueryService.getForAdminByIds(ids);
    }

    private static AppointmentStatus parseStatus(String status) {
        if (isBlank(status)) {
            return null;
        }
        try {
            return AppointmentStatus.valueOf(status.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** 比對毛孩名字、飼主名字用的 LIKE 條件（不分大小寫）；沒有關鍵字是 null。 */
    private static String likePattern(String keyword) {
        if (keyword == null) {
            return null;
        }
        String escaped = keyword.toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }

    /** 關鍵字是預約編號（AP012）或純數字時的預約 id，其他是 null。 */
    private static Long keywordId(String keyword) {
        if (keyword == null) {
            return null;
        }
        String digits = keyword.toUpperCase(Locale.ROOT).startsWith("AP") ? keyword.substring(2) : keyword;
        if (digits.isEmpty() || digits.length() > 18 || !digits.chars().allMatch(Character::isDigit)) {
            return null;
        }
        return Long.parseLong(digits);
    }

    /** 關鍵字（已轉小寫）比對預約編號、預約 ID（完全相同）、飼主名字、毛孩名字。 */
    private static boolean matchesKeyword(String kw, String code, Long id, String ownerName, String petName) {
        return (code != null && code.toLowerCase().contains(kw))
                || String.valueOf(id).equals(kw)
                || (ownerName != null && ownerName.toLowerCase().contains(kw))
                || (petName != null && petName.toLowerCase().contains(kw));
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
