package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.CheckoutRequest;
import com.petgrooming.pet_system.dto.TransactionResponse;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.exception.ErrorCode;
import com.petgrooming.pet_system.exception.PaymentException;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.AppointmentItem;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.PerformanceRecord;
import com.petgrooming.pet_system.model.Transaction;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.AppointmentItemRepository;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.GroomingItemRepository;
import com.petgrooming.pet_system.repository.PerformanceRecordRepository;
import com.petgrooming.pet_system.repository.TransactionRepository;
import com.petgrooming.pet_system.repository.UserRepository;
import com.petgrooming.pet_system.enums.PaymentMethod;
import com.petgrooming.pet_system.service.discount.CheckoutAmount;
import com.petgrooming.pet_system.service.discount.DiscountCalculator;
import com.petgrooming.pet_system.service.discount.EligibleOffers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {

    private final AppointmentRepository appointmentRepository;
    private final TransactionRepository transactionRepository;
    private final UserRepository userRepository;
    private final PerformanceService performanceService;
    private final WalletService walletService;
    private final AppointmentItemService appointmentItemService;
    private final AppointmentItemRepository appointmentItemRepository;
    private final PerformanceRecordRepository performanceRecordRepository;
    private final GroomingItemRepository groomingItemRepository;
    private final DiscountCalculator discountCalculator; // 首次體驗／回洗優惠與會員折扣擇優
    private final RetailProductService retailProductService; // 預約結帳頁加購零售商品，結帳時扣庫存
    private final RetailSalesService retailSalesService; // 結帳時記下零售成本與團體提撥比例
    private final BookingDepositService bookingDepositService; // 結帳折抵預約訂金
    private final PetComboLockService petComboLockService; // 固定組合：照鎖定時的固定價
    private final PetConsumptionHistoryService petConsumptionHistoryService; // 結帳時記下是不是初體驗
    private final DogFirstVisitDiscountSwitch dogFirstVisitDiscountSwitch;

    // ── 1. 結帳 ────────────────────────────────────────────────────────────
    /**
     * 預約結帳。匯款先進入「待對帳」（交易未付款、預約維持未完成），等店家確認收款後才完成；
     * 其他付款方式立即完成並發放績效積分。任何一步失敗整筆退回（含零售商品庫存）。
     */
    @Transactional
    public TransactionResponse checkout(Long appointmentId, CheckoutRequest req, String username) {
        boolean paid = lockPaid(appointmentId);
        Appointment appointment = appointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new PaymentException(ErrorCode.NOT_FOUND, "找不到該預約"));
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new PaymentException(ErrorCode.NOT_FOUND, "找不到使用者"));
        boolean isOwner = appointment.getUser().getId().equals(user.getId());
        ensureCheckoutAllowed(appointment, paid, user, isOwner);
        PaymentMethod method = req.getPaymentMethod();
        if (req.isUseWalletBalance()) {
            ensureWalletSplitAllowed(method, user.isStaffOrAdmin());
        }

        // 要在計算金額之前記下，折扣資格與之後的明細標示都以這次結帳為準
        appointment.setDogFirstVisitDiscount(dogFirstVisitDiscountSwitch.isEnabled());
        appointment.setFirstVisit(!petConsumptionHistoryService.hasPriorPaidService(
                appointment.getUser().getId(), appointment.getPetName(), appointmentId));

        deductRetailStock(appointmentId);
        int depositBefore = appointment.getDepositApplied();
        CheckoutAmount charge = chargeAmount(appointment, method, user.isStaffOrAdmin());
        int finalAmount = charge.amount();
        int depositApplied = appointment.getDepositApplied() - depositBefore;
        int walletPortion = req.isUseWalletBalance()
                ? walletService.deductRemainingBalance(appointment.getUser().getUsername(),
                        finalAmount - depositApplied, appointment.getId(),
                        "預約 #" + appointment.getId() + " 消費扣款（儲值金＋" + method.getDisplayName() + "）")
                : 0;

        Transaction transaction = transactionRepository.save(Transaction.builder()
                .appointment(appointment)
                .user(appointment.getUser())
                .paymentMethod(method)
                .baseAmount(appointment.getTotalAmount())
                .finalAmount(finalAmount)
                .tailRounding(charge.tailRounding())
                .depositApplied(depositApplied)
                .walletPortion(walletPortion)
                .paid(method != PaymentMethod.WIRE_TRANSFER)
                .paymentTime(method == PaymentMethod.WIRE_TRANSFER ? null : LocalDateTime.now())
                .handledBy(isOwner ? "會員自助（" + user.getName() + "）" : "員工：" + user.getName())
                .build());

        if (method == PaymentMethod.WIRE_TRANSFER) {
            log.info("預約 #{} 選擇匯款結帳，進入待對帳狀態，等待店家確認收款", appointment.getId());
            appointmentRepository.save(appointment); // 保存訂金折抵
            return TransactionResponse.from(transaction);
        }
        appointment.setPaid(true);
        appointment.setStatus(AppointmentStatus.COMPLETED);
        appointmentRepository.save(appointment);
        autoCreatePerformanceRecords(appointment, user, user.isStaffOrAdmin());
        return TransactionResponse.from(transaction);
    }

    /** 鎖住這筆預約並讀回最新的付款狀態，連點或兩台裝置同時操作時依序執行，避免重複扣款／退款。 */
    private boolean lockPaid(Long appointmentId) {
        return appointmentRepository.lockPaidById(appointmentId)
                .orElseThrow(() -> new PaymentException(ErrorCode.NOT_FOUND, "找不到該預約"));
    }

    /**
     * 儲值金＋其他付款：只有員工能操作，差額只收現金或 LINE Pay（匯款要等對帳，儲值金卻當下就扣，不搭配）。
     * 店家規定（2026-12-14）：會員不續儲、用完餘額補差額時照原價收，不打會員卡折扣。
     */
    static void ensureWalletSplitAllowed(PaymentMethod method, boolean byStaff) {
        if (!byStaff) {
            throw new PaymentException("儲值金＋其他付款僅限店家/員工操作");
        }
        if (method != PaymentMethod.CASH && method != PaymentMethod.LINE_PAY) {
            throw new PaymentException("儲值金＋其他付款只能搭配現金或 LINE Pay");
        }
    }

    /** 只有預約本人或員工能結帳；必須尚未付款、已完成現場核對（美容狀況備註＋家長簽名），且沒有交易紀錄。 */
    private void ensureCheckoutAllowed(Appointment appointment, boolean paid, User user, boolean isOwner) {
        if (!isOwner && !user.isStaffOrAdmin()) {
            throw new PaymentException(ErrorCode.FORBIDDEN, "權限不足：只能結自己的帳");
        }
        if (paid) {
            throw new PaymentException("此預約已完成結帳");
        }
        if (appointment.isCancelled()) {
            throw new PaymentException("此預約已取消，不能結帳");
        }
        if (!appointment.isFinalCheckDone()) {
            throw new PaymentException("請先完成進行中預約的核對（美容狀況備註 + 家長簽名）後才能結帳");
        }
        if (transactionRepository.findByAppointmentId(appointment.getId()).isPresent()) {
            throw new PaymentException("此預約已有交易紀錄");
        }
    }

    /**
     * 扣除加購零售商品的庫存。顧客結帳當下就把商品帶走，所以匯款待對帳也要扣；
     * 在寫入交易前執行，庫存不足時整筆結帳中止，不會留下已收款但庫存沒扣的狀態。
     */
    private void deductRetailStock(Long appointmentId) {
        List<AppointmentItem> items = appointmentItemRepository.findByAppointmentId(appointmentId);
        for (AppointmentItem item : items) {
            if (item.getRetailProductId() != null) {
                retailProductService.deductStock(item.getRetailProductId(), 1);
            }
        }
        retailSalesService.stampAppointmentItems(items);
    }

    /**
     * 計算實收金額（帳面合計另存於 baseAmount）。
     * 服務促銷（首次體驗、貓咪 90 天回洗）不限付款方式；會員等級折扣只有儲值金付款才有，
     * 且逐項判斷、與服務促銷擇優不疊加。儲值金付款僅限員工操作，並立即從錢包扣款。
     */
    private CheckoutAmount chargeAmount(Appointment appointment, PaymentMethod method, boolean byStaff) {
        if (method != PaymentMethod.WALLET) {
            CheckoutAmount standard = standardAmount(appointment, method);
            bookingDepositService.applyAtCheckout(appointment, standard.amount());
            return standard;
        }
        if (!byStaff) {
            throw new PaymentException("儲值金結帳僅限店家/員工於後台操作");
        }
        String member = appointment.getUser().getUsername();
        CheckoutAmount wallet = walletAmount(appointment, walletService.getWallet(member).getDiscount());
        int collect = wallet.amount() - bookingDepositService.applyAtCheckout(appointment, wallet.amount());
        if (collect > 0) {
            walletService.deduct(member, collect, appointment.getId());
        }
        return wallet;
    }

    // ── 1x-1. 確認匯款收款：店員核對銀行入帳後，訂單才正式轉為已完成 ──────
    @Transactional
    public TransactionResponse confirmWireTransferPayment(Long appointmentId, String username) {
        User staff = userRepository.findByUsername(username)
                .orElseThrow(() -> new PaymentException(ErrorCode.NOT_FOUND, "找不到使用者"));
        if (!staff.isStaffOrAdmin()) {
            throw new PaymentException(ErrorCode.FORBIDDEN, "權限不足：僅店家 / 員工可確認收款");
        }

        boolean paid = lockPaid(appointmentId);
        Appointment appointment = appointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new PaymentException(ErrorCode.NOT_FOUND, "找不到該預約"));

        Transaction transaction = transactionRepository.findByAppointmentId(appointmentId)
                .orElseThrow(() -> new PaymentException(ErrorCode.NOT_FOUND, "找不到此預約的交易紀錄"));

        if (transaction.getPaymentMethod() != PaymentMethod.WIRE_TRANSFER) {
            throw new PaymentException("此交易不是匯款付款，無需確認收款");
        }
        if (paid || transaction.isPaid()) {
            throw new PaymentException("此筆匯款已確認收款過，請勿重複操作");
        }

        transaction.setPaid(true);
        transaction.setPaymentTime(LocalDateTime.now());
        transactionRepository.save(transaction);

        appointment.setPaid(true);
        appointment.setStatus(AppointmentStatus.COMPLETED);
        appointmentRepository.save(appointment);

        boolean isStaffOrAdmin = true; // 確認收款一定是店家/員工操作
        autoCreatePerformanceRecords(appointment, staff, isStaffOrAdmin);

        log.info("預約 #{} 匯款收款已確認，操作人：{}", appointmentId, username);
        return TransactionResponse.from(transaction);
    }

    /**
     * 結帳後自動依 selectedItems 建立績效紀錄
     * - 如果預約有指定 staff，用該員工
     * - 如果是 STAFF/ADMIN 操作結帳，且預約沒有指定員工，用操作結帳的人
     * - 同時自動記錄「完成」積分
     */
    private void autoCreatePerformanceRecords(Appointment appointment,
                                              User checkoutUser,
                                              boolean isStaffOrAdmin) {
        // 若此預約已透過「現場開單（依預約編號）」確認過服務項目，
        // 積分改依各項目個別指定的經手人計算，不再整包算給單一 appointment.staff。
        if (appointmentItemService.hasCheckinOrderItems(appointment.getId())) {
            appointmentItemService.awardPendingItemPointsForAppointment(appointment.getId());
        } else {
            // 沒有現場開單項目的預約（例如舊資料）：整包積分算給 appointment.staff
            // （或操作結帳的店家/員工），避免破壞既有資料。
            // 決定績效歸屬的員工
            User staff = appointment.getStaff();
            if (staff == null && isStaffOrAdmin) {
                staff = checkoutUser;
            }
            if (staff == null) {
                log.warn("預約 #{} 無指定員工，跳過自動績效建立", appointment.getId());
                return;
            }

            List<GroomingItem> items = appointment.getSelectedItems();
            if (items == null || items.isEmpty()) {
                log.warn("預約 #{} 無服務項目，跳過績效建立", appointment.getId());
                return;
            }

            // 依每個服務項目建立一筆績效紀錄（OTHER 類別跳過）
            for (GroomingItem item : items) {
                if (item.getPerformanceCategory() == PerformanceCategory.OTHER) continue;
                if (item.getPoints() <= 0) continue;

                performanceService.addRecord(
                        staff.getId(),
                        appointment.getId(),
                        item.getPerformanceCategory(),
                        item.getPoints(),
                        appointment.getDate(),
                        "自動計算：" + item.getName()
                );
            }
        }

        // 「完成」積分現在改由「結束服務」步驟發放（見 AppointmentCheckInService.endService），
        // 結帳這裡不再重複發放，避免同一筆預約算兩次完成積分。

        log.info("預約 #{} 結帳後自動建立績效紀錄", appointment.getId());
    }

    // ── 1x. 退款：僅限「已結帳」的預約 ────────────────────────────────────
    // 退款後預約回到「已確認」狀態、清空現場開單/服務進度，讓店家可以重新
    // 開單重新結帳（例如漏 key 項目需要重開）。
    //   - 若原本用儲值金付款，金額自動退回會員儲值餘額
    //   - 已經記給員工的積分（接進/完成/接出/服務項目）全部一併刪除
    //   - 管理員與員工皆可操作
    @Transactional
    public void refund(Long appointmentId, String username) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new PaymentException(ErrorCode.NOT_FOUND, "找不到使用者"));
        if (!user.isStaffOrAdmin()) {
            throw new PaymentException(ErrorCode.FORBIDDEN, "權限不足：僅店家 / 員工可操作退款");
        }

        boolean paid = lockPaid(appointmentId);
        Appointment appointment = appointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new PaymentException(ErrorCode.NOT_FOUND, "找不到該預約"));

        if (!paid) {
            throw new PaymentException("此預約尚未結帳，無法退款");
        }

        Transaction transaction = transactionRepository.findByAppointmentId(appointmentId)
                .orElseThrow(() -> new PaymentException(ErrorCode.NOT_FOUND, "找不到此預約的交易紀錄"));

        // 1. 若原本用儲值金付款，退回儲值餘額；儲值金＋其他付款只退扣掉的儲值金，其餘由店家退現金
        // 單件退貨時已經退回儲值金的部分要扣掉，不重複退
        int walletRefund = Math.max(0, (transaction.getPaymentMethod() == PaymentMethod.WALLET
                ? transaction.collectedAmount()
                : transaction.getWalletPortion())
                - appointmentItemRepository.findByAppointmentId(appointmentId).stream()
                        .filter(i -> i.isReturned() && i.getReturnRefundMethod() == PaymentMethod.WALLET)
                        .mapToInt(AppointmentItem::getPrice).sum());
        if (walletRefund > 0) {
            walletService.refund(
                    appointment.getUser().getUsername(),
                    walletRefund,
                    appointmentId,
                    "預約 #" + appointmentId + " 退款");
        }
        // 結帳時折抵的訂金回到預約上，重新結帳時再折抵一次
        appointment.setDepositApplied(Math.max(0, appointment.getDepositApplied() - transaction.getDepositApplied()));

        // 2. 刪除這筆預約已經記過的所有績效積分（接進/完成/接出/服務項目）
        List<PerformanceRecord> records =
                performanceRecordRepository.findByAppointmentId(appointmentId);
        if (!records.isEmpty()) {
            performanceRecordRepository.deleteAll(records);
        }

        // 3. 刪除現場開單（依預約編號）已勾選的服務項目，讓店家可以重新開單
        List<AppointmentItem> items =
                appointmentItemRepository.findByAppointmentId(appointmentId);
        if (!items.isEmpty()) {
            appointmentItemRepository.deleteAll(items);
        }

        // 4. 刪除交易紀錄（checkout() 會擋「已有交易紀錄」，必須刪掉才能重新結帳）
        transactionRepository.delete(transaction);

        // 5. 預約狀態回到「已確認」，清空核對／結束服務／現場開單的進度旗標
        appointment.setPaid(false);
        appointment.setFirstVisit(null);
        appointment.setDogFirstVisitDiscount(null);
        appointment.setStatus(AppointmentStatus.CONFIRMED);
        appointment.setCheckinOrderConfirmed(false);
        appointment.setServiceEndedDone(false);
        appointment.setServiceEndedStaff(null);
        appointment.setServiceEndedAt(null);
        appointment.setFinalCheckDone(false);
        appointment.setFinalCheckStaff(null);
        appointment.setFinalCheckNote(null);
        appointment.setFinalCheckSignatureImage(null);
        appointment.setFinalCheckAt(null);
        appointmentRepository.save(appointment);

        log.info("預約 #{} 已退款，操作人：{}", appointmentId, username);
    }

    // ── 2. 查詢自己的交易紀錄 ──────────────────────────────────────────────
    public List<TransactionResponse> getMyTransactions(String username) {
        return transactionRepository.findByUserUsername(username)
                .stream().map(TransactionResponse::from).toList();
    }

    // ── 3. 查詢所有交易（STAFF/ADMIN）──────────────────────────────────────
    public List<TransactionResponse> getAllTransactions() {
        return transactionRepository.findAll()
                .stream().map(TransactionResponse::from).toList();
    }

    /** 付款時間在 from（含）～to（不含）之間的已付款交易，交易紀錄頁依日期篩選用。 */
    public List<TransactionResponse> getPaidTransactionsBetween(LocalDateTime from, LocalDateTime to) {
        return transactionRepository.findByPaidTrueAndPaymentTimeGreaterThanEqualAndPaymentTimeLessThan(from, to)
                .stream().map(TransactionResponse::from).toList();
    }

    // ── 員工手機版結帳頁的金額預覽 ─────────────────────
    // 直接呼叫 checkout() 實際扣款用的同兩支計算方法，確保畫面上的預覽金額
    // 跟實際結帳金額一定一致，不另外在 controller 重算一份。純讀取，不寫入資料。

    /** 現金／LINE Pay／匯款：只套首次體驗、回洗優惠，不套會員折扣 */
    @Transactional
    public int previewStandardAmount(Long appointmentId) {
        return previewStandard(appointmentId).amount();
    }

    /** 同上，附帶尾數折讓。 */
    @Transactional
    public CheckoutAmount previewStandard(Long appointmentId) {
        Appointment appointment = appointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new PaymentException(ErrorCode.NOT_FOUND, "找不到該預約"));
        return standardAmount(appointment, PaymentMethod.CASH);
    }

    /** 儲值金：逐項目擇優套用首次體驗／回洗優惠／會員折扣 */
    @Transactional
    public int previewWalletAmount(Long appointmentId) {
        return previewWallet(appointmentId).amount();
    }

    /** 同上，附帶尾數折讓。 */
    @Transactional
    public CheckoutAmount previewWallet(Long appointmentId) {
        Appointment appointment = appointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new PaymentException(ErrorCode.NOT_FOUND, "找不到該預約"));
        double discount = walletService.getWallet(appointment.getUser().getUsername()).getDiscount();
        return walletAmount(appointment, discount);
    }

    // ── 結帳金額計算（擇優規則見 DiscountCalculator）──────────────────────

    /** 計價用的項目：優先用到店開單的實際項目；沒有的話退回顧客線上勾選的項目。 */
    private record PriceLine(double price, PerformanceCategory category, boolean tierAddon,
                             boolean memberDiscountEligible) {
    }

    private List<PriceLine> priceLines(Appointment appointment) {
        List<AppointmentItem> checkinItems = appointmentItemRepository.findByAppointmentId(appointment.getId());
        if (checkinItems.isEmpty()) {
            Map<Long, Integer> locked = petComboLockService.lockedPrices(
                    petComboLockService.findPet(appointment.getUser(), appointment.getPetName()).orElse(null));
            return appointment.getSelectedItems().stream()
                    .map(item -> new PriceLine(PetComboLockService.priceFor(locked, item),
                            item.getPerformanceCategory(), item.isTierAddon(), item.isDiscountEligible()))
                    .toList();
        }
        // 開單項目的會員折扣資格以服務項目目前的設定為準；零售商品、自訂項目（沒有對應服務項目）不打折，
        // 服務項目已被刪除時視為可打折
        Map<Long, GroomingItem> sourceById = groomingItemRepository.findAllById(checkinItems.stream()
                        .map(AppointmentItem::getGroomingItemId).filter(Objects::nonNull).distinct().toList())
                .stream().collect(Collectors.toMap(GroomingItem::getId, gi -> gi));
        return checkinItems.stream()
                .map(item -> {
                    GroomingItem source = item.getGroomingItemId() != null ? sourceById.get(item.getGroomingItemId()) : null;
                    return new PriceLine(item.getPrice(), item.getPerformanceCategory(),
                            source != null && source.isTierAddon(),
                            item.getGroomingItemId() != null && (source == null || source.isDiscountEligible()));
                })
                .toList();
    }

    /** 儲值金付款：逐項目在服務促銷與會員折扣之間擇優，不疊加。 */
    private CheckoutAmount walletAmount(Appointment appointment, double memberDiscountRate) {
        EligibleOffers offers = discountCalculator.eligibleOffers(appointment);
        return offers.total(priceLines(appointment).stream()
                .map(line -> offers.resolve(line.price(), line.category(), line.tierAddon(),
                        line.memberDiscountEligible(), memberDiscountRate))
                .toList());
    }

    /** 非儲值金付款：只套用服務促銷；沒有任何促銷資格時就是預約金額。 */
    private CheckoutAmount standardAmount(Appointment appointment, PaymentMethod method) {
        EligibleOffers offers = discountCalculator.eligibleOffers(appointment);
        if (offers.isEmpty()) {
            return CheckoutAmount.undiscounted(method.calculateFinalAmount(appointment.getTotalAmount()));
        }
        CheckoutAmount total = offers.total(priceLines(appointment).stream()
                .map(line -> offers.resolve(line.price(), line.category(), line.tierAddon(), false, 1.0))
                .toList());
        return new CheckoutAmount(method.calculateFinalAmount(total.amount()), total.tailRounding());
    }

    /** 付款時間在 from（含）～to（不含）之間的已付款預約結帳交易（不含待確認的匯款）。 */
    public List<Transaction> findPaidTransactionsBetween(LocalDateTime from, LocalDateTime to) {
        return transactionRepository.findByPaidTrueAndPaymentTimeGreaterThanEqualAndPaymentTimeLessThan(from, to);
    }
}
