package com.petgrooming.pet_system.page;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.hamcrest.Matchers.containsString;

import com.petgrooming.pet_system.dto.WalkInOrderCreateRequest;
import com.petgrooming.pet_system.enums.PaymentMethod;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.PetGroomingNote;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.GroomingItemRepository;
import com.petgrooming.pet_system.repository.PetGroomingNoteRepository;
import com.petgrooming.pet_system.repository.PetRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import com.petgrooming.pet_system.service.WalkInOrderService;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** 手機版預約與現場單明細：每個流程階段都要打得開。 */
class MobileDetailPagesTest extends IntegrationTestBase {

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private GroomingItemRepository groomingItemRepository;
    @Autowired private WalkInOrderRepository walkInOrderRepository;
    @Autowired private WalkInOrderService walkInOrderService;
    @Autowired private AppointmentRepository appointmentRepository;
    @Autowired private PetGroomingNoteRepository petGroomingNoteRepository;
    @Autowired private PetRepository petRepository;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void everyStageOpens() throws Exception {
        User staff = testData.staff();
        User member = testData.customer();
        String dog = testData.dog(member).getName();

        Long serving = order(staff, member.getUsername(), dog, o -> { });
        mvc.perform(WebLogin.as(jwtUtils, staff, get("/m/walk-in/" + serving)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-confirm=\"確定結束服務嗎？")));
        open(staff, order(staff, member.getUsername(), dog, o -> o.setServiceEndedDone(true)));
        open(staff, order(staff, member.getUsername(), dog, o -> {
            o.setServiceEndedDone(true);
            o.setFinalCheckDone(true);
        }));
        open(staff, order(staff, member.getUsername(), dog, o -> {
            o.setServiceEndedDone(true);
            o.setFinalCheckDone(true);
            o.setPaymentMethod(PaymentMethod.WIRE_TRANSFER);
        }));
        open(staff, order(staff, member.getUsername(), dog, o -> {
            o.setServiceEndedDone(true);
            o.setFinalCheckDone(true);
            o.setPaid(true);
            o.setPaymentMethod(PaymentMethod.CASH);
            o.setPaymentTime(LocalDateTime.now());
            o.setChargedAmount(800);
        }));
    }

    @Test
    void nonMemberAndUnknownPetOpen() throws Exception {
        User staff = testData.staff();
        User member = testData.customer();
        open(staff, order(staff, null, "路過的狗", o -> { }));
        open(staff, order(staff, member.getUsername(), "不在檔案裡的毛孩", o -> { }));
    }

    @Test
    void servingAppointmentOpens() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();
        Appointment a = appointmentRepository.save(Appointment.builder()
                .user(customer)
                .petName(testData.dog(customer).getName())
                .petType("DOG")
                .date(TestData.uniqueFutureDate())
                .startTime(LocalTime.NOON)
                .endTime(LocalTime.of(14, 0))
                .totalAmount(0)
                .paid(false)
                .status(AppointmentStatus.IN_PROGRESS)
                .serviceEndedDone(false)
                .build());

        mvc.perform(WebLogin.as(jwtUtils, staff, get("/m/appointments/" + a.getId())))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-confirm=\"確定結束服務嗎？")));
    }

    @Test
    void detailShowsPetHistorySheet() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();
        var dog = testData.dog(customer);
        String tag = UUID.randomUUID().toString().substring(0, 6);
        petGroomingNoteRepository.save(PetGroomingNote.builder()
                .pet(petRepository.getReferenceById(dog.getId())).staff(staff)
                .note("耳朵有點紅" + tag).serviceDate(LocalDate.now().minusDays(30)).build());
        appointmentRepository.save(Appointment.builder()
                .user(customer).petName(dog.getName()).petType("DOG")
                .date(LocalDate.now().minusDays(30)).startTime(LocalTime.NOON).endTime(LocalTime.of(14, 0))
                .totalAmount(800).paid(true).status(AppointmentStatus.COMPLETED)
                .shampooFormula("燕麥洗毛精" + tag)
                .build());
        Appointment a = appointmentRepository.save(Appointment.builder()
                .user(customer).petName(dog.getName()).petType("DOG")
                .date(TestData.uniqueFutureDate()).startTime(LocalTime.NOON).endTime(LocalTime.of(14, 0))
                .totalAmount(0).paid(false).status(AppointmentStatus.CONFIRMED)
                .build());

        mvc.perform(WebLogin.as(jwtUtils, staff, get("/m/appointments/" + a.getId())))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-open-sheet=\"sheetHistory\"")))
                .andExpect(content().string(containsString("id=\"sheetHistory\"")))
                .andExpect(content().string(containsString("耳朵有點紅" + tag)))
                .andExpect(content().string(containsString("燕麥洗毛精" + tag)));
    }

    @Test
    void historySheetOpensForPetWithoutRecords() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();
        Appointment a = appointmentRepository.save(Appointment.builder()
                .user(customer).petName("檔案裡沒有的毛孩").petType("DOG")
                .date(TestData.uniqueFutureDate()).startTime(LocalTime.NOON).endTime(LocalTime.of(14, 0))
                .totalAmount(0).paid(false).status(AppointmentStatus.CONFIRMED)
                .build());

        mvc.perform(WebLogin.as(jwtUtils, staff, get("/m/appointments/" + a.getId())))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("還沒有美容紀錄")))
                .andExpect(content().string(containsString("還沒有洗劑配方")));
    }

    private void open(User staff, Long id) throws Exception {
        mvc.perform(WebLogin.as(jwtUtils, staff, get("/m/walk-in/" + id))).andExpect(status().isOk());
    }

    private Long order(User staff, String memberUsername, String petName, Consumer<WalkInOrder> state) {
        String code = "M" + UUID.randomUUID().toString().substring(0, 8);
        GroomingItem bath = groomingItemRepository.save(GroomingItem.builder()
                .itemCode(code).name("明細測試項目" + code).price(800.0)
                .performanceCategory(PerformanceCategory.OTHER).discountEligible(true).build());
        WalkInOrderCreateRequest.Item line = new WalkInOrderCreateRequest.Item();
        line.setItemCode(bath.getItemCode());
        WalkInOrderCreateRequest req = new WalkInOrderCreateRequest();
        req.setMemberUsername(memberUsername);
        req.setPetName(petName);
        req.setItems(new ArrayList<>(List.of(line)));
        req.setRetailItems(new ArrayList<>());
        Long id = walkInOrderService.create(req, staff.getUsername()).getId();
        WalkInOrder order = walkInOrderRepository.findById(id).orElseThrow();
        state.accept(order);
        walkInOrderRepository.save(order);
        return id;
    }
}
