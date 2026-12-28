package com.petgrooming.pet_system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

// LIFF 前端登入時傳來的 idToken
@Data
public class LineLoginRequest {

    @NotBlank(message = "idToken 不能為空")
    @Size(max = 4096, message = "idToken 太長")
    private String idToken;
}
