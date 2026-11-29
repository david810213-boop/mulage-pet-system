package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.GroomingItemResponse;
import com.petgrooming.pet_system.dto.PetResponse;
import com.petgrooming.pet_system.enums.CoatType;
import com.petgrooming.pet_system.enums.DogWeightTier;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 服務項目菜單篩選：網頁版與手機版的開單、結帳、現場單共用同一套規則，避免改一邊漏改另一邊。
 */
@Component
public class GroomingMenuFilter {

    /**
     * 開單選單收在「其他加購（不計積分）」的項目。依體型的定制調理加購是精緻洗的常規加購，
     * 基礎調理雖然 0 分（分類 OTHER）也放在主要項目，跟 AD、HC 一起。
     */
    public static boolean isOtherAddon(GroomingItemResponse item) {
        return "OTHER".equals(item.getPerformanceCategory()) && !item.isTierAddon();
    }

    /**
     * 「僅限既有客戶」＋「適用物種」篩選。
     */
    public List<GroomingItemResponse> filterFor(List<GroomingItemResponse> items,
            boolean isExisting, String petType) {
        return items.stream()
                .filter(i -> isExisting || !i.isRequiresExistingCustomer())
                .filter(i -> i.getApplicablePetType() == null || i.getApplicablePetType().equalsIgnoreCase(petType))
                .toList();
    }

    /**
     * 現場單用：沒綁會員／查不到寵物時物種是 null，這時不篩物種（避免誤擋），
     * 只套「僅限既有客戶」規則；有物種時跟 filterFor() 相同。
     * 跟網頁版現場單核對頁、結帳頁的篩選條件一致。
     */
    public List<GroomingItemResponse> filterForOptionalPetType(List<GroomingItemResponse> items,
            boolean isExisting, String petType) {
        if (petType == null) {
            return items.stream()
                    .filter(i -> isExisting || !i.isRequiresExistingCustomer())
                    .toList();
        }
        return filterFor(items, isExisting, petType);
    }

    /**
     * 在 filterFor() 的基礎上，再依這隻寵物的體型進一步篩選（店家規定，網頁版與手機版一致）：
     * <ul>
     *   <li>狗狗：已鎖定固定套餐只顯示該套餐（鎖定的套餐已下架則當作沒鎖定）；否則依體重級距（毛長已定義時再依毛長）篩選。
     *       依體型×毛長的加購（tierAddon）不管有沒有鎖定，都依體重級距與毛長篩選。
     *       還沒填體重時不顯示有體重級距的套餐，頁面須以 {@link #needsWeight} 提醒店員先填寫體重</li>
     *   <li>貓咪：只顯示符合毛髮分類的項目；品種不在對照表（沒有分類）時無從判斷，顯示全部</li>
     *   <li>與體型無關的項目（加購、指甲修剪等）一律顯示</li>
     * </ul>
     */
    public List<GroomingItemResponse> filterForPetShape(List<GroomingItemResponse> items,
            boolean isExisting, String petType, PetResponse pet) {
        var base = filterFor(items, isExisting, petType);
        if (pet == null) return base;

        boolean isDog = "DOG".equalsIgnoreCase(petType);
        boolean isCat = "CAT".equalsIgnoreCase(petType);
        // 鎖定的套餐已經下架（不在清單裡）時當作沒鎖定，否則選單會整個空掉
        Long lockedItemId = pet.getLockedGroomingItemId() != null
                && base.stream().anyMatch(i -> i.getId().equals(pet.getLockedGroomingItemId()))
                ? pet.getLockedGroomingItemId() : null;

        final boolean hasWeight = pet.getWeight() != null && pet.getWeight() > 0;
        // 加購也要依體重級距篩選，所以鎖定套餐的狗一樣要算出級距
        final DogWeightTier dogTier = isDog && hasWeight ? DogWeightTier.forWeight(pet.getWeight()) : null;
        final CoatType petCoatType = pet.getCoatType();
        final boolean coatDefined = isDog
                && (petCoatType == CoatType.SHORT
                        || petCoatType == CoatType.LONG
                        || petCoatType == CoatType.MEDIUM);
        final String catCoatCategory =
                isCat && pet.getCatCoatCategory() != null ? pet.getCatCoatCategory().name() : null;

        return base.stream()
                .filter(i -> {
                    if (i.getDogWeightTier() != null) {
                        // 已鎖定固定套餐：套餐只顯示鎖定的那一項，加購照體型與毛長篩選
                        if (lockedItemId != null && !i.isTierAddon()) return i.getId().equals(lockedItemId);
                        // 還沒填體重：判斷不出級距，頁面另外提醒店員先填體重
                        if (dogTier == null) return false;
                        if (!i.getDogWeightTier().equals(dogTier.name())) return false;
                        if (coatDefined && i.getDogCoatLength() != null) {
                            return i.getDogCoatLength().equals(petCoatType.name());
                        }
                        return true;
                    }
                    // 貓咪：依毛髮分類篩選；品種不在對照表裡（分類是 null）時不篩選，顯示全部讓店家人工判斷
                    if (i.getCatCoatCategory() != null) {
                        if (catCoatCategory != null) return i.getCatCoatCategory().equals(catCoatCategory);
                        return true;
                    }
                    // 跟體型/毛髮分類無關的項目（例如指甲修剪、加購項目），不受這層篩選影響
                    return true;
                })
                .toList();
    }

    /** 狗狗沒有鎖定固定套餐、又還沒填體重時，無法判斷適用的套餐，頁面須提醒店員先填寫體重。 */
    public boolean needsWeight(String petType, PetResponse pet) {
        return pet != null
                && "DOG".equalsIgnoreCase(petType)
                && pet.getLockedGroomingItemId() == null
                && (pet.getWeight() == null || pet.getWeight() <= 0);
    }
}
