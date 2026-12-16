package com.petgrooming.pet_system.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 店內通知要發給誰；只會發給啟用中、有綁定 LINE 的正職員工與管理員。 */
@Getter
@RequiredArgsConstructor
public enum NotificationRecipientMode {

    ALL_STAFF("全部員工"),
    ADMINS("只有管理員（店長）"),
    SELECTED("指定人員");

    private final String label;
}
