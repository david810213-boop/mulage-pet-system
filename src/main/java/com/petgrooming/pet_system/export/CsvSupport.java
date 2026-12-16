package com.petgrooming.pet_system.export;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** CSV 匯出共用：UTF-8 加 BOM（Excel 開啟中文才不會亂碼），並跳脫逗號、引號與公式開頭字元。 */
public final class CsvSupport {

    private static final String LINE_END = "\r\n";

    private CsvSupport() {
    }

    /** 寫出 BOM 並回傳可以接著寫內容的 writer；呼叫端負責關閉或 flush。 */
    public static Writer open(OutputStream out) throws IOException {
        Writer writer = new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8));
        writer.write(0xFEFF);
        return writer;
    }

    public static void writeRow(Writer writer, List<?> values) throws IOException {
        List<String> cells = new ArrayList<>(values.size());
        for (Object value : values) {
            cells.add(cell(value));
        }
        writer.write(String.join(",", cells));
        writer.write(LINE_END);
    }

    /**
     * 姓名、備註由顧客輸入，以 = + - @ 開頭時 Excel 會當成公式執行，前面加單引號變成純文字；
     * 數字型別（例如負數金額）不受影響。
     */
    static String cell(Object value) {
        if (value == null) {
            return "";
        }
        String text = value.toString();
        if (!(value instanceof Number) && !text.isEmpty() && "=+-@\t\r".indexOf(text.charAt(0)) >= 0) {
            text = "'" + text;
        }
        if (text.contains(",") || text.contains("\"") || text.contains("\n") || text.contains("\r")) {
            return "\"" + text.replace("\"", "\"\"") + "\"";
        }
        return text;
    }
}
