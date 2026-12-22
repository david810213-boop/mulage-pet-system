package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.exception.ErrorCode;
import com.petgrooming.pet_system.exception.InventoryException;
import com.petgrooming.pet_system.model.RetailProduct;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.RetailProductRepository;
import com.petgrooming.pet_system.repository.WalletRepository;
import jakarta.persistence.EntityManager;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 零售商品管理。
 */
@Service
@RequiredArgsConstructor
public class RetailProductService {

    private final RetailProductRepository retailProductRepository;
    private final BarcodeService barcodeService; // 條碼
    private final WalletRepository walletRepository;
    private final MemberTierService memberTierService;
    private final EntityManager entityManager;

    /** 效期在這幾天內（含已過期）就提醒，店家決定的天數。 */
    public static final int EXPIRY_WARN_DAYS = 90;

    public List<RetailProduct> listActive() {
        return retailProductRepository.findByIsDeletedFalseOrderByNameAsc();
    }

    /** 上架商品中，效期已過或在提醒天數內的，最早到期的排前面。 */
    public List<RetailProduct> listExpiringSoon(LocalDate today) {
        LocalDate warnUntil = today.plusDays(EXPIRY_WARN_DAYS);
        return listActive().stream()
                .filter(p -> p.getExpiryDate() != null && !p.getExpiryDate().isAfter(warnUntil))
                .sorted(Comparator.comparing(RetailProduct::getExpiryDate))
                .toList();
    }

    /** 效期狀態文字：已過期、快到期，沒有記錄或還很久時回傳 null。 */
    public static String expiryStatus(LocalDate expiryDate, LocalDate today) {
        if (expiryDate == null) {
            return null;
        }
        if (expiryDate.isBefore(today)) {
            return "已過期";
        }
        return expiryDate.isAfter(today.plusDays(EXPIRY_WARN_DAYS)) ? null : "快到期";
    }

    /** 設定或清除效期（null＝清除）。 */
    @Transactional
    public void setExpiryDate(Long id, LocalDate expiryDate) {
        RetailProduct product = getById(id);
        product.setExpiryDate(expiryDate);
        retailProductRepository.save(product);
    }

    // 成本回填清單，只列出 unitCost 還是 0 的上架商品
    public List<RetailProduct> listPendingCostBackfill() {
        return retailProductRepository.findByIsDeletedFalseAndUnitCostOrderByNameAsc(0);
    }

    // 批次回填成本——一次送整頁的 id→成本 對照表，逐筆寫入。
    // 跳過負數（防呆，理論上前端 input min="0" 已經擋掉，這裡後端再擋一次）
    // 跟金額沒填/沒改的（維持 0，不強迫店家一定要填滿整頁才能送出，可以分批補）。
    // 回傳實際更新的筆數，讓畫面能提示店家「這次補了幾筆」。
    @Transactional
    public int bulkUpdateCost(Map<Long, Integer> idToCost) {
        int updated = 0;
        for (var entry : idToCost.entrySet()) {
            Integer cost = entry.getValue();
            if (cost == null || cost <= 0) continue; // 沒填或填 0 就跳過，不算一次更新
            RetailProduct product = retailProductRepository.findById(entry.getKey()).orElse(null);
            if (product == null || product.isDeleted()) continue;
            product.setUnitCost(cost);
            retailProductRepository.save(product);
            updated++;
        }
        return updated;
    }

    public RetailProduct getById(Long id) {
        return retailProductRepository.findById(id)
                .orElseThrow(() -> new InventoryException(ErrorCode.NOT_FOUND, "找不到商品 #" + id));
    }

    @Transactional
    public RetailProduct create(String name, int price, int stockQuantity, String description, int unitCost) {
        return create(name, price, stockQuantity, description, unitCost, null);
    }

    // 有原廠條碼就填，沒填由系統產生店內條碼
    @Transactional
    public RetailProduct create(String name, int price, int stockQuantity, String description, int unitCost,
            String barcode) {
        String code = BarcodeService.normalize(barcode);
        barcodeService.assertAvailable(code, BarcodeService.TYPE_RETAIL, null);
        RetailProduct saved = createNoBarcode(name, price, stockQuantity, description, unitCost);
        saved.setBarcode(code != null ? code : BarcodeService.generate(BarcodeService.TYPE_RETAIL, saved.getId()));
        return retailProductRepository.save(saved);
    }

