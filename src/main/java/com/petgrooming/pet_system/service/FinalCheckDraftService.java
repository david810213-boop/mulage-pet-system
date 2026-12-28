package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.FinalCheckDraftView;
import com.petgrooming.pet_system.dto.FirstVisitReply;
import com.petgrooming.pet_system.enums.FirstVisitAnswer;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.exception.BusinessException;
import com.petgrooming.pet_system.exception.ErrorCode;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.FinalCheckDraft;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.FinalCheckDraftRepository;
import com.petgrooming.pet_system.repository.UserRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 先保存核對單：結束服務後先把美容狀況備註與照片存起來，家長來接時打開核對頁只剩簽名與結帳。
 * 訂單項目在核對頁本來就是即時存檔，這裡只保存備註與照片。
 */
@Service
@RequiredArgsConstructor
public class FinalCheckDraftService {

    private static final int MAX_NOTE_LENGTH = 1000;

    private final FinalCheckDraftRepository draftRepository;
    private final AppointmentRepository appointmentRepository;
    private final WalkInOrderRepository walkInOrderRepository;
    private final UserRepository userRepository;
    private final GroomingNotePhotoService groomingNotePhotoService;
    private final ShampooFormulaPolicy formulaPolicy;

    @Transactional
    public void saveForAppointment(Long appointmentId, String note, String shampooFormula, List<String> photoUrls,
                                   List<String> photoPublicIds, String username) {
        saveForAppointment(appointmentId, note, shampooFormula, photoUrls, photoPublicIds, FirstVisitReply.NONE,
                username);
    }

