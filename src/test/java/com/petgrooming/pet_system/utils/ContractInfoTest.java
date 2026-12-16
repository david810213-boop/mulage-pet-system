package com.petgrooming.pet_system.utils;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/** 後端記錄的契約版本要跟條文檔一致，舊版要留著封存檔，不然日後拿不出當時簽的條文。 */
class ContractInfoTest {

    @Test
    void versionMatchesContractBody() throws IOException {
        assertThat(read("contract-body.html"))
                .contains("data-contract-version=\"" + ContractInfo.VERSION + "\"")
                .contains("版本：" + ContractInfo.VERSION);
    }

    @Test
    void privacyNoticeDisclosesOverseasCloudAndAi() throws IOException {
        assertThat(read("contract-body.html"))
                .contains("id=\"privacy-notice\"", "可能傳輸至境外", "人工智慧服務")
                .doesNotContain("於中華民國境內利用");
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-10-02", "2026-11-17"})
    void previousVersionsAreArchived(String version) throws IOException {
        assertThat(read("contract-body-" + version + ".html"))
                .contains("data-contract-version=\"" + version + "\"");
    }

    private static String read(String file) throws IOException {
        return new ClassPathResource("static/liff/" + file).getContentAsString(StandardCharsets.UTF_8);
    }
}
