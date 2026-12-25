package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.RetailReportView;
import com.petgrooming.pet_system.dto.RetailReportView.Line;
import com.petgrooming.pet_system.dto.RetailReportView.Totals;
import com.petgrooming.pet_system.enums.RetailSaleSource;
import com.petgrooming.pet_system.model.AppointmentItem;
import com.petgrooming.pet_system.model.RetailProduct;
import com.petgrooming.pet_system.model.Transaction;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.model.WalkInOrderItem;
import com.petgrooming.pet_system.repository.AppointmentItemRepository;
import com.petgrooming.pet_system.repository.RetailProductRepository;
import com.petgrooming.pet_system.repository.TransactionRepository;
import com.petgrooming.pet_system.repository.WalkInOrderItemRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 零售報表與銷售獎金計算，規則見 docs/adr/0016-retail-sales-bonus.md：
 * 會員第一次買某商品（以會員＋商品判定，功能上線前的已結帳紀錄也算買過），銷售美容師拿毛利的 20%；
 * 無人推薦時這 20% 改進團體獎金池；再次購買、散客購買，依結帳當時的比例提撥到團體獎金池；功能上線前結帳的單不計獎金；退貨的件數不算。
 */
@Service
@RequiredArgsConstructor
public class RetailReportService {

    /** 首次銷售個人獎金：毛利的 20%（店家規定）。 */
    public static final int PERSONAL_RATE_PERCENT = 20;

    /** 依美容師篩選時，用 0 代表「還沒指定銷售美容師」。 */
    public static final long UNASSIGNED = 0L;

    private final AppointmentItemRepository appointmentItemRepository;
    private final WalkInOrderItemRepository walkInOrderItemRepository;
    private final TransactionRepository transactionRepository;
    private final RetailProductRepository retailProductRepository;
    private final RetailSalesService retailSalesService;

    /** 管理員報表：期間（含頭尾）、商品、銷售美容師都可篩選，null＝不限。 */
    @Transactional(readOnly = true)
    public RetailReportView report(LocalDate from, LocalDate to, Long productId, Long sellerId) {
        List<Line> lines = allLines().stream()
                .filter(l -> inPeriod(l, from, to))
                .filter(l -> productId == null || productId.equals(l.productId()))
                .filter(l -> sellerId == null || matchesSeller(l, sellerId))
                .sorted(Comparator.comparing(Line::paidAt).reversed())
                .toList();

        List<RetailReportView.ProductRow> products = group(lines, Line::productId).values().stream()
                .map(g -> new RetailReportView.ProductRow(g.get(0).productId(), g.get(0).productName(), totals(g)))
                .sorted(Comparator.comparingInt((RetailReportView.ProductRow r) -> r.totals().revenue()).reversed())
                .toList();
        List<RetailReportView.SellerRow> sellers = group(lines, l -> l.sellerId() == null ? Long.valueOf(UNASSIGNED) : l.sellerId())
                .values().stream()
                .map(g -> new RetailReportView.SellerRow(g.get(0).sellerId(),
                        g.get(0).sellerId() == null ? "未指定" : g.get(0).sellerName(), totals(g)))
                .sorted(Comparator.comparingInt((RetailReportView.SellerRow r) -> r.totals().personalBonus()).reversed())
                .toList();
        return new RetailReportView(from, to, productId, sellerId, retailSalesService.poolRatePercent(),
                totals(lines), products, sellers, lines);
    }

    /** 員工看自己的：只列自己是銷售美容師的明細。 */
    @Transactional(readOnly = true)
    public RetailReportView mine(User staff, LocalDate from, LocalDate to) {
        return report(from, to, null, staff.getId());
    }

    private static boolean inPeriod(Line l, LocalDate from, LocalDate to) {
        LocalDate d = l.paidAt().toLocalDate();
        return (from == null || !d.isBefore(from)) && (to == null || !d.isAfter(to));
    }

    private static boolean matchesSeller(Line l, long sellerId) {
        return sellerId == UNASSIGNED ? l.sellerId() == null : Long.valueOf(sellerId).equals(l.sellerId());
    }

    private static <K> Map<K, List<Line>> group(List<Line> lines, Function<Line, K> key) {
        return lines.stream().collect(Collectors.groupingBy(key, LinkedHashMap::new, Collectors.toList()));
    }

    static Totals totals(Collection<Line> lines) {
        int qty = 0, revenue = 0, cost = 0, personal = 0, pool = 0, returned = 0;
        for (Line l : lines) {
            qty += l.quantity();
            revenue += l.revenue();
            cost += l.cost();
            personal += l.personalBonus();
            pool += l.poolBonus();
            returned += l.returnedQuantity();
        }
        int profit = revenue - cost;
        return new Totals(qty, revenue, cost, profit, margin(profit, revenue), personal, pool,
                profit - personal - pool, returned);
    }

    static Double margin(int profit, int revenue) {
        return revenue == 0 ? null : Math.round(profit * 1000.0 / revenue) / 10.0;
    }

    // ── 從已結帳的單組出每張單每個商品一列，並判定首次／回購 ──────────────

    /** 一件商品（單上的一列項目），兩種單共用。 */
    private record Unit(RetailSaleSource source, Long orderId, LocalDateTime paidAt, Long memberId, String memberName,
                        Long productId, String itemName, int price, Integer unitCost, Integer poolRate,
                        User soldBy, boolean noSeller, boolean returned) {
    }

