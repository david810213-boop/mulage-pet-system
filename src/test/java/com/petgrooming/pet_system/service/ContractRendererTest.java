package com.petgrooming.pet_system.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.petgrooming.pet_system.exception.BusinessException;
import com.petgrooming.pet_system.model.ContractClinic;
import com.petgrooming.pet_system.model.StoreContract;
import com.petgrooming.pet_system.repository.StoreContractRepository;
import com.petgrooming.pet_system.utils.ContractInfo;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** 別的店家用同一份條文範本：只出現自己的資料與費用。 */
class ContractRendererTest {

    @Test
    void fillsInTheStoresOwnDetailsAndAmounts() {
        String html = render(store().clinics(List.of(new ContractClinic("甲動物醫院", "02-1111-1111", "甲路 1 號"),
                new ContractClinic("乙動物醫院", "02-2222-2222", "乙路 2 號"))));

        assertThat(html).contains("data-contract-version=\"2027-01-02\"",
                "店名：示範寵物商行　負責人：王小明<br />", "店內電話：02-1234-5678<br />",
                "營業時間：10:00–18:00<br />", "地址：新北市永和區示範路 1 號</p>",
                "配合醫院一：甲動物醫院　電話：02-1111-1111　地址：甲路 1 號<br />", "配合醫院二：乙動物醫院",
                "企業經營者：示範寵物商行（以下簡稱乙方）", "（https://demo.example.com/liff/contract.html）",
                "於通知後一小時內接回", "每小時新臺幣一百元", "以新北地方法院為第一審管轄法院");
        assertThat(html).doesNotContain("{{", "}}", "慕沐村", "mulage", "統一編號", "固定公休", "官方IG", "電子信箱");
    }

    @Test
    void cancelFeeFollowsTheSetting() {
        assertThat(render(store().cancelFee(0))).contains("退還已收取之費用，不得扣除手續費。");
        assertThat(render(store().cancelFee(100).cancelFeeCapped(true)))
                .contains("並得依約扣除行政手續費新臺幣一百元，但不得逾本契約總費用百分之五。");
        assertThat(render(store().cancelFee(100))).contains("並得依約扣除行政手續費新臺幣一百元。");
    }

    @Test
    void storeInputIsTextOnly() {
        String html = render(store().legalName("<script>x</script>{{court}}$1"));

        assertThat(html).contains("&lt;script&gt;x&lt;/script&gt;{{court}}$1").doesNotContain("<script>");
    }

    @Test
    void storeWithoutAContractCannotTakeBookings() {
        StoreContractRepository repository = mock(StoreContractRepository.class);
        when(repository.findFirstByOrderByIdDesc()).thenReturn(Optional.empty());
        ContractService service = new ContractService(repository, mock(StoreProfileService.class));

        assertThat(service.findCurrent()).isEmpty();
        assertThatThrownBy(() -> service.getForSigning(null)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("還沒有設定定型化契約");
    }

    private static String render(StoreContract.StoreContractBuilder contract) {
        return ContractRenderer.render(contract.build()).html();
    }

    private static StoreContract.StoreContractBuilder store() {
        return StoreContract.builder().version("2027-01-02").templateVersion(ContractInfo.VERSION).shortName("示範寵物")
                .legalName("示範寵物商行").ownerName("王小明").phone("02-1234-5678").businessHours("10:00–18:00")
                .address("新北市永和區示範路 1 號").publicUrl("https://demo.example.com/liff/contract.html")
                .court("新北地方法院").pickupHours(1).lateFeePerHour(100)
                .clinics(List.of(new ContractClinic("甲動物醫院", "02-1111-1111", "甲路 1 號")));
    }
}
