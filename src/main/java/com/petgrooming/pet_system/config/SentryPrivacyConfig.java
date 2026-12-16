package com.petgrooming.pet_system.config;

import com.petgrooming.pet_system.utils.PiiMasker;
import io.sentry.Breadcrumb;
import io.sentry.SentryBaseEvent;
import io.sentry.SentryEvent;
import io.sentry.SentryOptions;
import io.sentry.protocol.Message;
import io.sentry.protocol.Request;
import io.sentry.protocol.SentryException;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.Map;

/**
 * Sentry 是境外第三方服務，錯誤回報只留除錯需要的內容：
 * 不送使用者身分、Cookie、標頭、查詢字串與請求內容，文字裡的電話與 LINE userId 一律遮罩。
 */
@Configuration
public class SentryPrivacyConfig {

    @Bean
    public SentryOptions.BeforeSendCallback sentryBeforeSend() {
        return (event, hint) -> scrub(event);
    }

    @Bean
    public SentryOptions.BeforeSendTransactionCallback sentryBeforeSendTransaction() {
        return (transaction, hint) -> {
            scrubCommon(transaction);
            return transaction;
        };
    }

    static SentryEvent scrub(SentryEvent event) {
        scrubCommon(event);
        event.setTransaction(PiiMasker.mask(event.getTransaction()));
        Message message = event.getMessage();
        if (message != null) {
            message.setFormatted(PiiMasker.mask(message.getFormatted()));
            message.setMessage(PiiMasker.mask(message.getMessage()));
            List<String> params = message.getParams();
            if (params != null) {
                message.setParams(params.stream().map(PiiMasker::mask).toList());
            }
        }
        List<SentryException> exceptions = event.getExceptions();
        if (exceptions != null) {
            exceptions.forEach(e -> e.setValue(PiiMasker.mask(e.getValue())));
        }
        return event;
    }

    private static void scrubCommon(SentryBaseEvent event) {
        event.setUser(null);
        Request request = event.getRequest();
        if (request != null) {
            request.setCookies(null);
            request.setHeaders(null);
            request.setQueryString(null);
            request.setData(null);
            request.setUrl(PiiMasker.mask(request.getUrl()));
        }
        Map<String, Object> extras = event.getExtras();
        if (extras != null) {
            extras.replaceAll((key, value) -> value instanceof String text ? PiiMasker.mask(text) : value);
        }
        List<Breadcrumb> breadcrumbs = event.getBreadcrumbs();
        if (breadcrumbs != null) {
            breadcrumbs.forEach(SentryPrivacyConfig::scrub);
        }
    }

    private static void scrub(Breadcrumb breadcrumb) {
        breadcrumb.setMessage(PiiMasker.mask(breadcrumb.getMessage()));
        breadcrumb.getData().replaceAll((key, value) -> value instanceof String text ? PiiMasker.mask(text) : value);
    }
}
