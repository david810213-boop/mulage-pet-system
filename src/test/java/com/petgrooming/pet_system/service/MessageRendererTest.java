package com.petgrooming.pet_system.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.petgrooming.pet_system.enums.MessageVariable;
import com.petgrooming.pet_system.enums.NotificationType;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MessageRendererTest {

    private final Map<MessageVariable, String> values = new EnumMap<>(MessageVariable.class);

    @Test
    void replacesVariablesOnceAndNeverRunsTheirContent() {
        values.put(MessageVariable.PET_NAME, "{storeName}$1\\ ${7*7}\u0007");
        values.put(MessageVariable.STORE_NAME, "測試店");

        assertThat(MessageRenderer.render("【{storeName}】{petName}", values))
                .isEqualTo("【測試店】{storeName}$1\\ ${7*7}");
    }

    @Test
    void lineWithOnlyAnEmptyVariableIsRemoved() {
        values.put(MessageVariable.REMINDER_NOTICE, "");
        values.put(MessageVariable.ADDRESS, null);

        assertThat(MessageRenderer.render("第一行\n{reminderNotice}\n\n地址：{address}\n {address} \n最後", values))
                .isEqualTo("第一行\n\n地址：\n最後");
    }

    @Test
    void findsVariablesThatAreNotAllowed() {
        assertThat(MessageRenderer.unknownVariables("{petName} {petname} { time } {} {petname}",
                List.of(MessageVariable.PET_NAME, MessageVariable.TIME)))
                .containsExactly("{petname}", "{ time }", "{}");
    }

    /** 預設文案會用在每一家店，不能有某家店的店名、時間或店規。 */
    @Test
    void defaultMessagesAreNeutral() {
        assertThat(Arrays.stream(NotificationType.values()).filter(type -> !type.isForStaff())).hasSize(8)
                .allSatisfy(type -> {
                    String text = DefaultMessages.text(type);
                    assertThat(text).startsWith("【{storeName}】\n").doesNotContain("慕沐村", "Mulage", "社區", "19:30");
                    DefaultMessages.required(type).forEach(v -> assertThat(text).contains(v.getPlaceholder()));
                });
    }
}
