package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.MemberAnonymizePreview;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.DepositPaymentStatus;
import com.petgrooming.pet_system.enums.DepositRefundStatus;
import com.petgrooming.pet_system.enums.TopUpStatus;
import com.petgrooming.pet_system.exception.ErrorCode;
import com.petgrooming.pet_system.exception.MemberException;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.DepositPayment;
import com.petgrooming.pet_system.model.GroomingNotePhoto;
import com.petgrooming.pet_system.model.Pet;
import com.petgrooming.pet_system.model.PetGroomingNote;
import com.petgrooming.pet_system.model.TopUpRequest;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.AssistantMessageRepository;
import com.petgrooming.pet_system.repository.DepositPaymentRepository;
import com.petgrooming.pet_system.repository.GroomingNotePhotoRepository;
import com.petgrooming.pet_system.repository.OperationLogRepository;
import com.petgrooming.pet_system.repository.PetGroomingNoteRepository;
import com.petgrooming.pet_system.repository.PetRepository;
import com.petgrooming.pet_system.repository.SignatureRecordRepository;
import com.petgrooming.pet_system.repository.TopUpRequestRepository;
import com.petgrooming.pet_system.repository.UserRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import com.petgrooming.pet_system.repository.WalletRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 會員匿名化：顧客依個資法要求刪除資料時使用，無法復原。
 *
 * 不直接刪除會員，是因為交易、儲值異動、積分都連到這位會員，刪掉會讓歷史帳務對不起來。
 * 做法是清掉所有能認出本人的內容，只留編號、日期、服務項目與金額。
 */
@Service
@RequiredArgsConstructor
public class MemberPrivacyService {

    static final String ANONYMOUS_NAME = "已匿名會員";
    private static final String CLEARED_NOTE = "（已匿名化，內容清除）";
    private static final Set<AppointmentStatus> FINISHED =
            Set.of(AppointmentStatus.COMPLETED, AppointmentStatus.CANCELLED);

    private final UserRepository userRepository;
    private final PetRepository petRepository;
    private final PetGroomingNoteRepository petGroomingNoteRepository;
    private final GroomingNotePhotoRepository groomingNotePhotoRepository;
    private final AppointmentRepository appointmentRepository;
    private final WalkInOrderRepository walkInOrderRepository;
    private final WalletRepository walletRepository;
    private final TopUpRequestRepository topUpRequestRepository;
    private final DepositPaymentRepository depositPaymentRepository;
    private final AssistantMessageRepository assistantMessageRepository;
    private final OperationLogRepository operationLogRepository;
    private final SignatureRecordRepository signatureRecordRepository;
    private final PasswordEncoder passwordEncoder;
    private final CloudinaryService cloudinaryService;
    private final GoogleCalendarService googleCalendarService;

    /** 資料庫以外的副本：雲端照片與 Google 日曆事件，要等交易成功後才刪。 */
    public record ExternalCopies(String newUsername, List<String> photoIds, List<String> calendarEventIds) {
        public ExternalCopies {
            photoIds = List.copyOf(photoIds);
            calendarEventIds = List.copyOf(calendarEventIds);
        }
    }

    @Transactional(readOnly = true)
    public MemberAnonymizePreview preview(String username) {
        User member = getMember(username);
        List<Appointment> appointments = appointmentRepository.findByUserId(member.getId());
        List<WalkInOrder> orders = walkInOrderRepository.findByMemberId(member.getId());
        long signatures = appointments.stream().filter(a -> a.getContractSignatureImage() != null).count()
                + appointments.stream().filter(a -> a.getFinalCheckSignatureImage() != null).count()
                + orders.stream().filter(o -> o.getFinalCheckSignatureImage() != null).count();
        return new MemberAnonymizePreview(member.getUsername(), member.getName(),
                petRepository.findByOwnerId(member.getId()).size(), appointments.size(), orders.size(),
                (int) signatures, blockers(member, appointments, orders));
    }

