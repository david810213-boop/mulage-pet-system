package com.petgrooming.pet_system.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.petgrooming.pet_system.dto.PriceSheetForm;
import com.petgrooming.pet_system.dto.PriceSheetForm.Cell;
import com.petgrooming.pet_system.dto.PriceSheetForm.Row;
import com.petgrooming.pet_system.dto.PriceSheetForm.Service;
import com.petgrooming.pet_system.enums.CoatType;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.enums.ServiceKind;
import com.petgrooming.pet_system.exception.GroomingItemException;
import com.petgrooming.pet_system.export.CsvSupport;
import java.io.IOException;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 品種價目表 CSV：匯出的檔案原樣匯入會得到相同內容，錯誤要指出第幾列。 */
class PriceSheetCsvTest {

    private static final String HEADER = String.join(",", PriceSheetCsv.HEADER);

    @Test
    void exportedFileImportsBackToTheSameSheets() throws IOException {
        List<PriceSheetForm> sheets = List.of(
                new PriceSheetForm(PetType.DOG, "捲毛犬", false, List.of("貴賓", "比熊"),
                        List.of(new Service("洗澡", ServiceKind.BATH, null, true, true, "含剪指甲, 清耳朵"),
                                new Service("洗剪", ServiceKind.TRIM, CoatType.SHORT, true, true, ""),
                                new Service("洗剪", ServiceKind.TRIM, CoatType.LONG, false, true, "")),
                        List.of(new Row(5.0, List.of(new Cell(500, null), new Cell(900, 1000), new Cell(1100, null))),
                                new Row(10.5, List.of(new Cell(700, null), new Cell(null, null), new Cell(1300, null))))),
                new PriceSheetForm(PetType.CAT, "加購", true, List.of(),
                        List.of(new Service("SPA", ServiceKind.ADDON, null, true, false, "")),
                        List.of(new Row(null, List.of(new Cell(300, null))))));

        StringWriter writer = new StringWriter();
        CsvSupport.writeRow(writer, PriceSheetCsv.HEADER);
        for (List<Object> row : PriceSheetCsv.rows(sheets)) {
            CsvSupport.writeRow(writer, row);
        }

        assertThat(PriceSheetCsv.parse(writer.toString().lines().toList())).isEqualTo(sheets);
    }

    @Test
    void curlySplitIsOptionalAndSurvivesExport() {
        PriceSheetForm curly = PriceSheetCsv.parse(lines("狗,貴賓,貴賓,洗澡,洗澡,短毛,3,900,,是,是,,3")).get(0);
        assertThat(curly.curlySplitCm()).isEqualTo(3);
        assertThat(PriceSheetCsv.rows(List.of(curly)).get(0).get(12)).isEqualTo(3);

        assertThat(PriceSheetCsv.parse(lines("狗,貴賓,貴賓,洗澡,洗澡,短毛,3,900,,是,是,")).get(0).curlySplitCm()).isNull();
        assertThat(PriceSheetCsv.parse(lines("狗,柴犬,柴犬,洗澡,洗澡,,3,900,,是,是,,,中長毛犬種")).get(0).category())
                .isEqualTo("中長毛犬種");
    }

    @Test
    void rowsMayBeInAnyOrder() {
        PriceSheetForm sheet = PriceSheetCsv.parse(lines(
                "狗,短毛,米格魯,洗澡,洗澡,,20,900,,是,是,",
                "狗,短毛,米格魯,洗澡,洗澡,,,1200,,是,是,",
                "狗,短毛,米格魯,洗澡,洗澡,,10,700,800,是,是,")).get(0);

        assertThat(sheet.rows()).containsExactly(
                new Row(10.0, List.of(new Cell(700, 800))),
                new Row(20.0, List.of(new Cell(900, null))),
                new Row(null, List.of(new Cell(1200, null))));
    }

    @Test
    void mistakesPointToTheRow() {
        assertError("狗,短毛,米格魯,洗澡,洗澡,,20,九百,,是,是,", "第 2 列", "價格", "九百");
        assertError("兔,短毛,米格魯,洗澡,洗澡,,20,900,,是,是,", "第 2 列", "物種");
        assertError("狗,短毛,米格魯,洗澡,泡澡,,20,900,,是,是,", "第 2 列", "種類");
        assertError("狗,,米格魯,洗澡,洗澡,,20,900,,是,是,", "第 2 列", "價目表");
        assertThatThrownBy(() -> PriceSheetCsv.parse(lines(
                "狗,短毛,米格魯,洗澡,洗澡,,20,900,,是,是,", "狗,短毛,米格魯,洗澡,洗澡,,20,950,,是,是,")))
                .isInstanceOf(GroomingItemException.class).hasMessageContainingAll("第 3 列", "兩次");
    }

    @Test
    void fileWithoutHeaderIsRejected() {
        assertThatThrownBy(() -> PriceSheetCsv.parse(List.of("狗,短毛,米格魯,洗澡,洗澡,,20,900,,是,是,")))
                .isInstanceOf(GroomingItemException.class).hasMessageContaining("標題列");
    }

    private static void assertError(String row, String... parts) {
        assertThatThrownBy(() -> PriceSheetCsv.parse(lines(row)))
                .isInstanceOf(GroomingItemException.class).hasMessageContainingAll(parts);
    }

    private static List<String> lines(String... rows) {
        List<String> lines = new ArrayList<>(List.of(HEADER));
        lines.addAll(List.of(rows));
        return lines;
    }
}
