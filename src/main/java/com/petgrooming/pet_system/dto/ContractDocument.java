package com.petgrooming.pet_system.dto;

import com.petgrooming.pet_system.utils.Sha256;

/** 某個版本的契約全文。 */
public record ContractDocument(String version, String html) {

    /** 記在簽名紀錄上，日後可以證明當時簽的就是這份條文。 */
    public String sha256() {
        return Sha256.hex(html);
    }
}
