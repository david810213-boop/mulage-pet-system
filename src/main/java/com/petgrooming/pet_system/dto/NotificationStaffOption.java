package com.petgrooming.pet_system.dto;

/** 「LINE 通知設定」可以勾選的員工；不把整個 User 丟進頁面。 */
public record NotificationStaffOption(Long id, String name, boolean lineLinked) {
}
