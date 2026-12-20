package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.FinancialPeriodReport;
import com.petgrooming.pet_system.dto.FinancialReportResponse;
import com.petgrooming.pet_system.enums.TopUpStatus;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.AppointmentItem;
import com.petgrooming.pet_system.model.TopUpRequest;
import com.petgrooming.pet_system.model.Transaction;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.model.WalkInOrderItem;
import com.petgrooming.pet_system.repository.AppointmentItemRepository;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.RetailProductRepository;
import com.petgrooming.pet_system.repository.SupplyUsageRecordRepository;
import com.petgrooming.pet_system.repository.TopUpRequestRepository;
import com.petgrooming.pet_system.repository.TransactionRepository;
import com.petgrooming.pet_system.enums.PaymentMethod;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import com.petgrooming.pet_system.repository.WalletRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;

/**
 * 財務報表（ADMIN）：當日與當月的業績、儲值、零售營收與成本、折扣統計、交易明細。
 */
@Service
@RequiredArgsConstructor
public class FinancialReportService {

    private final TransactionRepository transactionRepository;
    private final AppointmentItemRepository appointmentItemRepository;
    private final WalkInOrderRepository walkInOrderRepository;
    private final TopUpRequestRepository topUpRequestRepository;
    private final RetailProductRepository retailProductRepository;
    private final SupplyUsageRecordRepository supplyUsageRecordRepository;
    private final AppointmentRepository appointmentRepository;
    private final WalletRepository walletRepository;

    private static final String CANCELLATION = "取消扣款";
    private static final String RETAIL_RETURN = "零售退貨";
    /** 取消收入查詢的起點：涵蓋系統上線前後的所有紀錄。 */
    private static final LocalDateTime ALL_TIME = LocalDateTime.of(2020, 1, 1, 0, 0);

    /**
     * 當日與當月的業績、儲值、零售營收與成本。
     * 業績只算已結帳的預約與現場單（匯款待對帳不算）；儲值是預收款，另列不計入業績。
     */
    @Transactional(readOnly = true)
    public FinancialReportResponse getFinancialReport() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime todayStart = now.toLocalDate().atStartOfDay();
        LocalDateTime monthStart = now.toLocalDate().withDayOfMonth(1).atStartOfDay();
        List<PaidOrder> orders = paidOrders(retailUnitCosts());
        List<TopUpRequest> topUps = topUpRequestRepository.findByStatusOrderByCreatedAtAsc(TopUpStatus.CONFIRMED);
        int monthRetailCost = sumSince(orders, monthStart, PaidOrder::retailCost);
        int monthSupplyCost = supplyUsageRecordRepository.findByUsedAtBetween(monthStart, now).stream()
                .mapToInt(u -> u.getUnitCostSnapshot() * u.getQuantity())
                .sum();
        int monthRevenue = sumSince(orders, monthStart, PaidOrder::amount);

