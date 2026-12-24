package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.PriceSheetForm;
import com.petgrooming.pet_system.dto.PriceSheetForm.Cell;
import com.petgrooming.pet_system.dto.PriceSheetForm.Row;
import com.petgrooming.pet_system.dto.PriceSheetForm.Service;
import com.petgrooming.pet_system.enums.CoatType;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.enums.ServiceKind;
import com.petgrooming.pet_system.exception.GroomingItemException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/** 品種價目表的 CSV 格式：一格價格一列，匯出的檔案改完可以直接匯入。 */
public final class PriceSheetCsv {

    public static final List<String> HEADER = List.of("物種", "價目表", "適用品種", "服務", "種類", "毛長",
            "體重上限", "價格", "最高價", "線上預約", "會員折扣", "服務說明", "捲毛分界公分", "選單分類");

    private static final String ALL_BREEDS = "全部";
    private static final String BREED_SEPARATOR = "、";
    private static final String YES = "是";
    private static final String NO = "否";

    private PriceSheetCsv() {
    }

    // ── 匯出 ─────────────────────────────────────────────────────────────

    public static List<List<Object>> rows(List<PriceSheetForm> sheets) {
        List<List<Object>> rows = new ArrayList<>();
        for (PriceSheetForm sheet : sheets) {
            for (Row row : sheet.rows()) {
                for (int i = 0; i < sheet.services().size(); i++) {
                    Cell cell = row.cells().get(i);
                    if (cell.price() != null) {
                        rows.add(line(sheet, sheet.services().get(i), row, cell));
                    }
                }
            }
        }
        return rows;
    }

    private static List<Object> line(PriceSheetForm sheet, Service service, Row row, Cell cell) {
        return Arrays.asList(sheet.petType().getDescription(), sheet.name(),
                sheet.allBreeds() ? ALL_BREEDS : String.join(BREED_SEPARATOR, sheet.breeds()),
                service.name(), service.kind().getLabel(), service.coat() == null ? "" : service.coat().getLabel(),
                row.maxKg(), cell.price(), cell.priceMax(),
                service.bookable() ? YES : NO, service.memberDiscount() ? YES : NO, service.description(), sheet.curlySplitCm(), sheet.category());
    }

    // ── 匯入 ─────────────────────────────────────────────────────────────

    /** 同一張價目表的列不用連在一起；品種、種類等欄位以該表（該服務）第一次出現的那列為準。 */
    public static List<PriceSheetForm> parse(List<String> lines) {
        if (lines.isEmpty() || !HEADER.get(0).equals(split(lines.get(0)).get(0))) {
            throw new GroomingItemException("第一列要是標題列（" + String.join(",", HEADER) + "），請先匯出一份當範本");
        }
        Map<String, Draft> drafts = new LinkedHashMap<>();
        for (int i = 1; i < lines.size(); i++) {
            if (lines.get(i).replace(",", "").isBlank()) {
                continue;
            }
            List<String> cols = split(lines.get(i));
            try {
                PetType petType = petType(col(cols, 0));
                String name = required(cols, 1);
                drafts.computeIfAbsent(petType + "|" + name, key -> new Draft(petType, name, col(cols, 2),
                        col(cols, 12).isEmpty() ? null : price(col(cols, 12), HEADER.get(12)),
                        col(cols, 13).isEmpty() ? null : col(cols, 13))).add(cols);
            } catch (GroomingItemException e) {
                throw new GroomingItemException("第 " + (i + 1) + " 列：" + e.getMessage());
            }
        }
        if (drafts.isEmpty()) {
            throw new GroomingItemException("檔案裡沒有任何價格");
        }
        return drafts.values().stream().map(Draft::toForm).toList();
    }

    /** 一張價目表讀到一半的內容。 */
    private static final class Draft {

        private final PetType petType;
        private final String name;
        private final String breeds;
        private final Integer curlySplitCm;
        private final String category;
        private final Map<String, Service> services = new LinkedHashMap<>();
        private final TreeSet<Double> limits = new TreeSet<>(Comparator.nullsLast(Comparator.naturalOrder()));
        private final Map<String, Cell> cells = new HashMap<>();

