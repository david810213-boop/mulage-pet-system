package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.enums.SignatureKind;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.SignatureRecord;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.SignatureRecordRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import com.petgrooming.pet_system.utils.Sha256;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** 簽名留存：在預約、核對的同一個交易裡寫入，業務資料成功才會有簽名紀錄，反之亦然。 */
@Service
@RequiredArgsConstructor
public class SignatureRecordService {

    private static final String CONTRACT_BODY = "static/liff/contract-body.html";

    private static final String BACKFILLED = "系統補登（當時未記錄）";

    private final SignatureRecordRepository signatureRecordRepository;
    private final AppointmentRepository appointmentRepository;
    private final WalkInOrderRepository walkInOrderRepository;

    /** 目前契約全文的雜湊：日後可以證明當時簽的就是這份條文。 */
    private final String contractSha256 = Sha256.hex(readContract());

    public void recordContract(Appointment appointment, User operator) {
        save(contract(appointment).documentSha256(contractSha256), operator);
    }

    public void recordFinalCheck(Appointment appointment, User staff) {
        save(finalCheck(appointment), staff);
    }

    public void recordFinalCheck(WalkInOrder order, User staff) {
        save(finalCheck(order), staff);
    }

    /**
     * 補登這個功能上線前的簽名。契約簽名當時沒記是哪個帳號送出、也無從得知當時條文的雜湊，留空並標明是補登，不猜測；
     * 核對簽名本來就有記負責的員工。
     */
    @Transactional
    public int backfillMissing() {
        List<Long> contracts = signatureRecordRepository.findAppointmentIdsMissingContract();
        for (Long id : contracts) {
            appointmentRepository.findById(id).ifPresent(a ->
                    signatureRecordRepository.save(contract(a).operatorName(BACKFILLED).build()));
        }
        List<Long> checks = signatureRecordRepository.findAppointmentIdsMissingFinalCheck();
        for (Long id : checks) {
            appointmentRepository.findById(id).ifPresent(a -> saveBackfilledCheck(finalCheck(a), a.getFinalCheckStaff()));
        }
        List<Long> walkInChecks = signatureRecordRepository.findWalkInIdsMissingFinalCheck();
        for (Long id : walkInChecks) {
            walkInOrderRepository.findById(id).ifPresent(o -> saveBackfilledCheck(finalCheck(o), o.getFinalCheckStaff()));
        }
        return contracts.size() + checks.size() + walkInChecks.size();
    }

    private void saveBackfilledCheck(SignatureRecord.SignatureRecordBuilder builder, User staff) {
        if (staff == null) {
            signatureRecordRepository.save(builder.operatorName(BACKFILLED).build());
        } else {
            save(builder, staff);
        }
    }

    private void save(SignatureRecord.SignatureRecordBuilder builder, User operator) {
        signatureRecordRepository.save(builder.operatorUsername(operator.getUsername())
                .operatorName(operator.getName()).build());
    }

    private static SignatureRecord.SignatureRecordBuilder contract(Appointment appointment) {
        return SignatureRecord.builder()
                .kind(SignatureKind.CONTRACT)
                .orderType(SignatureRecord.ORDER_APPOINTMENT)
                .orderId(appointment.getId())
                .memberId(appointment.getUser().getId())
                .signerName(appointment.getUser().getName())
                .signedAt(appointment.getContractAgreedAt())
                .documentVersion(appointment.getContractVersion())
                .signatureImage(appointment.getContractSignatureImage());
    }

    private static SignatureRecord.SignatureRecordBuilder finalCheck(Appointment appointment) {
        return SignatureRecord.builder()
                .kind(SignatureKind.FINAL_CHECK)
                .orderType(SignatureRecord.ORDER_APPOINTMENT)
                .orderId(appointment.getId())
                .memberId(appointment.getUser().getId())
                .signerName(appointment.getUser().getName())
                .signedAt(appointment.getFinalCheckAt())
                .documentVersion(appointment.getContractVersion())
                .documentSha256(noteSha256(appointment.getFinalCheckNote()))
                .signatureImage(appointment.getFinalCheckSignatureImage());
    }

    private static SignatureRecord.SignatureRecordBuilder finalCheck(WalkInOrder order) {
        User member = order.getMember();
        return SignatureRecord.builder()
                .kind(SignatureKind.FINAL_CHECK)
                .orderType(SignatureRecord.ORDER_WALK_IN)
                .orderId(order.getId())
                .memberId(member == null ? null : member.getId())
                .signerName(member == null ? null : member.getName())
                .signedAt(order.getFinalCheckAt())
                .documentSha256(noteSha256(order.getFinalCheckNote()))
                .signatureImage(order.getFinalCheckSignatureImage());
    }

    private static String noteSha256(String note) {
        return note == null ? null : Sha256.hex(note);
    }

    public List<SignatureRecord> findByOrder(String orderType, Long orderId) {
        return signatureRecordRepository.findByOrderTypeAndOrderIdOrderByIdAsc(orderType, orderId);
    }

    public Page<SignatureRecord> getPage(int page, int pageSize) {
        return signatureRecordRepository.findAllByOrderByIdDesc(PageRequest.of(Math.max(page, 0), pageSize));
    }

    private static String readContract() {
        try {
            return new ClassPathResource(CONTRACT_BODY).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("讀不到契約全文 " + CONTRACT_BODY, e);
        }
    }
}
