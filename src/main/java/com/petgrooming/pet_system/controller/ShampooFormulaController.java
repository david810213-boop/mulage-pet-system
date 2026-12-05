package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.petgrooming.pet_system.annotation.RequireRole;
import com.petgrooming.pet_system.dto.ShampooFormulaRequest;
import com.petgrooming.pet_system.dto.ShampooFormulaResponse;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.OperationLogService;
import com.petgrooming.pet_system.service.ShampooFormulaService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 洗劑配方：會員信息的消費明細查看與修改。只開放員工，顧客端 API 不會回傳配方。 */
@Tag(name = "管理端：洗劑配方", description = "每次服務的洗劑配方，家長看不到")
@RestController
@RequiredArgsConstructor
@RequireRole({UserRole.ADMIN, UserRole.STAFF})
public class ShampooFormulaController {

    private final ShampooFormulaService shampooFormulaService;
    private final OperationLogService operationLogService;

    @GetMapping("/api/admin/appointments/{id}/shampoo-formula")
    public ShampooFormulaResponse getForAppointment(@PathVariable Long id) {
        return new ShampooFormulaResponse(shampooFormulaService.getForAppointment(id));
    }

    @PutMapping("/api/admin/appointments/{id}/shampoo-formula")
    public ShampooFormulaResponse updateForAppointment(@PathVariable Long id,
                                                      @Valid @RequestBody ShampooFormulaRequest req,
                                                      @CurrentUser User user) {
        shampooFormulaService.setForAppointment(id, req.formula());
        operationLogService.log(user, "APPOINTMENT", "SHAMPOO_FORMULA", "預約 #" + id, req.formula());
        return new ShampooFormulaResponse(shampooFormulaService.getForAppointment(id));
    }

    @GetMapping("/api/admin/walk-in-orders/{id}/shampoo-formula")
    public ShampooFormulaResponse getForWalkIn(@PathVariable Long id) {
        return new ShampooFormulaResponse(shampooFormulaService.getForWalkIn(id));
    }

    @PutMapping("/api/admin/walk-in-orders/{id}/shampoo-formula")
    public ShampooFormulaResponse updateForWalkIn(@PathVariable Long id,
                                                 @Valid @RequestBody ShampooFormulaRequest req,
                                                 @CurrentUser User user) {
        shampooFormulaService.setForWalkIn(id, req.formula());
        operationLogService.log(user, "WALKIN", "SHAMPOO_FORMULA", "現場單 #" + id, req.formula());
        return new ShampooFormulaResponse(shampooFormulaService.getForWalkIn(id));
    }
}
