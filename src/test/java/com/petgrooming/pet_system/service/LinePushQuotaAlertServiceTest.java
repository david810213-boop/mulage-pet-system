package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.notification.LineMessagingService;
import com.petgrooming.pet_system.notification.LineMessagingService.QuotaUsage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LinePushQuotaAlertServiceTest {

    private LineMessagingService line;
    private LinePushQuotaAlertService service;

    @BeforeEach
    void setUp() {
        line = mock(LineMessagingService.class);
        UserService users = mock(UserService.class);
        User admin = User.builder().username("owner").notifyLineUserId("U-owner").build();
        User noLine = User.builder().username("admin2").build();
        when(users.activeAdmins()).thenReturn(List.of(admin, noLine));
        service = new LinePushQuotaAlertService(line, users);
    }

    @Test
    void 未達九成不通知() {
        service.alertIfNeeded(new QuotaUsage(2699, 3000));
        verify(line, never()).pushText(anyString(), anyString());
        verify(line, never()).reportWarning(anyString(), anyString(), anyString());
    }

    @Test
    void 達九成通知有綁LINE的管理員並回報Sentry_同月只通知一次() {
        service.alertIfNeeded(new QuotaUsage(2700, 3000));
        service.alertIfNeeded(new QuotaUsage(2850, 3000));

        verify(line, times(1)).pushText(eq("U-owner"), contains("2700 / 3000"));
        verify(line, times(1)).reportWarning(contains("90%"), eq("line-quota"), anyString());
    }
}
