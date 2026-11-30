package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.model.OnlineBookingSetting;
import com.petgrooming.pet_system.repository.OnlineBookingSettingRepository;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 顧客線上預約的開關。店家先讓員工熟悉現場開單與代客預約，準備好再開放顧客自己在 LINE 預約；
 * 暫停期間店員代客預約、現場開單、會員綁定認領都照常。
 */
@Service
@RequiredArgsConstructor
public class OnlineBookingService {

    public static final String CLOSED_MESSAGE = "目前線上預約暫停開放，請聯繫官方 LINE 客服，由專人協助預約";

    private final OnlineBookingSettingRepository repository;

    /** 後台還沒切換過時的預設值：正式環境預設暫停，測試環境設為開放。 */
    @Value("${app.online-booking.default-enabled:false}")
    private boolean defaultEnabled;

    @Transactional(readOnly = true)
    public boolean isEnabled() {
        return repository.findFirstByOrderByIdAsc().map(OnlineBookingSetting::isEnabled).orElse(defaultEnabled);
    }

    @Transactional
    public void setEnabled(boolean enabled, String username) {
        OnlineBookingSetting setting = repository.findFirstByOrderByIdAsc().orElseGet(OnlineBookingSetting::new);
        setting.setEnabled(enabled);
        setting.setUpdatedAt(LocalDateTime.now());
        setting.setUpdatedBy(username);
        repository.save(setting);
    }
}
