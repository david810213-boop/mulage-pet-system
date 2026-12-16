package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.model.FirstVisitConfirmSetting;
import com.petgrooming.pet_system.repository.FirstVisitConfirmSettingRepository;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 首次體驗資格確認的總開關。紙本轉電子的過渡期開啟；老客戶都標記完後由管理員關閉，
 * 恢復成沒有消費紀錄就自動套用。
 */
@Service
@RequiredArgsConstructor
public class FirstVisitConfirmService {

    private final FirstVisitConfirmSettingRepository repository;

    /** 後台還沒切換過時的預設值：正式環境預設要確認，測試環境設為不確認。 */
    @Value("${app.first-visit-confirm.default-enabled:true}")
    private boolean defaultEnabled;

    @Transactional(readOnly = true)
    public boolean isRequired() {
        return repository.findFirstByOrderByIdAsc().map(FirstVisitConfirmSetting::isEnabled).orElse(defaultEnabled);
    }

    @Transactional
    public void setRequired(boolean required, String username) {
        FirstVisitConfirmSetting setting = repository.findFirstByOrderByIdAsc()
                .orElseGet(FirstVisitConfirmSetting::new);
        setting.setEnabled(required);
        setting.setUpdatedAt(LocalDateTime.now());
        setting.setUpdatedBy(username);
        repository.save(setting);
    }
}
