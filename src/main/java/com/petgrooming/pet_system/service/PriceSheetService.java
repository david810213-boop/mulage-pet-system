package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.BreedGroupView;
import com.petgrooming.pet_system.dto.GroomingItemResponse;
import com.petgrooming.pet_system.dto.PriceSheetForm;
import com.petgrooming.pet_system.dto.PriceSheetForm.Cell;
import com.petgrooming.pet_system.dto.PriceSheetForm.Row;
import com.petgrooming.pet_system.dto.PriceSheetForm.Service;
import com.petgrooming.pet_system.dto.PriceSheetSummary;
import com.petgrooming.pet_system.enums.CoatType;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.enums.ServiceKind;
import com.petgrooming.pet_system.exception.ErrorCode;
import com.petgrooming.pet_system.exception.GroomingItemException;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.PriceSheet;
import com.petgrooming.pet_system.repository.GroomingItemRepository;
import com.petgrooming.pet_system.repository.PriceSheetRepository;
import com.petgrooming.pet_system.utils.CsvImportFileReader;
import jakarta.validation.Validator;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 品種價目表的維護。每一格存成一筆 GroomingItem：改價格時沿用同一筆，
 * 級距或服務不在表上了就下架（預約與單據存的是快照，不受影響）。見 docs/adr/0018-price-sheet.md。
 */
@org.springframework.stereotype.Service
@RequiredArgsConstructor
public class PriceSheetService {

    private final PriceSheetRepository priceSheetRepository;
    private final GroomingItemRepository groomingItemRepository;
    private final Validator validator;

    /** 操作紀錄內容的上限是 500 字，留一點空間。 */
    private static final int MAX_CHANGE_LENGTH = 450;

    @Transactional(readOnly = true)
    public List<PriceSheetSummary> list() {
        Map<Long, List<GroomingItem>> cells = activeCells();
        return priceSheetRepository.findAllByOrderByPetTypeDescSortOrderAscIdAsc().stream().map(sheet -> {
            List<GroomingItem> items = cells.getOrDefault(sheet.getId(), List.of());
            return new PriceSheetSummary(sheet.getId(), sheet.getPetType(), sheet.getName(), sheet.isAllBreeds(),
                    List.copyOf(sheet.getBreeds()),
                    items.stream().map(GroomingItem::getServiceName).distinct().toList(), items.size());
        }).toList();
    }

    /** 價目表裡出現過的品種，給新增毛孩的品種清單用；沒有使用價目表時是空的。 */
    @Transactional(readOnly = true)
    public List<String> breedNames(PetType petType) {
        return priceSheetRepository.findByPetTypeOrderBySortOrderAscIdAsc(petType).stream()
                .flatMap(sheet -> sheet.getBreeds().stream()).distinct().toList();
    }

    /**
     * 價目表的品種依選單分類分組，沒填分類的一張表一組，給新增毛孩的品種選單用（例如「短毛貓：暹羅、孟加拉…」）；
     * 不分品種的表不列，同一個品種出現在多張表時只放在第一張。
     */
    @Transactional(readOnly = true)
    public List<BreedGroupView> breedGroups(PetType petType) {
        Set<String> seen = new HashSet<>();
        Map<String, List<String>> groups = new LinkedHashMap<>();
        for (PriceSheet sheet : priceSheetRepository.findByPetTypeOrderBySortOrderAscIdAsc(petType)) {
            List<String> breeds = sheet.getBreeds().stream().filter(seen::add).toList();
            if (!sheet.isAllBreeds() && !breeds.isEmpty()) {
                groups.computeIfAbsent(sheet.getCategory() == null ? sheet.getName() : sheet.getCategory(),
                        key -> new ArrayList<>()).addAll(breeds);
            }
        }
        return groups.entrySet().stream()
                .map(group -> new BreedGroupView(group.getKey(), List.copyOf(group.getValue()))).toList();
    }

    @Transactional(readOnly = true)
    public PriceSheetForm get(Long id) {
        PriceSheet sheet = getSheet(id);
        return toForm(sheet, activeCells().getOrDefault(id, List.of()));
    }

