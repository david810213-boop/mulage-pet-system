package com.petgrooming.pet_system.utils;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class ImageFileTypeTest {

    private static byte[] bytes(int... values) {
        byte[] result = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            result[i] = (byte) values[i];
        }
        return result;
    }

    @Test
    void acceptsPngJpegAndWebp() {
        assertThat(ImageFileType.isPngJpegOrWebp(bytes(0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0))).isTrue();
        assertThat(ImageFileType.isPngJpegOrWebp(bytes(0xFF, 0xD8, 0xFF, 0xE0))).isTrue();
        assertThat(ImageFileType.isPngJpegOrWebp("RIFF1234WEBPVP8 ".getBytes(StandardCharsets.US_ASCII))).isTrue();
    }

    @Test
    void rejectsSvgOtherRiffAndTruncatedFiles() {
        assertThat(ImageFileType.isPngJpegOrWebp("<svg onload=alert(1)>".getBytes(StandardCharsets.US_ASCII))).isFalse();
        assertThat(ImageFileType.isPngJpegOrWebp("RIFF1234WAVEfmt ".getBytes(StandardCharsets.US_ASCII))).isFalse();
        assertThat(ImageFileType.isPngJpegOrWebp(bytes(0x89, 'P'))).isFalse();
        assertThat(ImageFileType.isPngJpegOrWebp(new byte[0])).isFalse();
    }
}
