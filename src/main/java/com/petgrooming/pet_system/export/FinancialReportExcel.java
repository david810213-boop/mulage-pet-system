package com.petgrooming.pet_system.export;

import com.petgrooming.pet_system.dto.FinancialPeriodReport;
import com.petgrooming.pet_system.dto.FinancialReportResponse;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 財務報表 Excel：所選期間的「業績彙總」（含付款方式、折扣統計）與「交易明細」兩個工作表。
 */
public final class FinancialReportExcel {

    private static final DateTimeFormatter PAYMENT_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private FinancialReportExcel() {
    }

    public static XSSFWorkbook build(FinancialPeriodReport report) {
        XSSFWorkbook workbook = new XSSFWorkbook();
        CellStyle headerStyle = ExcelSupport.headerStyle(workbook);
        writeSummary(workbook.createSheet("業績彙總"), headerStyle, report);
        writeDetails(workbook.createSheet("交易明細"), headerStyle, report.getDetails());
        return workbook;
    }

    private static void writeSummary(Sheet sheet, CellStyle headerStyle, FinancialPeriodReport report) {
        ExcelSupport.writeHeaders(sheet.createRow(0), 0, headerStyle, List.of("項目", "數值"));
        Object[][] rows = {
                {"期間", report.getFrom().format(DATE) + " ～ " + report.getTo().format(DATE)},
                {"業績", report.getRevenueTotal()},
                {"儲值金扣款", report.getRevenueWallet()},
                {"非儲值金付款（現金、LinePay、匯款）", report.getRevenueNonWallet()},
                {"結帳筆數", report.getOrderCount()},
                {"客單價", report.getAverageTicket()},
                {"零售商品營收（已含在業績內）", report.getRetailRevenue()},
                {"取消扣款收入（已含在業績內）", report.getCancellationIncome()},
                {"儲值金額（預收款，非業績）", report.getTopupCollected()},
                {"零售商品成本（估算）", report.getRetailCostEstimate()},
                {"店用洗劑成本", report.getSupplyCost()},
                {"成本合計", report.getTotalCost()},
                {"粗估毛利（未含房租、人事）", report.getEstimatedProfit()},
                {"目前全店預收款餘額", report.getOutstandingWalletBalance()},
        };
        int rowIndex = 1;
        for (Object[] values : rows) {
            var row = sheet.createRow(rowIndex++);
            row.createCell(0).setCellValue((String) values[0]);
            row.createCell(1).setCellValue(String.valueOf(values[1])); // 沿用原本的格式：數值以文字寫入
        }
        for (var s : report.getPaymentMethods()) {
            var row = sheet.createRow(rowIndex++);
            row.createCell(0).setCellValue("付款方式 " + s.label());
            row.createCell(1).setCellValue(String.valueOf(s.amount()));
        }
        if (report.getTailRoundingTotal() > 0) {
            var row = sheet.createRow(rowIndex++);
            row.createCell(0).setCellValue("尾數折讓（業績已扣除）");
            row.createCell(1).setCellValue(String.valueOf(report.getTailRoundingTotal()));
        }
        writeDiscountRows(sheet, rowIndex, report.getDiscounts());
        ExcelSupport.setColumnWidths(sheet, 32, 24);
    }

    /** 折扣統計列，例如「折扣 9折｜3 筆（折讓 450）」；沒有折扣時寫一列「沒有折扣訂單」。 */
    private static void writeDiscountRows(Sheet sheet, int rowIndex, List<FinancialReportResponse.DiscountSummary> discounts) {
        if (discounts.isEmpty()) {
            var row = sheet.createRow(rowIndex);
            row.createCell(0).setCellValue("折扣");
            row.createCell(1).setCellValue("沒有折扣訂單");
            return;
        }
        for (var d : discounts) {
            var row = sheet.createRow(rowIndex++);
            row.createCell(0).setCellValue("折扣 " + d.getLabel());
            row.createCell(1).setCellValue(d.getOrderCount() + " 筆（折讓 " + d.getDiscountAmount() + "）");
        }
    }

    private static void writeDetails(Sheet sheet, CellStyle headerStyle, List<FinancialReportResponse.RevenueDetailLine> details) {
        ExcelSupport.writeHeaders(sheet.createRow(0), 0, headerStyle,
                List.of("來源", "單號", "付款方式", "金額", "付款時間", "經手人"));
        int rowIndex = 1;
        for (var d : details) {
            var row = sheet.createRow(rowIndex++);
            row.createCell(0).setCellValue(d.getSourceLabel());
            row.createCell(1).setCellValue(d.getCode());
            row.createCell(2).setCellValue(d.getPaymentMethodLabel());
            row.createCell(3).setCellValue(d.getAmount());
            row.createCell(4).setCellValue(d.getPaymentTime() != null ? d.getPaymentTime().format(PAYMENT_TIME) : "");
            row.createCell(5).setCellValue(d.getHandledBy() != null ? d.getHandledBy() : "");
        }
        ExcelSupport.setColumnWidths(sheet, 10, 12, 12, 10, 20, 16);
    }
}