    private RetailProduct createNoBarcode(String name, int price, int stockQuantity, String description, int unitCost) {
        if (name == null || name.isBlank()) throw new InventoryException("商品名稱不可為空");
        if (price < 0) throw new InventoryException("售價不可為負數");
        if (stockQuantity < 0) throw new InventoryException("庫存量不可為負數");
        if (unitCost < 0) throw new InventoryException("成本不可為負數");
        return retailProductRepository.save(RetailProduct.builder()
                .name(name.trim())
                .price(price)
                .stockQuantity(stockQuantity)
                .description(description == null || description.isBlank() ? null : description.trim())
                .unitCost(unitCost)
                .build());
    }

    /** 會員價必須在 0 到售價之間；null 表示沒有會員價。 */
    public static void checkMemberPrice(int price, Integer memberPrice) {
        if (memberPrice == null) return;
        if (memberPrice < 0) throw new InventoryException("會員價不可為負數");
        if (memberPrice > price) throw new InventoryException("會員價不可高於售價");
    }

    /** 新增商品並設定會員價（memberPrice 為 null＝沒有會員價）。 */
    @Transactional
    public RetailProduct create(String name, int price, int stockQuantity, String description, int unitCost,
            String barcode, Integer memberPrice) {
        checkMemberPrice(price, memberPrice);
        RetailProduct product = create(name, price, stockQuantity, description, unitCost, barcode);
        product.setMemberPrice(memberPrice);
        return retailProductRepository.save(product);
    }

    /** 修改商品與會員價；barcode 為 null＝不改條碼，memberPrice 為 null＝清除會員價。 */
    @Transactional
    public void update(Long id, String name, int price, String description, int unitCost, String barcode,
            Integer memberPrice) {
        checkMemberPrice(price, memberPrice);
        RetailProduct product = getById(id);
        product.setMemberPrice(null); // 先清掉，調降售價時才不會被舊的會員價擋下
        update(id, name, price, description, unitCost, barcode != null ? barcode : product.getBarcode());
        product.setMemberPrice(memberPrice);
        retailProductRepository.save(product);
    }

    /** 這位顧客買這項商品的單價；member 代表適用會員優惠。 */
    public record RetailPrice(int amount, boolean member) {
    }

    /** 會員卡在有效期內時，依等級設定用商品的會員價或商品折扣，兩種都有就取便宜的。 */
    public RetailPrice priceFor(RetailProduct product, User customer) {
        RetailPrice regular = new RetailPrice(product.getPrice(), false);
        if (customer == null || customer.getId() == null) {
            return regular;
        }
        return walletRepository.findByUserId(customer.getId())
                .flatMap(wallet -> memberTierService.tiers().activeTier(wallet))
                .flatMap(tier -> Stream.of(tier.isMemberPrice() ? product.getMemberPrice() : null,
                                percentOf(product.getPrice(), tier.getRetailPercent()))
                        .filter(Objects::nonNull).min(Comparator.naturalOrder()))
                .map(price -> new RetailPrice(price, true)).orElse(regular);
    }

    private static Integer percentOf(int price, Integer percent) {
        return percent == null ? null : (int) Math.round(price * percent / 100.0);
    }

    /** 這位顧客買這項商品是否適用會員優惠。 */
    public boolean memberPriceApplies(RetailProduct product, User customer) {
        return priceFor(product, customer).member();
    }

    @Transactional
    public void update(Long id, String name, int price, String description, int unitCost) {
        update(id, name, price, description, unitCost, getById(id).getBarcode());
    }

    // 可修改條碼（留空＝改回系統產生的店內條碼）
    @Transactional
    public void update(Long id, String name, int price, String description, int unitCost, String barcode) {
        RetailProduct product = getById(id);
        String code = BarcodeService.normalize(barcode);
        if (code == null) code = BarcodeService.generate(BarcodeService.TYPE_RETAIL, id);
        barcodeService.assertAvailable(code, BarcodeService.TYPE_RETAIL, id);
        product.setBarcode(code);
        if (name == null || name.isBlank()) throw new InventoryException("商品名稱不可為空");
        if (price < 0) throw new InventoryException("售價不可為負數");
        if (unitCost < 0) throw new InventoryException("成本不可為負數");
        product.setName(name.trim());
        product.setPrice(price);
        product.setDescription(description == null || description.isBlank() ? null : description.trim());
        product.setUnitCost(unitCost);
        if (product.getMemberPrice() != null && product.getMemberPrice() > price) {
            throw new InventoryException("售價不可低於會員價（$" + product.getMemberPrice() + "），請先調整會員價");
        }
        retailProductRepository.save(product);
    }

