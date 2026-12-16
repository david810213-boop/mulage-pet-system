package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.NotificationSettingView;
import com.petgrooming.pet_system.dto.NotificationSettingsRequest;
import com.petgrooming.pet_system.dto.NotificationStaffOption;
import com.petgrooming.pet_system.enums.NotificationRecipientMode;
import com.petgrooming.pet_system.enums.NotificationType;
import com.petgrooming.pet_system.exception.BusinessException;
import com.petgrooming.pet_system.model.NotificationSetting;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.NotificationSettingRepository;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 各種 LINE 通知的開關與收件對象。 */
@Service
@RequiredArgsConstructor
public class NotificationSettingService {

    private final NotificationSettingRepository repository;
    private final UserService userService;

    @Transactional(readOnly = true)
    public boolean isEnabled(NotificationType type) {
        return type.isLocked() || repository.findByType(type)
                .map(NotificationSetting::isEnabled).orElse(type.isDefaultEnabled());
    }

    /** 結束服務前的確認文字：讓店員知道要不要自己通知家長。 */
    @Transactional(readOnly = true)
    public String endServiceConfirmText() {
        return isEnabled(NotificationType.SERVICE_COMPLETED)
                ? "確定結束服務嗎？系統會發 LINE 通知家長來接毛孩（沒有綁定 LINE 的家長請自行通知）。"
                : "確定結束服務嗎？系統不會發 LINE 通知，請自行通知家長來接毛孩。";
    }

    /** 結束服務後的提示文字。 */
    @Transactional(readOnly = true)
    public String endServiceDoneText() {
        return isEnabled(NotificationType.SERVICE_COMPLETED)
                ? "已結束服務，已用 LINE 通知家長來接（沒有綁定 LINE 的家長請自行通知）"
                : "已結束服務，請自行通知家長來接";
    }

    /** 這種店內通知目前收得到的人；通知關閉時是空的。 */
    @Transactional(readOnly = true)
    public List<User> staffRecipients(NotificationType type) {
        NotificationSetting setting = repository.findByType(type).orElseGet(() -> defaults(type));
        return setting.isEnabled() ? reachable(setting, selectableStaff()) : List.of();
    }

    /** 可以被選為收件人的員工，設定頁的勾選清單用。 */
    @Transactional(readOnly = true)
    public List<NotificationStaffOption> staffOptions() {
        return selectableStaff().stream()
                .map(u -> new NotificationStaffOption(u.getId(), displayName(u), u.staffNotifyLineId() != null))
                .toList();
    }

    /** 啟用中的正職員工與管理員；代班不能登入，也就無法綁定 LINE。 */
    private List<User> selectableStaff() {
        return userService.activeStaffAndAdmins();
    }

    @Transactional(readOnly = true)
    public List<NotificationSettingView> settings() {
        Map<NotificationType, NotificationSetting> saved = repository.findAll().stream()
                .collect(Collectors.toMap(NotificationSetting::getType, Function.identity()));
        List<User> staff = selectableStaff();
        return Arrays.stream(NotificationType.values()).map(type -> {
            NotificationSetting s = saved.getOrDefault(type, defaults(type));
            String names = type.isForStaff()
                    ? reachable(s, staff).stream().map(NotificationSettingService::displayName).collect(Collectors.joining("、")) : "";
            return new NotificationSettingView(type, type.isLocked() || s.isEnabled(), s.getRecipientMode(),
                    Set.copyOf(s.getRecipientUserIds()), names);
        }).toList();
    }

    /**
     * 儲存整頁設定。鎖定的通知與沒有變動的項目略過。
     *
     * @return 有變動的項目說明，寫操作紀錄用
     */
    @Transactional
    public List<String> update(NotificationSettingsRequest request, String username) {
        Set<Long> staffIds = selectableStaff().stream().map(User::getId).collect(Collectors.toSet());
        List<String> changes = new ArrayList<>();
        for (NotificationSettingsRequest.Row row : request.getRows()) {
            NotificationType type = row.getType();
            if (type.isLocked()) {
                continue;
            }
            NotificationSetting setting = repository.findByType(type).orElseGet(() -> defaults(type));
            NotificationRecipientMode mode = type.isForStaff() && row.getRecipientMode() != null
                    ? row.getRecipientMode() : setting.getRecipientMode();
            Set<Long> ids = recipientIds(row, mode, staffIds);
            if (row.isEnabled() && mode == NotificationRecipientMode.SELECTED && ids.isEmpty()) {
                throw new BusinessException("「" + type.getLabel() + "」選了指定人員，請至少勾選一位");
            }
            if (setting.isEnabled() == row.isEnabled() && setting.getRecipientMode() == mode
                    && setting.getRecipientUserIds().equals(ids)) {
                continue;
            }
            setting.setEnabled(row.isEnabled());
            setting.setRecipientMode(mode);
            setting.getRecipientUserIds().clear();
            setting.getRecipientUserIds().addAll(ids);
            setting.setUpdatedAt(LocalDateTime.now());
            setting.setUpdatedBy(username);
            repository.save(setting);
            changes.add(describe(setting));
        }
        return changes;
    }

    private static Set<Long> recipientIds(NotificationSettingsRequest.Row row, NotificationRecipientMode mode,
                                          Set<Long> staffIds) {
        if (mode != NotificationRecipientMode.SELECTED || row.getRecipientUserIds() == null) {
            return Set.of();
        }
        return row.getRecipientUserIds().stream().filter(staffIds::contains)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static String describe(NotificationSetting s) {
        String text = s.getType().getLabel() + "：" + (s.isEnabled() ? "開" : "關");
        if (!s.isEnabled() || s.getRecipientMode() == null) {
            return text;
        }
        return text + "（" + s.getRecipientMode().getLabel()
                + (s.getRecipientMode() == NotificationRecipientMode.SELECTED
                        ? " " + s.getRecipientUserIds().size() + " 位" : "") + "）";
    }

    private static String displayName(User u) {
        return u.getName() == null || u.getName().isBlank() ? u.getUsername() : u.getName();
    }

    private static NotificationSetting defaults(NotificationType type) {
        NotificationSetting s = new NotificationSetting();
        s.setType(type);
        s.setEnabled(type.isDefaultEnabled());
        s.setRecipientMode(type.getDefaultRecipientMode());
        return s;
    }

    private static List<User> reachable(NotificationSetting setting, List<User> staff) {
        return staff.stream()
                .filter(u -> u.staffNotifyLineId() != null)
                .filter(u -> switch (setting.getRecipientMode()) {
                    case ALL_STAFF -> true;
                    case ADMINS -> u.isAdmin();
                    case SELECTED -> setting.getRecipientUserIds().contains(u.getId());
                })
                .toList();
    }
}
