package com.petgrooming.pet_system.config;

import io.sentry.Breadcrumb;
import io.sentry.SentryEvent;
import io.sentry.protocol.Message;
import io.sentry.protocol.Request;
import io.sentry.protocol.SentryException;
import io.sentry.protocol.User;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SentryPrivacyConfigTest {

    @Test
    void removesIdentityAndMasksText() {
        SentryEvent event = new SentryEvent();
        User user = new User();
        user.setIpAddress("203.0.113.5");
        event.setUser(user);
        Request request = new Request();
        request.setUrl("https://example.test/admin/customers/0912345678");
        request.setQueryString("keyword=0912345678");
        request.setCookies("JWT_TOKEN=secret");
        request.setHeaders(Map.of("X-Real-IP", "203.0.113.5"));
        request.setData("{\"phone\":\"0912345678\"}");
        event.setRequest(request);
        Message message = new Message();
        message.setFormatted("找不到 0912345678");
        event.setMessage(message);
        SentryException exception = new SentryException();
        exception.setValue("電話 0912345678 已存在");
        event.setExceptions(List.of(exception));
        event.setExtra("detail", "0912345678");
        event.addBreadcrumb(new Breadcrumb("查詢 0912345678"));

        SentryEvent sent = SentryPrivacyConfig.scrub(event);

        assertThat(sent.getUser()).isNull();
        assertThat(sent.getRequest().getUrl()).endsWith("/0912***678");
        assertThat(sent.getRequest().getQueryString()).isNull();
        assertThat(sent.getRequest().getCookies()).isNull();
        assertThat(sent.getRequest().getHeaders()).isNull();
        assertThat(sent.getRequest().getData()).isNull();
        assertThat(sent.getMessage().getFormatted()).isEqualTo("找不到 0912***678");
        assertThat(sent.getExceptions().get(0).getValue()).isEqualTo("電話 0912***678 已存在");
        assertThat(sent.getExtra("detail")).isEqualTo("0912***678");
        assertThat(sent.getBreadcrumbs().get(0).getMessage()).isEqualTo("查詢 0912***678");
    }
}
