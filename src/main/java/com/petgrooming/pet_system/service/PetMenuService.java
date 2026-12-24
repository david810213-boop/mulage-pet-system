package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.enums.CoatType;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.Pet;
import com.petgrooming.pet_system.model.PriceSheet;
import com.petgrooming.pet_system.repository.GroomingItemRepository;
import com.petgrooming.pet_system.repository.PriceSheetRepository;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 依品種價目表決定每隻毛孩可以選哪些項目。比對只在這裡做，各個頁面拿結果（PetResponse.menuItemIds）來篩選，
 * 不要在前端另外寫一份。沒有使用價目表的店家，結果一律是空的，菜單照原本的規則篩選。
 */
@Service
@RequiredArgsConstructor
public class PetMenuService {

    private final GroomingItemRepository groomingItemRepository;
    private final PriceSheetRepository priceSheetRepository;

    /** 一隻毛孩的價目表結果：可以選的項目 id，以及是不是因為沒填體重而無從判斷。 */
    public record PetMenu(List<Long> itemIds, boolean needsWeight) {

        static final PetMenu NONE = new PetMenu(List.of(), false);
    }

    /** 毛孩 id → 價目表結果；沒有使用價目表時是空的。 */
    @Transactional(readOnly = true)
    public Map<Long, PetMenu> menusFor(Collection<Pet> pets) {
        List<GroomingItem> items = groomingItemRepository.findByIsDeletedFalseAndServiceNameIsNotNull();
        if (items.isEmpty() || pets.isEmpty()) {
            return Map.of();
        }
        Map<Long, PriceSheet> sheets = priceSheetRepository.findAll().stream()
                .collect(Collectors.toMap(PriceSheet::getId, Function.identity()));
        Map<Long, PetMenu> result = new HashMap<>();
        pets.forEach(pet -> result.put(pet.getId(), menuFor(pet, items, sheets)));
        return result;
    }

    /** 這隻毛孩能不能選這個項目；跟價目表無關的項目一律可以（另有其他規則檢查）。 */
    @Transactional(readOnly = true)
    public boolean isAvailable(Pet pet, GroomingItem item) {
        return !item.isPetSpecific()
                || menusFor(List.of(pet)).getOrDefault(pet.getId(), PetMenu.NONE).itemIds().contains(item.getId());
    }

    /**
     * 先找品種、體重、毛長都符合的格子；某項服務一格都沒有對到（超過最高級距，或價目表沒有這個品種）時，
     * 改給這項服務的「現場評估」。還沒填體重時無從判斷，什麼都不給，頁面會提醒先填體重。
     * 已經鎖定固定組合的毛孩，主要服務只給鎖定的那一項，加購照常。
     */
    static PetMenu menuFor(Pet pet, List<GroomingItem> items, Map<Long, PriceSheet> sheets) {
        List<GroomingItem> sameSpecies = items.stream()
                .filter(item -> item.getApplicablePetType() == pet.getPetType()).toList();
        Long lockedId = sameSpecies.stream().map(GroomingItem::getId)
                .filter(id -> id.equals(pet.getLockedGroomingItemId())).findFirst().orElse(null);
        if (pet.getWeight() == null || pet.getWeight() <= 0) {
            return new PetMenu(lockedId == null ? List.of() : List.of(lockedId),
                    lockedId == null && !sameSpecies.isEmpty());
        }
        Set<Long> sheetIds = sheets.values().stream()
                .filter(sheet -> sheet.isAllBreeds() || hasBreed(sheet, pet.getBreed()))
                .map(PriceSheet::getId).collect(Collectors.toSet());
        Set<String> priced = new HashSet<>();
        Set<Long> matched = new HashSet<>();
        for (GroomingItem item : sameSpecies) {
            if (sheetIds.contains(item.getPriceSheetId()) && matches(pet, item, sheets.get(item.getPriceSheetId()))) {
                matched.add(item.getId());
                priced.add(item.getServiceName());
            }
        }
        return new PetMenu(sameSpecies.stream()
                .filter(item -> lockedId != null && !item.isTierAddon() ? item.getId().equals(lockedId)
                        : item.isOnsiteQuote() ? !priced.contains(item.getServiceName())
                        : matched.contains(item.getId()))
                .map(GroomingItem::getId).toList(), false);
    }

    private static boolean matches(Pet pet, GroomingItem item, PriceSheet sheet) {
        return (item.getMinWeightKg() == null || pet.getWeight() > item.getMinWeightKg())
                && (item.getMaxWeightKg() == null || pet.getWeight() <= item.getMaxWeightKg())
                && coatMatches(pet, item, sheet);
    }

    /** 毛長還沒定義時兩種都列出來，讓店員自己判斷，不誤擋；捲毛犬種沒有中長毛，選了也當作還沒定義。 */
    private static boolean coatMatches(Pet pet, GroomingItem item, PriceSheet sheet) {
        return item.getDogCoatLength() == null || pet.getPetType() != PetType.DOG
                || pet.getCoatType() == null || pet.getCoatType() == CoatType.UNDEFINED
                || pet.getCoatType() == CoatType.MEDIUM && sheet.getCurlySplitCm() != null
                || pet.getCoatType() == item.getDogCoatLength();
    }

    static boolean hasBreed(PriceSheet sheet, String breed) {
        String wanted = normalize(breed);
        return !wanted.isEmpty() && sheet.getBreeds().stream().map(PetMenuService::normalize).anyMatch(wanted::equals);
    }

    /** 忽略空白、大小寫與結尾的「犬」「狗」「貓」，顧客打「貴賓犬」也對得到「貴賓」。 */
    static String normalize(String breed) {
        String name = breed == null ? "" : breed.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
        return name.length() > 2 && name.matches(".*[犬狗貓]") ? name.substring(0, name.length() - 1) : name;
    }
}