    /**
     * @param keepSignatures true：保留契約與核對簽名圖片（有消費爭議、或還在需要舉證的期間內）
     * @return 交易成功後要再呼叫 {@link #deleteExternalCopies} 刪除的外部副本
     */
    @Transactional
    public ExternalCopies anonymize(String username, boolean keepSignatures) {
        User member = getMember(username);
        walletRepository.lockByUserId(member.getId());
        List<Appointment> appointments = appointmentRepository.findByUserId(member.getId());
        List<WalkInOrder> orders = walkInOrderRepository.findByMemberId(member.getId());
        List<String> blockers = blockers(member, appointments, orders);
        if (!blockers.isEmpty()) {
            throw new MemberException("還不能匿名化：" + String.join("；", blockers));
        }

        String oldUsername = member.getUsername();
        String oldName = member.getName();
        String newUsername = "anonymized_" + member.getId();
        Set<String> photoIds = new LinkedHashSet<>();
        List<String> eventIds = new ArrayList<>();

        petRepository.findByOwnerId(member.getId()).forEach(pet -> clearPet(pet, photoIds));
        for (Appointment a : appointments) {
            if (a.getGoogleCalendarEventId() != null) {
                eventIds.add(a.getGoogleCalendarEventId());
            }
            clearAppointment(a, keepSignatures);
        }
        orders.forEach(order -> clearOrder(order, keepSignatures));
        for (TopUpRequest request : topUpRequestRepository.findByUserId(member.getId())) {
            request.setLastFiveDigits(null);
            request.setRemitNote(null);
        }
        for (DepositPayment payment : depositPaymentRepository.findByUserId(member.getId())) {
            payment.setLastFiveDigits(null);
            payment.setRemitNote(null);
        }
        if (!keepSignatures) {
            signatureRecordRepository.deleteByMemberId(member.getId());
        }
        clearMember(member, newUsername);
        userRepository.saveAndFlush(member);

        assistantMessageRepository.deleteByUserId(member.getId());
        operationLogRepository.renameActor(oldUsername, oldName, newUsername, ANONYMOUS_NAME);
        operationLogRepository.renameTarget(oldUsername, newUsername);
        return new ExternalCopies(newUsername, List.copyOf(photoIds), eventIds);
    }

    /** 回傳沒刪成功的件數；失敗的要請店家到 Cloudinary 或 Google 日曆手動刪除。 */
    public int deleteExternalCopies(ExternalCopies copies) {
        int failed = 0;
        for (String photoId : copies.photoIds()) {
            failed += cloudinaryService.delete(photoId) ? 0 : 1;
        }
        for (String eventId : copies.calendarEventIds()) {
            failed += googleCalendarService.deleteEventById(eventId) ? 0 : 1;
        }
        return failed;
    }

    private User getMember(String username) {
        User member = userRepository.findByUsername(username)
                .orElseThrow(() -> new MemberException(ErrorCode.NOT_FOUND, "找不到這位會員"));
        if (!member.isCustomer()) {
            throw new MemberException("只能匿名化會員，員工帳號請用停用");
        }
        if (member.isAnonymized()) {
            throw new MemberException("這位會員已經匿名化過了");
        }
        return member;
    }