    @Transactional(readOnly = true)
    public List<PriceSheetForm> exportAll() {
        Map<Long, List<GroomingItem>> cells = activeCells();
        return priceSheetRepository.findAllByOrderByPetTypeDescSortOrderAscIdAsc().stream()
                .map(sheet -> toForm(sheet, cells.getOrDefault(sheet.getId(), List.of()))).toList();
    }

    @Transactional
    public PriceSheet create(PriceSheetForm form, String username) {
        return save(newSheet(), form, username);
    }

    private PriceSheet newSheet() {
        PriceSheet sheet = new PriceSheet();
        sheet.setSortOrder((int) priceSheetRepository.count() + 1);
        return sheet;
    }

    /** 回傳這次改了哪些價格，寫操作紀錄用。 */
    @Transactional
    public String update(Long id, PriceSheetForm form, String username) {
        PriceSheetForm before = get(id);
        save(getSheet(id), form, username);
        return describeChanges(prices(before), prices(form));
    }

    /** 匯入了幾張，以及因為檔案裡沒有而移除的價目表名稱。 */
    public record ImportResult(int count, List<String> removed) {
    }

    /**
     * 匯入：同物種、同名稱的價目表整張換成新的內容；有任何錯誤就全部不存。
     *
     * @param replaceAll 換成整份新的價目表：檔案裡出現的物種，原有但檔案沒有的表一起移除。
     *                   不分品種的表（依體重的加購）不會移除，品種價目表的檔案通常不含這些
     */
    @Transactional
    public ImportResult importCsv(MultipartFile file, boolean replaceAll, String username) throws IOException {
        CsvImportFileReader.Parsed parsed = CsvImportFileReader.read(file);
        if (parsed.isLenientFallback()) {
            throw new GroomingItemException("看不懂這個檔案的文字編碼，請用 Excel 另存成「CSV UTF-8」再匯入");
        }
        List<PriceSheetForm> forms = PriceSheetCsv.parse(parsed.lines());
        List<String> removed = replaceAll ? removeMissing(forms) : List.of();
        int count = importAll(forms, username);
        if (replaceAll) {
            sortLikeFile(forms);
        }
        return new ImportResult(count, removed);
    }

    private List<String> removeMissing(List<PriceSheetForm> forms) {
        Set<PetType> types = forms.stream().map(PriceSheetForm::petType).collect(Collectors.toSet());
        Set<String> kept = forms.stream().map(form -> form.petType() + "|" + form.name().trim())
                .collect(Collectors.toSet());
        List<PriceSheet> missing = priceSheetRepository.findAllByOrderByPetTypeDescSortOrderAscIdAsc().stream()
                .filter(sheet -> types.contains(sheet.getPetType()) && !sheet.isAllBreeds()
                        && !kept.contains(sheet.getPetType() + "|" + sheet.getName())).toList();
        missing.forEach(sheet -> delete(sheet.getId()));
        return missing.stream().map(PriceSheet::getName).toList();
    }

    /** 品種選單照檔案的順序排。 */
    private void sortLikeFile(List<PriceSheetForm> forms) {
        for (int i = 0; i < forms.size(); i++) {
            int order = i + 1;
            priceSheetRepository.findByPetTypeAndName(forms.get(i).petType(), forms.get(i).name().trim())
                    .ifPresent(sheet -> sheet.setSortOrder(order));
        }
    }

    private int importAll(List<PriceSheetForm> forms, String username) {
        for (PriceSheetForm form : forms) {
            validator.validate(form).stream().findFirst().ifPresent(violation -> {
                throw new GroomingItemException("「" + form.name() + "」：" + violation.getMessage());
            });
            PriceSheet sheet = priceSheetRepository.findByPetTypeAndName(form.petType(), form.name().trim())
                    .orElseGet(this::newSheet);
            store(sheet, form, username);
        }
        forms.stream().map(PriceSheetForm::petType).distinct().forEach(this::rejectOverlaps);
        return forms.size();
    }

