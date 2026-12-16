package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.model.TailRoundingSetting;
import com.petgrooming.pet_system.repository.TailRoundingSettingRepository;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 折扣去尾數的總開關，規則見 docs/adr/0015-tail-rounding.md。 */
@Service
@RequiredArgsConstructor
public class TailRoundingService {

    private final TailRoundingSettingRepository repository;

    /** 後台還沒切換過時的預設值：正式環境預設去尾數，測試環境設為不去。 */
    @Value("${app.tail-rounding.default-enabled:true}")
    private boolean defaultEnabled;

    @Transactional(readOnly = true)
    public boolean isEnabled() {
        return repository.findFirstByOrderByIdAsc().map(TailRoundingSetting::isEnabled).orElse(defaultEnabled);
    }

    @Transactional
    public void setEnabled(boolean enabled, String username) {
        TailRoundingSetting setting = repository.findFirstByOrderByIdAsc().orElseGet(TailRoundingSetting::new);
        setting.setEnabled(enabled);
        setting.setUpdatedAt(LocalDateTime.now());
        setting.setUpdatedBy(username);
        repository.save(setting);
    }
}
