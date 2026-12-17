package com.petgrooming.pet_system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

// 取消預約請求
@Data
public class CancelAppointmentRequest {
    @Schema(description = "取消原因（選填）")
    private String reason;

    @Schema(description = "店家因素取消（臨時公休等），已付訂金全額退還；只有店家／員工可以使用")
    private Boolean storeCause;

    @Schema(description = "儲值金會員臨時取消或未到店，從儲值金扣的金額；只有店家／員工可以使用")
    private Integer lateCancelCharge;

    @Schema(description = "顧客未到、且沒有事先告知；只有店家／員工可以使用")
    private Boolean noShow;
}