    // 手動調整庫存（進貨補貨、盤點修正）。delta 可正可負。
    @Transactional
    public void adjustStock(Long id, int delta) {
        RetailProduct product = lockProduct(id);
        int newQuantity = product.getStockQuantity() + delta;
        if (newQuantity < 0) throw new InventoryException("庫存量不可調整為負數（目前庫存 " + product.getStockQuantity() + "）");
        product.setStockQuantity(newQuantity);
        retailProductRepository.save(product);
    }

    /**
     * 一次調整多項商品的庫存（productId → 增減數量）。任一項會變成負數就整批不存，
     * 錯誤訊息帶出商品名稱，店員改好再送一次即可。
     */
    @Transactional
    public void adjustStockBatch(Map<Long, Integer> deltas) {
        if (deltas.isEmpty()) {
            throw new InventoryException("沒有要調整的商品，請先在「調庫存」欄位填數量");
        }
        for (Map.Entry<Long, Integer> entry : deltas.entrySet()) {
            RetailProduct product = lockProduct(entry.getKey());
            int newQuantity = product.getStockQuantity() + entry.getValue();
            if (newQuantity < 0) {
                throw new InventoryException("「" + product.getName() + "」庫存不可調整為負數（目前庫存 "
                        + product.getStockQuantity() + "），這次全部都沒有儲存");
            }
            product.setStockQuantity(newQuantity);
            retailProductRepository.save(product);
        }
    }

    // ── 盤點——輸入實際數量，回傳差額 ──
    @Transactional
    public int stocktake(Long id, int actual) {
        if (actual < 0) throw new InventoryException("實際數量不可為負數");
        RetailProduct product = lockProduct(id);
        int diff = actual - product.getStockQuantity();
        product.setStockQuantity(actual);
        retailProductRepository.save(product);
        return diff;
    }

    /**
     * 取得商品並加悲觀寫鎖，鎖持有到本交易 commit，讓同一商品的扣庫存／調整／盤點依序執行，
     * 避免兩筆結帳都讀到「還有 1 件」而多賣。商品可能已在本交易被讀取過（例如結帳時先顯示品名）。
     *
     * 做法：先 flush 本交易尚未寫入的修改、把快取中的舊實體移除，再以 SELECT ... FOR UPDATE 讀取。
     * 鎖定讀取永遠讀最新已提交資料（含本交易自己的寫入），也不會拿到快取中的舊值。
     * 不可改用 refresh：實體已持有鎖時 Hibernate 會改發一般查詢，在 MySQL 可重複讀隔離層級下
     * 只讀到交易開始時的快照；也不可只用鎖定查詢：實體已在快取中時 Hibernate 會回傳舊值。
     */
    private RetailProduct lockProduct(Long id) {
        entityManager.flush();
        retailProductRepository.findById(id).ifPresent(entityManager::detach);
        return retailProductRepository.lockById(id)
                .orElseThrow(() -> new InventoryException(ErrorCode.NOT_FOUND, "找不到商品 #" + id));
    }

    @Transactional
    public void softDelete(Long id) {
        RetailProduct product = getById(id);
        product.setDeleted(true);
        retailProductRepository.save(product);
    }

    // ── 結帳扣庫存 ──────────────────────────────────────────────────────
    // 結帳成功才真的扣庫存（避免開單到一半、還沒結帳就先扣掉，
    // 之後如果這筆訂單被取消或一直沒結帳，庫存會對不上）。
    @Transactional
    public void deductStock(Long id, int quantity) {
        if (quantity <= 0) return;
        RetailProduct product = lockProduct(id);
        int remaining = product.getStockQuantity() - quantity;
        if (remaining < 0) {
            throw new InventoryException("「" + product.getName() + "」庫存不足（剩餘 "
                    + product.getStockQuantity() + "，需要 " + quantity + "）");
        }
        product.setStockQuantity(remaining);
        retailProductRepository.save(product);
    }
}
