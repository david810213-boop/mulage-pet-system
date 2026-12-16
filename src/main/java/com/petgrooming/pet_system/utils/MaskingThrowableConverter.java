package com.petgrooming.pet_system.utils;

import ch.qos.logback.classic.spi.IThrowableProxy;
import org.springframework.boot.logging.logback.ExtendedWhitespaceThrowableProxyConverter;

/** 例外訊息也可能帶電話（例如「電話 09… 已存在」），堆疊輸出前同樣遮罩（logback-spring.xml 的 %maskedEx）。 */
public class MaskingThrowableConverter extends ExtendedWhitespaceThrowableProxyConverter {

    @Override
    protected String throwableProxyToString(IThrowableProxy tp) {
        return PiiMasker.mask(super.throwableProxyToString(tp));
    }
}
