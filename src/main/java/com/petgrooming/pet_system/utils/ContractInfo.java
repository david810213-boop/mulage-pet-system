package com.petgrooming.pet_system.utils;

/**
 * 定型化契約的條文範本版本，對應 resources/contract 的檔名。
 *
 * 已經有人簽過的範本不能修改。條文要改時另存一個新檔名、更新這裡的 VERSION，
 * 店家在「契約設定」存檔之後才會換成新條文；舊檔案要留著，才能還原顧客當時簽的全文。
 */
public final class ContractInfo {
    public static final String VERSION = "2026-11-17";

    private ContractInfo() {
    }
}