        FinancialReportResponse report = new FinancialReportResponse();
        report.setGeneratedAt(now);
        report.setTodayRevenueTotal(sumSince(orders, todayStart, PaidOrder::amount));
        report.setTodayRevenueWallet(sumSince(orders, todayStart, PaidOrder::walletAmount));
        report.setTodayRevenueNonWallet(sumSince(orders, todayStart, PaidOrder::nonWalletAmount));
        report.setTodayOrderCount(sumSince(orders, todayStart, o -> o.countsAsOrder() ? 1 : 0));
        report.setTodayCancellationIncome(sumSince(orders, todayStart, o -> o.isCancellation() ? o.amount() : 0));
        report.setTodayTopupCollected(topUpsSince(topUps, todayStart));
        report.setTodayRetailRevenue(sumSince(orders, todayStart, PaidOrder::retailRevenue));
        report.setMonthRevenueTotal(monthRevenue);
        report.setMonthRevenueWallet(sumSince(orders, monthStart, PaidOrder::walletAmount));
        report.setMonthRevenueNonWallet(sumSince(orders, monthStart, PaidOrder::nonWalletAmount));
        report.setMonthOrderCount(sumSince(orders, monthStart, o -> o.countsAsOrder() ? 1 : 0));
        report.setMonthCancellationIncome(sumSince(orders, monthStart, o -> o.isCancellation() ? o.amount() : 0));
        report.setMonthTopupCollected(topUpsSince(topUps, monthStart));
        report.setMonthRetailRevenue(sumSince(orders, monthStart, PaidOrder::retailRevenue));
        report.setMonthRetailCostEstimate(monthRetailCost);
        report.setMonthSupplyCost(monthSupplyCost);
        report.setMonthTotalCost(monthRetailCost + monthSupplyCost);
        report.setMonthEstimatedProfit(monthRevenue - monthRetailCost - monthSupplyCost);
        report.setTodayDiscounts(discountSummary(orders, todayStart));
        report.setMonthDiscounts(discountSummary(orders, monthStart));
        report.setDetails(orders.stream()
                .sorted(Comparator.comparing(PaidOrder::paidAt).reversed())
                .map(PaidOrder::toDetailLine)
                .toList());
        return report;
    }

    private static final ZoneId TAIPEI = ZoneId.of("Asia/Taipei");
    private static final DateTimeFormatter MD = DateTimeFormatter.ofPattern("M/d");
    private static final int DAILY_MAX_DAYS = 62;
    private static final int WALLET_FLOW_MONTHS = 6;

    /** 報表期間：起訖日（皆含）與畫面上的名稱。 */
    public record Period(String key, String label, LocalDate from, LocalDate to) {
    }

    /**
     * 依畫面上的期間按鈕算出起訖日：today、week（週一到今天）、month（1 號到今天，預設）、
     * lastMonth（上個月整月）、custom（自訂 from～to，缺一邊或顛倒時自動補正）。
     */
    public static Period resolvePeriod(String key, LocalDate from, LocalDate to, LocalDate today) {
        String k = key == null ? "month" : key;
        switch (k) {
            case "today":
                return new Period(k, "今天（" + today.format(MD) + "）", today, today);
            case "week": {
                LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                return new Period(k, "本週（" + monday.format(MD) + "–" + today.format(MD) + "）", monday, today);
            }
            case "lastMonth": {
                YearMonth last = YearMonth.from(today).minusMonths(1);
                return new Period(k, "上月（" + last.getMonthValue() + " 月）", last.atDay(1), last.atEndOfMonth());
            }
            case "custom": {
                LocalDate f = from != null ? from : (to != null ? to : today);
                LocalDate t = to != null ? to : today;
                if (t.isBefore(f)) {
                    LocalDate swap = f;
                    f = t;
                    t = swap;
                }
                return new Period(k, f.format(MD) + "–" + t.format(MD), f, t);
            }
            default: {
                LocalDate first = today.withDayOfMonth(1);
                return new Period("month", "本月（" + first.format(MD) + "–" + today.format(MD) + "）", first, today);
            }
        }
    }

    /** 財務報表頁：所選期間的業績、付款方式、走勢、儲值流向、成本與明細。 */
    @Transactional(readOnly = true)
    public FinancialPeriodReport getPeriodReport(Period period) {
        LocalDateTime start = period.from().atStartOfDay();
        LocalDateTime end = period.to().plusDays(1).atStartOfDay();
        List<PaidOrder> all = paidOrders(retailUnitCosts());
        List<PaidOrder> orders = all.stream()
                .filter(o -> !o.paidAt().isBefore(start) && o.paidAt().isBefore(end))
                .toList();
        List<TopUpRequest> topUps = topUpRequestRepository.findByStatusOrderByCreatedAtAsc(TopUpStatus.CONFIRMED);

        int revenue = orders.stream().mapToInt(PaidOrder::amount).sum();
        int cancellation = orders.stream().filter(PaidOrder::isCancellation).mapToInt(PaidOrder::amount).sum();
        int orderCount = (int) orders.stream().filter(PaidOrder::countsAsOrder).count();
        int retailCost = orders.stream().mapToInt(PaidOrder::retailCost).sum();
        int supplyCost = supplyUsageRecordRepository.findByUsedAtBetween(start, end).stream()
                .mapToInt(u -> u.getUnitCostSnapshot() * u.getQuantity())
                .sum();

        return FinancialPeriodReport.builder()
                .period(period.key())
                .periodLabel(period.label())
                .from(period.from())
                .to(period.to())
                .generatedAt(LocalDateTime.now())
                .revenueTotal(revenue)
                .revenueWallet(orders.stream().mapToInt(PaidOrder::walletAmount).sum())
                .revenueNonWallet(orders.stream().mapToInt(PaidOrder::nonWalletAmount).sum())
                .orderCount(orderCount)
                .averageTicket(orderCount == 0 ? 0 : Math.round((revenue - cancellation) / (float) orderCount))
                .topupCollected(topUpsBetween(topUps, start, end))
                .retailRevenue(orders.stream().mapToInt(PaidOrder::retailRevenue).sum())
                .cancellationIncome(cancellation)
                .tailRoundingTotal(orders.stream().mapToInt(PaidOrder::tailRounding).sum())
                .retailCostEstimate(retailCost)
                .supplyCost(supplyCost)
                .totalCost(retailCost + supplyCost)
                .estimatedProfit(revenue - retailCost - supplyCost)
                .outstandingWalletBalance(walletRepository.sumBalance())
                .seriesUnit(ChronoUnit.DAYS.between(period.from(), period.to()) < DAILY_MAX_DAYS ? "日" : "月")
                .series(series(orders, period))
                .paymentMethods(paymentMethodSlices(orders))
                .sources(slices(orders, PaidOrder::source))
                .walletFlows(walletFlows(all, topUps, period.to()))
                .discounts(discountSummary(orders, start))
                .details(orders.stream()
                        .sorted(Comparator.comparing(PaidOrder::paidAt).reversed())
                        .map(PaidOrder::toDetailLine)
                        .toList())
                .build();
    }

    // 兩個月內逐日（含公休日的 0），更長的期間改成逐月
    private static List<FinancialPeriodReport.SeriesPoint> series(List<PaidOrder> orders, Period period) {
        boolean daily = ChronoUnit.DAYS.between(period.from(), period.to()) < DAILY_MAX_DAYS;
        Map<String, int[]> buckets = new LinkedHashMap<>();
        if (daily) {
            for (LocalDate d = period.from(); !d.isAfter(period.to()); d = d.plusDays(1)) {
                buckets.put(d.format(MD), new int[2]);
            }
        } else {
            for (YearMonth m = YearMonth.from(period.from()); !m.isAfter(YearMonth.from(period.to())); m = m.plusMonths(1)) {
                buckets.put(m.getYear() + "/" + m.getMonthValue(), new int[2]);
            }
        }
        for (PaidOrder o : orders) {
            LocalDate d = o.paidAt().toLocalDate();
            String key = daily ? d.format(MD) : d.getYear() + "/" + d.getMonthValue();
            int[] b = buckets.get(key);
            if (b == null) continue;
            b[0] += o.walletAmount();
            b[1] += o.nonWalletAmount();
        }
        return buckets.entrySet().stream()
                .map(e -> new FinancialPeriodReport.SeriesPoint(e.getKey(), e.getValue()[0], e.getValue()[1]))
                .toList();
    }

    private static List<FinancialPeriodReport.Slice> slices(List<PaidOrder> orders,
                                                           java.util.function.Function<PaidOrder, String> key) {
        return orders.stream()
                .collect(Collectors.groupingBy(key, LinkedHashMap::new, Collectors.summingInt(PaidOrder::amount)))
                .entrySet().stream()
                .filter(e -> e.getValue() != 0)
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .map(e -> new FinancialPeriodReport.Slice(e.getKey(), e.getValue()))
                .toList();
    }

    // 儲值金＋其他付款的單拆開算：扣掉的儲值金歸「儲值金」，差額歸實際付款方式
    private static List<FinancialPeriodReport.Slice> paymentMethodSlices(List<PaidOrder> orders) {
        Map<String, Integer> sums = new LinkedHashMap<>();
        for (PaidOrder o : orders) {
            if (o.method() == null) {
                sums.merge("其他", o.amount(), Integer::sum);
                continue;
            }
            if (o.walletPortion() > 0) {
                sums.merge(PaymentMethod.WALLET.getDisplayName(), o.walletPortion(), Integer::sum);
            }
            sums.merge(o.method().getDisplayName(), o.amount() - o.walletPortion(), Integer::sum);
        }
        return sums.entrySet().stream()
                .filter(e -> e.getValue() != 0)
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .map(e -> new FinancialPeriodReport.Slice(e.getKey(), e.getValue()))
                .toList();
    }

    // 最近幾個月（到所選期間的月份為止）每月儲值收進多少、儲值金用掉多少；系統上線前的空月份不列
    private static List<FinancialPeriodReport.WalletFlow> walletFlows(List<PaidOrder> orders, List<TopUpRequest> topUps,
                                                                     LocalDate until) {
        YearMonth last = YearMonth.from(until);
        List<FinancialPeriodReport.WalletFlow> flows = new ArrayList<>();
        for (int i = WALLET_FLOW_MONTHS - 1; i >= 0; i--) {
            YearMonth m = last.minusMonths(i);
            LocalDateTime s = m.atDay(1).atStartOfDay();
            LocalDateTime e = m.plusMonths(1).atDay(1).atStartOfDay();
            int topup = topUpsBetween(topUps, s, e);
            int used = orders.stream().filter(o -> !o.paidAt().isBefore(s) && o.paidAt().isBefore(e))
                    .mapToInt(PaidOrder::walletAmount).sum();
            if (flows.isEmpty() && topup == 0 && used == 0) continue;
            flows.add(new FinancialPeriodReport.WalletFlow(m.getMonthValue() + " 月", topup, used));
        }
        return flows;
    }

    private static int topUpsBetween(List<TopUpRequest> topUps, LocalDateTime from, LocalDateTime to) {
        return topUps.stream()
                .filter(t -> t.getReviewedAt() != null && !t.getReviewedAt().isBefore(from) && t.getReviewedAt().isBefore(to))
                .mapToInt(TopUpRequest::getAmount)
                .sum();
    }

    /** 今天（台北時間），給控制器算期間用。 */
    public static LocalDate today() {
        return LocalDate.now(TAIPEI);
    }

    /**
     * 一筆已結帳的訂單（預約結帳或現場單）。
     * 零售營收以售價加總；零售成本用結帳時記下的進貨成本，功能上線前的舊單以商品目前進貨成本估算。
     */
    private record PaidOrder(String source, String code, LocalDateTime paidAt, PaymentMethod method,
                             int baseAmount, int amount, String handledBy, int retailRevenue, int retailCost,
                             int walletPortion, int tailRounding) {

        /** 尾數折讓之前的折後金額。折扣統計用它算折數，否則 9 折的單去尾數後會被算成 88、89 折。 */
        int discountedAmount() {
            return amount + tailRounding;
        }

        /** 折後低於帳面金額時，回傳折後占帳面的百分比（四捨五入到整數）；沒有折扣時回傳空值。 */
        Optional<Integer> discountPercent() {
            if (baseAmount <= 0 || discountedAmount() >= baseAmount) {
                return Optional.empty();
            }
            return Optional.of((int) Math.round(discountedAmount() * 100.0 / baseAmount));
        }

        boolean isCancellation() {
            return CANCELLATION.equals(source);
        }

        /** 筆數與客單價只算真正的結帳，不算取消扣款與零售退貨。 */
        boolean countsAsOrder() {
            return !isCancellation() && !RETAIL_RETURN.equals(source);
        }

        int walletAmount() {
            return method == PaymentMethod.WALLET ? amount : walletPortion;
        }

        int nonWalletAmount() {
            return amount - walletAmount();
        }

        String methodLabel() {
            if (method == null) {
                return "—";
            }
            return walletPortion > 0
                    ? "儲值金 $" + walletPortion + "＋" + method.getDisplayName()
                    : method.getDisplayName();
        }

        FinancialReportResponse.RevenueDetailLine toDetailLine() {
            return new FinancialReportResponse.RevenueDetailLine(source, code, paidAt,
                    methodLabel(), method == PaymentMethod.WALLET, amount, handledBy);
        }
    }

    private List<PaidOrder> paidOrders(Map<Long, Integer> retailUnitCosts) {
        List<Transaction> transactions = transactionRepository.findByPaidTrue().stream()
                .filter(t -> t.getPaymentTime() != null)
                .toList();
        Map<Long, List<AppointmentItem>> itemsByAppointment = appointmentItemRepository.findByAppointmentIdIn(
                        transactions.stream().filter(t -> t.getAppointment() != null)
                                .map(t -> t.getAppointment().getId()).toList())
                .stream()
                .collect(Collectors.groupingBy(item -> item.getAppointment().getId()));

        List<PaidOrder> orders = new ArrayList<>();
        for (Transaction t : transactions) {
            List<AppointmentItem> retailItems = t.getAppointment() == null ? List.of()
                    : itemsByAppointment.getOrDefault(t.getAppointment().getId(), List.of()).stream()
                            .filter(i -> i.getRetailProductId() != null).toList();
            orders.add(new PaidOrder("預約結帳",
                    t.getAppointment() != null ? String.format("AP%03d", t.getAppointment().getId()) : "—",
                    t.getPaymentTime(), t.getPaymentMethod(), t.getBaseAmount(), t.getFinalAmount(), t.getHandledBy(),
                    retailItems.stream().mapToInt(AppointmentItem::getPrice).sum(),
                    retailItems.stream().mapToInt(i -> unitCost(i.getRetailUnitCost(), i.getRetailProductId(), retailUnitCosts)).sum(),
                    t.getWalletPortion(), t.getTailRounding() != null ? t.getTailRounding() : 0));
            String code = t.getAppointment() != null ? String.format("AP%03d", t.getAppointment().getId()) : "—";
            retailItems.stream().filter(AppointmentItem::isReturned)
                    .collect(Collectors.groupingBy(i -> i.getReturnedAt() + "|" + i.getReturnRefundMethod() + "|" + i.getReturnedBy(),
                            LinkedHashMap::new, Collectors.toList()))
                    .forEach((key, items) -> orders.add(returnEntry(code, items.get(0).getReturnedAt(),
                            items.get(0).getReturnRefundMethod(), items.get(0).getReturnedBy(),
                            items.stream().mapToInt(AppointmentItem::getPrice).sum(),
                            items.stream().mapToInt(i -> unitCost(i.getRetailUnitCost(), i.getRetailProductId(),
                                    retailUnitCosts)).sum())));
        }
        for (WalkInOrder w : walkInOrderRepository.findAll()) {
            if (!w.isPaid() || w.getPaymentTime() == null) continue;
            List<WalkInOrderItem> retailItems = w.getItems().stream()
                    .filter(i -> i.getRetailProductId() != null).toList();
            orders.add(new PaidOrder("現場開單", "現場單#" + w.getId(), w.getPaymentTime(), w.getPaymentMethod(),
                    w.getTotalAmount(), w.getChargedAmount() != null ? w.getChargedAmount() : w.getTotalAmount(), w.getCreatedBy(),
                    retailItems.stream().mapToInt(WalkInOrderItem::getPrice).sum(),
                    retailItems.stream().mapToInt(i -> unitCost(i.getRetailUnitCost(), i.getRetailProductId(), retailUnitCosts)).sum(),
                    w.getWalletPortion(), w.getTailRounding() != null ? w.getTailRounding() : 0));
            retailItems.stream().filter(WalkInOrderItem::isReturned)
                    .collect(Collectors.groupingBy(i -> i.getReturnedAt() + "|" + i.getReturnRefundMethod() + "|" + i.getReturnedBy(),
                            LinkedHashMap::new, Collectors.toList()))
                    .forEach((key, items) -> orders.add(returnEntry("現場單#" + w.getId(), items.get(0).getReturnedAt(),
                            items.get(0).getReturnRefundMethod(), items.get(0).getReturnedBy(),
                            items.stream().mapToInt(WalkInOrderItem::getPrice).sum(),
                            items.stream().mapToInt(i -> unitCost(i.getRetailUnitCost(), i.getRetailProductId(),
                                    retailUnitCosts)).sum())));
        }
        // 店家規定（2026-11-18）：沒收的訂金與臨時取消扣的儲值金算營業收入，以取消時間計
        for (Appointment a : appointmentRepository.findCancellationIncomeBetween(ALL_TIME, LocalDateTime.now())) {
            String code = String.format("AP%03d", a.getId());
            if (a.getDepositForfeitedAmount() > 0) {
                orders.add(new PaidOrder(CANCELLATION, code + " 訂金不退", a.getCancelledAt(),
                        PaymentMethod.WIRE_TRANSFER, a.getDepositForfeitedAmount(), a.getDepositForfeitedAmount(),
                        a.getCancelledBy(), 0, 0, 0, 0));
            }
            if (a.getLateCancelCharge() != null && a.getLateCancelCharge() > 0) {
                orders.add(new PaidOrder(CANCELLATION, code + " 臨時取消扣款", a.getCancelledAt(),
                        PaymentMethod.WALLET, a.getLateCancelCharge(), a.getLateCancelCharge(),
                        a.getCancelledBy(), 0, 0, 0, 0));
            }
        }
        return orders;
    }

    private Map<Long, Integer> retailUnitCosts() {
        Map<Long, Integer> costs = new HashMap<>();
        retailProductRepository.findAll().forEach(p -> costs.put(p.getId(), p.getUnitCost()));
        return costs;
    }

    // 結帳時記下的成本優先；功能上線前的舊單沒有，用商品目前的進貨成本估算
    private static int unitCost(Integer snapshot, Long retailProductId, Map<Long, Integer> unitCosts) {
        return snapshot != null ? snapshot : unitCosts.getOrDefault(retailProductId, 0);
    }

    // 單件退貨：退貨當天記一筆負數，營業額、零售營收與零售成本一起扣
    private static PaidOrder returnEntry(String code, LocalDateTime at, PaymentMethod method, String by,
                                         int amount, int cost) {
        return new PaidOrder(RETAIL_RETURN, code + " 零售退貨", at, method, -amount, -amount, by,
                -amount, -cost, 0, 0);
    }

    private static int sumSince(List<PaidOrder> orders, LocalDateTime from, ToIntFunction<PaidOrder> value) {
        return orders.stream().filter(o -> !o.paidAt().isBefore(from)).mapToInt(value).sum();
    }

    /**
     * 期間內有折扣的訂單（實收低於帳面），依折數分組，折扣少的排前面（例如 95折、9折、88折）。
     * 一張訂單只有部分項目打折時，折數是整張單的實收比例，可能出現 93折 這類非整數折扣。
     */
    private static List<FinancialReportResponse.DiscountSummary> discountSummary(List<PaidOrder> orders, LocalDateTime from) {
        Map<Integer, List<PaidOrder>> byPercent = orders.stream()
                .filter(o -> !o.paidAt().isBefore(from) && o.discountPercent().isPresent())
                .collect(Collectors.groupingBy(o -> o.discountPercent().get()));
        return byPercent.entrySet().stream()
                .sorted(Map.Entry.<Integer, List<PaidOrder>>comparingByKey().reversed())
                .map(e -> new FinancialReportResponse.DiscountSummary(
                        discountLabel(e.getKey()),
                        e.getKey(),
                        e.getValue().size(),
                        e.getValue().stream().mapToInt(o -> o.baseAmount() - o.discountedAmount()).sum()))
                .toList();
    }

    /** 90 → 「9折」、88 → 「88折」。 */
    static String discountLabel(int percent) {
        return (percent % 10 == 0 ? String.valueOf(percent / 10) : String.valueOf(percent)) + "折";
    }

    private static int topUpsSince(List<TopUpRequest> topUps, LocalDateTime from) {
        return topUps.stream()
                .filter(t -> t.getReviewedAt() != null && !t.getReviewedAt().isBefore(from))
                .mapToInt(TopUpRequest::getAmount)
                .sum();
    }
}
