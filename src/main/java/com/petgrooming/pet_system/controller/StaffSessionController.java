package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.petgrooming.pet_system.annotation.RequireRole;
import com.petgrooming.pet_system.dto.StaffSessionResponse;
import com.petgrooming.pet_system.dto.SwitchUserRequest;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.OperationLogService;
import com.petgrooming.pet_system.service.SwitchUserService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 手機版右上角頭像切換使用者：用 API 換掉登入 Cookie、不換頁，結帳或核對填到一半的內容才不會不見。
 * 設計見 docs/adr/0028-mobile-switch-user.md。
 */
@Tag(name = "管理端：切換使用者", description = "共用裝置換人操作")
@RestController
@RequestMapping("/api/admin/staff-sessions")
@RequiredArgsConstructor
@RequireRole({UserRole.ADMIN, UserRole.STAFF})
public class StaffSessionController {

    private final SwitchUserService switchUserService;
    private final OperationLogService operationLogService;
    private final LoginSessionWriter loginSessionWriter;

    @GetMapping("/current")
    public StaffSessionResponse current(@CurrentUser User user) {
        return StaffSessionResponse.of(user, switchUserService.candidates());
    }

    @PostMapping
    public StaffSessionResponse switchTo(@Valid @RequestBody SwitchUserRequest req,
                                         HttpServletResponse response,
                                         @CurrentUser User user) {
        User target = switchUserService.verify(req.targetUserId(), req.pin());
        loginSessionWriter.start(response, target);
        operationLogService.log(user, "AUTH", "SWITCH_USER",
                target.getUsername(), "由 " + user.getUsername() + " 切換身份");
        return StaffSessionResponse.of(target, switchUserService.candidates());
    }
}
