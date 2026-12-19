package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.MobilePendingOperatorGroupView;
import com.petgrooming.pet_system.dto.PendingOperatorMatrixResponse;
import com.petgrooming.pet_system.dto.StoreInfo;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.model.AppointmentItem;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.model.WalkInOrderItem;
import com.petgrooming.pet_system.repository.AppointmentItemRepository;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.WalkInOrderItemRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 矩陣式待補經手人表單：「一隻寵物一列、橫向固定欄位」，本次消費沒出現的項目那一格直接顯示「無」，
 * 只有實際有這個項目、還沒填經手人的格子才會出現下拉選單。
 */
@Service
@RequiredArgsConstructor
public class PendingOperatorMatrixService {

    private final WalkInOrderItemRepository walkInOrderItemRepository;
    private final WalkInOrderRepository walkInOrderRepository;
    private final AppointmentItemRepository appointmentItemRepository;
    private final AppointmentRepository appointmentRepository;
    private final PetBreedLabeler petBreedLabeler;
    private final StoreProfileService storeProfileService; // 有沒有使用積分

    // 矩陣固定欄位順序：跟店家截圖的洗澡/吹毛/基美/剪毛/AD/HC/局部修剪/特殊項目一致，
    // 特殊項目多留一欄（SPECIAL2）給重疊的特殊項目用。CHECKIN/CHECKOUT/COMPLETE 是內部
    // 流程標記、不會真的變成計價項目，不用列進來。
    public static final List<PerformanceCategory> COLUMNS = List.of(
            PerformanceCategory.BATH_SMALL, PerformanceCategory.BATH_LARGE,
            PerformanceCategory.BATH_CAT_S, PerformanceCategory.BATH_CAT_L,
            PerformanceCategory.BLOW_SMALL, PerformanceCategory.BLOW_LARGE,
            PerformanceCategory.BLOW_CAT_S, PerformanceCategory.BLOW_CAT_L,
            PerformanceCategory.BASIC, PerformanceCategory.TRIM,
            PerformanceCategory.AD, PerformanceCategory.HC,
            PerformanceCategory.PARTIAL, PerformanceCategory.SPECIAL, PerformanceCategory.SPECIAL2);

    @Transactional(readOnly = true)
    public List<PendingOperatorMatrixResponse> buildWalkInMatrix() {
        List<PendingOperatorMatrixResponse> result = new ArrayList<>();
        StoreInfo store = storeProfileService.current();
        if (!store.isPointsEnabled()) {
            return result;
        }
        Map<Long, List<WalkInOrderItem>> byOrder = walkInOrderItemRepository.findByOperatorStaffIsNull()
                .stream()
                .filter(i -> i.getPoints() > 0)
                .collect(Collectors.groupingBy(i -> i.getOrder().getId()));
        var orders = walkInOrderRepository.findAllById(byOrder.keySet());
        var breeds = petBreedLabeler.lookup(orders.stream().map(o -> o.getMember()).toList());
        var orderById = orders.stream().collect(Collectors.toMap(o -> o.getId(), o -> o));
        for (var entry : byOrder.entrySet()) {
            var order = orderById.get(entry.getKey());
            if (order == null || !store.countsPoints(serviceDate(order)))
                continue;
            result.add(PendingOperatorMatrixResponse.builder()
                    .sourceLabel("現場開單")
                    .code("現場單#" + order.getId())
                    .petName(PetBreedLabeler.label(breeds, order.getMember(), order.getPetName()))
                    .cells(buildCellsForWalkIn(entry.getValue()))
                    .build());
        }
        return result;
    }