    private List<Line> allLines() {
        Map<Long, RetailProduct> products = retailProductRepository.findAll().stream()
                .collect(Collectors.toMap(RetailProduct::getId, p -> p));
        List<Unit> units = new ArrayList<>();

        List<AppointmentItem> apptItems = appointmentItemRepository.findPaidRetailItems();
        List<Long> appointmentIds = apptItems.stream().map(i -> i.getAppointment().getId()).distinct().toList();
        Map<Long, LocalDateTime> paidAt = (appointmentIds.isEmpty() ? List.<Transaction>of()
                : transactionRepository.findByAppointmentIdIn(appointmentIds)).stream()
                .filter(t -> t.isPaid() && t.getPaymentTime() != null)
                .collect(Collectors.toMap(t -> t.getAppointment().getId(), Transaction::getPaymentTime, (a, b) -> a));
        for (AppointmentItem i : apptItems) {
            LocalDateTime at = paidAt.get(i.getAppointment().getId());
            if (at == null) {
                continue;
            }
            User member = i.getAppointment().getUser();
            units.add(new Unit(RetailSaleSource.APPOINTMENT, i.getAppointment().getId(), at, member.getId(),
                    displayName(member), i.getRetailProductId(), i.getItemName(), i.getPrice(), i.getRetailUnitCost(),
                    i.getRetailPoolRate(), i.getSoldBy(), i.isNoSeller(), i.isReturned()));
        }
        for (WalkInOrderItem i : walkInOrderItemRepository.findPaidRetailItems()) {
            User member = i.getOrder().getMember();
            units.add(new Unit(RetailSaleSource.WALK_IN, i.getOrder().getId(), i.getOrder().getPaymentTime(),
                    member == null ? null : member.getId(), member == null ? "散客" : displayName(member),
                    i.getRetailProductId(), i.getItemName(), i.getPrice(), i.getRetailUnitCost(), i.getRetailPoolRate(),
                    i.getSoldBy(), i.isNoSeller(), i.isReturned()));
        }

        Map<String, List<Unit>> byLine = units.stream().collect(Collectors.groupingBy(
                u -> u.source() + ":" + u.orderId() + ":" + u.productId(), LinkedHashMap::new, Collectors.toList()));
        // 依結帳時間排序，同一位會員同一個商品最早的那張單（退光的不算）就是首次購買
        List<List<Unit>> ordered = byLine.values().stream()
                .sorted(Comparator.comparing((List<Unit> g) -> g.get(0).paidAt())
                        .thenComparing(g -> g.get(0).source())
                        .thenComparing(g -> g.get(0).orderId()))
                .toList();
        Set<String> bought = new HashSet<>();
        List<Line> lines = new ArrayList<>();
        for (List<Unit> g : ordered) {
            Unit head = g.get(0);
            List<Unit> kept = g.stream().filter(u -> !u.returned()).toList();
            boolean guest = head.memberId() == null;
            boolean first = !guest && !kept.isEmpty() && bought.add(head.memberId() + ":" + head.productId());
            lines.add(toLine(head, kept, g.size() - kept.size(), first, guest, products));
        }
        return lines;
    }

    private static Line toLine(Unit head, List<Unit> kept, int returnedQty, boolean first, boolean guest,
                               Map<Long, RetailProduct> products) {
        RetailProduct product = products.get(head.productId());
        int revenue = kept.stream().mapToInt(Unit::price).sum();
        int cost = kept.stream()
                .mapToInt(u -> u.unitCost() != null ? u.unitCost() : (product != null ? product.getUnitCost() : 0))
                .sum();
        int profit = revenue - cost;
        // 結帳時有記下提撥比例的單才算獎金（功能上線前的舊單沒有）；毛利是負的不倒扣
        Integer poolRate = kept.stream().map(Unit::poolRate).filter(Objects::nonNull).findFirst().orElse(null);
        boolean tracked = poolRate != null;
        int base = Math.max(profit, 0);
        Unit sale = kept.isEmpty() ? head : kept.get(0);
        int firstSaleBonus = tracked && first ? (int) Math.round(base * PERSONAL_RATE_PERCENT / 100.0) : 0;
        // 無人推薦的首次銷售沒有人可以領，原本的個人獎金改進團體獎金池（店家規定）
        int personal = sale.noSeller() ? 0 : firstSaleBonus;
        int pool = tracked && !first ? (int) Math.round(base * poolRate / 100.0) : firstSaleBonus - personal;
        User seller = sale.soldBy();
        Long sellerId = sale.noSeller() ? Long.valueOf(RetailSalesService.NO_SELLER) : seller == null ? null : seller.getId();
        String sellerName = sale.noSeller() ? "無人推薦" : seller == null ? null : displayName(seller);
        String orderCode = head.source() == RetailSaleSource.APPOINTMENT
                ? String.format("AP%03d", head.orderId()) : "現場單#" + head.orderId();
        return new Line(head.source(), head.orderId(), orderCode, head.paidAt(), head.memberName(), head.productId(),
                product != null ? productLabel(product) : head.itemName().replace("（會員價）", ""),
                kept.size(), revenue, cost, profit, first, guest, tracked,
                sellerId, sellerName,
                personal, pool, returnedQty, head.price());
    }

    // 同名商品（例如不同顏色的胸背）靠備註區分，報表上一起顯示
    static String productLabel(RetailProduct p) {
        String note = p.getDescription();
        return note == null || note.isBlank() ? p.getName() : p.getName() + "（" + note.trim() + "）";
    }

    private static String displayName(User u) {
        return u.getName() == null || u.getName().isBlank() ? u.getUsername() : u.getName();
    }

    /** 商品篩選選單：有賣過的與上架中的商品。 */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> productOptions() {
        Map<Long, String> names = new HashMap<>();
        retailProductRepository.findAll().forEach(p -> names.put(p.getId(), productLabel(p)));
        return names.entrySet().stream()
                .sorted(Map.Entry.comparingByValue())
                .<Map<String, Object>>map(e -> Map.of("id", e.getKey(), "name", e.getValue()))
                .toList();
    }
}
