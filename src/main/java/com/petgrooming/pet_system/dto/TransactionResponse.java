package com.petgrooming.pet_system.dto;

import com.petgrooming.pet_system.enums.PaymentMethod;
import com.petgrooming.pet_system.model.Transaction;
import lombok.Data;

import java.time.LocalDateTime;

// API 回傳的交易資料
@Data
public class TransactionResponse {
    private Long id;
    private Long appointmentId;         // 交易紀錄列表點擊查看明細用
    private String appointmentCode;     // AP001 格式
    private String petName;
    private String ownerEmail;
    private PaymentMethod paymentMethod;
    private int baseAmount;             // 原始金額
    private int finalAmount;            // 實付金額
    private boolean paid;
    private LocalDateTime paymentTime;
    private String handledBy;
    private int walletPortion; // 儲值金＋其他付款時扣掉的儲值金

    public static TransactionResponse from(Transaction t) {
        TransactionResponse res = new TransactionResponse();
        res.setId(t.getId());
        res.setAppointmentId(t.getAppointment().getId());
        res.setAppointmentCode(String.format("AP%03d", t.getAppointment().getId()));
        res.setPetName(t.getAppointment().getPetName());
        res.setOwnerEmail(t.getUser().getUsername());
        res.setPaymentMethod(t.getPaymentMethod());
        res.setBaseAmount(t.getBaseAmount());
        res.setFinalAmount(t.getFinalAmount());
        res.setPaid(t.isPaid());
        res.setPaymentTime(t.getPaymentTime());
        res.setHandledBy(t.getHandledBy());
        res.setWalletPortion(t.getWalletPortion());
        return res;
    }

    /** 付款方式顯示文字；儲值金＋其他付款時寫成「儲值金 $X＋現金」。 */
    public String paymentLabel() {
        if (paymentMethod == null) {
            return null;
        }
        return walletPortion > 0
                ? "儲值金 $" + walletPortion + "＋" + paymentMethod.getDisplayName()
                : paymentMethod.getDisplayName();
    }
}