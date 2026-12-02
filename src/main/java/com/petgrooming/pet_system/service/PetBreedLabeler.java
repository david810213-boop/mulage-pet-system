package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.model.Pet;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.PetRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 員工畫面上的毛孩名後面加品種（店家要求，例如「妞妞（貴賓）」），同名毛孩才分得出來。
 * 單據只存毛孩名字快照，品種要回毛孩檔案查；同名毛孩取未刪除、最早建立的那隻，
 * 跟 PetRepository.findByOwnerUsernameAndName 一致。檔案沒填品種時只顯示名字。
 */
@Component
@RequiredArgsConstructor
public class PetBreedLabeler {

    private final PetRepository petRepository;

    /** 列表用：一次查齊這些飼主的毛孩品種，避免每列各查一次。 */
    public Map<String, String> lookup(Collection<User> owners) {
        Set<Long> ownerIds = owners.stream().filter(Objects::nonNull).map(User::getId).collect(Collectors.toSet());
        Map<String, String> breeds = new HashMap<>();
        if (ownerIds.isEmpty()) return breeds;
        petRepository.findByOwnerIdIn(ownerIds).stream()
                .sorted(Comparator.comparing(Pet::isDeleted).thenComparing(Pet::getId))
                .filter(p -> p.getBreed() != null && !p.getBreed().isBlank())
                .forEach(p -> breeds.putIfAbsent(key(p.getOwner().getId(), p.getName()), p.getBreed().trim()));
        return breeds;
    }

    public static String label(Map<String, String> breeds, User owner, String petName) {
        if (owner == null || petName == null || petName.isBlank()) return petName;
        String breed = breeds.get(key(owner.getId(), petName));
        return breed == null ? petName : petName + "（" + breed + "）";
    }

    /** 單筆用。 */
    public String label(User owner, String petName) {
        if (owner == null || petName == null || petName.isBlank()) return petName;
        String breed = petRepository.findByOwnerUsernameAndName(owner.getUsername(), petName)
                .map(Pet::getBreed).filter(b -> !b.isBlank()).map(String::trim).orElse(null);
        return breed == null ? petName : petName + "（" + breed + "）";
    }

    private static String key(Long ownerId, String petName) {
        return ownerId + "|" + petName;
    }
}