    @Transactional
    public String delete(Long id) {
        PriceSheet sheet = getSheet(id);
        groomingItemRepository.findByPriceSheetId(id).forEach(item -> item.setDeleted(true));
        priceSheetRepository.delete(sheet);
        syncOnsiteItems(sheet.getPetType());
        return sheet.getName();
    }

    private PriceSheet save(PriceSheet sheet, PriceSheetForm form, String username) {
        PriceSheet saved = store(sheet, form, username);
        rejectOverlaps(form.petType());
        return saved;
    }

    private PriceSheet store(PriceSheet sheet, PriceSheetForm form, String username) {
        validate(form);
        String name = form.name().trim();
        priceSheetRepository.findByPetTypeAndName(form.petType(), name)
                .filter(other -> !other.getId().equals(sheet.getId()))
                .ifPresent(other -> {
                    throw new GroomingItemException(ErrorCode.CONFLICT, "已經有一張「" + name + "」價目表了，請換一個名稱");
                });
        PetType previousType = sheet.getPetType();
        sheet.setPetType(form.petType());
        sheet.setName(name);
        sheet.setAllBreeds(form.allBreeds());
        sheet.getBreeds().clear();
        if (!form.allBreeds()) {
            sheet.getBreeds().addAll(form.breeds().stream().map(String::trim).distinct().toList());
        }
        sheet.setCurlySplitCm(form.petType() == PetType.DOG ? form.curlySplitCm() : null);
        sheet.setCategory(form.category() == null || form.category().isBlank() ? null : form.category().trim());
        sheet.setUpdatedAt(LocalDateTime.now());
        sheet.setUpdatedBy(username);
        PriceSheet saved = priceSheetRepository.save(sheet);
        saveCells(saved, form);
        syncOnsiteItems(form.petType());
        if (previousType != null && previousType != form.petType()) {
            syncOnsiteItems(previousType);
        }
        return saved;
    }

    private static Map<String, String> prices(PriceSheetForm form) {
        Map<String, String> prices = new LinkedHashMap<>();
        Double minKg = null;
        for (Row row : form.rows()) {
            for (int i = 0; i < form.services().size(); i++) {
                Service service = form.services().get(i);
                Cell cell = row.cells().get(i);
                if (cell.price() != null) {
                    prices.put(service.name().trim() + (service.coat() == null ? "" : "・" + service.coat().getLabel())
                                    + " " + weightLabel(minKg, row.maxKg()),
                            GroomingItemResponse.priceLabel(cell.price(), cell.priceMax(), false));
                }
            }
            minKg = row.maxKg();
        }
        return prices;
    }

    private static String describeChanges(Map<String, String> before, Map<String, String> after) {
        Set<String> cells = new LinkedHashSet<>(before.keySet());
        cells.addAll(after.keySet());
        List<String> changes = cells.stream().filter(cell -> !Objects.equals(before.get(cell), after.get(cell)))
                .map(cell -> cell + " " + before.getOrDefault(cell, "無") + " → " + after.getOrDefault(cell, "無"))
                .toList();
        String text = String.join("；", changes);
        return text.length() <= MAX_CHANGE_LENGTH ? text
                : text.substring(0, MAX_CHANGE_LENGTH) + "…（共改 " + changes.size() + " 格）";
    }

    // ── 檢查 ─────────────────────────────────────────────────────────────

