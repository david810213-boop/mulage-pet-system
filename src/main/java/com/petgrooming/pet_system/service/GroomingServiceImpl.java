package com.petgrooming.pet_system.service; 

import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors; 

import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.repository.GroomingItemComponentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.petgrooming.pet_system.dto.GroomingItemRequest;  
import com.petgrooming.pet_system.dto.GroomingItemResponse;
import com.petgrooming.pet_system.dto.UpdateGroomingItemRequest;
import com.petgrooming.pet_system.exception.GroomingItemException;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.repository.GroomingItemRepository;
import com.petgrooming.pet_system.service.interfaces.GroomingService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class GroomingServiceImpl implements GroomingService {

    private final GroomingItemRepository groomingItemRepository;
    private final GroomingItemComponentRepository groomingItemComponentRepository; // 判斷是不是完整套餐

    private static final Comparator<GroomingItem> SHEET_ORDER = Comparator
            .comparing(GroomingItem::getApplicablePetType)
            .thenComparing(GroomingItem::isTierAddon)
            .thenComparing(GroomingItem::getPriceSheetId, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(GroomingItem::getMinWeightKg, Comparator.nullsFirst(Comparator.naturalOrder()))
            .thenComparing(GroomingItem::getSheetColumn);

    /** 品種價目表的項目排最前面：主要服務、再來加購，同一張表依體重與欄位排；其他項目維持原本的順序。 */
    private static final Comparator<GroomingItem> MENU_ORDER = Comparator
            .comparing((GroomingItem item) -> !item.isPetSpecific())
            .thenComparing((a, b) -> a.isPetSpecific() && b.isPetSpecific() ? SHEET_ORDER.compare(a, b) : 0);

    /**
     * 新增美容服務項目
     */
    @Override
    @Transactional
    public void createItem(GroomingItemRequest request) {
        // 1. 防重機制：檢查 ItemCode（如 GS001）是否已經存在於資料庫
        if (groomingItemRepository.existsByItemCode(request.getItemCode())) {
            throw new GroomingItemException("建立失敗：項目代碼 [" + request.getItemCode() + "] 已存在！");
        }

        // 2. 建立全新的 Entity 並將 DTO 的資料填入
        GroomingItem item = new GroomingItem();
        item.setItemCode(request.getItemCode());
        item.setName(request.getName());
        item.setDescription(request.getDescription());
        item.setPrice(request.getPrice());
        item.setPriceMax(checkedPriceMax(request.getPrice(), request.getPriceMax()));
        item.setDeleted(false); // 新增的項目預設就是直接上架使用
        item.setBookable(request.getBookable() != null && request.getBookable());
        item.setDiscountEligible(request.getDiscountEligible() == null || request.getDiscountEligible());

        // 分類決定積分（每個分類都有預設積分，不用手動輸入），也決定
        // 這個項目會不會被回洗優惠/首次體驗優惠這類「依分類判斷」的邏輯認得到。
        var category = request.getPerformanceCategory() != null
                ? request.getPerformanceCategory()
                : PerformanceCategory.OTHER;
        item.setPerformanceCategory(category);
        // 積分分類——店家有指定就用指定值，沒指定才退回分類預設值（維持舊行為）
        item.setPoints(request.getPoints() != null ? request.getPoints() : category.getDefaultPoints());
        item.setRequiresExistingCustomer(request.getRequiresExistingCustomer() != null && request.getRequiresExistingCustomer());
        item.setApplicablePetType(request.getApplicablePetType());

        // 3. 實質寫入資料庫
        groomingItemRepository.save(item);
    }

    /**
     * 1. 撈出整個美容項目菜單 (只拿沒被下架的)
     * CHECKIN/CHECKOUT/COMPLETE 這三個項目是初始化時建立的內部流程標記
     * （接待入場/接待送出/完成確認，$0 元，積分邏輯直接用 PerformanceCategory 計算，
     * 不會真的去查這三個項目），不是給客人選的真實服務，一律從價目表/選單中排除。
     */
    @Override
    @Transactional(readOnly = true) 
    public List<GroomingItemResponse> getAllItems() {
        List<GroomingItem> items = groomingItemRepository.findByIsDeletedFalse();
        return items.stream()
                .filter(GroomingServiceImpl::isCustomerFacingItem)
                .sorted(MENU_ORDER)
                .map(GroomingItemResponse::from)
                .collect(Collectors.toList());
    }

    // 排除接待流程用的內部標記項目（CHECKIN / CHECKOUT / COMPLETE）
    private static boolean isCustomerFacingItem(GroomingItem item) {
        var category = item.getPerformanceCategory();
        return category != PerformanceCategory.CHECKIN
                && category != PerformanceCategory.CHECKOUT
                && category != PerformanceCategory.COMPLETE;
    }

    /**
     * 1b. 只撈可線上預約的項目（大美容 / 小美容 / 精緻洗 / 定製洗）
     */
    @Override
    @Transactional(readOnly = true)
    public List<GroomingItemResponse> getBookableItems() {
        return groomingItemRepository.findByBookableTrueAndIsDeletedFalse().stream()
                .sorted(MENU_ORDER)
                .map(this::toResponseWithPackageFlag)
                .collect(Collectors.toList());
    }

    // 假日限定套餐——判斷「這個項目是不是完整套餐」，
    // 用既有的訊號（有沒有副組成）判斷，不用另外加資料庫欄位：CAT013~024、
    // DOG001~036 這類套餐主力項目都設定了副組成（洗+吹+基礎美容拆分），
    // CAT025~028、GS001~012 這類單項加購沒有副組成。
    // LIFF 預約頁依這個欄位在假日（週六日）把非套餐項目整列隱藏，只能選套餐。
    private GroomingItemResponse toResponseWithPackageFlag(GroomingItem item) {
        GroomingItemResponse res = GroomingItemResponse.from(item);
        // 品種價目表的主要服務都算完整套餐，只有加購不算
        res.setIsPackage(item.isPetSpecific() ? !item.isTierAddon()
                : !groomingItemComponentRepository.findByGroomingItemId(item.getId()).isEmpty());
        return res;
    }

    /**
     * 2. 修改指定的美容項目（名稱/描述/金額/是否可預約）——不含代碼，代碼不可改
     */
    @Override
    @Transactional
    public GroomingItemResponse updateItem(Long id, UpdateGroomingItemRequest request) {
        GroomingItem item = groomingItemRepository.findById(id)
                .orElseThrow(() -> new GroomingItemException("修改失敗：找不到 ID 為 " + id + " 的美容項目"));
        rejectPriceSheetItem(item);

        item.setName(request.getName());
        item.markFullGroom();
        item.setDescription(request.getDescription());
        item.setPrice(request.getPrice());
        item.setPriceMax(checkedPriceMax(request.getPrice(), request.getPriceMax()));
        if (request.getBookable() != null) item.setBookable(request.getBookable());
        if (request.getPoints() != null) item.setPoints(request.getPoints()); // 積分分類可個別調整
        if (request.getRequiresExistingCustomer() != null) item.setRequiresExistingCustomer(request.getRequiresExistingCustomer());
        if (request.getApplicablePetType() != null) item.setApplicablePetType(request.getApplicablePetType());
        
        GroomingItem updatedItem = groomingItemRepository.save(item);
        return GroomingItemResponse.from(updatedItem);
    }

    /** 價目表的格子在這裡單獨改，下次儲存價目表時會被蓋掉，一律請店家到價目表改。 */
    private static void rejectPriceSheetItem(GroomingItem item) {
        if (item.isPetSpecific()) {
            throw new GroomingItemException("「" + item.getName() + "」屬於品種價目表，請到「品種價目表」修改");
        }
    }

    /** 區間價的最高價；沒填或跟價格相同就是固定價格。 */
    private static Integer checkedPriceMax(Double price, Integer priceMax) {
        if (priceMax == null || priceMax == Math.round(price)) {
            return null;
        }
        if (priceMax < price) {
            throw new GroomingItemException("最高價不能低於最低價");
        }
        return priceMax;
    }

    /**
     * 3. 刪除指定的美容項目 (實作「邏輯刪除」下架)
     */
    @Override
    @Transactional
    public void deleteItem(Long id) {
        GroomingItem item = groomingItemRepository.findById(id)
                .orElseThrow(() -> new GroomingItemException("刪除失敗：找不到 ID 為 " + id + " 的美容項目"));
        rejectPriceSheetItem(item);

        item.setDeleted(true); 
        groomingItemRepository.save(item);
    }
}