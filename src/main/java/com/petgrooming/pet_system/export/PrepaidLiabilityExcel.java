package com.petgrooming.pet_system.export;

import com.petgrooming.pet_system.dto.PrepaidLiabilityReport;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.time.format.DateTimeFormatter;
import java.util.List;

/** 預收款餘額報表的 Excel。 */
public final class PrepaidLiabilityExcel {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm");

    private PrepaidLiabilityExcel() {
    }

    public static XSSFWorkbook build(PrepaidLiabilityReport report) {
        XSSFWorkbook workbook = new XSSFWorkbook();
        Sheet summary = workbook.createSheet("彙總");
        ExcelSupport.writeHeaders(summary.createRow(0), 0, ExcelSupport.headerStyle(workbook), List.of("項目", "數值"));
        int r = 1;
        Row time = summary.createRow(r++);
        time.createCell(0).setCellValue("統計時間");
        time.createCell(1).setCellValue(report.generatedAt().format(TIME));
        number(summary, r++, "儲值餘額（含贈送金額）", report.walletTotal());
        number(summary, r++, "已收訂金（尚未折抵）", report.depositTotal());
        number(summary, r++, "待退訂金", report.pendingRefundTotal());
        number(summary, r++, "未消費總額", report.total());
        number(summary, r++, "未消費達 " + report.guaranteeThreshold() + " 元的會員數", report.membersOverThreshold());
        number(summary, r++, "上述會員的未消費金額", report.amountOverThreshold());
        number(summary, r, "上述金額的 50%", report.halfOfAmountOverThreshold());
        ExcelSupport.setColumnWidths(summary, 36, 20);

        Sheet detail = workbook.createSheet("會員明細");
        ExcelSupport.writeHeaders(detail.createRow(0), 0, ExcelSupport.headerStyle(workbook),
                List.of("會員", "帳號", "儲值餘額", "已收訂金", "待退訂金", "合計", "達門檻"));
        int d = 1;
        for (PrepaidLiabilityReport.Row row : report.rows()) {
            Row cells = detail.createRow(d++);
            cells.createCell(0).setCellValue(row.name());
            cells.createCell(1).setCellValue(row.username());
            cells.createCell(2).setCellValue(row.wallet());
            cells.createCell(3).setCellValue(row.deposit());
            cells.createCell(4).setCellValue(row.pendingRefund());
            cells.createCell(5).setCellValue(row.total());
            cells.createCell(6).setCellValue(row.overThreshold() ? "是" : "");
        }
        ExcelSupport.setColumnWidths(detail, 16, 40, 12, 12, 12, 12, 10);
        return workbook;
    }

    private static void number(Sheet sheet, int rowIndex, String label, long value) {
        Row row = sheet.createRow(rowIndex);
        row.createCell(0).setCellValue(label);
        row.createCell(1).setCellValue(value);
    }
}