    @Transactional
    public void saveForAppointment(Long appointmentId, String note, String shampooFormula, List<String> photoUrls,
                                   List<String> photoPublicIds, FirstVisitReply firstVisit, String username) {
        Appointment a = appointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "找不到該預約"));
        if (a.getStatus() != AppointmentStatus.IN_PROGRESS || !a.isServiceEndedDone()) {
            throw new BusinessException("請先點擊「結束服務」才能保存核對單");
        }
        if (a.isFinalCheckDone()) {
            throw new BusinessException("此預約已完成核對");
        }
        requireFormula(FinalCheckDraft.APPOINTMENT, appointmentId, formulaPolicy.requiredForAppointment(appointmentId),
                shampooFormula, a.getShampooFormula());
        save(FinalCheckDraft.APPOINTMENT, appointmentId, note, shampooFormula, photoUrls, photoPublicIds, firstVisit,
                username);
    }

    @Transactional
    public void saveForWalkIn(Long orderId, String note, String shampooFormula, List<String> photoUrls,
                              List<String> photoPublicIds, String username) {
        saveForWalkIn(orderId, note, shampooFormula, photoUrls, photoPublicIds, FirstVisitReply.NONE, username);
    }

    @Transactional
    public void saveForWalkIn(Long orderId, String note, String shampooFormula, List<String> photoUrls,
                              List<String> photoPublicIds, FirstVisitReply firstVisit, String username) {
        WalkInOrder o = walkInOrderRepository.findById(orderId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "找不到現場單 #" + orderId));
        if (o.isPaid() || !o.isServiceEndedDone()) {
            throw new BusinessException("請先點擊「結束服務」才能保存核對單");
        }
        if (o.isFinalCheckDone()) {
            throw new BusinessException("此單已完成核對");
        }
        if (o.getMember() == null && photoUrls != null && !photoUrls.isEmpty()) {
            throw new BusinessException("非會員單沒有毛孩檔案，無法附上照片，請先移除照片再保存");
        }
        requireFormula(FinalCheckDraft.WALK_IN, orderId, formulaPolicy.requiredForWalkIn(orderId),
                shampooFormula, o.getShampooFormula());
        save(FinalCheckDraft.WALK_IN, orderId, note, shampooFormula, photoUrls, photoPublicIds, firstVisit, username);
    }

    /** 這次沒帶配方欄位（沒打開員工備忘）時，之前保存過或單上已經有的也算填了。 */
    private void requireFormula(String type, Long orderId, boolean required, String submitted, String onOrder) {
        String formula = submitted != null ? submitted
                : draftRepository.findByOrderTypeAndOrderId(type, orderId)
                        .map(FinalCheckDraft::getShampooFormula).orElse(onOrder);
        ShampooFormulaPolicy.requireFormula(required, formula);
    }

    private void save(String type, Long orderId, String note, String shampooFormula, List<String> photoUrls,
                      List<String> photoPublicIds, FirstVisitReply firstVisit, String username) {
        String noteTrim = note == null ? "" : note.trim();
        if (noteTrim.length() > MAX_NOTE_LENGTH) {
            throw new BusinessException("美容狀況備註最多 " + MAX_NOTE_LENGTH + " 字");
        }
        String formula = ShampooFormulaService.normalize(shampooFormula);
        List<String[]> photos = groomingNotePhotoService.normalize(photoUrls, photoPublicIds);
        FirstVisitReply reply = firstVisit == null ? FirstVisitReply.NONE : firstVisit;
        if (reply.lastBathDate() != null && reply.lastBathDate().isAfter(LocalDate.now())) {
            throw new BusinessException("上次洗澡日期不能是未來的日期");
        }
        if (noteTrim.isEmpty() && photos.isEmpty() && formula == null && reply.firstVisitAnswer() == null) {
            throw new BusinessException("請先填寫美容狀況備註或加上照片再保存");
        }
        FinalCheckDraft draft = draftRepository.findByOrderTypeAndOrderId(type, orderId)
                .orElseGet(() -> FinalCheckDraft.builder().orderType(type).orderId(orderId).build());
        draft.setNote(noteTrim);
        // 沒在員工備忘按儲存就不會帶這個欄位，保留之前存的
        if (shampooFormula != null) {
            draft.setShampooFormula(formula);
        }
        draft.setPhotoUrls(photos.stream().map(p -> p[0]).collect(Collectors.joining("|")));
        draft.setPhotoPublicIds(photos.stream().map(p -> p[1]).collect(Collectors.joining("|")));
        draft.setFirstVisitAnswer(reply.firstVisitAnswer() == null ? null : reply.firstVisitAnswer().name());
        // 日期只對「以前來過」有意義，跟送出核對時的處理一致
        draft.setLastBathDate(reply.firstVisitAnswer() == FirstVisitAnswer.VISITED_BEFORE ? reply.lastBathDate() : null);
        draft.setSavedBy(username);
        draft.setSavedAt(LocalDateTime.now());
        draftRepository.save(draft);
    }

    @Transactional(readOnly = true)
    public Optional<FinalCheckDraftView> findForAppointment(Long appointmentId) {
        return find(FinalCheckDraft.APPOINTMENT, appointmentId);
    }

    @Transactional(readOnly = true)
    public Optional<FinalCheckDraftView> findForWalkIn(Long orderId) {
        return find(FinalCheckDraft.WALK_IN, orderId);
    }

    /** 列表標示「核對單已保存」用，一次查完避免每筆各查一次。 */
    @Transactional(readOnly = true)
    public Set<Long> appointmentIdsWithDraft(Collection<Long> appointmentIds) {
        return idsWithDraft(FinalCheckDraft.APPOINTMENT, appointmentIds);
    }

    @Transactional(readOnly = true)
    public Set<Long> walkInIdsWithDraft(Collection<Long> orderIds) {
        return idsWithDraft(FinalCheckDraft.WALK_IN, orderIds);
    }

    /** 核對完成後呼叫，同一個交易內刪除，草稿不會殘留。 */
    @Transactional
    public void deleteForAppointment(Long appointmentId) {
        draftRepository.deleteByOrderTypeAndOrderId(FinalCheckDraft.APPOINTMENT, appointmentId);
    }

    @Transactional
    public void deleteForWalkIn(Long orderId) {
        draftRepository.deleteByOrderTypeAndOrderId(FinalCheckDraft.WALK_IN, orderId);
    }

    private Set<Long> idsWithDraft(String type, Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Set.of();
        }
        return draftRepository.findByOrderTypeAndOrderIdIn(type, ids).stream()
                .map(FinalCheckDraft::getOrderId).collect(Collectors.toSet());
    }

    private Optional<FinalCheckDraftView> find(String type, Long orderId) {
        return draftRepository.findByOrderTypeAndOrderId(type, orderId).map(d -> new FinalCheckDraftView(
                d.getNote(),
                d.getShampooFormula(),
                d.getPhotoUrls() == null ? "" : d.getPhotoUrls(),
                d.getPhotoPublicIds() == null ? "" : d.getPhotoPublicIds(),
                userRepository.findByUsername(d.getSavedBy()).map(User::getName).orElse(d.getSavedBy()),
                d.getSavedAt(), d.getFirstVisitAnswer(), d.getLastBathDate()));
    }
}
