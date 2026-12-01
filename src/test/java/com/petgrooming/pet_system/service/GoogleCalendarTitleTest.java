package com.petgrooming.pet_system.service;

import org.junit.jupiter.api.Test;

import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

class GoogleCalendarTitleTest {

    @Test
    void titleHasTimeBreedPetOwnerAndNote() {
        assertThat(GoogleCalendarService.formatTitle(LocalTime.of(11, 0), "貴賓", "DOG", "miso", "王小明", "大美容bc"))
                .isEqualTo("11am/貴賓/miso（王小明）/大美容bc");
    }

    @Test
    void missingBreedFallsBackToSpeciesAndBlankNoteIsOmitted() {
        assertThat(GoogleCalendarService.formatTitle(LocalTime.of(10, 50), null, "CAT", "咕嚕", "陳小華", "  "))
                .isEqualTo("10:50am/貓/咕嚕（陳小華）");
    }

    @Test
    void noteUsesFirstNonBlankLineAndIsTruncated() {
        String title = GoogleCalendarService.formatTitle(LocalTime.of(13, 0), "柴犬", "DOG", "haki", "林",
                "\n這是一段超過二十個字的內部備註內容會被截斷喔喔喔\n第二行");
        assertThat(title).isEqualTo("1pm/柴犬/haki（林）/這是一段超過二十個字的內部備註內容會被截…");
    }

    @Test
    void noonAndMidnightUse12() {
        assertThat(GoogleCalendarService.formatTime(LocalTime.NOON)).isEqualTo("12pm");
        assertThat(GoogleCalendarService.formatTime(LocalTime.of(12, 30))).isEqualTo("12:30pm");
        assertThat(GoogleCalendarService.formatTime(LocalTime.MIDNIGHT)).isEqualTo("12am");
    }
}
