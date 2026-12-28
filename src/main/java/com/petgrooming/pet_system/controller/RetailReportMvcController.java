package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.petgrooming.pet_system.annotation.RequireRole;
import com.petgrooming.pet_system.dto.RetailReportFilterRequest;
import com.petgrooming.pet_system.enums.PaymentMethod;
import com.petgrooming.pet_system.enums.RetailSaleSource;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.OperationLogService;
import com.petgrooming.pet_system.service.RetailReportService;
import com.petgrooming.pet_system.service.RetailSalesService;
import com.petgrooming.pet_system.service.StoreProfileService;
import com.petgrooming.pet_system.service.UserService;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** 零售報表與銷售獎金：管理員看全部、補填銷售美容師、單件退貨、設定團體提撥比例；員工看自己的獎金。 */
@Controller
@RequiredArgsConstructor
public class RetailReportMvcController {

    private final RetailReportService retailReportService;
    private final RetailSalesService retailSalesService;
    private final UserService userService;
    private final OperationLogService operationLogService;
    private final StoreProfileService storeProfileService;

    @RequireRole(UserRole.ADMIN)
    @GetMapping("/admin/retail-report")
    public String report(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                         @RequestParam(required = false) Long productId,
                         @RequestParam(required = false) Long sellerId,
                         Model model, @CurrentUser User user) {
        LocalDate today = LocalDate.now();
        LocalDate start = from != null ? from : today.withDayOfMonth(1);
        LocalDate end = to != null ? to : today;
        model.addAttribute("user", user);
        model.addAttribute("report", retailReportService.report(start, end, productId, sellerId));
        model.addAttribute("productOptions", retailReportService.productOptions());
        model.addAttribute("sellerFilterOptions", sellerFilterOptions());
        List<Map<String, Object>> sellerOptions = userService.operatorOptions();
        model.addAttribute("sellerOptions", sellerOptions);
        model.addAttribute("activeSellerIds", sellerOptions.stream().map(o -> (Long) o.get("id")).collect(Collectors.toSet()));
        model.addAttribute("refundMethods", List.of(PaymentMethod.CASH, PaymentMethod.LINE_PAY,
                PaymentMethod.WIRE_TRANSFER, PaymentMethod.WALLET));
        model.addAttribute("today", today);
        return "admin/retail-report";
    }

    // 篩選用：停用的員工也列出來（查歷史），另加「未指定」
    private List<Map<String, Object>> sellerFilterOptions() {
        List<User> staff = new ArrayList<>(userService.getAllStaffEntities());
        staff.addAll(userService.getAllAdminEntities());
        List<Map<String, Object>> options = new ArrayList<>();
        options.add(Map.of("id", RetailReportService.UNASSIGNED, "name", "未指定"));
        if (storeProfileService.current().isStaffKpiEnabled()) {
            options.add(Map.of("id", RetailSalesService.NO_SELLER, "name", "無人推薦"));
        }
        staff.forEach(u -> options.add(Map.of("id", u.getId(),
                "name", (u.getName() == null || u.getName().isBlank() ? u.getUsername() : u.getName())
                        + (u.isActiveAccount() ? "" : "（已停用）"))));
        return options;
    }

    @RequireRole(UserRole.ADMIN)
    @PostMapping("/admin/retail-report/pool-rate")
    public String setPoolRate(@RequestParam int poolRatePercent, @ModelAttribute RetailReportFilterRequest filter,
                              RedirectAttributes ra, @CurrentUser User user) {
        try {
            retailSalesService.setPoolRatePercent(poolRatePercent, user.getUsername());
            operationLogService.log(user, "RETAIL", "SET_RETAIL_POOL_RATE", "團體獎金提撥比例 " + poolRatePercent + "%", null);
            ra.addFlashAttribute("successMsg", "團體獎金提撥比例已改為 " + poolRatePercent + "%，之後結帳的單照新比例計算");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("errorMsg", e.getMessage());
        }
        return redirectBack(filter, ra);
    }

    @RequireRole(UserRole.ADMIN)
    @PostMapping("/admin/retail-report/seller")
    public String assignSeller(@RequestParam RetailSaleSource source, @RequestParam Long orderId,
                               @RequestParam Long productId, @RequestParam(required = false) Long staffId,
                               @ModelAttribute RetailReportFilterRequest filter,
                               RedirectAttributes ra, @CurrentUser User user) {
        try {
            retailSalesService.assignSeller(source, orderId, productId, staffId);
            operationLogService.log(user, "RETAIL", "ASSIGN_RETAIL_SELLER",
                    label(source, orderId) + " 商品 #" + productId,
                    staffId == null ? "清除銷售美容師" : staffId == RetailSalesService.NO_SELLER
                            ? "銷售美容師：無人推薦" : "銷售美容師：員工 #" + staffId);
            ra.addFlashAttribute("successMsg", "已更新銷售美容師");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("errorMsg", e.getMessage());
        }
        return redirectBack(filter, ra);
    }

    @RequireRole(UserRole.ADMIN)
    @PostMapping("/admin/retail-report/return")
    public String returnItems(@RequestParam RetailSaleSource source, @RequestParam Long orderId,
                              @RequestParam Long productId, @RequestParam int quantity,
                              @RequestParam(required = false) PaymentMethod refundMethod,
                              @ModelAttribute RetailReportFilterRequest filter,
                              RedirectAttributes ra, @CurrentUser User user) {
        try {
            int refund = retailSalesService.returnItems(source, orderId, productId, quantity, refundMethod,
                    user.getUsername());
            operationLogService.log(user, "RETAIL", "RETURN_RETAIL_ITEM",
                    label(source, orderId) + " 商品 #" + productId + " 退貨 " + quantity + " 件",
                    "退款 $" + refund + "（" + refundMethod.getDisplayName() + "）");
            ra.addFlashAttribute("successMsg", refundMethod == PaymentMethod.WALLET
                    ? "已退貨 " + quantity + " 件，$" + refund + " 已退回儲值金"
                    : "已退貨 " + quantity + " 件，請以" + refundMethod.getDisplayName() + "退還顧客 $" + refund);
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("errorMsg", "退貨失敗：" + e.getMessage());
        }
        return redirectBack(filter, ra);
    }

    /** 員工看自己的零售銷售獎金。 */
    @RequireRole({UserRole.ADMIN, UserRole.STAFF})
    @GetMapping("/admin/performance/my-retail")
    public String mine(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       Model model, @CurrentUser User user) {
        LocalDate today = LocalDate.now();
        LocalDate start = from != null ? from : today.withDayOfMonth(1);
        LocalDate end = to != null ? to : today;
        model.addAttribute("user", user);
        model.addAttribute("report", retailReportService.mine(user, start, end));
        model.addAttribute("today", today);
        return "admin/performance-my-retail";
    }

    private static String label(RetailSaleSource source, Long orderId) {
        return (source == RetailSaleSource.APPOINTMENT ? "預約 #" : "現場單 #") + orderId;
    }

    private static String redirectBack(RetailReportFilterRequest filter, RedirectAttributes ra) {
        if (filter != null) {
            if (filter.fFrom() != null) {
                ra.addAttribute("from", filter.fFrom().toString());
            }
            if (filter.fTo() != null) {
                ra.addAttribute("to", filter.fTo().toString());
            }
            if (filter.fProduct() != null) {
                ra.addAttribute("productId", filter.fProduct());
            }
            if (filter.fSeller() != null) {
                ra.addAttribute("sellerId", filter.fSeller());
            }
        }
        return "redirect:/admin/retail-report";
    }
}
