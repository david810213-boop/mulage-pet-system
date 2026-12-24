package com.petgrooming.pet_system.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.petgrooming.pet_system.enums.CoatType;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.Pet;
import com.petgrooming.pet_system.model.PriceSheet;
import com.petgrooming.pet_system.service.PetMenuService.PetMenu;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** 品種價目表比對：品種別名、體重邊界、毛長、找不到價格時改給現場評估。 */
class PetMenuServiceTest {

    private static final long BATH_SMALL = 1;
    private static final long BATH_LARGE = 2;
    private static final long TRIM_SHORT = 3;
    private static final long TRIM_LONG = 4;
    private static final long SPA = 5;
    private static final long BATH_QUOTE = 11;
    private static final long TRIM_QUOTE = 12;
    private static final long SPA_QUOTE = 13;
    private static final long CAT_BATH = 21;

    private static final Map<Long, PriceSheet> SHEETS = Map.of(
            100L, sheet(100, PetType.DOG, "貴賓", "比熊"),
            200L, sheet(200, PetType.DOG),
            300L, sheet(300, PetType.CAT, "英國短毛貓"));

    private static final List<GroomingItem> ITEMS = List.of(
            cell(BATH_SMALL, 100, "洗澡", null, 5.0, null),
            cell(BATH_LARGE, 100, "洗澡", 5.0, 10.0, null),
            cell(TRIM_SHORT, 100, "剪毛", null, 5.0, CoatType.SHORT),
            cell(TRIM_LONG, 100, "剪毛", null, 5.0, CoatType.LONG),
            addon(cell(SPA, 200, "護毛", null, null, null)),
            quote(BATH_QUOTE, "洗澡", false), quote(TRIM_QUOTE, "剪毛", false), quote(SPA_QUOTE, "護毛", true),
            cat(cell(CAT_BATH, 300, "洗澡", null, null, null)));

    @ParameterizedTest
    @CsvSource({"貴賓", "貴賓犬", "' 貴 賓 '", "比熊犬"})
    void breedIgnoresSpacesAndTrailingDogWord(String breed) {
        assertThat(menu(dog(breed, 4.0)).itemIds()).contains(BATH_SMALL).doesNotContain(BATH_QUOTE);
    }

    @Test
    void weightLimitIsInclusiveAndNextTierStartsAboveIt() {
        assertThat(menu(dog("貴賓", 5.0)).itemIds()).contains(BATH_SMALL).doesNotContain(BATH_LARGE);
        assertThat(menu(dog("貴賓", 5.1)).itemIds()).contains(BATH_LARGE).doesNotContain(BATH_SMALL);
        assertThat(menu(dog("貴賓", 10.0)).itemIds()).contains(BATH_LARGE);
    }

    @Test
    void overweightPetGetsOnsiteQuoteInsteadOfPrice() {
        assertThat(menu(dog("貴賓", 12.0)).itemIds()).containsExactlyInAnyOrder(BATH_QUOTE, TRIM_QUOTE, SPA);
    }

    @Test
    void breedOutsideEverySheetGetsOnsiteQuoteButKeepsAllBreedItems() {
        assertThat(menu(dog("鬆獅", 4.0)).itemIds()).containsExactlyInAnyOrder(BATH_QUOTE, TRIM_QUOTE, SPA);
    }

    /** 大貴賓這類名稱包含表上品種的，不能自動套用，要由店家加進價目表或現場評估。 */
    @Test
    void breedMustMatchTheWholeName() {
        assertThat(menu(dog("大貴賓", 4.0)).itemIds()).contains(BATH_QUOTE).doesNotContain(BATH_SMALL);
    }

    @Test
    void coatLimitsColumnsOnlyWhenTheStoreHasDefinedIt() {
        Pet pet = dog("貴賓", 4.0);
        assertThat(menu(pet).itemIds()).contains(TRIM_SHORT, TRIM_LONG);
        pet.setCoatType(CoatType.LONG);
        assertThat(menu(pet).itemIds()).contains(TRIM_LONG).doesNotContain(TRIM_SHORT, TRIM_QUOTE);
    }

    /** 捲毛犬種沒有中長毛的價格，誤設時兩種都列出來，不要變成現場評估。 */
    @Test
    void mediumCoatOnCurlyBreedShowsBothPrices() {
        Pet pet = dog("貴賓", 4.0);
        pet.setCoatType(CoatType.MEDIUM);
        assertThat(menu(pet).itemIds()).contains(TRIM_QUOTE).doesNotContain(TRIM_SHORT, TRIM_LONG);

        PriceSheet curly = sheet(100, PetType.DOG, "貴賓", "比熊");
        curly.setCurlySplitCm(3);
        assertThat(PetMenuService.menuFor(pet, ITEMS, Map.of(100L, curly)).itemIds())
                .contains(TRIM_SHORT, TRIM_LONG).doesNotContain(TRIM_QUOTE);
    }

    @Test
    void missingWeightShowsNothingAndAsksForWeight() {
        PetMenu menu = menu(dog("貴賓", 0.0));
        assertThat(menu.itemIds()).isEmpty();
        assertThat(menu.needsWeight()).isTrue();
    }

    @Test
    void lockedPetOnlySeesItsMainServiceAndAddons() {
        Pet pet = dog("貴賓", 9.0);
        pet.setLockedGroomingItemId(BATH_SMALL);
        assertThat(menu(pet).itemIds()).containsExactlyInAnyOrder(BATH_SMALL, SPA);
    }

    @Test
    void itemsOfTheOtherSpeciesNeverAppear() {
        assertThat(menu(pet(PetType.CAT, "英國短毛貓", 4.0)).itemIds()).containsExactly(CAT_BATH);
        assertThat(menu(dog("英國短毛貓", 4.0)).itemIds()).doesNotContain(CAT_BATH);
    }

    private static PetMenu menu(Pet pet) {
        return PetMenuService.menuFor(pet, ITEMS, SHEETS);
    }

    private static Pet dog(String breed, double weight) {
        return pet(PetType.DOG, breed, weight);
    }

    private static Pet pet(PetType type, String breed, double weight) {
        Pet pet = new Pet();
        pet.setPetType(type);
        pet.setBreed(breed);
        pet.setWeight(weight);
        return pet;
    }

    private static PriceSheet sheet(long id, PetType type, String... breeds) {
        PriceSheet sheet = new PriceSheet();
        sheet.setId(id);
        sheet.setPetType(type);
        sheet.setAllBreeds(breeds.length == 0);
        sheet.getBreeds().addAll(List.of(breeds));
        return sheet;
    }

    private static GroomingItem cell(long id, long sheetId, String service, Double min, Double max, CoatType coat) {
        GroomingItem item = new GroomingItem();
        item.setId(id);
        item.setPriceSheetId(sheetId);
        item.setServiceName(service);
        item.setApplicablePetType(PetType.DOG);
        item.setMinWeightKg(min);
        item.setMaxWeightKg(max);
        item.setDogCoatLength(coat);
        return item;
    }

    private static GroomingItem cat(GroomingItem item) {
        item.setApplicablePetType(PetType.CAT);
        return item;
    }

    private static GroomingItem addon(GroomingItem item) {
        item.setTierAddon(true);
        return item;
    }

    private static GroomingItem quote(long id, String service, boolean addon) {
        GroomingItem item = cell(id, 0, service, null, null, null);
        item.setPriceSheetId(null);
        item.setOnsiteQuote(true);
        item.setTierAddon(addon);
        return item;
    }
}
