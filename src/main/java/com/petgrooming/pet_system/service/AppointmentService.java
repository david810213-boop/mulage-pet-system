package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.config.StoreRules;
import com.petgrooming.pet_system.config.BusinessHours;
import com.petgrooming.pet_system.dto.AppointmentAdminResponse;
import com.petgrooming.pet_system.dto.AppointmentRequest;
import com.petgrooming.pet_system.dto.AppointmentResponse;
import com.petgrooming.pet_system.dto.CancelAppointmentRequest;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.CoatType;
import com.petgrooming.pet_system.enums.DogWeightTier;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.exception.AppointmentException;
import com.petgrooming.pet_system.exception.ErrorCode;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.GroomingItem; // ⚡ 確保引入的是你動態管理的 Entity 類別
import com.petgrooming.pet_system.model.Pet;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.AppointmentItemRepository;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.GroomingItemRepository; // ⚡ 注入 Repository 來查資料庫
import com.petgrooming.pet_system.repository.PerformanceRecordRepository;
import com.petgrooming.pet_system.repository.PetRepository;
import com.petgrooming.pet_system.repository.UserRepository;
import com.petgrooming.pet_system.utils.ContractInfo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 預約：建立（時段名額、契約簽名、首次評估）、取消、確認、店家備註。
 *
 * 其他職責分在：{@link AppointmentQueryService}（查詢、可預約時段）、
 * {@link AppointmentCheckInService}（到店開單、開始與結束服務、核對）、
 * {@link AppointmentItemService}（結帳前編輯項目、經手人與積分）、
 * {@link AppointmentDetailService}（預約明細）、{@link AppointmentNotificationService}（LINE 通知）、
 * {@link AppointmentListService}（列表篩選）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AppointmentService {

    private final AppointmentRepository appointmentRepository;
    private final AppointmentNotificationService appointmentNotificationService; // LINE 通知
    private final UserRepository userRepository;
    private final PetRepository petRepository;
    private final GroomingItemRepository groomingItemRepository; // 服務項目價格
    private final GoogleCalendarService googleCalendarService; // Google 日曆串接
    private final SlotCapacityService slotCapacityService; // 時段名額控管
    private final DefaultSlotCapacityTemplateService slotTemplateService;
    private final ClosedDateService closedDateService; // 公休日設定
    private final PetConsumptionHistoryService petConsumptionHistoryService; // 僅限既有客戶項目判斷
    private final BookingDepositService bookingDepositService; // 預約訂金
    private final WalletService walletService; // 儲值金會員臨時取消扣款
    private final PetComboLockService petComboLockService; // 固定組合（客製化鎖定）
    private final OnlineBookingService onlineBookingService; // 顧客線上預約開關
    private final SignatureRecordService signatureRecordService; // 契約簽名留存
    private final AppointmentItemRepository appointmentItemRepository;
    private final PerformanceRecordRepository performanceRecordRepository;

    // 營業時間／時段格線（共用 BusinessHours）
    private static final LocalTime OPENING = BusinessHours.OPENING;
    private static final LocalTime CLOSING = BusinessHours.CLOSING;

    @Transactional
    public AppointmentResponse book(AppointmentRequest req, String username) {
        return book(req, username, false);
    }

    /**
     * 建立預約。顧客自己在 LIFF 預約時 staffAssisted 為 false；店員代客預約為 true（可預約當天、初次預約可選項目）。
     *
     * 整個流程在同一個交易內：時段名額在檢查項目之前就先扣，之後任何一步失敗都會整筆退回，名額不會被佔走。
     * 檢查順序即錯誤訊息的優先順序，調整前請確認不會改變使用者看到的訊息。
     */
    @Transactional
    public AppointmentResponse book(AppointmentRequest req, String username, boolean staffAssisted) {
        return book(req, username, staffAssisted, username);
    }

    /**
     * @param operatorUsername 實際送出的登入帳號。員工代客預約時顧客不在現場、無法簽名，不簽定型化契約；
     *                         會員自己用網頁版預約（staffAssisted 也是 true）仍然要簽。
     */
    @Transactional
    public AppointmentResponse book(AppointmentRequest req, String username, boolean staffAssisted,
                                    String operatorUsername) {
        if (!staffAssisted && !onlineBookingService.isEnabled()) {
            throw new AppointmentException(OnlineBookingService.CLOSED_MESSAGE);
        }
        validateBookingDate(req.getDate(), staffAssisted);
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new AppointmentException(ErrorCode.NOT_FOUND, "找不到使用者"));
        Pet pet = findOwnedPet(req.getPetId(), user);
        validateTimeSlot(req);
        if (!staffAssisted) {
            // 名額是按時段格線計算的，格線以外的時間會繞過額滿與物種限制
            if (!slotTemplateService.generateStandardSlotTimes().contains(req.getStartTime())) {
                throw new AppointmentException("請從畫面上的時段選擇預約時間");
            }
            requireGapForLargeCoatedDog(user, pet, req.getDate(), req.getStartTime());
        }
        User operator = operatorUsername.equals(username) ? user
                : userRepository.findByUsername(operatorUsername).orElse(user);
        boolean contractRequired = !(staffAssisted && operator.isStaffOrAdmin());
        String signature = contractRequired ? requireContractSignature(req.getContractSignatureData()) : null;

        reserveSlotFor(pet, req.getDate(), req.getStartTime());

        boolean returningPet = petConsumptionHistoryService.hasPriorPaidService(user.getId(), pet.getName(), null);
        boolean assessment = isFirstVisitAssessment(req, returningPet, staffAssisted);
        if (assessment) {
            rejectIfAssessmentPending(user, pet);
        }
        List<GroomingItem> items = assessment ? new ArrayList<>() : withComboItems(pet,
                resolveBookableItems(req.getSelectedItems(), returningPet, petComboLockService.activeComboItems(pet)));

        Appointment appointment = newAppointment(req, user, pet, items, signature, assessment, staffAssisted);
        if (staffAssisted && !operator.getId().equals(user.getId())) {
            appointment.setBookedByStaff(operator);
        }
        appointment.setBookedAt(LocalDateTime.now());
        Appointment saved = appointmentRepository.save(appointment);
        if (contractRequired) {
            signatureRecordService.recordContract(saved, operator);
        }
        int depositDue = bookingDepositService.applyAfterBooking(saved, pet, returningPet);
        log.info("[預約建立] #{} 寫入完成：金額 {}，項目 {} 項，待付訂金 {}",
                saved.getId(), saved.getTotalAmount(), items.size(), depositDue);

        appointmentNotificationService.notifyBooked(saved, user, pet, req, depositDue);
        return AppointmentResponse.from(saved);
    }

    /**
     * 任何人都不能預約過去的日期；顧客線上只能預約三日後的時段（店家公告《預約須知》），
     * 更近的時段請聯繫官方 LINE，由店員代客預約。
     */
    private static void validateBookingDate(LocalDate date, boolean staffAssisted) {
        if (date == null || date.isBefore(LocalDate.now())) {
            throw new AppointmentException("不能預約已經過去的日期，請重新選擇");
        }
        if (!staffAssisted && date.isBefore(earliestOnlineBookingDate())) {
            throw new AppointmentException("線上預約開放" + StoreRules.ONLINE_BOOKING_MIN_DAYS_AHEAD
                    + "日後的時段，如需預約三日內的時段，請聯繫官方 LINE 客服或致電 0902-301-820，由專人協助安排");
        }
    }

    /** 顧客線上可以預約的最早日期。 */
    public static LocalDate earliestOnlineBookingDate() {
        return LocalDate.now().plusDays(StoreRules.ONLINE_BOOKING_MIN_DAYS_AHEAD);
    }

    /** 寵物必須存在且屬於預約人；不屬於時回同樣的訊息，不透露寵物是否存在。 */
    /**
     * 同一位會員同一天的預約裡，只要有一方是中大型犬以上的中長毛／長毛，兩筆的開始時間就要相隔
     * {@link StoreRules#LARGE_COATED_DOG_MIN_GAP_MINUTES} 分鐘以上（店家人力安排）。只限顧客線上預約，
     * 店員代客預約可以彈性安排。
     */
    private void requireGapForLargeCoatedDog(User user, Pet pet, LocalDate date, LocalTime start) {
        List<Appointment> sameDay = appointmentRepository.findByUserIdAndDateAndStatusNotOrderByIdAsc(
                user.getId(), date, AppointmentStatus.CANCELLED);
        if (sameDay.isEmpty()) {
            return;
        }
        boolean newIsLarge = isLargeCoatedDog(pet);
        // 預約只記毛孩名字（快照），用飼主名下同名的毛孩判斷體型
        Set<String> largeNames = petRepository.findByOwnerId(user.getId()).stream()
                .filter(AppointmentService::isLargeCoatedDog).map(Pet::getName).collect(Collectors.toSet());
        for (Appointment other : sameDay) {
            boolean otherIsLarge = largeNames.contains(other.getPetName());
            if (!newIsLarge && !otherIsLarge) {
                continue;
            }
            long gap = Math.abs(Duration.between(other.getStartTime(), start).toMinutes());
            if (gap < StoreRules.LARGE_COATED_DOG_MIN_GAP_MINUTES) {
                throw new AppointmentException("同一天預約 17 公斤以上中長毛或長毛的狗狗，跟其他毛孩的時段需間隔 "
                        + StoreRules.LARGE_COATED_DOG_MIN_GAP_MINUTES / 60 + " 小時以上（您已預約 "
                        + other.getPetName() + " " + other.getStartTime() + "）。"
                        + "請改選其他時段，或聯繫官方 LINE 客服協助預約");
            }
        }
    }

    static boolean isLargeCoatedDog(Pet pet) {
        return pet.getPetType() == PetType.DOG
                && pet.getWeight() != null
                && DogWeightTier.forWeight(pet.getWeight()).compareTo(DogWeightTier.MEDIUM_LARGE) >= 0
                && (pet.getCoatType() == CoatType.MEDIUM || pet.getCoatType() == CoatType.LONG);
    }

    private Pet findOwnedPet(Long petId, User user) {
        Pet pet = petRepository.findById(petId)
                .orElseThrow(() -> new AppointmentException("找不到寵物，請先至「我的寵物」新增後再預約"));
        if (!pet.getOwner().getId().equals(user.getId())) {
            throw new AppointmentException("找不到寵物，請先至「我的寵物」新增後再預約");
        }
        return pet;
    }

    /** 公休日、營業時間、起訖順序，以及當天預約不能選已經過去的時段。 */
    private void validateTimeSlot(AppointmentRequest req) {
        if (closedDateService.isClosed(req.getDate())) {
            throw new AppointmentException("該日為公休日，恕不開放預約，請選擇其他日期");
        }
        if (req.getStartTime().isBefore(OPENING) || req.getEndTime().isAfter(CLOSING)) {
            throw new AppointmentException(
                    "超出營業時間！請輸入 " + OPENING + " – " + CLOSING + " 之間的時間");
        }
        if (!req.getEndTime().isAfter(req.getStartTime())) {
            throw new AppointmentException("結束時間必須晚於開始時間");
        }
        if (req.getDate().isEqual(LocalDate.now()) && !req.getStartTime().isAfter(LocalTime.now())) {
            throw new AppointmentException("這個時段已經過了，請選擇還沒開始的時段");
        }
    }

    /**
     * 定型化契約必須有實際簽名。空白畫布匯出的 data URL 通常只有一兩百字元，
     * 有筆劃的簽名會明顯更長，以長度門檻判斷是否真的簽了名。
     */
    private static String requireContractSignature(String signatureData) {
        String signature = signatureData == null ? "" : signatureData.trim();
        if (!signature.startsWith("data:image") || signature.length() < StoreRules.MIN_SIGNATURE_LENGTH) {
            throw new AppointmentException("請詳閱定型化契約，並在簽名板上親筆簽名後再送出預約");
        }
        if (signature.length() > StoreRules.MAX_SIGNATURE_LENGTH) {
            throw new AppointmentException("簽名圖片太大，請清除後重新簽名");
        }
        return signature;
    }

    /**
     * 佔用一個時段名額。時段可限定只開放特定物種（避免同時段狗貓混雜），
     * 這個限制關乎實際在店裡的寵物，因此店員代客預約也要遵守。
     */
    private void reserveSlotFor(Pet pet, LocalDate date, LocalTime startTime) {
        slotCapacityService.ensureSlot(date, startTime);
        PetType allowedPetType = slotCapacityService.getAllowedPetType(date, startTime);
        if (allowedPetType != null && allowedPetType != pet.getPetType()) {
            throw new AppointmentException(
                    "此時段目前僅開放" + allowedPetType.getDescription() + "預約，請選擇其他時段");
        }
        slotCapacityService.reserve(date, startTime);
    }

    /**
     * 初次預約（這隻毛孩沒有已付款紀錄）只選時段，由店家到店評估報價：
     * 顧客自己預約一律如此；店員代客預約若沒選項目也是，有選項目則照一般流程。
     */
    private static boolean isFirstVisitAssessment(AppointmentRequest req, boolean returningPet, boolean staffAssisted) {
        boolean noItems = req.getSelectedItems() == null || req.getSelectedItems().isEmpty();
        return !returningPet && (!staffAssisted || noItems);
    }

    /** 同一隻毛孩的初次預約還沒完成前，不能再送出另一筆初次預約。 */
    private void rejectIfAssessmentPending(User user, Pet pet) {
        boolean pending = appointmentRepository
                .findByUserIdAndPetNameAndFirstVisitAssessmentTrueAndPaidFalse(user.getId(), pet.getName())
                .stream().anyMatch(a -> !a.isCancelled());
        if (pending) {
            throw new AppointmentException("「" + pet.getName() + "」已經有一筆初次預約還沒完成，"
                    + "完成第一次美容後就能再預約；如需改時間請聯繫官方 LINE");
        }
    }

    /**
     * 把前端送來的項目代碼換成資料庫中仍在販售的項目，並檢查「僅限既有客戶」的項目。
     * 回傳可變清單：交給 Hibernate 寫入多對多關聯時不能是唯讀清單（曾因此導致預約寫入後沒有項目）。
     */
    /** 固定組合一律帶入（顧客線上不能移除），已經選了的不重複加。 */
    private List<GroomingItem> withComboItems(Pet pet, List<GroomingItem> items) {
        List<GroomingItem> result = new ArrayList<>(items);
        for (GroomingItem comboItem : petComboLockService.activeComboItems(pet)) {
            if (result.stream().noneMatch(i -> i.getId().equals(comboItem.getId()))) {
                result.add(comboItem);
            }
        }
        return result;
    }

    private List<GroomingItem> resolveBookableItems(List<String> itemCodes, boolean returningPet,
                                                    List<GroomingItem> comboItems) {
        if ((itemCodes == null || itemCodes.isEmpty()) && !comboItems.isEmpty()) {
            return new ArrayList<>();
        }
        if (itemCodes == null || itemCodes.isEmpty()) {
            throw new AppointmentException("請至少選擇一項美容服務項目！");
        }
        List<GroomingItem> items = new ArrayList<>();
        for (String itemCode : itemCodes) {
            items.add(groomingItemRepository.findByItemCodeAndIsDeletedFalse(itemCode)
                    .orElseThrow(() -> new AppointmentException("服務項目已下架或不存在：" + itemCode)));
        }
        log.info("[預約建立] 收到項目代碼 {} → 實際項目 {}", itemCodes,
                items.stream().map(i -> i.getItemCode() + "=$" + i.getPrice()).toList());
        for (GroomingItem item : items) {
            if (item.isRequiresExistingCustomer() && !returningPet) {
                throw new AppointmentException("「" + item.getName() + "」僅限既有客戶，這隻寵物還沒有消費紀錄，無法預約此項目");
            }
        }
        return items;
    }

    /**
     * 當天預約、店員代客預約（時間已經跟客人講好）直接視為已確認，顧客馬上收到確認通知、同步 Google 日曆；
     * 顧客線上預約的其他日期等店家確認時間。需要訂金的預約之後由訂金流程改成待付訂金。
     * 品項是快照：之後服務項目改名或改價，不影響這筆預約。
     */
    private Appointment newAppointment(AppointmentRequest req, User user, Pet pet, List<GroomingItem> items,
                                       String signature, boolean assessment, boolean staffAssisted) {
        boolean confirmed = staffAssisted || req.getDate().isEqual(LocalDate.now());
        Map<Long, Integer> locked = petComboLockService.lockedPrices(pet);
        int total = items.stream().mapToInt(i -> PetComboLockService.priceFor(locked, i)).sum();
        Appointment appointment = Appointment.builder()
                .user(user)
                .petName(pet.getName())
                .petType(pet.getPetType().name())
                .date(req.getDate())
                .startTime(req.getStartTime())
                .endTime(req.getEndTime())
                .selectedItems(items)
                .totalAmount(total)
                .paid(false)
                .status(confirmed ? AppointmentStatus.CONFIRMED : AppointmentStatus.PENDING_CONFIRM)
                .confirmedTime(confirmed ? LocalDateTime.now() : null)
                .contractSignatureImage(signature)
                .contractAgreedAt(signature != null ? LocalDateTime.now() : null)
                .contractVersion(signature != null ? ContractInfo.VERSION : null)
                .photoShareConsent(signature != null && Boolean.TRUE.equals(req.getPhotoShareConsent()))
                .depositNoticeAgreedAt(Boolean.TRUE.equals(req.getDepositNoticeAgreed()) ? LocalDateTime.now() : null)
                .firstVisitAssessment(assessment)
                .build();
        if (req.getStaffId() != null) {
            userRepository.findById(req.getStaffId()).ifPresent(appointment::setStaff);
        }
        return appointment;
    }

    @Transactional
    public AppointmentResponse cancel(Long appointmentId, CancelAppointmentRequest req, String username) {
        // 先鎖住這筆預約，同時送出兩次取消時依序執行，名額與扣款不會重複處理
        appointmentRepository.lockPaidById(appointmentId);
        Appointment appointment = appointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new AppointmentException(ErrorCode.NOT_FOUND, "找不到該預約"));

        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new AppointmentException(ErrorCode.NOT_FOUND, "找不到使用者"));

        boolean isOwner = appointment.getUser().getId().equals(user.getId());
        boolean isStaffOrAdmin = user.isStaffOrAdmin();

        if (!isOwner && !isStaffOrAdmin) {
            throw new AppointmentException(ErrorCode.FORBIDDEN, "權限不足：只能取消自己的預約");
        }

        if (appointment.isCancelled()) {
            throw new AppointmentException("此預約已經是取消狀態");
        }
        if (!isStaffOrAdmin && (appointment.getStatus() == AppointmentStatus.IN_PROGRESS
                || appointment.getStatus() == AppointmentStatus.COMPLETED)) {
            throw new AppointmentException("服務已經開始，無法自行取消，請洽店員協助");
        }

        // 已結帳的預約需先走退款流程，暫不開放直接取消，避免金流/績效資料不一致
        if (appointment.isPaid()) {
            throw new AppointmentException("此預約已完成結帳，無法直接取消，請先處理退款");
        }

        // 已付訂金的取消涉及退款比例與退款帳戶，依公告請顧客透過官方 LINE 由店員處理
        if (!isStaffOrAdmin && appointment.depositCredit() > 0) {
            throw new AppointmentException("此預約已支付訂金，如需取消請聯繫官方 LINE 客服，由專人協助辦理退款");
        }
        boolean storeCause = isStaffOrAdmin && req != null && Boolean.TRUE.equals(req.getStoreCause());
        int lateCancelCharge = isStaffOrAdmin && req != null && req.getLateCancelCharge() != null
                ? req.getLateCancelCharge() : 0;
        if (lateCancelCharge < 0) {
            throw new AppointmentException("扣款金額不能是負數");
        }
        if (lateCancelCharge > 0 && storeCause) {
            throw new AppointmentException("店家因素取消不扣儲值金");
        }
        // 店家規範：儲值金會員（免付訂金）24 小時內取消或未到店，從儲值金扣精緻洗（或大美容）費用的三成。
        // 扣多少由店員確認（取消表單會帶入建議金額，見 AppointmentQueryService.suggestedLateCancelCharge），
        // 所以 24 小時內的取消改由店員處理
        if (!isStaffOrAdmin && isWithinLateCancelWindow(appointment)
                && hasWalletBalance(appointment.getUser().getUsername())) {
            throw new AppointmentException("預約前 24 小時內取消，儲值金會員請聯繫官方 LINE 客服，由店家協助辦理");
        }

        appointment.setStatus(AppointmentStatus.CANCELLED);
        appointment.setCancelledAt(LocalDateTime.now());
        appointment.setCancelReason(req != null ? req.getReason() : null);
        appointment.setCancelledBy(isOwner
                ? "會員自行取消（" + user.getName() + "）"
                : "員工取消：" + user.getName());

        if (lateCancelCharge > 0) {
            walletService.deduct(appointment.getUser().getUsername(), lateCancelCharge, appointment.getId(),
                    "臨時取消扣款：預約 #" + appointment.getId() + "（" + appointment.getDate() + " "
                            + appointment.getPetName() + "）");
            appointment.setLateCancelCharge(lateCancelCharge);
        }

        // 釋放該時段名額，讓其他人可以遞補
        slotCapacityService.release(appointment.getDate(), appointment.getStartTime());

        // 已經到店開單才取消：服務沒有完成，開單項目與已發的積分一併刪除（跟退款、現場單取消相同），
        // 項目才不會留在待補經手人清單、經手人也不會拿到積分
        performanceRecordRepository.deleteAll(performanceRecordRepository.findByAppointmentId(appointment.getId()));
        appointmentItemRepository.deleteAll(appointmentItemRepository.findByAppointmentId(appointment.getId()));

        Appointment saved = appointmentRepository.save(appointment);

        log.info("[預約取消] #{}（{} {}）取消人：{}", appointment.getId(),
                appointment.getDate(), appointment.getStartTime(), appointment.getCancelledBy());

        // Google 日曆串接——取消的同時把店家日曆上對應的事件刪掉
        googleCalendarService.deleteEvent(saved);

        bookingDepositService.onCancelled(saved, storeCause);
        if (isOwner && !isStaffOrAdmin) {
            appointmentNotificationService.notifyStaffCustomerCancelled(saved);
        } else {
            appointmentNotificationService.sendStoreCancelled(saved, storeCause);
        }

        return AppointmentResponse.from(saved);
    }

    private boolean hasWalletBalance(String username) {
        Integer balance = walletService.getWallet(username).getBalance();
        return balance != null && balance > 0;
    }

    /** 預約開始前 24 小時內（含已過預約時間、未到店）。 */
    static boolean isWithinLateCancelWindow(Appointment appointment) {
        LocalDateTime start = LocalDateTime.of(appointment.getDate(), appointment.getStartTime());
        return !LocalDateTime.now().isBefore(start.minusHours(24));
    }

    // ── 店家設定預約備注（雙可見性）────────────────────────────────
    // 只更新有帶值的欄位；internalNote 僅後台可見，memberNote 會員可見。
    @Transactional
    public AppointmentAdminResponse setNotes(
            Long appointmentId, String internalNote, String memberNote, String username) {

        User staff = userRepository.findByUsername(username)
                .orElseThrow(() -> new AppointmentException(ErrorCode.NOT_FOUND, "找不到使用者"));
        if (!staff.isStaffOrAdmin()) {
            throw new AppointmentException(ErrorCode.FORBIDDEN, "權限不足：僅店家 / 員工可編輯備注");
        }

        Appointment appointment = appointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new AppointmentException(ErrorCode.NOT_FOUND, "找不到該預約"));

        if (internalNote != null)
            appointment.setInternalNote(internalNote);
        if (memberNote != null)
            appointment.setMemberNote(memberNote);

        Appointment saved = appointmentRepository.save(appointment);
        // 內部備註會顯示在日曆標題上，已經同步過的事件要跟著更新
        if (internalNote != null && saved.getStatus() == AppointmentStatus.CONFIRMED
                && saved.getGoogleCalendarEventId() != null) {
            googleCalendarService.syncEvent(saved);
        }
        return AppointmentAdminResponse.from(saved);
    }

    // ── 店家確認預約並敲定最後時間────────────────────────────────
    // confirmedTime 由店家傳入（可與原申請時間不同）；狀態轉為 CONFIRMED。
    @Transactional
    public AppointmentResponse confirm(Long appointmentId, LocalDateTime confirmedTime, String username) {
        User staff = userRepository.findByUsername(username)
                .orElseThrow(() -> new AppointmentException(ErrorCode.NOT_FOUND, "找不到使用者"));
        if (!staff.isStaffOrAdmin()) {
            throw new AppointmentException(ErrorCode.FORBIDDEN, "權限不足：僅店家 / 員工可確認預約");
        }

        Appointment appointment = appointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new AppointmentException(ErrorCode.NOT_FOUND, "找不到該預約"));

        if (appointment.isCancelled()) {
            throw new AppointmentException("此預約已取消，無法確認");
        }
        if (appointment.isAwaitingDeposit()) {
            throw new AppointmentException("這筆預約還沒收到訂金，請先到「訂金核帳」確認入帳，或在該頁免收訂金");
        }

        appointment.setStatus(AppointmentStatus.CONFIRMED);
        appointment.setConfirmedTime(confirmedTime != null ? confirmedTime : LocalDateTime.now());
        Appointment saved = appointmentRepository.save(appointment);

        // 用官方 LINE 通知會員「預約已確認」
        appointmentNotificationService.sendConfirmedNotify(saved);

        // Google 日曆串接——確認的同時同步進店家共用日曆
        googleCalendarService.syncEvent(saved);
        appointmentRepository.save(saved); // 補存 googleCalendarEventId

        return AppointmentResponse.from(saved);
    }

    // ── 改期（店家操作）────────────────────────────────────────────────
    // 已付訂金的預約依公告只能在預約前 72 小時以上改期一次，訂金跟著轉到新日期；沒有訂金的預約不限。
    @Transactional
    public AppointmentResponse reschedule(Long appointmentId, LocalDate newDate, LocalTime newStart, String username) {
        User staff = userRepository.findByUsername(username)
                .orElseThrow(() -> new AppointmentException(ErrorCode.NOT_FOUND, "找不到使用者"));
        if (!staff.isStaffOrAdmin()) {
            throw new AppointmentException(ErrorCode.FORBIDDEN, "權限不足：僅店家 / 員工可改期");
        }
        Appointment appointment = appointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new AppointmentException(ErrorCode.NOT_FOUND, "找不到該預約"));
        if (appointment.isCancelled() || appointment.isPaid()
                || appointment.getStatus() == AppointmentStatus.IN_PROGRESS
                || appointment.getStatus() == AppointmentStatus.COMPLETED) {
            throw new AppointmentException("只有還沒開始服務的預約可以改期");
        }
        if (newDate == null || newStart == null) {
            throw new AppointmentException("請選擇新的日期與時間");
        }
        LocalDate oldDate = appointment.getDate();
        LocalTime oldStart = appointment.getStartTime();
        if (newDate.equals(oldDate) && newStart.equals(oldStart)) {
            throw new AppointmentException("新的時段和原本相同");
        }
        boolean hasDeposit = appointment.depositCredit() > 0;
        if (hasDeposit && !DepositPolicy.canRescheduleWithDeposit(
                oldDate.atTime(oldStart), LocalDateTime.now(), appointment.getRescheduleCount())) {
            throw new AppointmentException(appointment.getRescheduleCount() >= StoreRules.DEPOSIT_MAX_RESCHEDULES
                    ? "已付訂金的預約只能改期一次，這筆已經改期過了；如需取消請依退款規則辦理"
                    : "已付訂金的預約須在預約前 72 小時以上才能改期；如需取消請依退款規則辦理");
        }

        LocalTime newEnd = newStart.plusMinutes(
                Duration.between(oldStart, appointment.getEndTime()).toMinutes());
        AppointmentRequest probe = new AppointmentRequest();
        probe.setDate(newDate);
        probe.setStartTime(newStart);
        probe.setEndTime(newEnd);
        if (newDate.isBefore(LocalDate.now())) {
            throw new AppointmentException("不能改到已經過去的日期");
        }
        validateTimeSlot(probe);

        slotCapacityService.ensureSlot(newDate, newStart);
        PetType allowed = slotCapacityService.getAllowedPetType(newDate, newStart);
        if (allowed != null && !allowed.name().equals(appointment.getPetType())) {
            throw new AppointmentException("此時段目前僅開放" + allowed.getDescription() + "預約，請選擇其他時段");
        }
        slotCapacityService.reserve(newDate, newStart);
        slotCapacityService.release(oldDate, oldStart);

        appointment.setRescheduledFrom(oldDate + " " + oldStart);
        appointment.setDate(newDate);
        appointment.setStartTime(newStart);
        appointment.setEndTime(newEnd);
        appointment.setReminderSent(false);
        if (hasDeposit) {
            appointment.setRescheduleCount(appointment.getRescheduleCount() + 1);
        }
        Appointment saved = appointmentRepository.save(appointment);
        bookingDepositService.onRescheduled(saved, oldDate);
        log.info("[預約改期] #{} {} {} → {} {}（{}）", saved.getId(), oldDate, oldStart, newDate, newStart, staff.getName());

        if (saved.getStatus() == AppointmentStatus.CONFIRMED) {
            googleCalendarService.syncEvent(saved);
            appointmentRepository.save(saved);
        }
        appointmentNotificationService.sendRescheduled(saved);
        return AppointmentResponse.from(saved);
    }
}
