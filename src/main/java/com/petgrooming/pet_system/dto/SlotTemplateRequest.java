package com.petgrooming.pet_system.dto;

import com.petgrooming.pet_system.enums.PetType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

/** 「預約時段管理」頁一次送出的整份預設時段容量範本。 */
@Data
public class SlotTemplateRequest {

    @Valid
    @NotEmpty
    private List<Row> rows = new ArrayList<>();

    @Data
    public static class Row {

        @NotNull
        @DateTimeFormat(iso = DateTimeFormat.ISO.TIME)
        private LocalTime time;

        /** 0 代表這個時段預設不開放。 */
        @NotNull
        @Min(0)
        private Integer capacity;

        /** null（空字串）＝不限制物種。 */
        private PetType allowedPetType;
    }
}