    private static void validate(PriceSheetForm form) {
        if (form.petType() != PetType.DOG && form.petType() != PetType.CAT) {
            throw new GroomingItemException("價目表只能選狗或貓");
        }
        if (!form.allBreeds() && form.breeds().isEmpty()) {
            throw new GroomingItemException("請至少填一個適用品種，或勾選「不分品種都適用」");
        }
        Set<String> columns = new HashSet<>();
        for (Service service : form.services()) {
            if (!columns.add(columnKey(service.name().trim(), service.coat()))) {
                throw new GroomingItemException("「" + service.name().trim() + "」重複了，同一項服務只能出現一次"
                        + "（要依毛長分價格時，請選擇不同的毛長）");
            }
        }
        Double previousMax = 0.0;
        boolean anyPrice = false;
        for (Row row : form.rows()) {
            if (previousMax == null) {
                throw new GroomingItemException("只有最後一個體重級距可以不設上限");
            }
            if (row.maxKg() != null && row.maxKg() <= previousMax) {
                throw new GroomingItemException("體重級距要由小到大，" + kg(row.maxKg()) + " 公斤不能排在 "
                        + kg(previousMax) + " 公斤後面");
            }
            if (row.cells().size() != form.services().size()) {
                throw new GroomingItemException("價目表的欄數不一致，請重新整理頁面後再試");
            }
            for (Cell cell : row.cells()) {
                anyPrice |= cell.price() != null;
                if (cell.priceMax() != null && (cell.price() == null || cell.priceMax() <= cell.price())) {
                    throw new GroomingItemException("區間價的最高價要大於最低價");
                }
            }
            previousMax = row.maxKg();
        }
        if (!anyPrice) {
            throw new GroomingItemException("請至少填一格價格");
        }
    }

    /** 同一個品種的同一項服務只能在一張價目表定價，否則選單會出現兩個價格。 */
    private void rejectOverlaps(PetType petType) {
        groomingItemRepository.flush();
        Map<Long, List<GroomingItem>> cells = activeCells();
        Map<String, String> pricedBy = new HashMap<>();
        Map<String, String> pricedForAll = new HashMap<>();
        for (PriceSheet sheet : priceSheetRepository.findByPetTypeOrderBySortOrderAscIdAsc(petType)) {
            Set<String> services = cells.getOrDefault(sheet.getId(), List.of()).stream()
                    .map(GroomingItem::getServiceName).collect(Collectors.toSet());
            for (String service : services) {
                String clash = pricedForAll.get(service);
                for (String breed : sheet.isAllBreeds() ? List.<String>of() : sheet.getBreeds()) {
                    String other = pricedBy.put(service + '|' + PetMenuService.normalize(breed), sheet.getName());
                    if (other != null && !other.equals(sheet.getName())) {
                        throw overlap(breed, service, other, sheet.getName());
                    }
                }
                if (sheet.isAllBreeds()) {
                    clash = clash != null ? clash : pricedBy.entrySet().stream()
                            .filter(entry -> entry.getKey().startsWith(service + '|')).map(Map.Entry::getValue)
                            .findFirst().orElse(null);
                    pricedForAll.put(service, sheet.getName());
                }
                if (clash != null) {
                    throw overlap("不分品種", service, clash, sheet.getName());
                }
            }
        }
    }

    private static GroomingItemException overlap(String breed, String service, String first, String second) {
        return new GroomingItemException(ErrorCode.CONFLICT, "「" + breed + "」的「" + service + "」同時出現在「" + first
                + "」和「" + second + "」兩張價目表，請只留一張");
    }

    // ── 格子 ↔ 服務項目 ──────────────────────────────────────────────────

    private record CellKey(String serviceName, CoatType coat, Double minKg, Double maxKg) {
        static CellKey of(GroomingItem item) {
            return new CellKey(item.getServiceName(), item.getDogCoatLength(), item.getMinWeightKg(), item.getMaxWeightKg());
        }
    }

