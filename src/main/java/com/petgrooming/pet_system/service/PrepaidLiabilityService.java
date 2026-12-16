package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.PrepaidLiabilityReport;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.MemberAmount;
import com.petgrooming.pet_system.repository.WalletRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 預收款餘額：儲值餘額＋還沒折抵的訂金＋已取消但還沒退的訂金。 */
@Service
@RequiredArgsConstructor
public class PrepaidLiabilityService {

    /** 《犬貓美容服務定型化契約應記載事項》：預收且未消費達 1 萬元要提供履約保障。法規修正時要同步更新。 */
    static final int GUARANTEE_THRESHOLD = 10_000;

    private final WalletRepository walletRepository;
    private final AppointmentRepository appointmentRepository;

    @Transactional(readOnly = true)
    public PrepaidLiabilityReport build() {
        Map<Long, Accumulator> byMember = new LinkedHashMap<>();
        walletRepository.findPositiveBalances().forEach(m -> of(byMember, m).wallet += m.getAmount());
        appointmentRepository.sumDepositCreditByMember().forEach(m -> of(byMember, m).deposit += m.getAmount());
        appointmentRepository.sumPendingRefundByMember().forEach(m -> of(byMember, m).refund += m.getAmount());

        List<PrepaidLiabilityReport.Row> rows = byMember.values().stream().map(Accumulator::toRow)
                .sorted(Comparator.comparingLong(PrepaidLiabilityReport.Row::total).reversed()
                        .thenComparing(PrepaidLiabilityReport.Row::username))
                .toList();
        List<PrepaidLiabilityReport.Row> over = rows.stream().filter(PrepaidLiabilityReport.Row::overThreshold).toList();
        return new PrepaidLiabilityReport(LocalDateTime.now(),
                rows.stream().mapToLong(PrepaidLiabilityReport.Row::wallet).sum(),
                rows.stream().mapToLong(PrepaidLiabilityReport.Row::deposit).sum(),
                rows.stream().mapToLong(PrepaidLiabilityReport.Row::pendingRefund).sum(),
                GUARANTEE_THRESHOLD, over.size(),
                over.stream().mapToLong(PrepaidLiabilityReport.Row::total).sum(), rows);
    }

    private static Accumulator of(Map<Long, Accumulator> byMember, MemberAmount m) {
        return byMember.computeIfAbsent(m.getUserId(), id -> new Accumulator(m.getUsername(), m.getName()));
    }

    private static final class Accumulator {
        private final String username;
        private final String name;
        private long wallet;
        private long deposit;
        private long refund;

        private Accumulator(String username, String name) {
            this.username = username;
            this.name = name;
        }

        private PrepaidLiabilityReport.Row toRow() {
            return new PrepaidLiabilityReport.Row(username, name, wallet, deposit, refund,
                    wallet + deposit + refund >= GUARANTEE_THRESHOLD);
        }
    }
}
