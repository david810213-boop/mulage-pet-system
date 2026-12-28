package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.RetailReportView;
import com.petgrooming.pet_system.dto.StaffKpiReport;
import com.petgrooming.pet_system.dto.StaffKpiReport.BookingLine;
import com.petgrooming.pet_system.dto.StaffKpiReport.Bookings;
import com.petgrooming.pet_system.dto.StaffKpiReport.FirstVisitLine;
import com.petgrooming.pet_system.dto.StaffKpiReport.StaffRow;
import com.petgrooming.pet_system.dto.StaffKpiReport.Ticket;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.model.PerformanceRecord;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.AppointmentItemRepository;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.PerformanceRecordRepository;
import com.petgrooming.pet_system.repository.TransactionRepository;
import com.petgrooming.pet_system.repository.WalkInOrderItemRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 員工 KPI：代客預約、初體驗接待與客單價、零售銷售。統計口徑由店家決定，見 docs/adr/0026-staff-kpi.md。
 */
@Service
@RequiredArgsConstructor
public class StaffKpiService {

    static final String UNKNOWN_STAFF = "未記錄";
    static final String PAID = "已結帳";
    static final String OPEN = "未完成";
    static final String CANCELLED = "已取消";

    private final AppointmentRepository appointmentRepository;
    private final TransactionRepository transactionRepository;
    private final WalkInOrderRepository walkInOrderRepository;
    private final AppointmentItemRepository appointmentItemRepository;
    private final WalkInOrderItemRepository walkInOrderItemRepository;
    private final PerformanceRecordRepository performanceRecordRepository;
    private final RetailReportService retailReportService;
    private final UserService userService;

    /** 全部員工（管理員看），期間含頭尾。 */
    @Transactional(readOnly = true)
    public StaffKpiReport report(LocalDate from, LocalDate to) {
        Map<Long, String> names = staffNames();
        List<BookingLine> bookings = bookings(from, to, names);
        List<FirstVisitLine> firstVisits = firstVisits(from, to, names);
        Map<Long, RetailReportView.SellerRow> retail = retailReportService.report(from, to, null, null).sellers().stream()
                .filter(s -> s.sellerId() != null && s.sellerId() != RetailSalesService.NO_SELLER)
                .collect(Collectors.toMap(RetailReportView.SellerRow::sellerId, s -> s));

        // 沒有數字的現職員工也列出來，看得出是 0 而不是漏掉
        Set<Long> ids = new LinkedHashSet<>();
        userService.activeStaffEntities().forEach(u -> ids.add(u.getId()));
        bookings.forEach(b -> ids.add(b.staffId()));
        firstVisits.forEach(f -> ids.add(f.staffId()));
        ids.addAll(retail.keySet());

        List<StaffRow> rows = ids.stream()
                .map(id -> row(id, names, bookings, firstVisits, retail.get(id)))
                .sorted(Comparator.comparing((StaffRow r) -> r.staffId() == null).thenComparing(StaffRow::staffName))
                .toList();
        return new StaffKpiReport(from, to, rows, bookings, firstVisits);
    }

    /** 員工看自己的：只有自己的合計與明細。 */
    @Transactional(readOnly = true)
    public StaffKpiReport mine(User staff, LocalDate from, LocalDate to) {
        StaffKpiReport all = report(from, to);
        Long id = staff.getId();
        List<StaffRow> own = all.staff().stream().filter(r -> id.equals(r.staffId())).toList();
        return new StaffKpiReport(from, to,
                own.isEmpty() ? List.of(row(id, Map.of(id, displayName(staff)), List.of(), List.of(), null)) : own,
                all.bookings().stream().filter(b -> id.equals(b.staffId())).toList(),
                all.firstVisits().stream().filter(f -> id.equals(f.staffId())).toList());
    }

    private static StaffRow row(Long id, Map<Long, String> names, List<BookingLine> bookings,
                                List<FirstVisitLine> firstVisits, RetailReportView.SellerRow retail) {
        List<BookingLine> booked = bookings.stream().filter(b -> Objects.equals(id, b.staffId())).toList();
        List<FirstVisitLine> received = firstVisits.stream().filter(f -> Objects.equals(id, f.staffId())).toList();
        return new StaffRow(id, nameOf(id, names),
                new Bookings(count(booked, PAID), count(booked, OPEN), count(booked, CANCELLED)),
                ticket(received), ticket(ofType(received, PetType.DOG)), ticket(ofType(received, PetType.CAT)),
                retail == null ? 0 : retail.totals().quantity(), retail == null ? 0 : retail.totals().revenue());
    }

    private static int count(List<BookingLine> lines, String result) {
        return (int) lines.stream().filter(l -> result.equals(l.result())).count();
    }

    private static Ticket ticket(List<FirstVisitLine> lines) {
        return new Ticket(lines.size(), lines.stream().mapToInt(FirstVisitLine::serviceAmount).sum());
    }

