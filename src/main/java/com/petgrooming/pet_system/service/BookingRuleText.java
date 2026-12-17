package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.NoticeSection;
import com.petgrooming.pet_system.model.BookingPolicy;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * 把預約與訂金規則寫成顧客與店員看得懂的文字。畫面上提到規則的地方都用這裡的文字，
 * 改設定之後說明才不會跟實際規則不一致。
 */
public record BookingRuleText(BookingPolicy policy) {

    private static final String DIGITS = "〇一二三四五六七八九十";
    private static final int EXAMPLE_PETS = 5;

    /** 預約須知的標題；不收訂金時不提訂金。 */
    public String noticeTitle() {
        return policy.isDepositEnabled() ? "預約須知｜訂金及取消規範" : "預約須知";
    }

    public List<NoticeSection> notice() {
        List<NoticeSection> sections = new ArrayList<>();
        sections.add(new NoticeSection("一、預約方式", List.of(bookingLines())));
        if (policy.isDepositEnabled()) {
            sections.add(new NoticeSection("二、訂金收取規範", depositParagraphs()));
            sections.add(new NoticeSection("三、取消預約及訂金退還", cancelParagraphs()));
        } else {
            sections.add(new NoticeSection("二、取消與改期", List.of("如需取消或改期，請提前透過官方 LINE 客服告知。")));
        }
        if (policy.getExtraNotice() != null) {
            sections.add(new NoticeSection(chinese(sections.size() + 1) + "、其他說明", List.of(policy.getExtraNotice())));
        }
        return sections;
    }

    /** 日期欄位下方的說明。 */
    public String dateHint() {
        String hint = policy.getOnlineMinDaysAhead() > 0
                ? "線上系統開放預約" + opensFrom() + "的時段；如需預約" + tooSoon() + "的時段，請聯繫官方 LINE 客服，由專人協助安排。"
                : "";
        return policy.getLargeCoatedGapMinutes() > 0
                ? hint + "同一天預約多隻毛孩、其中有 17 公斤以上中長毛／長毛的狗狗時，時段需間隔 " + gap() + "以上。"
                : hint;
    }

    /** @param contactText 聯繫店家的說法，例如「聯繫官方 LINE」 */
    public String tooEarly(String contactText) {
        return "線上系統開放預約" + opensFrom() + "的時段，如需預約" + tooSoon() + "的時段，請" + contactText + "，由專人協助安排";
    }

    /** 最早可預約日期之前的說法，例如「三日內」。 */
    public String tooSoon() {
        return policy.getOnlineMinDaysAhead() <= 1 ? "當天" : dayCount() + "日內";
    }

    /** 大型長毛犬跟其他毛孩要間隔多久，例如「2 小時」。 */
    public String gap() {
        int minutes = policy.getLargeCoatedGapMinutes();
        return minutes % 60 == 0 ? minutes / 60 + " 小時" : minutes + " 分鐘";
    }

    /** 毛孩體重欄位旁的說明。 */
    public String petSizeHint() {
        return "狗未滿 " + kg(policy.getLargeDogFromKg()) + "kg 為小型，貓未滿 " + kg(policy.getLargeCatFromKg()) + "kg 為小貓";
    }

    /** 訂金匯款視窗的取消規範。 */
    public String refundSummary() {
        String text = "取消規範：預約前 " + policy.getFullRefundHours() + " 小時以上取消退還 100%、";
        return hasPartialRefund()
                ? text + policy.getFullRefundHours() + " 小時內退還 " + policy.getPartialRefundPercent() + "%、"
                        + policy.getPartialRefundHours() + " 小時內恕不退還。"
                : text + policy.getFullRefundHours() + " 小時內恕不退還。";
    }

    /** 店員改期畫面的說明（已付訂金的預約）。 */
    public String rescheduleHint() {
        Integer max = policy.getMaxReschedules();
        if (max != null && max == 0) {
            return "已付訂金的預約不能改期；如需取消請依退款規則辦理。";
        }
        String limit = max == null ? "" : max == 1 ? "且只能改一次，" : "且最多改 " + max + " 次，";
        return "已付訂金的預約限預約前 " + policy.getFullRefundHours() + " 小時以上改期，" + limit + "訂金會轉到新日期。";
    }

    /** 店員取消畫面的臨時取消扣款說明。 */
    public String lateCancelHint(boolean suggested, int balance) {
        String rate = lateCancelRate();
        return (suggested ? "已在預約前 " + policy.getLateCancelHours() + " 小時內，系統已帶入原價" + policy.getLateCancelBaseName()
                        + "的" + rate + "，可以修改；不扣請清空。" : "")
                + "儲值金會員 " + policy.getLateCancelHours() + " 小時內取消或未到店：扣原價" + policy.getLateCancelBaseName()
                + "費用的" + rate + "。目前餘額 NT$ " + balance + "。";
    }

