package com.petgrooming.pet_system.model;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** 店家目前所有的會員卡等級（門檻由低到高，含停用的），以及依等級設定判斷一張會員卡的規則。 */
public record MemberTiers(List<MemberTier> all) {

    private static final String NO_CARD_NAME = "無";
    /** 用簡稱比對等級名稱時至少要幾個字，一個字太容易誤判。 */
    private static final int MIN_ABBREVIATION = 2;

    public MemberTiers {
        all = all.stream().sorted(Comparator.comparingInt(MemberTier::getMinAmount)
                .thenComparing(MemberTier::getId, Comparator.nullsLast(Comparator.naturalOrder()))).toList();
    }

    /** 還開放取得的等級。 */
    public List<MemberTier> available() {
        return all.stream().filter(MemberTier::isAvailable).toList();
    }

    public Optional<MemberTier> find(String code) {
        return all.stream().filter(tier -> tier.getCode().equals(code)).findFirst();
    }

    /** 單筆儲值這個金額會取得的等級：門檻不超過金額的等級裡最高的一個。 */
    public Optional<MemberTier> forAmount(int amount) {
        return available().stream().filter(tier -> tier.getMinAmount() <= amount).reduce((lower, higher) -> higher);
    }

    public String nameOf(String code) {
        return Wallet.NO_CARD.equals(code) ? NO_CARD_NAME : find(code).map(MemberTier::getName).orElse(code);
    }

    /** 依門檻比較兩個等級的高低；沒有會員卡最低。 */
    public int compare(String code, String other) {
        return Integer.compare(minAmountOf(code), minAmountOf(other));
    }

    public int minAmountOf(String code) {
        return find(code).map(MemberTier::getMinAmount).orElse(0);
    }

    /** 這張會員卡現在適用的等級；沒有卡或已經過期是空的。沒有期限的等級一律算有效。 */
    public Optional<MemberTier> activeTier(Wallet wallet) {
        return find(wallet.getCardTier()).filter(tier -> tier.getValidMonths() == null
                || wallet.getCardExpiresAt() != null && !LocalDate.now().isAfter(wallet.getCardExpiresAt()));
    }

    /**
     * 把店家紙本記錄的等級文字轉成等級代碼：接受名稱、代碼，以及簡稱（「村民」「鑽卡」，字的順序相同且只符合一個等級）。
     * 空白或「無」是沒有會員卡；認不得是空的。
     */
    public Optional<String> codeFromText(String raw) {
        String text = normalize(raw);
        if (text.isEmpty() || NO_CARD_NAME.equals(text) || Wallet.NO_CARD.equals(text)) {
            return Optional.of(Wallet.NO_CARD);
        }
        Optional<String> exact = all.stream()
                .filter(tier -> normalize(tier.getName()).equals(text) || tier.getCode().equals(text))
                .map(MemberTier::getCode).findFirst();
        if (exact.isPresent() || text.length() < MIN_ABBREVIATION) {
            return exact;
        }
        List<String> similar = all.stream().filter(tier -> isAbbreviation(text, normalize(tier.getName())))
                .map(MemberTier::getCode).toList();
        return similar.size() == 1 ? Optional.of(similar.get(0)) : Optional.empty();
    }

    private static boolean isAbbreviation(String text, String name) {
        int matched = 0;
        for (int i = 0; i < name.length() && matched < text.length(); i++) {
            if (name.charAt(i) == text.charAt(matched)) {
                matched++;
            }
        }
        return matched == text.length();
    }

    private static String normalize(String text) {
        return text == null ? "" : text.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
    }
}
