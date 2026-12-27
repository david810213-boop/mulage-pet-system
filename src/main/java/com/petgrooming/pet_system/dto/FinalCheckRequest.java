package com.petgrooming.pet_system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 店員與家長核對「進行中」預約時提交的資料：
 * 本次毛孩美容狀況備註 + 家長現場簽名確認。
 */
@Data
public class FinalCheckRequest {

    @NotBlank(message = "請填寫本次毛孩美容狀況備註")
    private String note;

    // 洗劑配方（只給員工看；有做調理時必填，由 ShampooFormulaPolicy 檢查）
    @Size(max = 500, message = "洗劑配方最多 500 字")
    private String shampooFormula;

    @NotBlank(message = "請請家長於簽名板完成簽名確認")
    private String signatureData;

    // 核對時拍的美容狀況照片（選填，最多 5 張）。
    // 照片已經先上傳到 Cloudinary，這裡只帶網址跟 public_id，兩個清單一一對應。
    private List<String> photoUrls;
    private List<String> photoPublicIds;
}
