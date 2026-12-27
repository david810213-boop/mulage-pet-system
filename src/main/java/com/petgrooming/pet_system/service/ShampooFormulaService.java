package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.ShampooFormulaView;
import com.petgrooming.pet_system.exception.BusinessException;
import com.petgrooming.pet_system.exception.ErrorCode;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.FinalCheckDraft;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.FinalCheckDraftRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * 洗劑配方：店家依每次狀況客製化調整洗劑，結帳時記下配方，下次服務參考上次的配方。
 * 只給員工看——存在預約／現場單自己的欄位，不放進家長在 LINE 看得到的美容紀錄；
 * 核對頁要拿給家長簽名，所以在「員工備忘」抽屜裡填。有做調理的單核對時必填，見 ShampooFormulaPolicy。
 * 毛孩以「會員帳號＋毛孩名字」對應，跟消費紀錄、美容紀錄的既有做法一致。
 */
@Service
@RequiredArgsConstructor
public class ShampooFormulaService {

    public static final String APPOINTMENT = "APPOINTMENT";
    public static final String WALK_IN = "WALKIN";
    static final int MAX_LENGTH = 500;

    private final AppointmentRepository appointmentRepository;
    private final WalkInOrderRepository walkInOrderRepository;
    private final FinalCheckDraftRepository draftRepository;
    private final ShampooFormulaPolicy formulaPolicy;

