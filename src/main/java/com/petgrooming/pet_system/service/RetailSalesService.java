package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.enums.PaymentMethod;
import com.petgrooming.pet_system.enums.RetailSaleSource;
import com.petgrooming.pet_system.exception.ErrorCode;
import com.petgrooming.pet_system.exception.InventoryException;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.AppointmentItem;
import com.petgrooming.pet_system.model.RetailBonusSetting;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.model.WalkInOrderItem;
import com.petgrooming.pet_system.repository.AppointmentItemRepository;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.RetailBonusSettingRepository;
import com.petgrooming.pet_system.repository.UserRepository;
import com.petgrooming.pet_system.repository.WalkInOrderItemRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 零售商品銷售的寫入動作：結帳時記下成本與提撥比例、指定或補填銷售美容師、單件退貨、團體提撥比例設定。
 * 獎金規則見 docs/adr/0024-retail-sales-bonus.md，報表計算在 RetailReportService。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RetailSalesService {

    /** 退貨可以選的退款方式。 */
    public static final Set<PaymentMethod> REFUND_METHODS =
            Set.of(PaymentMethod.CASH, PaymentMethod.LINE_PAY, PaymentMethod.WIRE_TRANSFER, PaymentMethod.WALLET);

    /** 銷售美容師選「無人推薦」時的代碼。 */
    public static final long NO_SELLER = -1L;

    private final RetailBonusSettingRepository settingRepository;
    private final RetailProductService retailProductService;
    private final AppointmentItemRepository appointmentItemRepository;
    private final WalkInOrderItemRepository walkInOrderItemRepository;
    private final AppointmentRepository appointmentRepository;
    private final WalkInOrderRepository walkInOrderRepository;
    private final UserRepository userRepository;
    private final WalletService walletService;
    private final StoreProfileService storeProfileService;

    // ── 團體獎金提撥比例 ───────────────────────────────

    @Transactional(readOnly = true)
    public int poolRatePercent() {
        return settingRepository.findFirstByOrderByIdAsc().map(RetailBonusSetting::getPoolRatePercent).orElse(0);
    }

    @Transactional
    public void setPoolRatePercent(int percent, String username) {
        if (percent < 0 || percent > 100) {
            throw new InventoryException("團體獎金提撥比例要在 0～100% 之間");
        }
        RetailBonusSetting setting = settingRepository.findFirstByOrderByIdAsc().orElseGet(RetailBonusSetting::new);
        setting.setPoolRatePercent(percent);
        setting.setUpdatedAt(LocalDateTime.now());
        setting.setUpdatedBy(username);
        settingRepository.save(setting);
    }

    // ── 結帳 ───────────────────────────────────────

    /** 結帳扣庫存時一起呼叫：記下這次的進貨成本與提撥比例，之後改成本、改比例都不影響這張單。 */
    @Transactional
    public void stampAppointmentItems(Collection<AppointmentItem> items) {
        int rate = poolRatePercent();
        for (AppointmentItem item : items) {
            if (item.getRetailProductId() != null && !item.isReturned()) {
                item.setRetailUnitCost(retailProductService.getById(item.getRetailProductId()).getUnitCost());
                item.setRetailPoolRate(rate);
                appointmentItemRepository.save(item);
            }
        }
    }

    @Transactional
    public void stampWalkInItems(Collection<WalkInOrderItem> items) {
        int rate = poolRatePercent();
        for (WalkInOrderItem item : items) {
            if (item.getRetailProductId() != null && !item.isReturned()) {
                item.setRetailUnitCost(retailProductService.getById(item.getRetailProductId()).getUnitCost());
                item.setRetailPoolRate(rate);
                walkInOrderItemRepository.save(item);
            }
        }
    }

    /**
     * 員工結帳時指定銷售美容師：每個零售商品都要選一位，或選「無人推薦」，沒選就擋下結帳。
     * 單上有、但這次沒送出的商品（例如另一台裝置剛加的），已經指定過就沿用。
     * 沒有使用員工 KPI 的店可以先結帳，之後在零售報表補填。
     */
    @Transactional
    public void assignSellersAtCheckout(RetailSaleSource source, Long orderId, List<Long> productIds, List<String> staffIds) {
        if (!storeProfileService.current().isStaffKpiEnabled()) {
            assignSellers(source, orderId, productIds, staffIds);
            return;
        }
        for (SellerChoiceView choice : sellerChoices(source, orderId)) {
            int i = productIds == null ? -1 : productIds.indexOf(choice.productId());
            boolean answered = i < 0
                    ? choice.sellerId() != null
                    : staffIds != null && i < staffIds.size() && !staffIds.get(i).isBlank();
            if (!answered) {
                throw new InventoryException("請選「" + choice.name() + "」的銷售美容師，沒有人推薦請選「無人推薦」");
            }
        }
        assignSellers(source, orderId, productIds, staffIds);
    }

    /**
     * 結帳頁送出的銷售美容師：productIds 與 staffIds 一一對應，staffId 空白＝還沒指定（之後在零售報表補填）。
     */
    @Transactional
    public void assignSellers(RetailSaleSource source, Long orderId, List<Long> productIds, List<String> staffIds) {
        if (productIds == null || staffIds == null) {
            return;
        }
        for (int i = 0; i < productIds.size() && i < staffIds.size(); i++) {
            String raw = staffIds.get(i);
            Long staffId = raw == null || raw.isBlank() ? null : Long.valueOf(raw.trim());
            // 結帳頁打開後商品被移除的，略過不擋結帳
            applySeller(source, orderId, productIds.get(i), staffId, false);
        }
    }

    /** 指定或補填某張單某個商品的銷售美容師（同一張單同一個商品只有一位），null＝清除，NO_SELLER＝無人推薦。 */
    @Transactional
    public void assignSeller(RetailSaleSource source, Long orderId, Long productId, Long staffId) {
        applySeller(source, orderId, productId, staffId, true);
    }

    /** 結帳頁只能在結帳前指定；結帳後要改，到零售報表處理（會留下操作紀錄）。 */
    private static void requireUnpaid(boolean fromReport, boolean paid) {
        if (!fromReport && paid) {
            throw new InventoryException("這張單已經結帳，銷售美容師請到零售報表修改");
        }
    }

    private void applySeller(RetailSaleSource source, Long orderId, Long productId, Long staffId, boolean required) {
        boolean noSeller = staffId != null && staffId == NO_SELLER;
        User seller = staffId == null || noSeller ? null : activeSeller(staffId);
        if (source == RetailSaleSource.APPOINTMENT) {
            List<AppointmentItem> items = appointmentItemRepository.findByAppointmentIdAndRetailProductId(orderId, productId);
            if (items.isEmpty()) {
                if (!required) {
                    return;
                }
                throw new InventoryException(ErrorCode.NOT_FOUND, "這張單沒有這個商品");
            }
            requireUnpaid(required, items.get(0).getAppointment().isPaid());
            items.forEach(i -> {
                i.setSoldBy(seller);
                i.setNoSeller(noSeller);
            });
            appointmentItemRepository.saveAll(items);
        } else {
            List<WalkInOrderItem> items = walkInOrderItemRepository.findByOrderIdAndRetailProductId(orderId, productId);
            if (items.isEmpty()) {
                if (!required) {
                    return;
                }
                throw new InventoryException(ErrorCode.NOT_FOUND, "這張單沒有這個商品");
            }
            requireUnpaid(required, items.get(0).getOrder().isPaid());
            items.forEach(i -> {
                i.setSoldBy(seller);
                i.setNoSeller(noSeller);
            });
            walkInOrderItemRepository.saveAll(items);
        }
    }

    /** 結帳頁「銷售美容師」選單：這張單每個零售商品一列（未退貨的件數與目前指定的人）。 */
    @Transactional(readOnly = true)
    public List<SellerChoiceView> sellerChoices(RetailSaleSource source, Long orderId) {
        Map<Long, SellerChoiceView> rows = new LinkedHashMap<>();
        if (source == RetailSaleSource.APPOINTMENT) {
            for (AppointmentItem i : appointmentItemRepository.findByAppointmentId(orderId)) {
                if (i.getRetailProductId() != null && !i.isReturned()) {
                    rows.merge(i.getRetailProductId(), new SellerChoiceView(i.getRetailProductId(),
                            i.getItemName(), 1, sellerCode(i.getSoldBy(), i.isNoSeller())),
                            (a, b) -> a.plusOne());
                }
            }
        } else {
            WalkInOrder order = walkInOrderRepository.findById(orderId).orElse(null);
            if (order != null) {
                for (WalkInOrderItem i : order.getItems()) {
                    if (i.getRetailProductId() != null && !i.isReturned()) {
                        rows.merge(i.getRetailProductId(), new SellerChoiceView(i.getRetailProductId(),
                                i.getItemName(), 1, sellerCode(i.getSoldBy(), i.isNoSeller())),
                                (a, b) -> a.plusOne());
                    }
                }
            }
        }
        return new ArrayList<>(rows.values());
    }

    private static Long sellerCode(User soldBy, boolean noSeller) {
        if (noSeller) {
            return NO_SELLER;
        }
        return soldBy == null ? null : soldBy.getId();
    }

    /** 結帳頁選銷售美容師的一列。sellerId：null＝還沒選，NO_SELLER＝無人推薦。 */
    public record SellerChoiceView(Long productId, String name, int quantity, Long sellerId) {
        SellerChoiceView plusOne() {
            return new SellerChoiceView(productId, name, quantity + 1, sellerId);
        }
    }

    private User activeSeller(Long staffId) {
        User staff = userRepository.findById(staffId)
                .orElseThrow(() -> new InventoryException(ErrorCode.NOT_FOUND, "找不到員工：" + staffId));
        if (!staff.isStaffOrAdmin()) {
            throw new InventoryException("銷售美容師只能選員工");
        }
        if (!staff.isActiveAccount()) {
            throw new InventoryException("「" + staff.getName() + "」已停用，不能選為銷售美容師");
        }
        return staff;
    }

    // ── 單件退貨 ───────────────────────────────────

    /**
     * 已結帳的單退掉某個商品幾件：補回庫存、依退款方式退錢（儲值金直接退回餘額，其他方式由店家另外退還），
     * 退掉的件數不再算營業額與獎金；財務報表在退貨當天記一筆負數。
     *
     * @return 退款金額
     */
    @Transactional
    public int returnItems(RetailSaleSource source, Long orderId, Long productId, int quantity,
                           PaymentMethod refundMethod, String username) {
        if (quantity <= 0) {
            throw new InventoryException("退貨數量要大於 0");
        }
        if (refundMethod == null || !REFUND_METHODS.contains(refundMethod)) {
            throw new InventoryException("請選擇退款方式");
        }
        LocalDateTime now = LocalDateTime.now();
        int refund = 0;
        String member;
        Long appointmentId = null;
        String label;
        if (source == RetailSaleSource.APPOINTMENT) {
            boolean paid = appointmentRepository.lockPaidById(orderId)
                    .orElseThrow(() -> new InventoryException(ErrorCode.NOT_FOUND, "找不到該預約"));
            if (!paid) {
                throw new InventoryException("這張單還沒完成結帳，不能退貨（還沒結帳請直接移除商品）");
            }
            Appointment appointment = appointmentRepository.findById(orderId).orElseThrow();
            List<AppointmentItem> items = returnable(
                    appointmentItemRepository.findByAppointmentIdAndRetailProductId(orderId, productId), quantity,
                    AppointmentItem::isReturned);
            for (AppointmentItem item : items) {
                item.setReturnedAt(now);
                item.setReturnedBy(username);
                item.setReturnRefundMethod(refundMethod);
                refund += item.getPrice();
            }
            appointmentItemRepository.saveAll(items);
            member = appointment.getUser().getUsername();
            appointmentId = orderId;
            label = "預約 #" + orderId;
        } else {
            boolean paid = walkInOrderRepository.lockPaidById(orderId)
                    .orElseThrow(() -> new InventoryException(ErrorCode.NOT_FOUND, "找不到現場單 #" + orderId));
            if (!paid) {
                throw new InventoryException("這張單還沒完成結帳，不能退貨（還沒結帳請直接移除商品）");
            }
            WalkInOrder order = walkInOrderRepository.findById(orderId).orElseThrow();
            List<WalkInOrderItem> items = returnable(
                    walkInOrderItemRepository.findByOrderIdAndRetailProductId(orderId, productId), quantity,
                    WalkInOrderItem::isReturned);
            for (WalkInOrderItem item : items) {
                item.setReturnedAt(now);
                item.setReturnedBy(username);
                item.setReturnRefundMethod(refundMethod);
                refund += item.getPrice();
            }
            walkInOrderItemRepository.saveAll(items);
            member = order.getMember() != null ? order.getMember().getUsername() : null;
            label = "現場單 #" + orderId;
        }
        if (refundMethod == PaymentMethod.WALLET) {
            if (member == null) {
                throw new InventoryException("這張單沒有會員資料，不能退回儲值金");
            }
            walletService.refund(member, refund, appointmentId, label + " 零售商品退貨");
        }
        retailProductService.adjustStock(productId, quantity);
        log.info("{} 商品 #{} 退貨 {} 件，退款 {}（{}），操作人：{}", label, productId, quantity, refund,
                refundMethod, username);
        return refund;
    }

    private static <T> List<T> returnable(List<T> items, int quantity, Predicate<T> returned) {
        List<T> left = items.stream().filter(returned.negate()).toList();
        if (left.isEmpty()) {
            throw new InventoryException(ErrorCode.NOT_FOUND, "這張單沒有可以退貨的這個商品");
        }
        if (quantity > left.size()) {
            throw new InventoryException("這張單這個商品只剩 " + left.size() + " 件可以退");
        }
        return left.subList(0, quantity);
    }
}
