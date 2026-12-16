package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.petgrooming.pet_system.annotation.RequireRole;
import com.petgrooming.pet_system.dto.ContractRequest;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.model.StoreContract;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.ContractService;
import com.petgrooming.pet_system.service.OperationLogService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "契約設定", description = "定型化契約裡各店自己的內容，只有管理員能用")
@RestController
@RequestMapping("/api/admin/contracts")
@RequiredArgsConstructor
public class ContractController {

    private final ContractService contractService;
    private final OperationLogService operationLogService;

    /** 還沒存檔的全文，給編輯頁預覽。 */
    @RequireRole(UserRole.ADMIN)
    @PostMapping("/preview")
    public Map<String, String> preview(@Valid @RequestBody ContractRequest req) {
        return Map.of("html", contractService.preview(req).html());
    }

    @RequireRole(UserRole.ADMIN)
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, String> create(@Valid @RequestBody ContractRequest req, @CurrentUser User user) {
        StoreContract saved = contractService.save(req, user.getUsername());
        operationLogService.log(user, "SETTING", "CREATE_CONTRACT", "契約版本 " + saved.getVersion(),
                saved.getLegalName() + "，" + saved.getPickupHours() + " 小時內接回，逾時費每小時 "
                        + saved.getLateFeePerHour() + " 元，解約手續費 " + saved.getCancelFee() + " 元");
        return Map.of("version", saved.getVersion());
    }
}
