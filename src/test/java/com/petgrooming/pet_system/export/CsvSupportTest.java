package com.petgrooming.pet_system.export;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

class CsvSupportTest {

    @Test
    void writesBomAndEscapesSpecialCells() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Writer writer = CsvSupport.open(out)) {
            CsvSupport.writeRow(writer, Arrays.asList("姓名,暱稱", "他說\"好\"", null, "=1+1", -5, "第一行\n第二行"));
        }
        assertThat(out.toString(StandardCharsets.UTF_8))
                .isEqualTo("﻿\"姓名,暱稱\",\"他說\"\"好\"\"\",,'=1+1,-5,\"第一行\n第二行\"\r\n");
    }
}
