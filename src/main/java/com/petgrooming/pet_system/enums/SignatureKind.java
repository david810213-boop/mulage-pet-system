package com.petgrooming.pet_system.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 簽名的用途。 */
@Getter
@RequiredArgsConstructor
public enum SignatureKind {
    CONTRACT("定型化契約"),
    FINAL_CHECK("服務核對");

    private final String label;
}
