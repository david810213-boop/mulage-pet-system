package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.ContractDocument;
import com.petgrooming.pet_system.model.ContractClinic;
import com.petgrooming.pet_system.model.StoreContract;
import com.petgrooming.pet_system.utils.ChineseNumber;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.web.util.HtmlUtils;

/**
 * 把店家的內容填進條文範本。範本在 resources/contract，檔名就是範本版本；已經有人簽過的範本不能再修改，
 * 條文要改時另存一個新檔名，並更新 {@link com.petgrooming.pet_system.utils.ContractInfo#VERSION}。
 */
public final class ContractRenderer {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{(\\w+)}}");
    private static final String LINE_BREAK = "<br />\n          ";
    private static final String GAP = "　";

    private ContractRenderer() {
    }

    public static ContractDocument render(StoreContract contract) {
        Map<String, String> values = Map.ofEntries(
                Map.entry("version", escape(contract.getVersion())),
                Map.entry("shortName", escape(contract.getShortName())),
                Map.entry("legalName", escape(contract.getLegalName())),
                Map.entry("storeDetails", storeDetails(contract)),
                Map.entry("clinics", clinics(contract.getClinics())),
                Map.entry("publicUrl", escape(contract.getPublicUrl())),
                Map.entry("cancelFeeRule", cancelFeeRule(contract)),
                Map.entry("pickupHours", ChineseNumber.of(contract.getPickupHours())),
                Map.entry("lateFeePerHour", ChineseNumber.of(contract.getLateFeePerHour())),
                Map.entry("court", escape(contract.getCourt())));
        // 一次掃過去，店家填的內容就算有大括號也不會再被取代
        String html = PLACEHOLDER.matcher(template(contract.getTemplateVersion())).replaceAll(match -> {
            String value = values.get(match.group(1));
            if (value == null) {
                throw new IllegalStateException("契約範本有不認得的欄位：" + match.group());
            }
            return Matcher.quoteReplacement(value);
        });
        return new ContractDocument(contract.getVersion(), html);
    }

    private static String storeDetails(StoreContract c) {
        return String.join(LINE_BREAK, nonEmpty(
                line(field("店名", c.getLegalName()), field("統一編號", c.getTaxId()), field("負責人", c.getOwnerName())),
                line(field("店內電話", c.getPhone()), field("電子信箱", c.getEmail())),
                line(field("官方IG", c.getInstagram()), field("官方LINE@", c.getLineId())),
                line(field("營業時間", c.getBusinessHours()), field("固定公休", c.getClosedDays())),
                line(field("地址", c.getAddress()))));
    }

    private static String clinics(List<ContractClinic> clinics) {
        List<String> lines = new ArrayList<>();
        for (ContractClinic clinic : clinics) {
            lines.add(line(field("配合醫院" + ChineseNumber.of(lines.size() + 1), clinic.getName()),
                    field("電話", clinic.getPhone()), field("地址", clinic.getAddress())));
        }
        return String.join(LINE_BREAK, lines);
    }

    /** 第八條第二項的後半句。 */
    private static String cancelFeeRule(StoreContract c) {
        if (c.getCancelFee() == 0) {
            return "不得扣除手續費。";
        }
        return "並得依約扣除行政手續費新臺幣" + ChineseNumber.of(c.getCancelFee()) + "元"
                + (c.isCancelFeeCapped() ? "，但不得逾本契約總費用百分之五。" : "。");
    }

    private static String field(String label, String value) {
        return value == null || value.isBlank() ? "" : label + "：" + escape(value);
    }

    private static String line(String... fields) {
        return String.join(GAP, nonEmpty(fields));
    }

    private static List<String> nonEmpty(String... parts) {
        return List.of(parts).stream().filter(part -> !part.isEmpty()).toList();
    }

    private static String escape(String value) {
        return HtmlUtils.htmlEscape(value, StandardCharsets.UTF_8.name());
    }

    private static String template(String version) {
        try {
            return new ClassPathResource("contract/" + version + ".html").getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("讀不到契約範本 " + version, e);
        }
    }
}