        private Draft(PetType petType, String name, String breeds, Integer curlySplitCm, String category) {
            this.petType = petType;
            this.name = name;
            this.breeds = breeds;
            this.curlySplitCm = curlySplitCm;
            this.category = category;
        }

        private void add(List<String> cols) {
            CoatType coat = coat(col(cols, 5));
            String column = required(cols, 3) + '|' + coat;
            services.putIfAbsent(column, new Service(required(cols, 3), kind(col(cols, 4)), coat,
                    !NO.equals(col(cols, 9)), !NO.equals(col(cols, 10)), col(cols, 11)));
            Double limit = col(cols, 6).isEmpty() ? null : number(col(cols, 6), "體重上限");
            limits.add(limit);
            Integer priceMax = col(cols, 8).isEmpty() ? null : price(col(cols, 8), "最高價");
            if (cells.put(column + '|' + limit, new Cell(price(required(cols, 7), "價格"), priceMax)) != null) {
                throw new GroomingItemException("同一項服務、同一個體重級距出現了兩次");
            }
        }

        private PriceSheetForm toForm() {
            List<Row> rows = limits.stream().map(limit -> new Row(limit, services.keySet().stream()
                    .map(column -> cells.getOrDefault(column + '|' + limit, new Cell(null, null))).toList())).toList();
            boolean all = ALL_BREEDS.equals(breeds);
            return new PriceSheetForm(petType, name, all, all ? List.of()
                    : Arrays.stream(breeds.split("[、;；]")).map(String::trim).filter(breed -> !breed.isEmpty()).toList(),
                    List.copyOf(services.values()), rows, curlySplitCm, category);
        }
    }

    // ── 欄位 ─────────────────────────────────────────────────────────────

    private static String col(List<String> cols, int index) {
        return index < cols.size() ? cols.get(index).trim() : "";
    }

    private static String required(List<String> cols, int index) {
        String value = col(cols, index);
        if (value.isEmpty()) {
            throw new GroomingItemException("「" + HEADER.get(index) + "」不能空白");
        }
        return value;
    }

    private static PetType petType(String value) {
        return Arrays.stream(PetType.values()).filter(type -> type.getDescription().equals(value)).findFirst()
                .orElseThrow(() -> new GroomingItemException("「物種」要填狗或貓"));
    }

    private static ServiceKind kind(String value) {
        return Arrays.stream(ServiceKind.values()).filter(kind -> kind.getLabel().equals(value)).findFirst()
                .orElseThrow(() -> new GroomingItemException("「種類」要填「" + String.join("」「",
                        Arrays.stream(ServiceKind.values()).map(ServiceKind::getLabel).toList()) + "」其中一個"));
    }

    private static CoatType coat(String value) {
        return value.isEmpty() ? null : Arrays.stream(CoatType.values())
                .filter(coat -> coat != CoatType.UNDEFINED && coat.getLabel().equals(value)).findFirst()
                .orElseThrow(() -> new GroomingItemException("「毛長」看不懂「" + value + "」，不分毛長請留空"));
    }

    private static double number(String value, String label) {
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException e) {
            throw new GroomingItemException("「" + label + "」要填數字，目前是「" + value + "」");
        }
    }

    private static int price(String value, String label) {
        double price = number(value, label);
        if (price != Math.rint(price)) {
            throw new GroomingItemException("「" + label + "」要填整數，目前是「" + value + "」");
        }
        return (int) price;
    }

    /** 拆一列 CSV，支援雙引號包住的欄位（內容可以有逗號，兩個雙引號代表一個）。 */
    private static List<String> split(String line) {
        List<String> cols = new ArrayList<>();
        StringBuilder value = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quoted && c == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                value.append('"');
                i++;
            } else if (c == '"') {
                quoted = !quoted;
            } else if (c == ',' && !quoted) {
                cols.add(value.toString());
                value.setLength(0);
            } else {
                value.append(c);
            }
        }
        cols.add(value.toString());
        return cols;
    }
}
