package com.petgrooming.pet_system.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.petgrooming.pet_system.enums.LiffPage;
import java.util.Map;
import org.junit.jupiter.api.Test;

class StoreInfoTest {

    @Test
    void emptySettingsFallBackWithoutAnyLink() {
        StoreInfo store = StoreInfo.builder().liffIds(Map.of()).build();

        assertThat(store.getLineOfficialUrl()).isNull();
        assertThat(store.getLiffBindUrl()).isNull();
        assertThat(store.getLiffChannelId()).isEmpty();
        assertThat(store.getContactText()).isEqualTo("聯繫官方 LINE 客服");
        assertThat(store.getFaviconUrl()).isEqualTo("/pwa/icon-192.png");
        assertThat(store.uploadedIcon(192)).isNull();
        assertThat(store.getThemeDarkColor()).isNull();
    }

    @Test
    void derivesLinksIconsAndColors() {
        StoreInfo store = StoreInfo.builder().lineOfficialId("@shop").phone("02-1234-5678").themeColor("#453024")
                .iconUrl("https://res.cloudinary.com/demo/image/upload/v1/store/icon.png")
                .liffIds(Map.of(LiffPage.BIND_LINE, "1234567890-AbCdEfGh")).build();

        assertThat(store.getLineOfficialUrl()).isEqualTo("https://line.me/R/ti/p/@shop");
        assertThat(store.getContactText()).isEqualTo("聯繫官方 LINE 客服或致電 02-1234-5678");
        assertThat(store.getLiffBindUrl()).isEqualTo("https://liff.line.me/1234567890-AbCdEfGh");
        assertThat(store.getLiffChannelId()).isEqualTo("1234567890");
        assertThat(store.uploadedIcon(192))
                .isEqualTo("https://res.cloudinary.com/demo/image/upload/c_fill,w_192,h_192/v1/store/icon.png");
        assertThat(store.getThemeDarkColor()).isEqualTo("#302119");
    }
}
