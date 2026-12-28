package com.petgrooming.pet_system.repository;

import com.petgrooming.pet_system.enums.PetSizeCategory;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.model.Pet;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface PetRepository extends JpaRepository<Pet, Long> {

    List<Pet> findByOwnerId(Long ownerId);

    List<Pet> findByOwnerUsername(String username);

    List<Pet> findByOwnerIdIn(java.util.Collection<Long> ownerIds);

    @Query("SELECT p FROM Pet p JOIN FETCH p.owner WHERE p.owner.id IN :ownerIds AND p.isDeleted = false ORDER BY p.id")
    List<Pet> findActiveWithOwnerByOwnerIds(@Param("ownerIds") java.util.Collection<Long> ownerIds);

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

    /** 這位飼主同名的毛孩有沒有被標記為老客戶；含已刪除的，跟消費紀錄一樣用名字認。 */
    boolean existsByOwnerIdAndNameAndVisitedBeforeSystemTrue(Long ownerId, String name);

    @Query("SELECT MAX(p.lastBathBeforeSystem) FROM Pet p WHERE p.owner.id = :ownerId AND p.name = :name")
    Optional<LocalDate> findLastBathBeforeSystem(@Param("ownerId") Long ownerId, @Param("name") String name);

    /** 體型分界改了之後重算；沒填體重的維持原樣。 */
    @Modifying
    @Query("UPDATE Pet p SET p.sizeCategory = :size WHERE p.petType = :type AND p.weight < :kg")
    int updateSizeBelow(@Param("type") PetType type, @Param("kg") double kg, @Param("size") PetSizeCategory size);

    @Modifying
    @Query("UPDATE Pet p SET p.sizeCategory = :size WHERE p.petType = :type AND p.weight >= :kg")
    int updateSizeFrom(@Param("type") PetType type, @Param("kg") double kg, @Param("size") PetSizeCategory size);

    // 依寵物名稱模糊搜尋（現場開單/預約用，自動對應家長）
    List<Pet> findByNameContainingIgnoreCase(String namePart);

    // 查所有貓咪（回洗優惠名單篩選用）
    List<Pet> findByPetTypeAndIsDeletedFalse(PetType petType);

    // 寵物信息管理頁面用——列出所有未刪除的寵物，依名字排序
    List<Pet> findByIsDeletedFalseOrderByNameAsc();
}
