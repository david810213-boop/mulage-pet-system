package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.AdminMenuGroup;
import com.petgrooming.pet_system.dto.AdminMenuGroup.Page;
import com.petgrooming.pet_system.dto.StoreInfo;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 「後台管理」的分類與頁面。側欄、手機版「更多」與頁面上方的分頁都從這裡產生，新增後台頁面時加在這裡。 */
@Service
@RequiredArgsConstructor
public class AdminMenuService {

    private final StoreProfileService storeProfileService;

    public List<AdminMenuGroup> groups() {
        return List.of(
                new AdminMenuGroup("管理後台", "cog", List.of(
                        new Page("管理後台", "/admin"))),
                new AdminMenuGroup("店家設定", "home", List.of(
                        new Page("店家設定", "/admin/store-profile"),
                        new Page("預約與訂金規則", "/admin/booking-policy"),
                        new Page("匯款帳號設定", "/payments/bank-account"))),
                new AdminMenuGroup("價目與優惠", "wallet", List.of(
                        new Page("品種價目表", "/admin/price-sheets"),
                        new Page("會員卡設定", "/admin/member-tiers"),
                        new Page("優惠規則", "/admin/discount-rules"),
                        new Page("體重定價門檻設定", "/payments/pricing-settings"),
                        new Page("貓咪品種毛髮分類對照表", "/admin/cat-breed-coat-mapping"))),
                new AdminMenuGroup("LINE 通知", "cal", List.of(
                        new Page("LINE 通知設定", "/admin/notification-settings"),
                        new Page("通知文案", "/admin/message-templates"))),
                new AdminMenuGroup("契約與簽名", "file", List.of(
                        new Page("契約設定", "/admin/contract"),
                        new Page("乙方簽名檔設定", "/payments/company-signature"),
                        new Page("簽名紀錄", "/admin/signature-records"))),
                new AdminMenuGroup("報表與紀錄", "chart", reportPages()),
                new AdminMenuGroup("資料匯入匯出", "box", List.of(
                        new Page("既有會員資料匯入", "/admin/member-import"),
                        new Page("全店資料匯出", "/admin/data-export"))));
    }

    private List<Page> reportPages() {
        StoreInfo store = storeProfileService.current();
        List<Page> pages = new ArrayList<>();
        pages.add(new Page("財務報表", "/admin/report"));
        if (store.isPointsEnabled()) {
            pages.add(new Page("零售報表與銷售獎金", "/admin/retail-report"));
        }
        if (store.isStaffKpiEnabled()) {
            pages.add(new Page("員工 KPI", "/admin/staff-kpi"));
        }
        pages.add(new Page("預收款餘額報表", "/admin/prepaid-report"));
        pages.add(new Page("操作紀錄", "/admin/operation-logs"));
        pages.add(new Page(store.getAssistantName() + "對話紀錄", "/admin/assistant-logs"));
        return List.copyOf(pages);
    }

    /** 這個頁面所在的分類。 */
    public AdminMenuGroup groupOf(String path) {
        return groups().stream()
                .filter(group -> group.pages().stream().anyMatch(page -> page.path().equals(path)))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("選單裡沒有這個頁面：" + path));
    }
}
