package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.FinancialPeriodReport;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 財務報表期間切換與圖表資料。 */
class FinancialPeriodReportTest extends IntegrationTestBase {

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private FinancialReportService financialReportService;

    @Test
    void resolvesPeriods() {
        LocalDate today = LocalDate.of(2026, 12, 10); // 週四
        var month = FinancialReportService.resolvePeriod(null, null, null, today);
        assertThat(month.key()).isEqualTo("month");
        assertThat(month.from()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(month.to()).isEqualTo(today);

        var week = FinancialReportService.resolvePeriod("week", null, null, today);
        assertThat(week.from()).isEqualTo(LocalDate.of(2026, 12, 7));

        var last = FinancialReportService.resolvePeriod("lastMonth", null, null, today);
        assertThat(last.from()).isEqualTo(LocalDate.of(2026, 11, 1));
        assertThat(last.to()).isEqualTo(LocalDate.of(2026, 11, 30));

        var swapped = FinancialReportService.resolvePeriod("custom",
                LocalDate.of(2026, 12, 5), LocalDate.of(2026, 11, 20), today);
        assertThat(swapped.from()).isEqualTo(LocalDate.of(2026, 11, 20));
        assertThat(swapped.to()).isEqualTo(LocalDate.of(2026, 12, 5));
    }

    @Test
    void dailySeriesCoversEveryDayAndLongRangesUseMonths() {
        FinancialPeriodReport week = financialReportService.getPeriodReport(
                new FinancialReportService.Period("custom", "x", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 7)));
        assertThat(week.getSeriesUnit()).isEqualTo("日");
        assertThat(week.getSeries()).hasSize(7);
        assertThat(week.getSeries().get(0).label()).isEqualTo("12/1");

        FinancialPeriodReport year = financialReportService.getPeriodReport(
                new FinancialReportService.Period("custom", "x", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)));
        assertThat(year.getSeriesUnit()).isEqualTo("月");
        assertThat(year.getSeries()).hasSize(12);
    }

    @Test
    void reportPageRendersEachPeriod() throws Exception {
        User admin = testData.admin();
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).build();
        for (String period : new String[] {"today", "week", "month", "lastMonth"}) {
            String html = mvc.perform(get("/admin/report").param("period", period).cookie(WebLogin.cookie(jwtUtils, admin)))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            assertThat(html).contains("fr-pill active").contains("客單價").contains("儲值收進 vs 儲值金用掉");
        }
        String custom = mvc.perform(get("/admin/report").param("period", "custom")
                        .param("from", "2026-11-01").param("to", "2026-11-30")
                        .cookie(WebLogin.cookie(jwtUtils, admin)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(custom).contains("11/1–11/30").contains("period=custom");
    }
}
