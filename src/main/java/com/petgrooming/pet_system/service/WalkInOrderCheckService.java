package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.config.StoreRules;
import com.petgrooming.pet_system.dto.*;
import com.petgrooming.pet_system.enums.NotificationType;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.exception.ErrorCode;
import com.petgrooming.pet_system.exception.PaymentException;
import com.petgrooming.pet_system.model.Pet;
import com.petgrooming.pet_system.model.PetGroomingNote;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.repository.PetGroomingNoteRepository;
import com.petgrooming.pet_system.repository.PetRepository;
import com.petgrooming.pet_system.repository.UserRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * 現場單的服務流程（比照預約單）：結束服務（完成積分）、核對（美容狀況備註、簽名、照片，會員單同步寫入毛孩美容紀錄）。
 */
@Service
@RequiredArgsConstructor
public class WalkInOrderCheckService {

    private final WalkInOrderRepository orderRepository;
    private final UserRepository userRepository;
    private final PerformanceService performanceService;
    private final PetRepository petRepository; // 查現場單寵物物種
    private final PetGroomingNoteRepository petGroomingNoteRepository; // 現場單核對也寫入美容紀錄
    private final GroomingNotePhotoService groomingNotePhotoService; // 核對照片
    private final FinalCheckDraftService finalCheckDraftService;
    private final LineNotifier lineNotifier;
    private final StoreProfileService storeProfileService;
    private final FirstVisitService firstVisitService;
    private final SignatureRecordService signatureRecordService;

    // ── 結束服務：服務項目全部做完（比照預約單邏輯）─────────────────────
    // 狀態不影響 paid，只記錄「誰結束的」+ 完成積分，並強制之後的核對必須先做這一步。
    @Transactional
    public WalkInOrderResponse endService(Long orderId, String username) {
        User staff = userRepository.findByUsername(username)
                .orElseThrow(() -> new PaymentException(ErrorCode.NOT_FOUND, "找不到使用者"));
        if (!staff.isStaffOrAdmin()) {
            throw new PaymentException(ErrorCode.FORBIDDEN, "權限不足：僅店家 / 員工可操作");
        }

        WalkInOrder order = orderRepository.findById(orderId)
                .orElseThrow(() -> new PaymentException(ErrorCode.NOT_FOUND, "找不到現場單 #" + orderId));

        if (order.isPaid()) {
            throw new PaymentException("此單已結帳，無法結束服務");
        }
        if (order.isServiceEndedDone()) {
            throw new PaymentException("此單已結束服務，請勿重複操作");
        }

        order.setServiceEndedDone(true);
        order.setServiceEndedStaff(staff);
        order.setServiceEndedAt(LocalDateTime.now());
        WalkInOrder saved = orderRepository.save(order);

        performanceService.addWalkInRecord(
                staff.getId(),
                order.getId(),
                PerformanceCategory.COMPLETE,
                PerformanceCategory.COMPLETE.getDefaultPoints(),
                LocalDate.now(),
                "結束服務：現場單 #" + order.getId());

        lineNotifier.toCustomer(NotificationType.SERVICE_COMPLETED, saved.getMember(),
                PickupNotice.text(saved.getPetName(), LocalTime.now(),
                        storeProfileService.current().getLastPickupTime()));

        return WalkInOrderResponse.from(saved);
    }

    // ── 核對：填美容狀況備註 + 簽名確認（比照預約單邏輯）───────────────
    // 須先完成結束服務才能核對；核對完成才能結帳。
    @Transactional
    public WalkInOrderResponse finalCheck(Long orderId, String note, String signatureData, String username) {
        return finalCheck(orderId, note, signatureData, username, null, null);
    }

    // 核對時可附上美容狀況照片（最多 5 張）。會員單會把備註＋照片
    // 寫進毛孩的美容紀錄（跟預約單一樣），顧客在 LIFF「我的毛孩」看得到；
    // 非會員單沒有毛孩檔案，不能附照片。
    @Transactional
    public WalkInOrderResponse finalCheck(Long orderId, String note, String signatureData, String username,
            List<String> photoUrls, List<String> photoPublicIds) {
        return finalCheck(orderId, note, signatureData, username, photoUrls, photoPublicIds, FirstVisitReply.NONE);
    }

    @Transactional
    public WalkInOrderResponse finalCheck(Long orderId, String note, String signatureData, String username,
            List<String> photoUrls, List<String> photoPublicIds, FirstVisitReply firstVisit) {
        User staff = userRepository.findByUsername(username)
                .orElseThrow(() -> new PaymentException(ErrorCode.NOT_FOUND, "找不到使用者"));
        if (!staff.isStaffOrAdmin()) {
            throw new PaymentException(ErrorCode.FORBIDDEN, "權限不足：僅店家 / 員工可操作");
        }

        WalkInOrder order = orderRepository.findById(orderId)
                .orElseThrow(() -> new PaymentException(ErrorCode.NOT_FOUND, "找不到現場單 #" + orderId));

        if (!order.isServiceEndedDone()) {
            throw new PaymentException("請先點擊「結束服務」才能進行核對");
        }
        if (order.isFinalCheckDone()) {
            throw new PaymentException("此單已完成核對，請勿重複操作");
        }

        String noteTrim = note == null ? "" : note.trim();
        if (noteTrim.isEmpty()) {
            throw new PaymentException("請填寫本次美容狀況備註");
        }
        String sigTrim = signatureData == null ? "" : signatureData.trim();
        if (sigTrim.isEmpty() || !sigTrim.startsWith("data:image") || sigTrim.length() < StoreRules.MIN_SIGNATURE_LENGTH) {
            throw new PaymentException("請請家長於簽名板完成簽名確認");
        }

        List<String[]> photos = groomingNotePhotoService.normalize(photoUrls, photoPublicIds);
        Pet pet = order.getMember() == null ? null
                : petRepository.findByOwnerUsernameAndName(order.getMember().getUsername(), order.getPetName())
                        .orElse(null);
        if (pet == null && !photos.isEmpty()) {
            throw new PaymentException("非會員單或找不到毛孩檔案，照片無法保存，請先移除照片再送出");
        }

        firstVisitService.confirm(order, firstVisit, staff);

        order.setFinalCheckDone(true);
        order.setFinalCheckStaff(staff);
        order.setFinalCheckNote(noteTrim);
        order.setFinalCheckSignatureImage(sigTrim);
        order.setFinalCheckAt(LocalDateTime.now());
        WalkInOrder saved = orderRepository.save(order);
        signatureRecordService.recordFinalCheck(saved, staff);
        finalCheckDraftService.deleteForWalkIn(order.getId());

        // 會員單的核對備註＋照片也寫進毛孩美容紀錄
        if (pet != null) {
            PetGroomingNote historyNote = petGroomingNoteRepository.save(
                    PetGroomingNote.builder()
                            .pet(pet)
                            .walkInOrderId(order.getId())
                            .staff(staff)
                            .note(noteTrim)
                            .serviceDate(LocalDate.now())
                            .build());
            groomingNotePhotoService.attach(historyNote, photos);
        }

        performanceService.addWalkInRecord(
                staff.getId(),
                order.getId(),
                PerformanceCategory.CHECKOUT,
                PerformanceCategory.CHECKOUT.getDefaultPoints(),
                LocalDate.now(),
                "接待送出核對：現場單 #" + order.getId());

        return WalkInOrderResponse.from(saved);
    }
}
