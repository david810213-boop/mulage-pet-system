package com.petgrooming.pet_system.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CustomerAnalysisAreaTest {

    @Test
    void mergesDistrictSpellings() {
        assertThat(CustomerAnalysisService.normalizeArea("三重")).isEqualTo("三重區");
        assertThat(CustomerAnalysisService.normalizeArea(" 三重區 ")).isEqualTo("三重區");
        assertThat(CustomerAnalysisService.normalizeArea("新北市三重區")).isEqualTo("三重區");
        assertThat(CustomerAnalysisService.normalizeArea("新北市蘆洲")).isEqualTo("蘆洲區");
        assertThat(CustomerAnalysisService.normalizeArea("桃園")).isEqualTo("桃園");
        assertThat(CustomerAnalysisService.normalizeArea(" ")).isEqualTo("未填寫");
        assertThat(CustomerAnalysisService.normalizeArea(null)).isEqualTo("未填寫");
    }
}
