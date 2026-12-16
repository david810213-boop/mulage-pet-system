package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.RequireRole;
import com.petgrooming.pet_system.dto.MessagePreviewRequest;
import com.petgrooming.pet_system.dto.MessagePreviewResponse;
import com.petgrooming.pet_system.enums.NotificationType;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.service.MessageTemplateService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "通知文案", description = "後台編輯顧客通知時的預覽")
@RestController
@RequiredArgsConstructor
public class MessageTemplateController {

    private final MessageTemplateService messageTemplateService;

    /** 預覽用跟實際發送相同的程式代入，不儲存。 */
    @RequireRole(UserRole.ADMIN)
    @PostMapping("/api/admin/message-templates/{type}/preview")
    public MessagePreviewResponse preview(@PathVariable NotificationType type,
                                          @Valid @RequestBody MessagePreviewRequest request) {
        return messageTemplateService.preview(type, request.body());
    }
}
