package com.petgrooming.pet_system.enums;

import lombok.Getter;

/** 顧客端的 LINE 頁面。每一頁各自對應一個 LIFF App，Endpoint URL 要直接指到該頁的路徑。 */
@Getter
public enum LiffPage {

    INDEX("index", "會員首頁", "/liff/index.html"),
    NEW_CUSTOMER("newCustomer", "新客報到", "/liff/new-customer.html"),
    BIND_LINE("bindLine", "員工綁定 LINE", "/liff/bind-line.html"),
    MY_PROFILE("myProfile", "編輯個人資料", "/liff/my-profile.html"),
    ADD_PET("addPet", "新增／編輯毛孩", "/liff/add-pet.html"),
    MY_PETS("myPets", "我的毛孩", "/liff/my-pets.html"),
    BOOKING("booking", "預約", "/liff/booking.html"),
    MY_APPOINTMENTS("myAppointments", "我的預約", "/liff/my-appointments.html"),
    WALLET("wallet", "會員錢包", "/liff/wallet.html");

    /** 前端 STORE.liff 的欄位名稱。 */
    private final String key;
    private final String label;
    private final String path;

    LiffPage(String key, String label, String path) {
        this.key = key;
        this.label = label;
        this.path = path;
    }
}
