package com.petgrooming.pet_system.dto;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 後台管理選單的一個分類：側欄只顯示分類，同一類的頁面在頁面上方用分頁按鈕切換。
 *
 * @param icon 手機版「更多」頁的圖示代號
 */
public record AdminMenuGroup(String label, String icon, List<Page> pages) {

    /** 分類底下的一個頁面。 */
    public record Page(String label, String path) {
    }

    /** 從側欄點分類時打開的頁面。 */
    public String firstPath() {
        return pages.get(0).path();
    }

    /** 這一類所有頁面的網址，用空白隔開，側欄用來判斷目前在哪一類。 */
    public String paths() {
        return pages.stream().map(Page::path).collect(Collectors.joining(" "));
    }
}
