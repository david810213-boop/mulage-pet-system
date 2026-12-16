package com.petgrooming.pet_system.utils;

import java.util.Arrays;

/** 以檔案內容判斷圖片格式，不相信副檔名與瀏覽器回報的類型。SVG 可以內嵌腳本，不在允許的格式內。 */
public final class ImageFileType {

    private static final int[] PNG = {0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
    private static final int[] JPEG = {0xFF, 0xD8, 0xFF};
    private static final int[] RIFF = {'R', 'I', 'F', 'F'};
    private static final int[] WEBP = {'W', 'E', 'B', 'P'};
    private static final int WEBP_OFFSET = 8;

    private ImageFileType() {
    }

    /** 是不是 PNG、JPG 或 WebP。 */
    public static boolean isPngJpegOrWebp(byte[] content) {
        return startsWith(content, 0, PNG) || startsWith(content, 0, JPEG)
                || startsWith(content, 0, RIFF) && startsWith(content, WEBP_OFFSET, WEBP);
    }

    private static boolean startsWith(byte[] content, int offset, int[] magic) {
        if (content.length < offset + magic.length) {
            return false;
        }
        int[] actual = new int[magic.length];
        for (int i = 0; i < magic.length; i++) {
            actual[i] = content[offset + i] & 0xFF;
        }
        return Arrays.equals(actual, magic);
    }
}