    private String bookingLines() {
        List<String> lines = new ArrayList<>();
        if (policy.getOnlineMinDaysAhead() > 0) {
            lines.add("・線上系統開放預約" + opensFrom() + "的時段。");
            lines.add("・如需預約" + tooSoon() + "的時段，請聯繫官方 LINE 客服，由專人協助安排。");
        } else {
            lines.add("・線上系統開放預約當天起的時段。");
        }
        if (policy.getLargeCoatedGapMinutes() > 0) {
            lines.add("・同一天預約多隻毛孩，若有 17 公斤以上中長毛／長毛的狗狗，時段需間隔 " + gap()
                    + "以上；需要更近的時段，請聯繫官方 LINE 客服協助預約。");
        }
        return String.join("\n", lines);
    }

    private List<String> depositParagraphs() {
        List<String> when = new ArrayList<>();
        List<String> how = new ArrayList<>();
        when.add("以下預約情況需預付訂金" + (policy.isDepositWalletExempt() ? "（儲值金會員免付）" : "") + "：");
        how.add("訂金計算方式：");
        boolean several = policy.getDepositPerPet() > 0;
        boolean largeDog = policy.getDepositLargeDogFirstVisit() > 0;
        if (several) {
            when.add("・同一天預約兩位以上貓咪或狗狗。");
        }
        if (largeDog) {
            when.add("・首次體驗服務的大型犬（" + kg(policy.getDepositLargeDogMinKg()) + " 公斤以上）。");
            how.add("・大型犬：$" + money(policy.getDepositLargeDogFirstVisit()) + "／1 位");
        }
        if (several) {
            how.add("・" + (largeDog ? "貓咪或小狗" : "同一天多位") + "：" + IntStream.rangeClosed(2, EXAMPLE_PETS)
                    .mapToObj(n -> n + " 位 $" + money(n * policy.getDepositPerPet())).collect(Collectors.joining("、"))
                    + "，每增加一位，訂金加收 $" + money(policy.getDepositPerPet()) + "。");
        }
        if (several && largeDog) {
            how.add("・首次體驗的大型犬與其他毛孩同日預約時，訂金分別計算。");
        }
        if (policy.getDepositAfterNoShow() > 0) {
            when.add("・先前有預約未到、且沒有事先告知的紀錄。");
            how.add("・有未到紀錄：每筆預約 $" + money(policy.getDepositAfterNoShow()) + "。");
        }
        return List.of(String.join("\n", when), String.join("\n", how),
                "送出預約後請於 " + policy.getDepositPaymentHours()
                        + " 小時內完成匯款，逾期未付款，預約將自動取消。訂金將於當日服務結帳時折抵消費金額。");
    }

    private List<String> cancelParagraphs() {
        int full = policy.getFullRefundHours();
        List<String> tiers = new ArrayList<>();
        tiers.add("・預約前 " + full + " 小時以上取消：退還 100% 訂金。");
        if (hasPartialRefund()) {
            tiers.add("・預約前 " + full + " 小時內取消：退還 " + policy.getPartialRefundPercent() + "% 訂金。");
        }
        tiers.add("・預約前 " + (hasPartialRefund() ? policy.getPartialRefundHours() : full) + " 小時內取消或未到店：訂金恕不退還。");
        return List.of("如需取消已支付訂金的預約，請提前透過官方 LINE 客服告知。已支付訂金的預約，依取消時間辦理退款：",
                String.join("\n", tiers), rescheduleRule());
    }

    private String rescheduleRule() {
        Integer max = policy.getMaxReschedules();
        if (max != null && max == 0) {
            return "已支付訂金的預約不能改期，如需更動請依取消規範辦理。";
        }
        return "已支付訂金的預約，可於預約前 " + policy.getFullRefundHours() + " 小時以上透過官方 LINE 改期"
                + (max == null ? "，不限次數" : chinese(max) + "次") + "，訂金保留至新日期。";
    }

    private boolean hasPartialRefund() {
        return policy.getPartialRefundPercent() > 0 && policy.getPartialRefundHours() < policy.getFullRefundHours();
    }

    private String opensFrom() {
        return policy.getOnlineMinDaysAhead() == 1 ? "隔天起" : dayCount() + "日後";
    }

    private String dayCount() {
        return policy.getOnlineMinDaysAhead() == 2 ? "兩" : chinese(policy.getOnlineMinDaysAhead());
    }

    private String lateCancelRate() {
        int percent = policy.getLateCancelPercent();
        if (percent == 100) {
            return "全額";
        }
        return percent % 10 == 0 ? chinese(percent / 10) + "成" : " " + percent + "%";
    }

    private static String chinese(int n) {
        return n >= 0 && n < DIGITS.length() ? String.valueOf(DIGITS.charAt(n)) : " " + n + " ";
    }

    private static String money(int amount) {
        return String.format("%,d", amount);
    }

    private static String kg(double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }
}