    private void saveCells(PriceSheet sheet, PriceSheetForm form) {
        Map<CellKey, GroomingItem> existing = new HashMap<>();
        groomingItemRepository.findByPriceSheetId(sheet.getId()).forEach(item -> existing.put(CellKey.of(item), item));
        Set<CellKey> kept = new HashSet<>();
        Double minKg = null;
        for (Row row : form.rows()) {
            for (int i = 0; i < form.services().size(); i++) {
                Service service = form.services().get(i);
                Cell cell = row.cells().get(i);
                if (cell.price() == null) {
                    continue;
                }
                CoatType coat = sheet.getPetType() == PetType.DOG ? service.coat() : null;
                CellKey key = new CellKey(service.name().trim(), coat, minKg, row.maxKg());
                kept.add(key);
                GroomingItem item = existing.getOrDefault(key, new GroomingItem());
                fill(item, sheet, service, cell, key);
                item.setSheetColumn(i);
                GroomingItem saved = groomingItemRepository.save(item);
                if (saved.getItemCode().startsWith(TEMP_CODE)) {
                    saved.setItemCode("PS" + saved.getId());
                }
            }
            minKg = row.maxKg();
        }
        existing.forEach((key, item) -> {
            if (!kept.contains(key)) {
                item.setDeleted(true);
            }
        });
    }

    /** 代碼不能重複也不能空白，存檔取得 id 之前先用暫時的。 */
    private static final String TEMP_CODE = "PS-TEMP-";

    private static void fill(GroomingItem item, PriceSheet sheet, Service service, Cell cell, CellKey key) {
        if (item.getItemCode() == null) {
            item.setItemCode(TEMP_CODE + UUID.randomUUID());
        }
        item.setPriceSheetId(sheet.getId());
        item.setServiceName(key.serviceName());
        item.setDogCoatLength(key.coat());
        item.setMinWeightKg(key.minKg());
        item.setMaxWeightKg(key.maxKg());
        item.setName(itemName(sheet, key));
        item.setDescription(service.description() == null || service.description().isBlank() ? null
                : service.description().trim());
        item.setPrice((double) cell.price());
        item.setPriceMax(cell.priceMax());
        applyService(item, sheet.getPetType(), service.kind(), key.maxKg());
        item.setBookable(service.bookable());
        item.setDiscountEligible(service.memberDiscount());
        item.setDeleted(false);
    }

    private static void applyService(GroomingItem item, PetType petType, ServiceKind kind, Double maxKg) {
        item.setApplicablePetType(petType);
        item.setPerformanceCategory(kind.categoryFor(petType, maxKg));
        item.setPoints(item.getPerformanceCategory().getDefaultPoints());
        item.setTierAddon(kind == ServiceKind.ADDON);
        item.setFullGroom(kind == ServiceKind.TRIM);
    }

    /** 例如「洗澡（貴賓 3–6kg・短毛）」；會存進單據快照，要看得出是哪一格。 */
    private static String itemName(PriceSheet sheet, CellKey key) {
        List<String> details = new ArrayList<>();
        String weight = weightLabel(key.minKg(), key.maxKg());
        String scope = sheet.isAllBreeds() ? weight : weight.isEmpty() ? sheet.getName() : sheet.getName() + " " + weight;
        if (!scope.isEmpty()) {
            details.add(scope);
        }
        if (key.coat() != null) {
            details.add(key.coat().labelFor(sheet.getCurlySplitCm() != null));
        }
        return details.isEmpty() ? key.serviceName() : key.serviceName() + "（" + String.join("・", details) + "）";
    }

    static String weightLabel(Double minKg, Double maxKg) {
        if (maxKg == null) {
            return minKg == null ? "" : "超過 " + kg(minKg) + "kg";
        }
        return minKg == null ? kg(maxKg) + "kg 以下" : kg(minKg) + "–" + kg(maxKg) + "kg";
    }

