package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.petgrooming.pet_system.annotation.RequireRole;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.InventoryImportService;
import com.petgrooming.pet_system.service.OperationLogService;
import com.petgrooming.pet_system.service.RetailProductService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 零售商品後台管理——新增商品、調整售價、補貨/盤點調整庫存、下架。
 */
@Controller
@RequestMapping("/admin/retail-products")
@RequiredArgsConstructor
public class RetailProductMvcController {

    private final RetailProductService retailProductService;
    private final InventoryImportService inventoryImportService;
    private final OperationLogService operationLogService;

    @RequireRole({UserRole.ADMIN, UserRole.STAFF})
    @GetMapping
    public String list(Model model, @CurrentUser User loginUser) {
        LocalDate today = LocalDate.now();
        model.addAttribute("user", loginUser);
        model.addAttribute("products", retailProductService.listActive());
        List<Map<String, Object>> expiring = retailProductService.listExpiringSoon(today).stream()
                .<Map<String, Object>>map(p -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("name", p.getName());
                    m.put("expiryDate", p.getExpiryDate());
                    m.put("stockQuantity", p.getStockQuantity());
                    m.put("daysLeft", ChronoUnit.DAYS.between(today, p.getExpiryDate()));
                    return m;
                }).toList();
        model.addAttribute("expiring", expiring);
        model.addAttribute("today", today);
        model.addAttribute("warnDays", RetailProductService.EXPIRY_WARN_DAYS);
        model.addAttribute("warnUntil", today.plusDays(RetailProductService.EXPIRY_WARN_DAYS));
        return "admin/retail-products";
    }

    // 成本回填專用畫面——只列出還沒設定進貨成本的商品，
    // 一次全部填完，不用從完整商品清單裡自己找哪些還是 0。
    @RequireRole({UserRole.ADMIN, UserRole.STAFF})
    @GetMapping("/cost-backfill")
    public String costBackfill(Model model, @CurrentUser User loginUser) {
        model.addAttribute("user", loginUser);
        model.addAttribute("pendingProducts", retailProductService.listPendingCostBackfill());
        return "admin/retail-product-cost-backfill";
    }

    @RequireRole({UserRole.ADMIN, UserRole.STAFF})
    @PostMapping("/cost-backfill/submit")
    public String submitCostBackfill(@RequestParam Map<String, String> allParams,
                                      RedirectAttributes ra,
                                      @CurrentUser User user) {
        // 表單欄位命名為 cost_{id}，例如 cost_17=120，逐一解析成 Map<商品id, 成本>
        Map<Long, Integer> idToCost = new HashMap<>();
        for (var entry : allParams.entrySet()) {
            if (!entry.getKey().startsWith("cost_")) continue;
            try {
                Long id = Long.parseLong(entry.getKey().substring(5));
                String raw = entry.getValue();
                if (raw == null || raw.isBlank()) continue;
                idToCost.put(id, Integer.parseInt(raw.trim()));
            } catch (NumberFormatException ignored) {
                // 格式錯誤的欄位直接跳過，不讓單一筆輸入錯誤擋掉其他筆的回填
            }
        }
        int updated = retailProductService.bulkUpdateCost(idToCost);
        operationLogService.log(user, "RETAIL", "BULK_BACKFILL_UNIT_COST",
                "批次回填零售商品成本，共 " + updated + " 筆", null);
        ra.addFlashAttribute("successMsg", "已回填 " + updated + " 筆商品成本");
        return "redirect:/admin/retail-products/cost-backfill";
    }

    @RequireRole({UserRole.ADMIN, UserRole.STAFF})
    @PostMapping("/create")
    public String create(@RequestParam String name,
                         @RequestParam int price,
                         @RequestParam(defaultValue = "0") int stockQuantity,
                         @RequestParam(required = false) String description,
                         @RequestParam(defaultValue = "0") int unitCost,
                         @RequestParam(required = false) String barcode, // 留空＝系統產生
                         @RequestParam(required = false) Integer memberPrice, // 留空＝沒有會員價
                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                         LocalDate expiryDate, // 留空＝不記錄效期
                         RedirectAttributes ra,
                         @CurrentUser User user) {
        try {
            var product = retailProductService.create(name, price, stockQuantity, description, unitCost, barcode,
                    memberPrice);
            if (expiryDate != null) {
                retailProductService.setExpiryDate(product.getId(), expiryDate);
            }
            operationLogService.log(user, "RETAIL", "CREATE_RETAIL_PRODUCT",
                    "新增商品：" + product.getName(), null);
            ra.addFlashAttribute("successMsg", "已新增商品「" + product.getName() + "」");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("errorMsg", e.getMessage());
        }
        return "redirect:/admin/retail-products";
    }

    @RequireRole({UserRole.ADMIN, UserRole.STAFF})
    @PostMapping("/{id}/update")
    public String update(@PathVariable Long id,
                         @RequestParam String name,
                         @RequestParam int price,
                         @RequestParam(required = false) String description,
                         @RequestParam(defaultValue = "0") int unitCost,
                         @RequestParam(required = false) String barcode,
                         @RequestParam(required = false) Integer memberPrice, // 留空＝清除會員價
                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                         LocalDate expiryDate,
                         @RequestParam(defaultValue = "false") boolean withExpiry, // 表單有效期欄位才改，留空＝清除
                         RedirectAttributes ra,
                         @CurrentUser User user) {
        try {
            // 表單沒帶條碼欄位＝不改條碼；帶了空白＝改回系統產生的店內條碼
            retailProductService.update(id, name, price, description, unitCost, barcode, memberPrice);
            if (withExpiry) {
                retailProductService.setExpiryDate(id, expiryDate);
            }
            operationLogService.log(user, "RETAIL", "UPDATE_RETAIL_PRODUCT", "更新商品 #" + id, null);
            ra.addFlashAttribute("successMsg", "已更新商品資訊");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("errorMsg", e.getMessage());
        }
        return "redirect:/admin/retail-products";
    }

    // ── 盤點（只有管理者）──────────
    @RequireRole({UserRole.ADMIN})
    @PostMapping("/{id}/stocktake")
    public String stocktake(@PathVariable Long id,
                            @RequestParam int actual, RedirectAttributes ra,
                            @CurrentUser User user) {
        try {
            int diff = retailProductService.stocktake(id, actual);
            operationLogService.log(user, "RETAIL", "STOCKTAKE_RETAIL",
                    "商品 #" + id + " 盤點為 " + actual + "（差額 " + (diff >= 0 ? "+" : "") + diff + "）", null);
            ra.addFlashAttribute("successMsg", "盤點完成，差額 " + (diff >= 0 ? "+" : "") + diff);
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("errorMsg", e.getMessage());
        }
        return "redirect:/admin/retail-products";
    }

    // ── CSV 批次匯入 ──────────────────
    @RequireRole({UserRole.ADMIN, UserRole.STAFF})
    @PostMapping("/import")
    public String importCsv(@RequestParam("file") MultipartFile file,
                            RedirectAttributes ra,
                            @CurrentUser User user) {
        try {
            var result = inventoryImportService.importRetail(file);
            operationLogService.log(user, "RETAIL", "IMPORT_RETAIL",
                    "零售商品匯入：成功 " + result.getSucceeded() + " / " + result.getTotalRows(), null);
            ra.addFlashAttribute("importResult", result);
        } catch (Exception e) {
            ra.addFlashAttribute("errorMsg", "匯入失敗：" + e.getMessage());
        }
        return "redirect:/admin/retail-products";
    }

    // 補貨／盤點修正：delta 正數＝入庫，負數＝扣減（例如報損）
    @RequireRole({UserRole.ADMIN, UserRole.STAFF})
    @PostMapping("/{id}/adjust-stock")
    public String adjustStock(@PathVariable Long id,
                              @RequestParam int delta,
                              RedirectAttributes ra,
                              @CurrentUser User user) {
        try {
            retailProductService.adjustStock(id, delta);
            operationLogService.log(user, "RETAIL", "ADJUST_RETAIL_STOCK",
                    "商品 #" + id + " 庫存調整 " + (delta >= 0 ? "+" : "") + delta, null);
            ra.addFlashAttribute("successMsg", "庫存已調整");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("errorMsg", e.getMessage());
        }
        return "redirect:/admin/retail-products";
    }

    // 一次儲存多項商品的庫存調整（productIds 與 deltas 一一對應）
    @RequireRole({UserRole.ADMIN, UserRole.STAFF})
    @PostMapping("/adjust-stock-batch")
    public String adjustStockBatch(@RequestParam List<Long> productIds,
                                   @RequestParam List<Integer> deltas,
                                   RedirectAttributes ra,
                                   @CurrentUser User user) {
        try {
            if (productIds.size() != deltas.size()) {
                throw new IllegalArgumentException("調整資料不完整，請重新整理頁面後再試一次");
            }
            Map<Long, Integer> changes = new LinkedHashMap<>();
            for (int i = 0; i < productIds.size(); i++) {
                if (deltas.get(i) != null && deltas.get(i) != 0) {
                    changes.merge(productIds.get(i), deltas.get(i), Integer::sum);
                }
            }
            retailProductService.adjustStockBatch(changes);
            changes.forEach((id, delta) -> operationLogService.log(user, "RETAIL", "ADJUST_RETAIL_STOCK",
                    "商品 #" + id + " 庫存調整 " + (delta >= 0 ? "+" : "") + delta + "（批次）", null));
            ra.addFlashAttribute("successMsg", "已調整 " + changes.size() + " 項商品的庫存");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("errorMsg", e.getMessage());
        }
        return "redirect:/admin/retail-products";
    }

    @RequireRole({UserRole.ADMIN, UserRole.STAFF})
    @PostMapping("/{id}/delete")
    public String delete(@PathVariable Long id, RedirectAttributes ra, @CurrentUser User user) {
        retailProductService.softDelete(id);
        operationLogService.log(user, "RETAIL", "DELETE_RETAIL_PRODUCT", "下架商品 #" + id, null);
        ra.addFlashAttribute("successMsg", "商品已下架");
        return "redirect:/admin/retail-products";
    }
}
