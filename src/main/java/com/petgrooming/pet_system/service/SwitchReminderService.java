package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.exception.MemberException;
import com.petgrooming.pet_system.model.SwitchReminderSetting;
import com.petgrooming.pet_system.repository.SwitchReminderSettingRepository;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 手機版閒置多久後詢問「現在是誰在操作？」，全店共用一個設定，見 docs/adr/0028-mobile-switch-user.md。 */
@Service
@RequiredArgsConstructor
public class SwitchReminderService {

    public static final int DEFAULT_MINUTES = 5;

    /** 畫面上的快捷選項（分鐘），0 表示不詢問。 */
    private static final List<Integer> OPTIONS = List.of(5, 10, 15, 30, 60, 0);

    private final SwitchReminderSettingRepository repository;

    public List<Integer> options() {
        return OPTIONS;
    }

    @Transactional(readOnly = true)
    public int idleMinutes() {
        return repository.findFirstByOrderByIdAsc().map(SwitchReminderSetting::getIdleMinutes).orElse(DEFAULT_MINUTES);
    }

    @Transactional
    public void setIdleMinutes(int minutes, String username) {
        if (!OPTIONS.contains(minutes)) {
            throw new MemberException("請從選項裡選擇閒置時間");
        }
        SwitchReminderSetting setting = repository.findFirstByOrderByIdAsc().orElseGet(SwitchReminderSetting::new);
        setting.setIdleMinutes(minutes);
        setting.setUpdatedAt(LocalDateTime.now());
        setting.setUpdatedBy(username);
        repository.save(setting);
    }

    public static String label(int minutes) {
        if (minutes == 0) {
            return "不詢問";
        }
        return minutes == 60 ? "1 小時" : minutes + " 分鐘";
    }
}