    private static String kg(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value);
    }

    /**
     * 每項服務各有一個「現場評估」項目，給超過最高級距、或價目表沒有的品種用；
     * 服務從所有價目表消失時一起下架。同名服務在不同價目表的設定不同時，以第一張的為準。
     */
    private void syncOnsiteItems(PetType petType) {
        groomingItemRepository.flush();
        Map<String, GroomingItem> services = new LinkedHashMap<>();
        groomingItemRepository.findByIsDeletedFalseAndServiceNameIsNotNull().stream()
                .filter(item -> !item.isOnsiteQuote() && item.getApplicablePetType() == petType)
                .sorted(Comparator.comparing(GroomingItem::getId))
                .forEach(item -> services.putIfAbsent(item.getServiceName(), item));
        Map<String, GroomingItem> onsite = new HashMap<>();
        groomingItemRepository.findByOnsiteQuoteTrueAndApplicablePetType(petType)
                .forEach(item -> onsite.put(item.getServiceName(), item));
        services.forEach((serviceName, sample) -> {
            GroomingItem item = onsite.getOrDefault(serviceName, new GroomingItem());
            if (item.getItemCode() == null) {
                item.setItemCode(TEMP_CODE + UUID.randomUUID());
            }
            item.setOnsiteQuote(true);
            item.setServiceName(serviceName);
            item.setName(serviceName + "（現場評估）");
            item.setDescription("超過價目表的體重或品種不在價目表上，到店評估後報價");
            item.setPrice(0.0);
            item.setSheetColumn(sample.getSheetColumn());
            applyService(item, petType, ServiceKind.of(sample.getPerformanceCategory()), null);
            item.setBookable(sample.isBookable());
            item.setDiscountEligible(sample.isDiscountEligible());
            item.setDeleted(false);
            GroomingItem saved = groomingItemRepository.save(item);
            if (saved.getItemCode().startsWith(TEMP_CODE)) {
                saved.setItemCode("PQ" + saved.getId());
            }
        });
        onsite.forEach((serviceName, item) -> {
            if (!services.containsKey(serviceName)) {
                item.setDeleted(true);
            }
        });
    }

    // ── 讀取 ─────────────────────────────────────────────────────────────

    private Map<Long, List<GroomingItem>> activeCells() {
        return groomingItemRepository.findByIsDeletedFalseAndServiceNameIsNotNull().stream()
                .filter(item -> item.getPriceSheetId() != null)
                .sorted(Comparator.comparing(GroomingItem::getSheetColumn).thenComparing(GroomingItem::getId))
                .collect(Collectors.groupingBy(GroomingItem::getPriceSheetId));
    }

    private static PriceSheetForm toForm(PriceSheet sheet, Collection<GroomingItem> items) {
        Map<String, Service> services = new LinkedHashMap<>();
        Set<Double> limits = new LinkedHashSet<>();
        Map<String, Cell> cells = new HashMap<>();
        for (GroomingItem item : items) {
            String column = columnKey(item.getServiceName(), item.getDogCoatLength());
            services.putIfAbsent(column, new Service(item.getServiceName(),
                    ServiceKind.of(item.getPerformanceCategory()), item.getDogCoatLength(),
                    item.isBookable(), item.isDiscountEligible(), item.getDescription()));
            limits.add(item.getMaxWeightKg());
            // 級距中間有整列空白時，下限會對不到上一列，要補回來才不會存成另一個級距
            if (item.getMinWeightKg() != null) {
                limits.add(item.getMinWeightKg());
            }
            cells.put(column + '|' + item.getMaxWeightKg(),
                    new Cell((int) Math.round(item.getPrice()), item.getPriceMax()));
        }
        List<Double> sorted = new ArrayList<>(limits);
        sorted.sort(Comparator.nullsLast(Comparator.naturalOrder()));
        List<Row> rows = sorted.stream().map(limit -> new Row(limit, services.keySet().stream()
                .map(column -> Objects.requireNonNullElse(cells.get(column + '|' + limit), new Cell(null, null)))
                .toList())).toList();
        return new PriceSheetForm(sheet.getPetType(), sheet.getName(), sheet.isAllBreeds(),
                List.copyOf(sheet.getBreeds()), List.copyOf(services.values()), rows,
                sheet.getCurlySplitCm(), sheet.getCategory());
    }

    private static String columnKey(String serviceName, CoatType coat) {
        return serviceName + '|' + (coat == null ? "" : coat.name());
    }

    private PriceSheet getSheet(Long id) {
        return priceSheetRepository.findById(id)
                .orElseThrow(() -> new GroomingItemException(ErrorCode.NOT_FOUND, "找不到這張價目表，可能已經被刪除"));
    }
}
