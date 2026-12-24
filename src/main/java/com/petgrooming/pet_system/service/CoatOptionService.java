package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.CoatOption;
import com.petgrooming.pet_system.enums.CoatType;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.model.Pet;
import com.petgrooming.pet_system.model.PriceSheet;
import com.petgrooming.pet_system.repository.GroomingItemRepository;
import com.petgrooming.pet_system.repository.PriceSheetRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 狗狗的毛長選單要列哪些、叫什麼名字。沒有狗的品種價目表時，四種毛長全部列出；有價目表時：
 * 捲毛犬種只分短捲毛、長捲毛，其他品種在沒有任何價格用到中長毛時不列中長毛，選了也對不到價格。
 */
@Service
@RequiredArgsConstructor
public class CoatOptionService {

    private final PriceSheetRepository priceSheetRepository;
    private final GroomingItemRepository groomingItemRepository;

    /** 一隻毛孩的毛長名稱與可以選的毛長。 */
    public record CoatView(String label, List<CoatOption> options) {
    }

    /** 毛孩 id → 毛長；只有狗。 */
    @Transactional(readOnly = true)
    public Map<Long, CoatView> viewsFor(Collection<Pet> pets) {
        List<Pet> dogs = pets.stream().filter(pet -> pet.getPetType() == PetType.DOG).toList();
        if (dogs.isEmpty()) {
            return Map.of();
        }
        List<PriceSheet> sheets = dogSheets();
        boolean mediumUsed = mediumUsed(sheets);
        Map<Long, CoatView> views = new HashMap<>();
        for (Pet dog : dogs) {
            Integer split = curlySplit(sheets, dog.getBreed());
            views.put(dog.getId(), new CoatView(dog.getCoatType().labelFor(split != null),
                    options(split, mediumUsed, dog.getCoatType())));
        }
        return views;
    }

    /** 還沒建檔的狗，依輸入的品種列出毛長。 */
    @Transactional(readOnly = true)
    public List<CoatOption> optionsFor(String breed) {
        List<PriceSheet> sheets = dogSheets();
        return options(curlySplit(sheets, breed), mediumUsed(sheets), null);
    }

    private List<PriceSheet> dogSheets() {
        return priceSheetRepository.findByPetTypeOrderBySortOrderAscIdAsc(PetType.DOG);
    }

    private boolean mediumUsed(List<PriceSheet> sheets) {
        return sheets.isEmpty()
                || groomingItemRepository.existsByIsDeletedFalseAndPriceSheetIdIsNotNullAndDogCoatLength(CoatType.MEDIUM);
    }

    private static Integer curlySplit(List<PriceSheet> sheets, String breed) {
        return sheets.stream().filter(sheet -> sheet.getCurlySplitCm() != null && PetMenuService.hasBreed(sheet, breed))
                .map(PriceSheet::getCurlySplitCm).findFirst().orElse(null);
    }

    /** 毛孩目前的毛長就算已經不列，也要留在選單，否則畫面會顯示成別的毛長。 */
    private static List<CoatOption> options(Integer curlySplitCm, boolean mediumUsed, CoatType current) {
        List<CoatOption> options = new ArrayList<>();
        for (CoatType coat : List.of(CoatType.UNDEFINED, CoatType.SHORT, CoatType.MEDIUM, CoatType.LONG)) {
            if (coat != CoatType.MEDIUM || coat == current || mediumUsed && curlySplitCm == null) {
                options.add(new CoatOption(coat, optionLabel(coat, curlySplitCm)));
            }
        }
        return options;
    }

    private static String optionLabel(CoatType coat, Integer curlySplitCm) {
        String label = coat.labelFor(curlySplitCm != null);
        if (curlySplitCm == null) {
            return label;
        }
        return switch (coat) {
            case SHORT -> label + "（" + curlySplitCm + " 公分以下）";
            case LONG -> label + "（超過 " + curlySplitCm + " 公分）";
            default -> label;
        };
    }
}
