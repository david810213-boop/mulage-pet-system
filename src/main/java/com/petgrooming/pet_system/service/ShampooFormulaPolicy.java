package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.exception.BusinessException;
import com.petgrooming.pet_system.exception.ErrorCode;
import com.petgrooming.pet_system.repository.AppointmentItemRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 哪些單在核對時一定要填洗劑配方（店家 2026-12-27 決定）：做了定制調理、AD 藥浴、HC 護毛、
 * 貓咪定制洗護，或自訂項目的積分分類選 AD、HC。耳道調理、護膚潤澤毛髮不用填。
 */
@Service
@RequiredArgsConstructor
public class ShampooFormulaPolicy {

    /** 核對頁會拿給家長簽名，訊息不提洗劑。 */
    static final String MISSING_MESSAGE = "請先填寫員工備忘";

    // 基礎定制調理與貓咪定制洗護的積分分類不是 AD／HC，只能看名稱；開單項目的名稱是快照，「定制」「定製」都有人用
    private static final List<String> NAME_KEYWORDS =
            List.of("定制調理", "定製調理", "定制洗護", "定製洗護", "藥浴", "護毛");

    private final AppointmentItemRepository appointmentItemRepository;
    private final WalkInOrderRepository walkInOrderRepository;
    private final StoreProfileService storeProfileService;

    @Transactional(readOnly = true)
    public boolean requiredForAppointment(Long appointmentId) {
        return storeProfileService.current().isFormulaRequired()
                && appointmentItemRepository.findByAppointmentId(appointmentId).stream()
                .anyMatch(i -> needsFormula(i.getRetailProductId(), i.getPerformanceCategory(), i.getItemName()));
    }

    @Transactional(readOnly = true)
    public boolean requiredForWalkIn(Long orderId) {
        return storeProfileService.current().isFormulaRequired() && walkInOrderRepository.findById(orderId).stream()
                .flatMap(o -> o.getItems().stream())
                .anyMatch(i -> needsFormula(i.getRetailProductId(), i.getPerformanceCategory(), i.getItemName()));
    }

    static void requireFormula(boolean required, String formula) {
        if (required && ShampooFormulaService.normalize(formula) == null) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, MISSING_MESSAGE);
        }
    }

    static boolean needsFormula(Long retailProductId, PerformanceCategory category, String itemName) {
        if (retailProductId != null) {
            return false; // 零售的護毛產品是賣給家長的，不是這次用的洗劑
        }
        return category == PerformanceCategory.AD || category == PerformanceCategory.HC
                || itemName != null && NAME_KEYWORDS.stream().anyMatch(itemName::contains);
    }
}