    /** 錢還沒算清楚、服務還沒做完就清掉身分，之後會找不到人退費或聯絡。 */
    private List<String> blockers(User member, List<Appointment> appointments, List<WalkInOrder> orders) {
        List<String> blockers = new ArrayList<>();
        walletRepository.findByUserId(member.getId())
                .filter(w -> w.getBalance() != null && w.getBalance() != 0)
                .ifPresent(w -> blockers.add("儲值金還有餘額，請先退費並把餘額調整為 0"));
        long active = appointments.stream().filter(a -> !FINISHED.contains(a.getStatus())).count();
        if (active > 0) {
            blockers.add("還有 " + active + " 筆未完成的預約，請先完成或取消");
        }
        if (appointments.stream().anyMatch(a -> a.depositCredit() > 0
                || a.getDepositRefundStatus() == DepositRefundStatus.PENDING)) {
            blockers.add("還有未折抵或待退款的訂金，請先處理");
        }
        if (orders.stream().anyMatch(o -> !o.isPaid())) {
            blockers.add("還有未結帳的現場單，請先結帳或取消");
        }
        if (topUpRequestRepository.findByUserId(member.getId()).stream()
                .anyMatch(t -> t.getStatus() == TopUpStatus.PENDING)) {
            blockers.add("還有待審核的儲值申請，請先處理");
        }
        if (!depositPaymentRepository.findByUserIdAndStatus(member.getId(), DepositPaymentStatus.PENDING).isEmpty()) {
            blockers.add("還有待核帳的訂金匯款，請先處理");
        }
        return blockers;
    }

    private void clearMember(User member, String newUsername) {
        member.setUsername(newUsername);
        member.setPassword(passwordEncoder.encode(UUID.randomUUID().toString()));
        member.setSwitchPin(null);
        member.setName(ANONYMOUS_NAME);
        member.setEmail(null);
        member.setPhone(null);
        member.setLineUserId(null);
        member.setNotifyLineUserId(null);
        member.setAge(null);
        member.setOccupation(null);
        member.setResidenceArea(null);
        member.setMailingAddress(null);
        member.setEmergencyContactName(null);
        member.setEmergencyContactPhone(null);
        member.setEmergencyContactRelation(null);
        member.setAdminNote(null);
        member.setIsActive(false);
        member.setAnonymizedAt(LocalDateTime.now());
    }

    private void clearPet(Pet pet, Set<String> photoIds) {
        addIfPresent(photoIds, pet.getPhotoPublicId());
        pet.setPhotoUrl(null);
        pet.setPhotoPublicId(null);
        pet.setOwnerPhone(null);
        pet.setNotes(null);
        pet.setChipNumber(null);
        pet.setHealthHistoryOther(null);
        pet.setBirthday(null);
        pet.setPhotoShareConsent(false);
        pet.setPhotoShareSignedAt(null);
        pet.setFoodAllergyNote(null);
        pet.setDesignatedVetName(null);
        pet.setDesignatedVetAddress(null);
        pet.setDesignatedVetPhone(null);
        pet.setDeleted(true);

        List<PetGroomingNote> notes = petGroomingNoteRepository.findByPetIdOrderByServiceDateDescCreatedAtDesc(pet.getId());
        for (PetGroomingNote note : notes) {
            addIfPresent(photoIds, note.getPhotoPublicId());
            note.setNote(CLEARED_NOTE);
            note.setPhotoUrl(null);
            note.setPhotoPublicId(null);
        }
        if (!notes.isEmpty()) {
            List<GroomingNotePhoto> photos = groomingNotePhotoRepository.findByNoteIdInOrderBySortOrderAscIdAsc(
                    notes.stream().map(PetGroomingNote::getId).toList());
            photos.forEach(photo -> addIfPresent(photoIds, photo.getPhotoPublicId()));
            groomingNotePhotoRepository.deleteAll(photos);
        }
    }

    private static void clearAppointment(Appointment a, boolean keepSignatures) {
        a.setInternalNote(null);
        a.setMemberNote(null);
        a.setFinalCheckNote(null);
        a.setCancelReason(null);
        a.setGoogleCalendarEventId(null);
        if (!keepSignatures) {
            a.setContractSignatureImage(null);
            a.setFinalCheckSignatureImage(null);
        }
    }

    private static void clearOrder(WalkInOrder order, boolean keepSignatures) {
        order.setNote(null);
        order.setFinalCheckNote(null);
        if (!keepSignatures) {
            order.setFinalCheckSignatureImage(null);
        }
    }

    private static void addIfPresent(Set<String> ids, String id) {
        if (id != null && !id.isBlank()) {
            ids.add(id);
        }
    }
}
