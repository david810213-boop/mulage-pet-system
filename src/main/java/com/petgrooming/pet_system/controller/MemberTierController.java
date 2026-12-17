package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.petgrooming.pet_system.annotation.RequireRole;
import com.petgrooming.pet_system.dto.MemberTierRequest;
import com.petgrooming.pet_system.dto.MemberTierResponse;
import com.petgrooming.pet_system.dto.MinTopUpRequest;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.model.MemberTier;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.MemberTierService;
import com.petgrooming.pet_system.service.OperationLogService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "會員卡設定", description = "會員卡等級與儲值規則，只有管理員能用")
@RestController
@RequestMapping("/api/admin/member-tiers")
@RequiredArgsConstructor
public class MemberTierController {

    private static final String LOG_CATEGORY = "SETTING";

    private final MemberTierService memberTierService;
    private final OperationLogService operationLogService;

    @RequireRole(UserRole.ADMIN)
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MemberTierResponse create(@Valid @RequestBody MemberTierRequest req, @CurrentUser User user) {
        MemberTier tier = memberTierService.create(req);
        operationLogService.log(user, LOG_CATEGORY, "CREATE_MEMBER_TIER", tier.getName(),
                MemberTierService.describe(tier));
        return MemberTierResponse.from(tier, 0L);
    }

    @RequireRole(UserRole.ADMIN)
    @PutMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void update(@PathVariable Long id, @Valid @RequestBody MemberTierRequest req, @CurrentUser User user) {
        String changes = memberTierService.update(id, req);
        operationLogService.log(user, LOG_CATEGORY, "UPDATE_MEMBER_TIER", req.name().trim(), changes);
    }

    @RequireRole(UserRole.ADMIN)
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id, @CurrentUser User user) {
        String deleted = memberTierService.delete(id);
        operationLogService.log(user, LOG_CATEGORY, "DELETE_MEMBER_TIER", "等級 #" + id, deleted);
    }

    /** 顧客在 LINE 申請儲值的單筆最低金額。 */
    @RequireRole(UserRole.ADMIN)
    @PutMapping("/min-top-up")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updateMinTopUp(@Valid @RequestBody MinTopUpRequest req, @CurrentUser User user) {
        int before = memberTierService.updateMinTopUp(req.amount());
        operationLogService.log(user, LOG_CATEGORY, "UPDATE_MIN_TOP_UP", "最低儲值金額",
                "$" + before + " → $" + req.amount());
    }
}
