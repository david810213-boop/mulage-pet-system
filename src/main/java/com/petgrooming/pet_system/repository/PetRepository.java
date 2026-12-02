package com.petgrooming.pet_system.repository;

import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.model.Pet;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PetRepository extends JpaRepository<Pet, Long> {

    List<Pet> findByOwnerId(Long ownerId);

    List<Pet> findByOwnerUsername(String username);

    List<Pet> findByOwnerIdIn(java.util.Collection<Long> ownerIds);

    List<Pet> findAllByOwnerUsernameAndNameOrderByIdAsc(String username, String petName);

    /**
     * 預約、現場單只存毛孩名字，要回頭找毛孩檔案。同一位顧客可能有同名毛孩（重複新增、刪掉再建），
     * 所以不能用唯一查詢：優先取未刪除、最早建立的那隻（歷史紀錄通常在牠身上），都刪除時取最早的。
     */
    default Optional<Pet> findByOwnerUsernameAndName(String username, String petName) {
        List<Pet> pets = findAllByOwnerUsernameAndNameOrderByIdAsc(username, petName);
        return pets.stream().filter(p -> !p.isDeleted()).findFirst()
                .or(() -> pets.stream().findFirst());
    }

    // 依寵物名稱模糊搜尋（現場開單/預約用，自動對應家長）
    List<Pet> findByNameContainingIgnoreCase(String namePart);

    // 查所有貓咪（回洗優惠名單篩選用）
    List<Pet> findByPetType(PetType petType);

    // 寵物信息管理頁面用——列出所有未刪除的寵物，依名字排序
    List<Pet> findByIsDeletedFalseOrderByNameAsc();
}
