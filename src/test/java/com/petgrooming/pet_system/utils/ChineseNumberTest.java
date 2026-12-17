package com.petgrooming.pet_system.utils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ChineseNumberTest {

    @ParameterizedTest
    @CsvSource({"1,一", "2,二", "10,十", "12,十二", "20,二十", "100,一百", "105,一百零五", "110,一百一十", "112,一百一十二",
            "150,一百五十", "200,二百", "1000,一千", "1001,一千零一", "1050,一千零五十", "1500,一千五百", "9999,九千九百九十九"})
    void writesNumbersTheWayContractsDo(int number, String text) {
        assertThat(ChineseNumber.of(number)).isEqualTo(text);
    }

    @Test
    void rejectsNumbersOutOfRange() {
        assertThatThrownBy(() -> ChineseNumber.of(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ChineseNumber.of(10_000)).isInstanceOf(IllegalArgumentException.class);
    }
}
