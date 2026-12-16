package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.petgrooming.pet_system.annotation.RequireRole;
import com.petgrooming.pet_system.dto.DiscountRuleRequest;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.model.DiscountRule;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.DiscountRuleService;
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

@Tag(name = "優惠規則", description = "首次、回洗、多寵與限期活動的服務優惠，只有管理員能用")
@RestController
@RequestMapping("/api/admin/discount-rules")
@RequiredArgsConstructor
public class DiscountRuleController {

    private static final String LOG_CATEGORY = "SETTING";

    private final DiscountRuleService discountRuleService;
    private final OperationLogService operationLogService;

    @RequireRole(UserRole.ADMIN)
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public void create(@Valid @RequestBody DiscountRuleRequest req, @CurrentUser User user) {
        DiscountRule rule = discountRuleService.create(req);
        operationLogService.log(user, LOG_CATEGORY, "CREATE_DISCOUNT_RULE", rule.getName(), DiscountRuleService.describe(rule));
    }

    @RequireRole(UserRole.ADMIN)
    @PutMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void update(@PathVariable Long id, @Valid @RequestBody DiscountRuleRequest req, @CurrentUser User user) {
        String changes = discountRuleService.update(id, req);
        operationLogService.log(user, LOG_CATEGORY, "UPDATE_DISCOUNT_RULE", req.name().trim(), changes);
    }

    /** 今天是最後一天，之後不再適用。 */
    @RequireRole(UserRole.ADMIN)
    @PostMapping("/{id}/end")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void end(@PathVariable Long id, @CurrentUser User user) {
        DiscountRule rule = discountRuleService.endToday(id);
        operationLogService.log(user, LOG_CATEGORY, "END_DISCOUNT_RULE", rule.getName(), DiscountRuleService.describe(rule));
    }

    @RequireRole(UserRole.ADMIN)
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id, @CurrentUser User user) {
        String deleted = discountRuleService.delete(id);
        operationLogService.log(user, LOG_CATEGORY, "DELETE_DISCOUNT_RULE", "優惠 #" + id, deleted);
    }
}
