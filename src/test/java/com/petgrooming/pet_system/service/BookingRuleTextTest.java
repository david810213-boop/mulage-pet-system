package com.petgrooming.pet_system.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.petgrooming.pet_system.dto.NoticeSection;
import com.petgrooming.pet_system.model.BookingPolicy;
import com.petgrooming.pet_system.support.BookingPolicies;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 預約規則的說明文字：既有店家看到的內容要跟原本寫在頁面上的一字不差，新店只出現有啟用的規則。 */
class BookingRuleTextTest {

    private final BookingRuleText existing = new BookingRuleText(BookingPolicies.existingStore());

    @Test
    void existingStoreNoticeIsWordForWordTheSame() {
        assertThat(existing.noticeTitle()).isEqualTo("預約須知｜訂金及取消規範");
        assertThat(existing.notice()).containsExactly(
                new NoticeSection("一、預約方式", List.of("""
                        ・線上系統開放預約三日後的時段。
                        ・如需預約三日內的時段，請聯繫官方 LINE 客服，由專人協助安排。
                        ・同一天預約多隻毛孩，若有 17 公斤以上中長毛／長毛的狗狗，時段需間隔 2 小時以上；需要更近的時段，請聯繫官方 LINE 客服協助預約。""")),
                new NoticeSection("二、訂金收取規範", List.of("""
                        以下預約情況需預付訂金（儲值金會員免付）：
                        ・同一天預約兩位以上貓咪或狗狗。
                        ・首次體驗服務的大型犬（23 公斤以上）。""", """
                        訂金計算方式：
                        ・大型犬：$1,000／1 位
                        ・貓咪或小狗：2 位 $1,000、3 位 $1,500、4 位 $2,000、5 位 $2,500，每增加一位，訂金加收 $500。
                        ・首次體驗的大型犬與其他毛孩同日預約時，訂金分別計算。""",
                        "送出預約後請於 24 小時內完成匯款，逾期未付款，預約將自動取消。訂金將於當日服務結帳時折抵消費金額。")),
                new NoticeSection("三、取消預約及訂金退還", List.of(
                        "如需取消已支付訂金的預約，請提前透過官方 LINE 客服告知。已支付訂金的預約，依取消時間辦理退款：", """
                        ・預約前 72 小時以上取消：退還 100% 訂金。
                        ・預約前 72 小時內取消：退還 50% 訂金。
                        ・預約前 24 小時內取消或未到店：訂金恕不退還。""",
                        "已支付訂金的預約，可於預約前 72 小時以上透過官方 LINE 改期一次，訂金保留至新日期。")));
    }

    @Test
    void existingStoreHintsAreWordForWordTheSame() {
        assertThat(existing.dateHint()).isEqualTo("線上系統開放預約三日後的時段；如需預約三日內的時段，請聯繫官方 LINE 客服，由專人協助安排。"
                + "同一天預約多隻毛孩、其中有 17 公斤以上中長毛／長毛的狗狗時，時段需間隔 2 小時以上。");
        assertThat(existing.tooEarly("聯繫官方 LINE"))
                .isEqualTo("線上系統開放預約三日後的時段，如需預約三日內的時段，請聯繫官方 LINE，由專人協助安排");
        assertThat(existing.refundSummary())
                .isEqualTo("取消規範：預約前 72 小時以上取消退還 100%、72 小時內退還 50%、24 小時內恕不退還。");
        assertThat(existing.rescheduleHint()).isEqualTo("已付訂金的預約限預約前 72 小時以上改期，且只能改一次，訂金會轉到新日期。");
        assertThat(existing.lateCancelHint(true, 8000)).isEqualTo("已在預約前 24 小時內，系統已帶入原價精緻洗的三成，可以修改；不扣請清空。"
                + "儲值金會員 24 小時內取消或未到店：扣原價精緻洗費用的三成。目前餘額 NT$ 8000。");
        assertThat(existing.lateCancelHint(false, 300))
                .isEqualTo("儲值金會員 24 小時內取消或未到店：扣原價精緻洗費用的三成。目前餘額 NT$ 300。");
    }

    @Test
    void newStoreNoticeDoesNotMentionDeposit() {
        BookingPolicy policy = new BookingPolicy();
        policy.setExtraNotice("遲到超過 20 分鐘，當天預約會取消。");
        BookingRuleText text = new BookingRuleText(policy);

        assertThat(text.noticeTitle()).isEqualTo("預約須知");
        assertThat(text.notice()).extracting(NoticeSection::title).containsExactly("一、預約方式", "二、取消與改期", "三、其他說明");
        assertThat(text.notice().toString()).contains("隔天起", "當天的時段", "遲到超過 20 分鐘").doesNotContain("訂金", "17 公斤");
    }

    @Test
    void onlyEnabledDepositRulesAreListed() {
        BookingPolicy policy = new BookingPolicy();
        policy.setDepositAfterNoShow(500);
        policy.setMaxReschedules(null);
        policy.setOnlineMinDaysAhead(0);
        BookingRuleText text = new BookingRuleText(policy);

        String notice = text.notice().toString();
        assertThat(notice).contains("先前有預約未到", "每筆預約 $500", "改期，不限次數，訂金保留", "預約當天起")
                .doesNotContain("兩位以上", "大型犬", "專人協助安排");
        assertThat(text.dateHint()).isEmpty();
        assertThat(text.rescheduleHint()).isEqualTo("已付訂金的預約限預約前 72 小時以上改期，訂金會轉到新日期。");
    }
}
