package com.petgrooming.pet_system.dto;

import com.petgrooming.pet_system.model.MemberTier;
import com.petgrooming.pet_system.model.MemberTiers;
import com.petgrooming.pet_system.model.Wallet;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDate;
import java.util.Optional;

@Data
@Builder
public class WalletResponse {
    private Integer balance;
    private String cardTier;
    private String cardTierLabel;
    private int cardTierMinAmount; // 目前等級的門檻，錢包頁用來標示已經達到哪些等級
    private double discount;
    private boolean cardActive;
    private LocalDate cardActivatedAt;
    private LocalDate cardExpiresAt;
    private boolean productPrice; // 買商品目前有沒有會員優惠

    public static WalletResponse from(Wallet w, MemberTiers tiers) {
        Optional<MemberTier> active = tiers.activeTier(w);
        return WalletResponse.builder()
                .balance(w.getBalance())
                .cardTier(w.getCardTier())
                .cardTierLabel(tiers.nameOf(w.getCardTier()))
                .cardTierMinAmount(tiers.minAmountOf(w.getCardTier()))
                .discount(active.map(MemberTier::getDiscount).orElse(1.0))
                .cardActive(active.isPresent())
                .cardActivatedAt(w.getCardActivatedAt())
                .cardExpiresAt(w.getCardExpiresAt())
                .productPrice(active.map(tier -> tier.isMemberPrice() || tier.getRetailPercent() != null).orElse(false))
                .build();
    }
}
