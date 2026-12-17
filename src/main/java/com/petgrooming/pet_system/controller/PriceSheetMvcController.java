package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.petgrooming.pet_system.annotation.RequireRole;
import com.petgrooming.pet_system.enums.CoatType;
import com.petgrooming.pet_system.enums.ServiceKind;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.export.CsvSupport;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.PriceSheetCsv;
import com.petgrooming.pet_system.service.PriceSheetService;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.Writer;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** 後台「品種價目表」：清單與編輯頁，儲存走 {@link PriceSheetController}。 */
@Controller
@RequestMapping("/admin/price-sheets")
@RequiredArgsConstructor
public class PriceSheetMvcController {

    private final PriceSheetService priceSheetService;

    @RequireRole(UserRole.ADMIN)
    @GetMapping
    public String list(Model model, @CurrentUser User user) {
        model.addAttribute("user", user);
        model.addAttribute("sheets", priceSheetService.list());
        return "admin/price-sheets";
    }

    /** id 是要編輯的價目表，copy 是要複製的價目表，都沒有就是從空白新增。 */
    @RequireRole(UserRole.ADMIN)
    @GetMapping("/edit")
    public String edit(@RequestParam(required = false) Long id, @RequestParam(required = false) Long copy,
                       Model model, @CurrentUser User user) {
        model.addAttribute("user", user);
        model.addAttribute("sheetId", id);
        model.addAttribute("copyId", copy);
        model.addAttribute("kinds", Arrays.stream(ServiceKind.values())
                .map(kind -> List.of(kind.name(), kind.getLabel())).toList());
        model.addAttribute("coats", Stream.of(CoatType.SHORT, CoatType.MEDIUM, CoatType.LONG)
                .map(coat -> List.of(coat.name(), coat.getLabel())).toList());
        return "admin/price-sheet-edit";
    }

    @RequireRole(UserRole.ADMIN)
    @GetMapping("/export")
    public ResponseEntity<byte[]> export() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Writer writer = CsvSupport.open(out)) {
            CsvSupport.writeRow(writer, PriceSheetCsv.HEADER);
            for (List<Object> row : PriceSheetCsv.rows(priceSheetService.exportAll())) {
                CsvSupport.writeRow(writer, row);
            }
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=price-sheets.csv")
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(out.toByteArray());
    }
}