    private static List<FirstVisitLine> ofType(List<FirstVisitLine> lines, PetType type) {
        return lines.stream().filter(l -> type.getDescription().equals(l.petType())).toList();
    }

    private List<BookingLine> bookings(LocalDate from, LocalDate to, Map<Long, String> names) {
        return appointmentRepository.findStaffBookings(from.atStartOfDay(), to.plusDays(1).atStartOfDay()).stream()
                .map(b -> new BookingLine(appointmentCode(b.getAppointmentId()), b.getStaffId(),
                        nameOf(b.getStaffId(), names), b.getBookedAt(), b.getBookingDate(), b.getBookingTime(), b.getMemberName(), b.getPetName(),
                        b.getStatus() == AppointmentStatus.CANCELLED ? CANCELLED
                                : Boolean.TRUE.equals(b.getPaid()) ? PAID : OPEN))
                .toList();
    }

    // 接待人是接進的人：預約是按「開始服務」的員工，現場單是開單的員工
    private List<FirstVisitLine> firstVisits(LocalDate from, LocalDate to, Map<Long, String> names) {
        LocalDateTime start = from.atStartOfDay();
        LocalDateTime end = to.plusDays(1).atStartOfDay();
        List<FirstVisitLine> lines = new ArrayList<>();

        List<TransactionRepository.FirstVisitSale> appointments = transactionRepository.findFirstVisitSales(start, end);
        List<Long> appointmentIds = appointments.stream().map(TransactionRepository.FirstVisitSale::getOrderId).toList();
        Map<Long, Integer> retail = appointmentIds.isEmpty() ? Map.of()
                : amounts(appointmentItemRepository.sumRetailByOrder(appointmentIds));
        Map<Long, Long> receivedBy = appointmentIds.isEmpty() ? Map.of() : receptionStaff(appointmentIds);
        for (TransactionRepository.FirstVisitSale s : appointments) {
            Long staffId = receivedBy.get(s.getOrderId());
            lines.add(new FirstVisitLine(appointmentCode(s.getOrderId()), staffId, nameOf(staffId, names), s.getPaidAt(),
                    s.getMemberName(), s.getPetName(), petTypeLabel(s.getPetType()),
                    s.getAmount() - retail.getOrDefault(s.getOrderId(), 0)));
        }

        Map<Long, WalkInOrderRepository.FirstVisitSale> orders = new LinkedHashMap<>();
        walkInOrderRepository.findFirstVisitSales(start, end).forEach(s -> orders.putIfAbsent(s.getOrderId(), s));
        Map<Long, Integer> orderRetail = orders.isEmpty() ? Map.of()
                : amounts(walkInOrderItemRepository.sumRetailByOrder(orders.keySet()));
        for (WalkInOrderRepository.FirstVisitSale s : orders.values()) {
            lines.add(new FirstVisitLine("現場單#" + s.getOrderId(), s.getStaffId(), nameOf(s.getStaffId(), names),
                    s.getPaidAt(), s.getMemberName(), s.getPetName(),
                    s.getPetType() == null ? PetType.OTHER.getDescription() : s.getPetType().getDescription(),
                    s.getAmount() - orderRetail.getOrDefault(s.getOrderId(), 0)));
        }
        lines.sort(Comparator.comparing(FirstVisitLine::paidAt).reversed());
        return lines;
    }

    private Map<Long, Long> receptionStaff(List<Long> appointmentIds) {
        Map<Long, Long> staff = new HashMap<>();
        for (PerformanceRecord r : performanceRecordRepository.findByAppointmentIdInAndCategory(appointmentIds,
                PerformanceCategory.CHECKIN)) {
            staff.putIfAbsent(r.getAppointmentId(), r.getStaff().getId());
        }
        return staff;
    }

    private static Map<Long, Integer> amounts(List<Object[]> rows) {
        return rows.stream().collect(Collectors.toMap(r -> (Long) r[0], r -> ((Number) r[1]).intValue()));
    }

    private Map<Long, String> staffNames() {
        List<User> staff = new ArrayList<>(userService.getAllStaffEntities());
        staff.addAll(userService.getAllAdminEntities());
        return staff.stream().collect(Collectors.toMap(User::getId, StaffKpiService::displayName));
    }

    private static String nameOf(Long id, Map<Long, String> names) {
        return id == null ? UNKNOWN_STAFF : names.getOrDefault(id, "員工 #" + id);
    }

    private static String displayName(User u) {
        return u.getName() == null || u.getName().isBlank() ? u.getUsername() : u.getName();
    }

    private static String appointmentCode(Long id) {
        return String.format("AP%03d", id);
    }

    private static String petTypeLabel(String petType) {
        for (PetType type : PetType.values()) {
            if (type.name().equalsIgnoreCase(petType)) {
                return type.getDescription();
            }
        }
        return PetType.OTHER.getDescription();
    }
}
