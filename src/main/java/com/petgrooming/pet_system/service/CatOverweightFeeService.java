package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.Pet;
import com.petgrooming.pet_system.repository.GroomingItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.Optional;
import java.util.Set;

/**
 * 貓咪超重加價：開單、核對時依毛孩檔案的體重自動帶入對應的加價項目（V24）。
 * 只在這張單有貓咪美容項目、而且還沒有超重加價時才加；店員之後可以移除或改價。
 */
@Service
@RequiredArgsConstructor
public class CatOverweightFeeService {

    static final String MEDIUM_FEE_CODE = "CATW01";
    static final String HEAVY_FEE_CODE = "CATW02";
    static final double MEDIUM_KG = 5.9;
    static final double HEAVY_KG = 8.0;
    private static final Set<String> FEE_CODES = Set.of(MEDIUM_FEE_CODE, HEAVY_FEE_CODE);

    private final GroomingItemRepository groomingItemRepository;

    /** 這隻貓這張單要自動加的超重加價項目；不需要（不是貓、沒填體重、未達門檻、沒有美容項目、已經有了）時回傳 empty。 */
    public Optional<GroomingItem> feeToAdd(Pet pet, Collection<GroomingItem> chosenItems) {
        if (pet == null || pet.getPetType() != PetType.CAT) return Optional.empty();
        boolean hasCatGrooming = chosenItems.stream()
                .anyMatch(gi -> gi.getApplicablePetType() == PetType.CAT && !isFeeItem(gi));
        boolean alreadyHasFee = chosenItems.stream().anyMatch(CatOverweightFeeService::isFeeItem);
        if (!hasCatGrooming || alreadyHasFee) return Optional.empty();
        return feeCodeFor(pet.getWeight())
                .flatMap(groomingItemRepository::findByItemCode)
                .filter(gi -> !gi.isDeleted());
    }

    static Optional<String> feeCodeFor(Double weightKg) {
        if (weightKg == null || weightKg < MEDIUM_KG) return Optional.empty();
        return Optional.of(weightKg >= HEAVY_KG ? HEAVY_FEE_CODE : MEDIUM_FEE_CODE);
    }

    public static boolean isFeeItem(GroomingItem gi) {
        return gi != null && FEE_CODES.contains(gi.getItemCode());
    }
}
