package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.export.CsvSupport;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 全店資料匯出：每張資料表一個 CSV、簽名圖片另存成檔案，包成一個 zip（店家解約或換系統時交還資料用）。
 *
 * 資料表清單直接從資料庫讀，之後新增資料表會自動包含，不會漏；只排除密碼與一次性的系統紀錄。
 */
@Service
@RequiredArgsConstructor
public class StoreDataExportService {

    private static final Set<String> EXCLUDED_TABLES =
            Set.of("flyway_schema_history", "idempotency_keys", "line_bind_tokens");
    private static final Map<String, Set<String>> EXCLUDED_COLUMNS =
            Map.of("users",
                    Set.of("password", "switch_pin", "must_change_password", "failed_login_attempts", "locked_until"));
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z0-9_]+");
    private static final String IMAGE_PREFIX = "data:image/";

    private static final Map<String, String> TABLE_NAMES = Map.ofEntries(
            Map.entry("users", "會員與員工帳號（不含密碼）"),
            Map.entry("pets", "毛孩資料"),
            Map.entry("appointments", "預約（含契約簽署、核對、訂金）"),
            Map.entry("appointment_items", "預約的服務項目與加購"),
            Map.entry("appointment_grooming_items", "預約時選擇的服務項目"),
            Map.entry("transactions", "預約結帳交易"),
            Map.entry("walk_in_orders", "現場單"),
            Map.entry("walk_in_order_items", "現場單項目"),
            Map.entry("wallets", "會員錢包與會員卡"),
            Map.entry("wallet_transactions", "儲值金異動"),
            Map.entry("signature_records", "契約與核對簽名留存"),
            Map.entry("store_contracts", "定型化契約的歷來版本"),
            Map.entry("topup_requests", "儲值申請"),
            Map.entry("deposit_payments", "訂金匯款"),
            Map.entry("pet_grooming_notes", "美容狀況紀錄"),
            Map.entry("grooming_note_photos", "美容紀錄照片網址"),
            Map.entry("grooming_items", "服務項目"),
            Map.entry("retail_products", "零售商品"),
            Map.entry("store_supplies", "店用洗劑"),
            Map.entry("performance_records", "積分紀錄"),
            Map.entry("operation_logs", "操作紀錄（保留 60 天）"),
            Map.entry("assistant_messages", "AI 小助手對話紀錄"));

    private final DataSource dataSource;

    /** 同一個交易、可重複讀：匯出途中有人結帳，各張表仍是同一個時間點的內容。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public void writeZip(OutputStream out) throws IOException {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        // MySQL 驅動的逐列讀取模式，不會把整張表（含簽名圖片）載入記憶體
        jdbc.setFetchSize(Integer.MIN_VALUE);
        List<Table> tables = readTables(jdbc);
        try (ZipOutputStream zip = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
            zip.putNextEntry(new ZipEntry("說明.txt"));
            zip.write(readme(tables).getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            for (Table table : tables) {
                writeTable(jdbc, zip, table);
            }
            for (Table table : tables) {
                writeImages(jdbc, zip, table);
            }
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
    }

    private record Table(String name, List<String> columns, List<String> longTextColumns) {
        private boolean hasId() {
            return columns.contains("id");
        }

        /** 名稱來自 information_schema 且只含英數字與底線（見 readTables），可以安全組進 SQL。 */
        private String select(List<String> selected) {
            return "SELECT `" + String.join("`, `", selected) + "` FROM `" + name + "`";
        }
    }

    private static List<Table> readTables(JdbcTemplate jdbc) {
        List<Table> tables = new ArrayList<>();
        jdbc.query("""
                SELECT c.table_name AS t, c.column_name AS c, c.data_type AS d
                FROM information_schema.columns c
                JOIN information_schema.tables t ON t.table_schema = c.table_schema AND t.table_name = c.table_name
                WHERE c.table_schema = DATABASE() AND t.table_type = 'BASE TABLE'
                ORDER BY c.table_name, c.ordinal_position
                """, (RowCallbackHandler) rs -> {
            String table = rs.getString("t");
            String column = rs.getString("c");
            if (EXCLUDED_TABLES.contains(table) || EXCLUDED_COLUMNS.getOrDefault(table, Set.of()).contains(column)
                    || !IDENTIFIER.matcher(table).matches() || !IDENTIFIER.matcher(column).matches()) {
                return;
            }
            if (tables.isEmpty() || !tables.get(tables.size() - 1).name().equals(table)) {
                tables.add(new Table(table, new ArrayList<>(), new ArrayList<>()));
            }
            Table current = tables.get(tables.size() - 1);
            current.columns().add(column);
            if ("longtext".equalsIgnoreCase(rs.getString("d"))) {
                current.longTextColumns().add(column);
            }
        });
        return tables;
    }

    private static void writeTable(JdbcTemplate jdbc, ZipOutputStream zip, Table table) throws IOException {
        zip.putNextEntry(new ZipEntry("data/" + table.name() + ".csv"));
        Writer writer = CsvSupport.open(zip);
        CsvSupport.writeRow(writer, table.columns());
        jdbc.query(table.select(table.columns()), (RowCallbackHandler) rs -> {
            List<Object> cells = new ArrayList<>(table.columns().size());
            for (String column : table.columns()) {
                Object value = rs.getObject(column);
                boolean image = table.hasId() && table.longTextColumns().contains(column)
                        && value instanceof String text && text.startsWith(IMAGE_PREFIX);
                cells.add(image ? imagePath(table, rs.getLong("id"), column, (String) value) : value);
            }
            try {
                CsvSupport.writeRow(writer, cells);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        writer.flush();
        zip.closeEntry();
    }

    private static void writeImages(JdbcTemplate jdbc, ZipOutputStream zip, Table table) {
        if (!table.hasId()) {
            return;
        }
        for (String column : table.longTextColumns()) {
            jdbc.query(table.select(List.of("id", column)) + " WHERE `" + column + "` LIKE 'data:image/%'",
                    (RowCallbackHandler) rs -> {
                        String value = rs.getString(column);
                        try {
                            zip.putNextEntry(new ZipEntry(imagePath(table, rs.getLong("id"), column, value)));
                            zip.write(decode(value));
                            zip.closeEntry();
                        } catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    });
        }
    }

    private static String imagePath(Table table, long id, String column, String dataUrl) {
        String type = dataUrl.substring(IMAGE_PREFIX.length(), Math.min(dataUrl.length(), IMAGE_PREFIX.length() + 5));
        String extension = type.startsWith("jpeg") || type.startsWith("jpg") ? "jpg"
                : type.startsWith("webp") ? "webp" : "png";
        return "images/" + table.name() + "/" + id + "-" + column + "." + extension;
    }

    /** 內容不是正確的 Base64 時照原文存下來，不要讓一張壞圖中斷整份匯出。 */
    private static byte[] decode(String dataUrl) {
        String body = dataUrl.substring(dataUrl.indexOf(',') + 1);
        try {
            return Base64.getDecoder().decode(body);
        } catch (IllegalArgumentException e) {
            return dataUrl.getBytes(StandardCharsets.UTF_8);
        }
    }

    private static String readme(List<Table> tables) {
        StringBuilder sb = new StringBuilder("""
                全店資料匯出說明

                1. data 資料夾：每張資料表一個 CSV（UTF-8），可以用 Excel 開啟。欄位名稱就是資料庫的欄位名稱。
                2. images 資料夾：契約簽名、核對簽名、收款 QR Code 等圖片。CSV 裡對應的欄位會寫圖片的檔案路徑。
                3. 毛孩與美容紀錄的照片存在雲端圖床，CSV 裡是網址；需要保存請在圖床停用前下載。
                4. 為了避免 Excel 把文字當成公式執行，以 = + - @ 開頭的文字前面會多一個單引號。
                5. 不包含登入密碼、PIN 碼與一次性的系統紀錄。

                這份檔案包含顧客個資，請妥善保管，用完刪除，不要用通訊軟體傳送。

                資料表對照：
                """);
        for (Table table : tables) {
            sb.append("- ").append(table.name());
            String description = TABLE_NAMES.get(table.name());
            if (description != null) {
                sb.append("：").append(description);
            }
            sb.append('\n');
        }
        return sb.toString();
    }
}