    @Transactional
    public void setForAppointment(Long appointmentId, String formula) {
        Appointment a = appointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "找不到該預約"));
        a.setShampooFormula(normalize(formula));
        appointmentRepository.save(a);
    }

    @Transactional
    public void setForWalkIn(Long orderId, String formula) {
        WalkInOrder o = walkInOrderRepository.findById(orderId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "找不到現場單 #" + orderId));
        o.setShampooFormula(normalize(formula));
        walkInOrderRepository.save(o);
    }

    /** 結帳頁填的配方；沒帶這個欄位（null）就不動。回傳配方有沒有改變，改了才記操作紀錄。 */
    @Transactional
    public boolean saveAtCheckoutForAppointment(Long appointmentId, String formula) {
        if (formula == null) {
            return false;
        }
        Appointment a = appointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "找不到該預約"));
        String normalized = normalize(formula);
        if (Objects.equals(a.getShampooFormula(), normalized)) {
            return false;
        }
        a.setShampooFormula(normalized);
        appointmentRepository.save(a);
        return true;
    }

    @Transactional
    public boolean saveAtCheckoutForWalkIn(Long orderId, String formula) {
        if (formula == null) {
            return false;
        }
        WalkInOrder o = walkInOrderRepository.findById(orderId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "找不到現場單 #" + orderId));
        String normalized = normalize(formula);
        if (Objects.equals(o.getShampooFormula(), normalized)) {
            return false;
        }
        o.setShampooFormula(normalized);
        walkInOrderRepository.save(o);
        return true;
    }

    /**
     * 核對送出時呼叫（核對完成會刪掉保存的核對單）：有帶配方就照填的存；沒帶時，
     * 把之前「先保存」核對單裡的配方搬到預約上，結帳頁才看得到、不會因為刪掉核對單而遺失。
     */
    @Transactional
    public void keepAtFinalCheckForAppointment(Long appointmentId, String formula) {
        keepForAppointment(appointmentId, formula);
        ShampooFormulaPolicy.requireFormula(formulaPolicy.requiredForAppointment(appointmentId),
                getForAppointment(appointmentId));
    }

    private void keepForAppointment(Long appointmentId, String formula) {
        if (formula != null) {
            setForAppointment(appointmentId, formula);
            return;
        }
        draftFormula(FinalCheckDraft.APPOINTMENT, appointmentId).ifPresent(f -> {
            Appointment a = appointmentRepository.findById(appointmentId)
                    .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "找不到該預約"));
            if (a.getShampooFormula() == null) {
                a.setShampooFormula(f);
                appointmentRepository.save(a);
            }
        });
    }

    @Transactional
    public void keepAtFinalCheckForWalkIn(Long orderId, String formula) {
        keepForWalkIn(orderId, formula);
        ShampooFormulaPolicy.requireFormula(formulaPolicy.requiredForWalkIn(orderId), getForWalkIn(orderId));
    }

    private void keepForWalkIn(Long orderId, String formula) {
        if (formula != null) {
            setForWalkIn(orderId, formula);
            return;
        }
        draftFormula(FinalCheckDraft.WALK_IN, orderId).ifPresent(f -> {
            WalkInOrder o = walkInOrderRepository.findById(orderId)
                    .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "找不到現場單 #" + orderId));
            if (o.getShampooFormula() == null) {
                o.setShampooFormula(f);
                walkInOrderRepository.save(o);
            }
        });
    }

    private Optional<String> draftFormula(String type, Long orderId) {
        return draftRepository.findByOrderTypeAndOrderId(type, orderId)
                .map(FinalCheckDraft::getShampooFormula)
                .map(ShampooFormulaService::normalize);
    }

    @Transactional(readOnly = true)
    public String getForAppointment(Long appointmentId) {
        return appointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "找不到該預約"))
                .getShampooFormula();
    }

    @Transactional(readOnly = true)
    public String getForWalkIn(Long orderId) {
        return walkInOrderRepository.findById(orderId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "找不到現場單 #" + orderId))
                .getShampooFormula();
    }

    /** 這位會員每隻毛孩的歷次配方，依毛孩名字分組、每組新到舊。兩條查詢，不隨毛孩數增加。 */
    @Transactional(readOnly = true)
    public Map<String, List<ShampooFormulaView>> historyByPetName(String username) {
        List<ShampooFormulaView> all = new ArrayList<>();
        for (Appointment a : appointmentRepository.findWithShampooFormulaByUsername(username)) {
            all.add(new ShampooFormulaView(APPOINTMENT, a.getId(), String.format("AP%03d", a.getId()),
                    a.getPetName(), a.getDate(), a.getShampooFormula()));
        }
        for (WalkInOrder o : walkInOrderRepository.findWithShampooFormulaByUsername(username)) {
            all.add(new ShampooFormulaView(WALK_IN, o.getId(), "現場單#" + o.getId(), o.getPetName(),
                    o.getCreatedAt() == null ? null : o.getCreatedAt().toLocalDate(), o.getShampooFormula()));
        }
        all.sort(Comparator.comparing(ShampooFormulaView::serviceDate,
                Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(ShampooFormulaView::recordId, Comparator.reverseOrder()));
        Map<String, List<ShampooFormulaView>> byPet = new LinkedHashMap<>();
        for (ShampooFormulaView v : all) {
            byPet.computeIfAbsent(v.petName() == null ? "" : v.petName(), k -> new ArrayList<>()).add(v);
        }
        return byPet;
    }

    /** 結帳頁參考用：這隻毛孩上一次的配方，不含正在結帳的這一筆。 */
    @Transactional(readOnly = true)
    public Optional<ShampooFormulaView> lastForAppointment(Long appointmentId) {
        Appointment a = appointmentRepository.findById(appointmentId).orElse(null);
        if (a == null || a.getUser() == null) {
            return Optional.empty();
        }
        return last(a.getUser().getUsername(), a.getPetName(), APPOINTMENT, appointmentId);
    }

    @Transactional(readOnly = true)
    public Optional<ShampooFormulaView> lastForWalkIn(Long orderId) {
        WalkInOrder o = walkInOrderRepository.findById(orderId).orElse(null);
        if (o == null || o.getMember() == null) {
            return Optional.empty();
        }
        return last(o.getMember().getUsername(), o.getPetName(), WALK_IN, orderId);
    }

    /** 核對頁的員工備忘：這隻毛孩最近幾次的配方，不含正在核對的這一筆。 */
    @Transactional(readOnly = true)
    public List<ShampooFormulaView> recentForAppointment(Long appointmentId, int limit) {
        Appointment a = appointmentRepository.findById(appointmentId).orElse(null);
        if (a == null || a.getUser() == null) {
            return List.of();
        }
        return recent(a.getUser().getUsername(), a.getPetName(), APPOINTMENT, appointmentId, limit);
    }

    @Transactional(readOnly = true)
    public List<ShampooFormulaView> recentForWalkIn(Long orderId, int limit) {
        WalkInOrder o = walkInOrderRepository.findById(orderId).orElse(null);
        if (o == null || o.getMember() == null) {
            return List.of();
        }
        return recent(o.getMember().getUsername(), o.getPetName(), WALK_IN, orderId, limit);
    }

    private Optional<ShampooFormulaView> last(String username, String petName, String excludeType, Long excludeId) {
        return recent(username, petName, excludeType, excludeId, 1).stream().findFirst();
    }

    private List<ShampooFormulaView> recent(String username, String petName, String excludeType, Long excludeId,
            int limit) {
        return historyByPetName(username).getOrDefault(petName == null ? "" : petName, List.of()).stream()
                .filter(v -> !(v.sourceType().equals(excludeType) && v.recordId().equals(excludeId)))
                .limit(limit)
                .toList();
    }

    static String normalize(String formula) {
        if (formula == null || formula.isBlank()) {
            return null;
        }
        String trimmed = formula.trim();
        if (trimmed.length() > MAX_LENGTH) {
            throw new BusinessException("洗劑配方最多 " + MAX_LENGTH + " 字");
        }
        return trimmed;
    }
}
