package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.model.DogFirstVisitDiscountSetting;
import com.petgrooming.pet_system.repository.DogFirstVisitDiscountSettingRepository;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 狗狗首次體驗 9 折的開關，後台還沒切換過時是提供。貓咪的首次體驗不受影響，見 docs/adr/0027-dog-first-visit-switch.md。 */
@Service
@RequiredArgsConstructor
public class DogFirstVisitDiscountSwitch {

    private final DogFirstVisitDiscountSettingRepository repository;

    @Transactional(readOnly = true)
    public boolean isEnabled() {
        return repository.findFirstByOrderByIdAsc().map(DogFirstVisitDiscountSetting::isEnabled).orElse(true);
    }

    @Transactional
    public void setEnabled(boolean enabled, String username) {
        DogFirstVisitDiscountSetting setting = repository.findFirstByOrderByIdAsc()
                .orElseGet(DogFirstVisitDiscountSetting::new);
        setting.setEnabled(enabled);
        setting.setUpdatedAt(LocalDateTime.now());
        setting.setUpdatedBy(username);
        repository.save(setting);
    }
}