    @Transactional(readOnly = true)
    public List<PendingOperatorMatrixResponse> buildAppointmentMatrix() {
        List<PendingOperatorMatrixResponse> result = new ArrayList<>();
        StoreInfo store = storeProfileService.current();
        if (!store.isPointsEnabled()) {
            return result;
        }
        Map<Long, List<AppointmentItem>> byAppointment = appointmentItemRepository.findByOperatorStaffIsNull()
                .stream()
                .filter(i -> i.getPoints() > 0)
                .collect(Collectors.groupingBy(i -> i.getAppointment().getId()));
        var appointments = appointmentRepository.findAllById(byAppointment.keySet());
        var breeds = petBreedLabeler.lookup(appointments.stream().map(a -> a.getUser()).toList());
        var appointmentById = appointments.stream().collect(Collectors.toMap(a -> a.getId(), a -> a));
        for (var entry : byAppointment.entrySet()) {
            var appointment = appointmentById.get(entry.getKey());
            // 已取消的預約不用補經手人（手機版 buildMobileGroups 也排除）
            if (appointment == null || appointment.isCancelled() || !store.countsPoints(appointment.getDate()))
                continue;
            result.add(PendingOperatorMatrixResponse.builder()
                    .sourceLabel("預約現場開單")
                    .code(String.format("AP%03d", appointment.getId()))
                    .petName(PetBreedLabeler.label(breeds, appointment.getUser(), appointment.getPetName()))
                    .cells(buildCellsForAppointment(entry.getValue()))
                    .build());
        }
        return result;
    }

    // ── 員工手機版「待補經手人」────────────────────────
    // 跟上面兩支矩陣方法同一份資料來源（未填經手人、且有積分的項目），
    // 以「一張單一組、一個項目一列」呈現，預約單跟現場單合在一起、新的排前面。
    @Transactional(readOnly = true)
    public List<MobilePendingOperatorGroupView> buildMobileGroups() {
        List<MobilePendingOperatorGroupView> result = new ArrayList<>();
        StoreInfo store = storeProfileService.current();
        if (!store.isPointsEnabled()) {
            return result;
        }

        Map<Long, List<AppointmentItem>> byAppointment = appointmentItemRepository.findByOperatorStaffIsNull()
                .stream()
                .filter(i -> i.getPoints() > 0)
                .collect(Collectors.groupingBy(i -> i.getAppointment().getId()));
        Map<Long, List<WalkInOrderItem>> byOrder = walkInOrderItemRepository.findByOperatorStaffIsNull()
                .stream()
                .filter(i -> i.getPoints() > 0)
                .collect(Collectors.groupingBy(i -> i.getOrder().getId()));
        var appointments = appointmentRepository.findAllById(byAppointment.keySet());
        var orders = walkInOrderRepository.findAllById(byOrder.keySet());
        List<User> owners = new ArrayList<>();
        appointments.forEach(x -> owners.add(x.getUser()));
        orders.forEach(x -> owners.add(x.getMember()));
        var breeds = petBreedLabeler.lookup(owners);
        var appointmentById = appointments.stream().collect(Collectors.toMap(a -> a.getId(), a -> a));
        for (var entry : byAppointment.entrySet()) {
            var appointment = appointmentById.get(entry.getKey());
            if (appointment == null || appointment.isCancelled() || !store.countsPoints(appointment.getDate()))
                continue;
            result.add(MobilePendingOperatorGroupView.builder()
                    .kind("A")
                    .orderId(appointment.getId())
                    .code(String.format("AP%03d", appointment.getId()))
                    .petName(PetBreedLabeler.label(breeds, appointment.getUser(), appointment.getPetName()))
                    .date(appointment.getDate())
                    .lines(entry.getValue().stream()
                            .map(i -> MobilePendingOperatorGroupView.Line.builder()
                                    .itemId(i.getId())
                                    .itemName(i.getItemName())
                                    .categoryLabel(i.getPerformanceCategory() != null ? i.getPerformanceCategory().getLabel() : "")
                                    .price(i.getPrice())
                                    .points(i.getPoints())
                                    .build())
                            .toList())
                    .build());
        }

        var orderById = orders.stream().collect(Collectors.toMap(o -> o.getId(), o -> o));
        for (var entry : byOrder.entrySet()) {
            var order = orderById.get(entry.getKey());
            if (order == null || !store.countsPoints(serviceDate(order)))
                continue;
            result.add(MobilePendingOperatorGroupView.builder()
                    .kind("W")
                    .orderId(order.getId())
                    .code("現場單#" + order.getId())
                    .petName(PetBreedLabeler.label(breeds, order.getMember(), order.getPetName()))
                    .date(serviceDate(order))
                    .lines(entry.getValue().stream()
                            .map(i -> MobilePendingOperatorGroupView.Line.builder()
                                    .itemId(i.getId())
                                    .itemName(i.getItemName())
                                    .categoryLabel(i.getPerformanceCategory() != null ? i.getPerformanceCategory().getLabel() : "")
                                    .price(i.getPrice())
                                    .points(i.getPoints())
                                    .build())
                            .toList())
                    .build());
        }

        result.sort(Comparator.comparing(MobilePendingOperatorGroupView::getDate,
                Comparator.nullsLast(Comparator.reverseOrder())));
        return result;
    }

