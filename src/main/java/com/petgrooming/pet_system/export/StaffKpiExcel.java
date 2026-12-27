package com.petgrooming.pet_system.export;

import com.petgrooming.pet_system.dto.StaffKpiReport;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/** 員工 KPI 報表的 Excel：彙總、代客預約明細、初體驗明細。 */
public final class StaffKpiExcel {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy/MM/dd");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm");

    private StaffKpiExcel() {
    }

    public static XSSFWorkbook build(StaffKpiReport report) {
        XSSFWorkbook workbook = new XSSFWorkbook();
        CellStyle header = ExcelSupport.headerStyle(workbook);
        writeSummary(workbook.createSheet("員工彙總"), header, report);
        writeBookings(workbook.createSheet("代客預約明細"), header, report);
        writeFirstVisits(workbook.createSheet("初體驗明細"), header, report);
        return workbook;
    }

    private static void writeSummary(Sheet sheet, CellStyle header, StaffKpiReport report) {
        sheet.createRow(0).createCell(0).setCellValue("期間 " + report.from().format(DATE) + " ～ " + report.to().format(DATE));
        ExcelSupport.writeHeaders(sheet.createRow(1), 0, header, List.of("員工", "代客預約（操作筆數）", "其中已結帳", "其中未完成",
                "其中已取消", "初體驗接待", "初體驗客單價（純服務）", "狗 接待", "狗 客單價", "貓 接待", "貓 客單價",
                "零售件數", "零售金額"));
        int r = 2;
        for (StaffKpiReport.StaffRow s : report.staff()) {
            Row row = sheet.createRow(r++);
            row.createCell(0).setCellValue(s.staffName());
            row.createCell(1).setCellValue(s.bookings().total());
            row.createCell(2).setCellValue(s.bookings().paid());
            row.createCell(3).setCellValue(s.bookings().open());
            row.createCell(4).setCellValue(s.bookings().cancelled());
            writeTicket(row, 5, s.firstVisit());
            writeTicket(row, 7, s.firstVisitDog());
            writeTicket(row, 9, s.firstVisitCat());
            row.createCell(11).setCellValue(s.retailQuantity());
            row.createCell(12).setCellValue(s.retailRevenue());
        }
        ExcelSupport.setColumnWidths(sheet, 24, 20, 12, 12, 12, 12, 24, 10, 12, 10, 12, 12, 12);
    }

    // 沒有單時客單價留白，不寫 0 元
    private static void writeTicket(Row row, int column, StaffKpiReport.Ticket ticket) {
        row.createCell(column).setCellValue(ticket.count());
        Integer average = ticket.average();
        if (average != null) {
            row.createCell(column + 1).setCellValue(average);
        }
    }

    private static void writeBookings(Sheet sheet, CellStyle header, StaffKpiReport report) {
        ExcelSupport.writeHeaders(sheet.createRow(0), 0, header,
                List.of("操作員工", "操作時間", "預約編號", "預約日期", "時間", "會員", "毛孩", "結果"));
        int r = 1;
        for (StaffKpiReport.BookingLine b : report.bookings()) {
            Row row = sheet.createRow(r++);
            row.createCell(0).setCellValue(b.staffName());
            row.createCell(1).setCellValue(b.bookedAt().format(TIME));
            row.createCell(2).setCellValue(b.code());
            row.createCell(3).setCellValue(b.date().format(DATE));
            row.createCell(4).setCellValue(String.valueOf(b.startTime()));
            row.createCell(5).setCellValue(b.memberName());
            row.createCell(6).setCellValue(b.petName());
            row.createCell(7).setCellValue(b.result());
        }
        ExcelSupport.setColumnWidths(sheet, 16, 20, 12, 14, 10, 16, 16, 10);
    }

    private static void writeFirstVisits(Sheet sheet, CellStyle header, StaffKpiReport report) {
        ExcelSupport.writeHeaders(sheet.createRow(0), 0, header,
                List.of("接待員工", "單號", "結帳時間", "會員", "毛孩", "種類", "純服務實收"));
        int r = 1;
        for (StaffKpiReport.FirstVisitLine f : report.firstVisits()) {
            Row row = sheet.createRow(r++);
            row.createCell(0).setCellValue(f.staffName());
            row.createCell(1).setCellValue(f.code());
            row.createCell(2).setCellValue(f.paidAt().format(TIME));
            row.createCell(3).setCellValue(f.memberName());
            row.createCell(4).setCellValue(f.petName());
            row.createCell(5).setCellValue(f.petType());
            row.createCell(6).setCellValue(f.serviceAmount());
        }
        ExcelSupport.setColumnWidths(sheet, 16, 14, 20, 16, 16, 8, 14);
    }
}
