package com.petgrooming.pet_system.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.petgrooming.pet_system.enums.PerformanceCategory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ShampooFormulaPolicyTest {

    @ParameterizedTest
    @ValueSource(strings = {"中型犬-長毛-基礎定制調理（加購）", "頂級專業定制洗護-單層毛-單次", "大美容+定制洗護-長毛貓-初體驗",
            "厚毛定製調理（自訂項目）", "AD藥浴", "HC護毛"})
    void careItemsNeedFormula(String name) {
        assertThat(ShampooFormulaPolicy.needsFormula(null, PerformanceCategory.OTHER, name)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"耳道調理", "耳道清潔", "護膚潤澤毛髮", "小型犬-短毛-精緻洗", "剪毛"})
    void otherItemsDoNot(String name) {
        assertThat(ShampooFormulaPolicy.needsFormula(null, PerformanceCategory.OTHER, name)).isFalse();
    }

    @Test
    void customItemsGoByCategoryAndRetailNeverCounts() {
        assertThat(ShampooFormulaPolicy.needsFormula(null, PerformanceCategory.AD, "厚毛加價（自訂項目）")).isTrue();
        assertThat(ShampooFormulaPolicy.needsFormula(null, PerformanceCategory.HC, "厚毛加價（自訂項目）")).isTrue();
        assertThat(ShampooFormulaPolicy.needsFormula(5L, PerformanceCategory.OTHER, "護毛素")).isFalse();
    }
}