    private static LocalDate serviceDate(WalkInOrder order) {
        return order.getCreatedAt() != null ? order.getCreatedAt().toLocalDate() : null;
    }

    // 把同一張單「未填經手人」的項目，依 performanceCategory 塞進固定欄位；
    // 同一格如果重複出現（例如兩個特殊項目），第二個溢出到 SPECIAL2。
    private List<PendingOperatorMatrixResponse.Cell> buildCellsForWalkIn(List<WalkInOrderItem> items) {
        Map<PerformanceCategory, WalkInOrderItem> assigned = new EnumMap<>(PerformanceCategory.class);
        assignWithOverflow(items, WalkInOrderItem::getPerformanceCategory, assigned);

        List<PendingOperatorMatrixResponse.Cell> cells = new ArrayList<>();
        for (PerformanceCategory col : COLUMNS) {
            WalkInOrderItem item = assigned.get(col);
            cells.add(item == null
                    ? PendingOperatorMatrixResponse.Cell.builder().build()
                    : PendingOperatorMatrixResponse.Cell.builder()
                            .itemId(item.getId()).price(item.getPrice()).points(item.getPoints()).build());
        }
        return cells;
    }

    private List<PendingOperatorMatrixResponse.Cell> buildCellsForAppointment(List<AppointmentItem> items) {
        Map<PerformanceCategory, AppointmentItem> assigned = new EnumMap<>(PerformanceCategory.class);
        assignWithOverflow(items, AppointmentItem::getPerformanceCategory, assigned);

        List<PendingOperatorMatrixResponse.Cell> cells = new ArrayList<>();
        for (PerformanceCategory col : COLUMNS) {
            AppointmentItem item = assigned.get(col);
            cells.add(item == null
                    ? PendingOperatorMatrixResponse.Cell.builder().build()
                    : PendingOperatorMatrixResponse.Cell.builder()
                            .itemId(item.getId()).price(item.getPrice()).points(item.getPoints()).build());
        }
        return cells;
    }

    private <T> void assignWithOverflow(List<T> items,
            Function<T, PerformanceCategory> categoryOf,
            Map<PerformanceCategory, T> assigned) {
        List<T> overflow = new ArrayList<>();
        for (T item : items) {
            PerformanceCategory cat = categoryOf.apply(item);
            if (cat == null)
                continue;
            if (!assigned.containsKey(cat)) {
                assigned.put(cat, item);
            } else {
                overflow.add(item);
            }
        }
        for (T item : overflow) {
            if (!assigned.containsKey(PerformanceCategory.SPECIAL2)) {
                assigned.put(PerformanceCategory.SPECIAL2, item);
            }
            // 再多溢出的極端狀況（同一張單 3 個以上同分類項目）先不處理，
            // 這種情況目前店家操作模式下不會發生。
        }
    }
}
