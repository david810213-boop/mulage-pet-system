package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.petgrooming.pet_system.annotation.RequireRole;
import com.petgrooming.pet_system.dto.PriceSheetForm;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.OperationLogService;
import com.petgrooming.pet_system.service.PriceSheetService;
import com.petgrooming.pet_system.service.PriceSheetService.ImportResult;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.List;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@Tag(name = "品種價目表", description = "依品種、體重、毛長設定各項服務的價格，只有管理員能用")
@RestController
@RequestMapping("/api/admin/price-sheets")
@RequiredArgsConstructor
public class PriceSheetController {

    private static final String LOG_CATEGORY = "SETTING";

    private final PriceSheetService priceSheetService;
    private final OperationLogService operationLogService;

    public record SavedResponse(Long id) {
    }

    public record ImportResponse(int count, List<String> removed) {
    }

    @RequireRole(UserRole.ADMIN)
    @GetMapping("/{id}")
    public PriceSheetForm get(@PathVariable Long id) {
        return priceSheetService.get(id);
    }

    @RequireRole(UserRole.ADMIN)
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SavedResponse create(@Valid @RequestBody PriceSheetForm form, @CurrentUser User user) {
        Long id = priceSheetService.create(form, user.getUsername()).getId();
        operationLogService.log(user, LOG_CATEGORY, "CREATE_PRICE_SHEET", form.name(), null);
        return new SavedResponse(id);
    }

    @RequireRole(UserRole.ADMIN)
    @PutMapping("/{id}")
    public SavedResponse update(@PathVariable Long id, @Valid @RequestBody PriceSheetForm form,
                                @CurrentUser User user) {
        String changes = priceSheetService.update(id, form, user.getUsername());
        operationLogService.log(user, LOG_CATEGORY, "UPDATE_PRICE_SHEET", form.name(), changes);
        return new SavedResponse(id);
    }

    @RequireRole(UserRole.ADMIN)
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id, @CurrentUser User user) {
        String name = priceSheetService.delete(id);
        operationLogService.log(user, LOG_CATEGORY, "DELETE_PRICE_SHEET", name, null);
    }

    /** 匯入 CSV：檔案裡有的價目表整張換成新的內容，其他不動，replaceAll 時移除檔案裡沒有的；任何一列有問題就全部不匯入。 */
    @RequireRole(UserRole.ADMIN)
    @PostMapping("/import")
    public ImportResponse importCsv(@RequestParam MultipartFile file,
                                    @RequestParam(defaultValue = "false") boolean replaceAll,
                                    @CurrentUser User user) throws IOException {
        ImportResult result = priceSheetService.importCsv(file, replaceAll, user.getUsername());
        // 操作紀錄內容最多 500 字，只列前 10 張的名稱
        String removed = result.removed().isEmpty() ? "" : "，移除 " + result.removed().size() + " 張："
                + result.removed().stream().limit(10).collect(Collectors.joining("、"));
        operationLogService.log(user, LOG_CATEGORY, "IMPORT_PRICE_SHEET", "匯入價目表", "共 " + result.count() + " 張" + removed);
        return new ImportResponse(result.count(), result.removed());
    }
}
