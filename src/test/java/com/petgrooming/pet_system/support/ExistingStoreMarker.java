package com.petgrooming.pet_system.support;

import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.UserRepository;
import org.springframework.boot.context.event.ApplicationStartedEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.stereotype.Component;

/**
 * 讓測試資料庫成為「已經在營運的店家」：在執行遷移檔之前先放一位顧客，
 * 遷移檔就會寫入慕沐村現行的店家設定，既有測試驗證的文字與時間才會跟正式站相同。
 * 全新資料庫（新店）的情況由 .github/workflows/startup.yml 驗證。
 */
@Component
public class ExistingStoreMarker implements ApplicationListener<ApplicationStartedEvent> {

    private static final String USERNAME = "existing-store@test.local";

    private final UserRepository userRepository;

    public ExistingStoreMarker(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    public void onApplicationEvent(ApplicationStartedEvent event) {
        if (userRepository.findByUsername(USERNAME).isEmpty()) {
            userRepository.save(User.builder().username(USERNAME).password("{noop}unused")
                    .name("既有顧客").role(UserRole.CUSTOMER).build());
        }
    }
}
