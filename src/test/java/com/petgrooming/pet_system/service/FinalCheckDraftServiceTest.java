package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.FinalCheckDraft;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.FinalCheckDraftRepository;
import com.petgrooming.pet_system.repository.UserRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FinalCheckDraftServiceTest {

    private FinalCheckDraftRepository drafts;
    private AppointmentRepository appointments;
    private WalkInOrderRepository walkIns;
    private GroomingNotePhotoService photos;
    private FinalCheckDraftService service;

    @BeforeEach
    void setUp() {
        drafts = mock(FinalCheckDraftRepository.class);
        appointments = mock(AppointmentRepository.class);
        walkIns = mock(WalkInOrderRepository.class);
        photos = mock(GroomingNotePhotoService.class);
        when(photos.normalize(any(), any())).thenReturn(new ArrayList<>());
        service = new FinalCheckDraftService(drafts, appointments, walkIns, mock(UserRepository.class), photos,
                mock(ShampooFormulaPolicy.class));
    }

    private Appointment appointment(AppointmentStatus status, boolean ended, boolean checked) {
        Appointment a = new Appointment();
        a.setId(7L);
        a.setStatus(status);
        a.setServiceEndedDone(ended);
        a.setFinalCheckDone(checked);
        return a;
    }

    @Test
    void 結束服務後可以先保存核對單_再存一次會覆蓋同一筆() {
        when(appointments.findById(7L)).thenReturn(Optional.of(appointment(AppointmentStatus.IN_PROGRESS, true, false)));
        FinalCheckDraft existing = FinalCheckDraft.builder().id(1L).orderType(FinalCheckDraft.APPOINTMENT).orderId(7L)
                .note("舊的").build();
        when(drafts.findByOrderTypeAndOrderId(FinalCheckDraft.APPOINTMENT, 7L))
                .thenReturn(Optional.empty(), Optional.of(existing));

        service.saveForAppointment(7L, "  耳朵有點紅  ", " 燕麥 1:5 ", null, null, "staff1");
        service.saveForAppointment(7L, "指甲已修短", null, null, null, "staff2");

        ArgumentCaptor<FinalCheckDraft> saved = ArgumentCaptor.forClass(FinalCheckDraft.class);
        verify(drafts, org.mockito.Mockito.times(2)).save(saved.capture());
        assertThat(saved.getAllValues().get(0).getNote()).isEqualTo("耳朵有點紅");
        assertThat(saved.getAllValues().get(0).getShampooFormula()).isEqualTo("燕麥 1:5");
        assertThat(saved.getAllValues().get(1).getId()).isEqualTo(1L);
        assertThat(saved.getAllValues().get(1).getNote()).isEqualTo("指甲已修短");
        assertThat(saved.getAllValues().get(1).getSavedBy()).isEqualTo("staff2");
    }

    @Test
    void 還沒結束服務或已核對不能保存() {
        when(appointments.findById(7L)).thenReturn(Optional.of(appointment(AppointmentStatus.IN_PROGRESS, false, false)));
        assertThatThrownBy(() -> service.saveForAppointment(7L, "備註", null, null, null, "staff1"))
                .hasMessageContaining("結束服務");

        when(appointments.findById(7L)).thenReturn(Optional.of(appointment(AppointmentStatus.IN_PROGRESS, true, true)));
        assertThatThrownBy(() -> service.saveForAppointment(7L, "備註", null, null, null, "staff1"))
                .hasMessageContaining("已完成核對");
        verify(drafts, never()).save(any());
    }

    @Test
    void 備註和照片都沒有不保存() {
        when(appointments.findById(7L)).thenReturn(Optional.of(appointment(AppointmentStatus.IN_PROGRESS, true, false)));
        assertThatThrownBy(() -> service.saveForAppointment(7L, "   ", " ", null, null, "staff1"))
                .hasMessageContaining("加上照片再保存");
    }

    @Test
    void 非會員現場單不能附照片() {
        WalkInOrder o = new WalkInOrder();
        o.setId(9L);
        o.setServiceEndedDone(true);
        when(walkIns.findById(9L)).thenReturn(Optional.of(o));
        assertThatThrownBy(() -> service.saveForWalkIn(9L, "備註", null, List.of("https://x/a.jpg"), List.of("a"), "staff1"))
                .hasMessageContaining("非會員單");
        verify(photos, never()).normalize(anyList(), anyList());
    }
}
