package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.enums.NotificationType;
import com.petgrooming.pet_system.exception.ErrorCode;
import com.petgrooming.pet_system.exception.InventoryException;
import com.petgrooming.pet_system.model.StoreSupply;
import com.petgrooming.pet_system.model.SupplyUsageRecord;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.StoreSupplyRepository;
import com.petgrooming.pet_system.repository.SupplyUsageRecordRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 店用洗劑管理——領用登記扣庫存、低於安全庫存量自動發 LINE 通知（對象見「LINE 通知設定」）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StoreSupplyService {

    private final StoreSupplyRepository storeSupplyRepository;
    private final BarcodeService barcodeService; // 條碼
    private final UserService userService;
    private final LineNotifier lineNotifier;
    private final StoreProfileService storeProfileService;
    private final SupplyUsageRecordRepository supplyUsageRecordRepository;

    public List<StoreSupply> listActive() {
        return storeSupplyRepository.findByIsDeletedFalseOrderByNameAsc();
    }

    public StoreSupply getById(Long id) {
        return storeSupplyRepository.findById(id)
                .orElseThrow(() -> new InventoryException(ErrorCode.NOT_FOUND, "找不到店用洗劑 #" + id));
    }

    @Transactional
    public StoreSupply create(String name, int stockQuantity, int safetyStockThreshold, int unitCost) {
        return create(name, stockQuantity, safetyStockThreshold, unitCost, null);
    }

    // 有原廠條碼就填，沒填由系統產生店內條碼
    @Transactional
    public StoreSupply create(String name, int stockQuantity, int safetyStockThreshold, int unitCost, String barcode) {
        String code = BarcodeService.normalize(barcode);
        barcodeService.assertAvailable(code, BarcodeService.TYPE_SUPPLY, null);
        StoreSupply saved = createNoBarcode(name, stockQuantity, safetyStockThreshold, unitCost);
        saved.setBarcode(code != null ? code : BarcodeService.generate(BarcodeService.TYPE_SUPPLY, saved.getId()));
        return storeSupplyRepository.save(saved);
    }

    private StoreSupply createNoBarcode(String name, int stockQuantity, int safetyStockThreshold, int unitCost) {
        if (name == null || name.isBlank()) throw new InventoryException("品名不可為空");
        if (stockQuantity < 0 || safetyStockThreshold < 0 || unitCost < 0) {
            throw new InventoryException("數量/成本不可為負數");
        }
        return storeSupplyRepository.save(StoreSupply.builder()
                .name(name.trim())
                .stockQuantity(stockQuantity)
                .safetyStockThreshold(safetyStockThreshold)
                .unitCost(unitCost)
                .build());
    }

    @Transactional
    public void update(Long id, String name, int safetyStockThreshold, int unitCost) {
        update(id, name, safetyStockThreshold, unitCost, getById(id).getBarcode());
    }

    @Transactional
    public void update(Long id, String name, int safetyStockThreshold, int unitCost, String barcode) {
        StoreSupply supply = getById(id);
        String code = BarcodeService.normalize(barcode);
        if (code == null) code = BarcodeService.generate(BarcodeService.TYPE_SUPPLY, id);
        barcodeService.assertAvailable(code, BarcodeService.TYPE_SUPPLY, id);
        supply.setBarcode(code);
        if (name == null || name.isBlank()) throw new InventoryException("品名不可為空");
        if (safetyStockThreshold < 0 || unitCost < 0) throw new InventoryException("數量/成本不可為負數");
        supply.setName(name.trim());
        supply.setSafetyStockThreshold(safetyStockThreshold);
        resetLowStockIfRefilled(supply);
        supply.setUnitCost(unitCost);
        storeSupplyRepository.save(supply);
    }

    // 進貨補貨：只會讓庫存變多，不會觸發低庫存通知（進貨當然是庫存變充足，不是變少）
    @Transactional
    public void restock(Long id, int quantity) {
        if (quantity <= 0) throw new InventoryException("進貨數量必須大於 0");
        StoreSupply supply = getById(id);
        supply.setStockQuantity(supply.getStockQuantity() + quantity);
        resetLowStockIfRefilled(supply);
        storeSupplyRepository.save(supply);
        log.info("店用洗劑「{}」進貨 +{}，目前庫存 {}", supply.getName(), quantity, supply.getStockQuantity());
    }

    // ── 員工領用登記，扣庫存；低於安全庫存量自動發 LINE 通知叫貨 ──
    @Transactional
    public void recordUsage(Long id, int quantity, String staffUsername, String note) {
        if (quantity <= 0) throw new InventoryException("領用數量必須大於 0");
        StoreSupply supply = getById(id);
        int remaining = supply.getStockQuantity() - quantity;
        if (remaining < 0) {
            throw new InventoryException("「" + supply.getName() + "」庫存不足（剩餘 "
                    + supply.getStockQuantity() + "，需要 " + quantity + "）");
        }
        supply.setStockQuantity(remaining);
        storeSupplyRepository.save(supply);

        User staff = userService.getUserEntityByUsername(staffUsername);
        log.info("店用洗劑「{}」領用 -{}，領用人：{}，目前庫存 {}",
                supply.getName(), quantity, staff.getName(), remaining);

        // 另外存一份結構化紀錄（不是只寫操作紀錄的文字備註），
        // 成本用「領用當下」的單價快照，財務報表算成本才不會受之後調價影響。
        supplyUsageRecordRepository.save(SupplyUsageRecord.builder()
                .supplyId(supply.getId())
                .supplyName(supply.getName())
                .quantity(quantity)
                .unitCostSnapshot(supply.getUnitCost())
                .usedByUsername(staff.getUsername())
                .usedByName(staff.getName())
                .note(note)
                .build());

        checkLowStock(supply);
    }

    /** 低於安全庫存只通知一次；庫存回到安全庫存以上才重新計算。沒有人收到時不算通知過，下次再試。 */
    private void checkLowStock(StoreSupply supply) {
        resetLowStockIfRefilled(supply);
        if (supply.getStockQuantity() > supply.getSafetyStockThreshold() || supply.isLowStockNotified()) {
            return;
        }
        String text = String.format(
                "\u26A0\uFE0F【庫存不足提醒】%s店用洗劑「%s」剩餘 %d（安全庫存量 %d），請盡快叫貨補貨。",
                storeProfileService.current().getShortName(),
                supply.getName(), supply.getStockQuantity(), supply.getSafetyStockThreshold());
        supply.setLowStockNotified(lineNotifier.toStaff(NotificationType.STAFF_LOW_STOCK, text) > 0);
    }

    private static void resetLowStockIfRefilled(StoreSupply supply) {
        if (supply.getStockQuantity() > supply.getSafetyStockThreshold()) {
            supply.setLowStockNotified(false);
        }
    }

    // ── 盤點——輸入實際數量，回傳差額 ──
    @Transactional
    public int stocktake(Long id, int actual) {
        if (actual < 0) throw new InventoryException("實際數量不可為負數");
        StoreSupply supply = getById(id);
        int diff = actual - supply.getStockQuantity();
        supply.setStockQuantity(actual);
        if (diff < 0 || actual > supply.getSafetyStockThreshold()) {
            checkLowStock(supply);
        }
        storeSupplyRepository.save(supply);
        return diff;
    }

    @Transactional
    public void softDelete(Long id) {
        StoreSupply supply = getById(id);
        supply.setDeleted(true);
        storeSupplyRepository.save(supply);
    }
}
