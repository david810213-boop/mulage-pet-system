package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.petgrooming.pet_system.annotation.RequireRole;
import com.petgrooming.pet_system.dto.FirstVisitReply;
import com.petgrooming.pet_system.dto.GroomingItemResponse;
import com.petgrooming.pet_system.dto.WalkInOrderCreateRequest;
import com.petgrooming.pet_system.dto.WalkInOrderResponse;
import com.petgrooming.pet_system.enums.BankAccountPurpose;
import com.petgrooming.pet_system.enums.PaymentMethod;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.enums.RetailSaleSource;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.CheckSummaryService;
import com.petgrooming.pet_system.service.FinalCheckDraftService;
import com.petgrooming.pet_system.service.ShampooFormulaPolicy;
import com.petgrooming.pet_system.service.ShampooFormulaService;
import com.petgrooming.pet_system.service.CheckoutPreviewService;
import com.petgrooming.pet_system.service.GroomingMenuFilter;
import com.petgrooming.pet_system.service.FirstVisitService;
import com.petgrooming.pet_system.service.NotificationSettingService;
import com.petgrooming.pet_system.service.OperationLogService;
import com.petgrooming.pet_system.service.StoreSettingsService;
import com.petgrooming.pet_system.service.PendingOperatorMatrixService;
import com.petgrooming.pet_system.service.RetailProductService;
import com.petgrooming.pet_system.service.RetailSalesService;
import com.petgrooming.pet_system.service.UserService;
import com.petgrooming.pet_system.service.WalkInOrderCheckService;
import com.petgrooming.pet_system.service.WalkInOrderService;
import com.petgrooming.pet_system.service.WalkInOrderOperatorService;
import com.petgrooming.pet_system.service.WalkInPaymentService;
import com.petgrooming.pet_system.service.interfaces.GroomingService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 現場開單店家後台頁面。
 * （對應的 REST API 在 WalkInOrderController，這裡是給店家在瀏覽器上直接操作用的表單頁面）
 */
@Controller
@RequestMapping("/admin/walk-in-orders")
@RequiredArgsConstructor
public class WalkInOrderMvcController {

    private final WalkInOrderService walkInOrderService;
    private final WalkInOrderCheckService walkInOrderCheckService;
    private final WalkInOrderOperatorService walkInOrderOperatorService;
    private final WalkInPaymentService walkInPaymentService;
    private final CheckSummaryService checkSummaryService;
    private final GroomingService groomingService;
    private final UserService userService;
    private final FirstVisitService firstVisitService;
    private final NotificationSettingService notificationSettingService;
    private final OperationLogService operationLogService;
    private final FinalCheckDraftService finalCheckDraftService;
    private final ShampooFormulaService shampooFormulaService;
    private final ShampooFormulaPolicy shampooFormulaPolicy;
    private final CheckoutPreviewService checkoutPreviewService; // 儲值金折扣預覽
    private final StoreSettingsService storeSettingsService;
    private final RetailProductService retailProductService;
    private final RetailSalesService retailSalesService; // 零售商品的銷售美容師
    private final PendingOperatorMatrixService pendingOperatorMatrixService; // 矩陣式待補經手人
    private final GroomingMenuFilter groomingMenuFilter;

    // ── GET /admin/walk-in-orders ───────────────────────────────────────────
    // 開單表單 + 交易紀錄列表 + 待補經手人清單
    @RequireRole({UserRole.ADMIN, UserRole.STAFF})
    @GetMapping
    public String page(@RequestParam(required = false)
                       @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
                       @RequestParam(required = false)
                       @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo,
                       @RequestParam(required = false) String pay,
                       @RequestParam(required = false) String q,
                       @RequestParam(required = false) String range,
                       Model model, @CurrentUser User loginUser) {
        model.addAttribute("user", loginUser);
        model.addAttribute("groomingItems", groomingService.getAllItems()); // 含不可線上預約的調理項目
        // 開單當下可加購商品——這裡要塞進 JS 變數（Thymeleaf inline javascript 用 Jackson 序列化），
        // 不能直接丟整個 RetailProduct entity，裡面的 createdAt（LocalDateTime）Jackson 預設不認得，
        // 會直接讓整頁渲染中斷（跟 staffList 同樣的處理方式，只留 JS 真正需要的欄位）。
        model.addAttribute("retailProducts", retailProductService.listActive().stream()
                .map(p -> Map.of(
                        "id", p.getId(),
                        "name", p.getName(),
                        "price", p.getPrice(),
                        "stockQuantity", p.getStockQuantity(),
                        "barcode", p.getBarcode() == null ? "" : p.getBarcode()))
                .toList());
        // 經手人改綁員工帳號，前端下拉選單資料來源（STAFF + ADMIN，店主可能也會親自美容）
        // ⚠️ 絕不能把 User entity 整包丟進頁面（含密碼雜湊），只給 id + 姓名
        model.addAttribute("staffList", userService.operatorOptions());
        // 交易紀錄預設只看近 30 天，歷史資料越來越多時頁面才不會越開越慢；按「全部」帶 range=all
        LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Taipei"));
        if (dateFrom == null && dateTo == null && !"all".equals(range)) {
            dateFrom = today.minusDays(29);
            dateTo = today;
        }
        var orders = walkInOrderService.search(dateFrom, dateTo, pay, q);
        model.addAttribute("orders", orders);
        // 交易紀錄篩選條件，畫面上的快捷按鈕與欄位回填用
        model.addAttribute("today", today);
        model.addAttribute("dateFrom", dateFrom);
        model.addAttribute("dateTo", dateTo);
        model.addAttribute("pay", pay);
        model.addAttribute("q", q);
        model.addAttribute("checkDraftIds", finalCheckDraftService.walkInIdsWithDraft(orders.stream()
                .filter(o -> o.isServiceEndedDone() && !o.isFinalCheckDone())
                .map(WalkInOrderResponse::getId).toList()));
        // 待補經手人：矩陣式表單（一隻寵物一列）
        model.addAttribute("walkInMatrixRows", pendingOperatorMatrixService.buildWalkInMatrix());
        model.addAttribute("appointmentMatrixRows", pendingOperatorMatrixService.buildAppointmentMatrix());
        model.addAttribute("matrixColumns", PendingOperatorMatrixService.COLUMNS);
        model.addAttribute("pointsReport", walkInOrderOperatorService.operatorPointsReport());
        return "admin/walk-in-orders";
    }

    // ── POST /admin/walk-in-orders/create ───────────────────────────────────
    // 現場開單（表單版：itemCodes[] + operatorStaffIds[] 兩個平行陣列）
    @RequireRole({UserRole.ADMIN, UserRole.STAFF})
    @PostMapping("/create")
    public String create(@RequestParam(required = false) String memberUsername,
                         @RequestParam(required = false) String petName,
                         @RequestParam(required = false) String note,
                         @RequestParam(required = false) List<String> itemCodes,
                         @RequestParam(required = false) List<String> operatorStaffIds,
                         @RequestParam(required = false) List<String> operatorStaffIds2,
                         @RequestParam(required = false) List<String> retailProductIds,
                         @RequestParam(required = false) List<String> retailQuantities, RedirectAttributes ra,
                         @CurrentUser User user) {
        try {
            WalkInOrderCreateRequest req = new WalkInOrderCreateRequest();
            req.setMemberUsername(memberUsername != null && !memberUsername.isBlank() ? memberUsername : null);
            req.setPetName(petName);
            req.setNote(note);

            req.setItems(WalkInOrderForm.serviceItems(itemCodes, operatorStaffIds, operatorStaffIds2));
            req.setRetailItems(retailItems(retailProductIds, retailQuantities));

            var result = walkInOrderService.create(req, user.getUsername());
            operationLogService.log(user, "WALKIN", "CREATE", "現場單 #" + result.getId(),
                    "$" + result.getTotalAmount() + (petName != null && !petName.isBlank() ? "（" + petName + "）" : ""));
            ra.addFlashAttribute("successMsg",
                    "開單成功！單號 #" + result.getId() + "，總額 $" + result.getTotalAmount());
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("errorMsg", "開單失敗：" + e.getMessage());
        }
        return "redirect:/admin/walk-in-orders";
    }

    // ── POST /admin/walk-in-orders/items/{itemId}/operator ─────────────────
    // 補填經手人（綁定員工帳號）
    @RequireRole({UserRole.ADMIN, UserRole.STAFF})
    @PostMapping("/items/{itemId}/operator")
    public String fillOperator(@PathVariable Long itemId,
                               @RequestParam Long staffId,
                               RedirectAttributes ra,
                               @CurrentUser User user) {
        try {
            walkInOrderOperatorService.fillOperator(itemId, staffId);
            operationLogService.log(user, "WALKIN", "FILL_OPERATOR",
                    "項目 #" + itemId, "指定經手人 #" + staffId);
            ra.addFlashAttribute("successMsg", "已補填經手人");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("errorMsg", "補填失敗：" + e.getMessage());
        }
        return "redirect:/admin/walk-in-orders";
    }

    // ── POST /admin/walk-in-orders/items/operator/batch ──────────────────
    // 批次補填經手人，逐一勾選/選擇後，一次性儲存全部，不用每列各按一次
    @RequireRole({UserRole.ADMIN, UserRole.STAFF})
    @PostMapping("/items/operator/batch")
    public String fillOperatorBatch(@RequestParam("itemIds") List<Long> itemIds,
                                    @RequestParam("staffIds") List<String> staffIds,
                                    @RequestParam(value = "staffIds2", required = false) List<String> staffIds2, RedirectAttributes ra,
                                    @CurrentUser User user) {
        int filled = 0;
        for (int i = 0; i < itemIds.size(); i++) {
            String staffIdStr = i < staffIds.size() ? staffIds.get(i) : null;
            if (staffIdStr == null || staffIdStr.isBlank()) continue; // 這列沒選就跳過，維持待補狀態
            try {
                Long staffId = Long.valueOf(staffIdStr);
                String s2 = staffIds2 != null && i < staffIds2.size() ? staffIds2.get(i) : null;
                walkInOrderOperatorService.fillOperator(itemIds.get(i), staffId,
                        s2 != null && !s2.isBlank() ? Long.valueOf(s2) : null);
                operationLogService.log(user, "WALKIN", "FILL_OPERATOR",
                        "項目 #" + itemIds.get(i), "指定經手人 #" + staffId);
                filled++;
            } catch (Exception e) {
                ra.addFlashAttribute("errorMsg", "項目 #" + itemIds.get(i) + " 補填失敗：" + e.getMessage());
            }
        }
        if (filled > 0) {
            ra.addFlashAttribute("successMsg", "已一次性補填 " + filled + " 筆經手人");
        }
        return "redirect:/admin/walk-in-orders";
    }

    /**
     * 開單當下也能直接加零售商品，支援純零售訂單（沒有任何美容服務項目）。
     * 商品空白的列跳過，數量空白視為 1。
     */
    private static List<WalkInOrderCreateRequest.RetailItem> retailItems(List<String> retailProductIds,
                                                                         List<String> retailQuantities) {
        List<WalkInOrderCreateRequest.RetailItem> retailItems = new ArrayList<>();
        if (retailProductIds == null) return retailItems;
        for (int i = 0; i < retailProductIds.size(); i++) {
            String idStr = retailProductIds.get(i);
            if (idStr == null || idStr.isBlank()) continue;
            String qtyStr = retailQuantities != null && i < retailQuantities.size() ? retailQuantities.get(i) : "1";
            WalkInOrderCreateRequest.RetailItem retailItem = new WalkInOrderCreateRequest.RetailItem();
            retailItem.setRetailProductId(Long.valueOf(idStr));
            retailItem.setQuantity(qtyStr == null || qtyStr.isBlank() ? 1 : Integer.parseInt(qtyStr));
            retailItems.add(retailItem);
        }
        return retailItems;
    }

    // ── GET /admin/walk-in-orders/{id}/checkout ──────────────────────────
    // 現場開單專屬結帳頁（跟預約結帳同樣風格），
    // 結帳前先看到逐項目折扣預覽（回洗優惠／會員折扣，兩者擇一）。
    @RequireRole({UserRole.ADMIN, UserRole.STAFF})
    @GetMapping("/{id}/checkout")
    public String checkoutForm(@PathVariable Long id, Model model, @CurrentUser User loginUser) {
        model.addAttribute("user", loginUser);
        try {
            var order = walkInOrderService.getById(id);
            model.addAttribute("order", order);
            model.addAttribute("retailProducts", retailProductService.listActive()); // 加購商品清單
            model.addAttribute("retailSellerRows", retailSalesService.sellerChoices(RetailSaleSource.WALK_IN, id));
            model.addAttribute("sellerOptions", userService.operatorOptions());
            model.addAttribute("shampooFormula", shampooFormulaService.getForWalkIn(id));
            shampooFormulaService.lastForWalkIn(id).ifPresent(v -> model.addAttribute("lastShampoo", v));
            // 僅限既有客戶／適用物種，這隻寵物不符合資格的項目直接從選單濾掉
            boolean isExisting = walkInOrderService.isExistingCustomerPet(id);
            String petType = walkInOrderService.getPetTypeForOrder(id);
            var pet = walkInOrderService.getPetForOrder(id);
            model.addAttribute("pet", pet);
            // 自訂金額加購用的積分分類下拉選單
            model.addAttribute("performanceCategories", PerformanceCategory.values());
            // 先抓一份完整、沒被篩過的服務項目清單，「新增服務項目」選單的篩選跟「消費明細補上體重級距標記」
            // 都從這份清單衍生，不要各自分開查——兩邊查到不同的清單時，這張單已選的項目會反查不到自己的體重級距。
            var allGroomingItems = groomingService.getAllItems();
            Map<Long, String> tierByItemId = allGroomingItems.stream()
                    .filter(i -> i.getDogWeightTier() != null && !i.isTierAddon())
                    .collect(Collectors.toMap(
                            GroomingItemResponse::getId,
                            GroomingItemResponse::getDogWeightTier));
            // 幫這張單消費明細裡的每一項目，直接標上自己的體重級距（如果有的話），
            // 前端「鎖定為固定套餐」按鈕靠這個欄位判斷，不用再跟下拉選單那份清單比對。
            if (order.getItems() != null) {
                order.getItems().forEach(item -> {
                    if (item.getGroomingItemId() != null) {
                        item.setDogWeightTier(tierByItemId.get(item.getGroomingItemId()));
                    }
                });
            }

            // 「新增服務項目」選單依這隻寵物的體型篩選（規則見 GroomingMenuFilter）；非會員、沒有寵物資料時只依物種篩選
            model.addAttribute("groomingItems", pet != null
                    ? groomingMenuFilter.filterForPetShape(allGroomingItems, isExisting, petType, pet)
                    : groomingMenuFilter.filterForOptionalPetType(allGroomingItems, isExisting, petType));
            model.addAttribute("weightMissing", groomingMenuFilter.needsWeight(petType, pet));
            model.addAttribute("bankAccountInfo",
                    storeSettingsService.getBankAccountInfo(BankAccountPurpose.CHECKOUT));
            // 跟預約結帳一致，不提供「信用卡」選項；匯款有待對帳流程，保留在選單
            model.addAttribute("paymentMethods", CheckoutPageSupport.CHECKOUT_PAYMENT_METHODS);

            CheckoutPageSupport.addCollectAmounts(model, walkInPaymentService.previewStandard(id),
                    walkInPaymentService.previewWallet(id).orElse(null), 0);
            if (order.getMemberUsername() != null) {
                CheckoutPageSupport.addWalletPreview(model, checkoutPreviewService.forWalkIn(
                        order.getMemberUsername(), id));
            }
        } catch (IllegalArgumentException e) {
            model.addAttribute("errorMsg", e.getMessage());
        }
        return "admin/walk-in-order-checkout";
    }

    // ── POST /admin/walk-in-orders/{id}/add-retail-item ─────────────────
    // 結帳頁直接加購零售商品
    // 新增 from 參數，讓核對頁提交後也能導回核對頁，不會固定跳回結帳頁
    @RequireRole({UserRole.ADMIN, UserRole.STAFF})
    @PostMapping("/{id}/add-retail-item")
    public String addRetailItem(@PathVariable Long id,
                                @RequestParam Long retailProductId,
                                @RequestParam(defaultValue = "1") int quantity,
                                @RequestParam(defaultValue = "checkout") String from,
                                RedirectAttributes ra,
                                @CurrentUser User user) {
        try {
            walkInOrderService.addRetailItem(id, retailProductId, quantity, user.getUsername());
            ra.addFlashAttribute("successMsg", "已加購商品");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("errorMsg", "加購失敗：" + e.getMessage());
        }
        return "redirect:/admin/walk-in-orders/" + id + "/" + from;
    }

    // ── POST /admin/walk-in-orders/{id}/add-grooming-item ────────────────
    // 編輯訂單——結帳前補一筆漏開/開錯的美容服務項目
    // customPrice 選填，店員手動輸入自訂價格用
    // （例如剪毛這種價格浮動的項目），空白就照項目設定的固定價格。
    @RequireRole({UserRole.ADMIN, UserRole.STAFF})
    @PostMapping("/{id}/add-grooming-item")
    public String addGroomingItem(@PathVariable Long id,
                                  @RequestParam Long groomingItemId,
                                  @RequestParam(required = false) Integer customPrice,
                                  @RequestParam(required = false) Long operatorStaffId, // 空白＝稍後補填
                                  @RequestParam(required = false) Long operatorStaffId2,
                                  @RequestParam(defaultValue = "checkout") String from,
                                  RedirectAttributes ra,
                                  @CurrentUser User user) {
        try {
            walkInOrderService.addGroomingItem(id, groomingItemId, customPrice, operatorStaffId, operatorStaffId2, user.getUsername());
            ra.addFlashAttribute("successMsg", "已新增項目");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("errorMsg", "新增失敗：" + e.getMessage());
        }
        return "redirect:/admin/walk-in-orders/" + id + "/" + from;
    }

    // ── POST /admin/walk-in-orders/{id}/add-custom-item ──────────────────
    // 自訂金額加購——處理「高階定制調理」開放式報價
    // 跟各種浮動加價，不綁定任何現有服務項目，店員直接輸入項目名稱+金額。
    @RequireRole({UserRole.ADMIN, UserRole.STAFF})
    @PostMapping("/{id}/add-custom-item")
    public String addCustomItem(@PathVariable Long id,
                                @RequestParam String itemName,
                                @RequestParam int price,
                                @RequestParam(required = false) PerformanceCategory category,
                                @RequestParam(required = false) Long operatorStaffId,
                                @RequestParam(required = false) Long operatorStaffId2,
                                @RequestParam(defaultValue = "checkout") String from,
                                RedirectAttributes ra,
                                @CurrentUser User user) {
        try {
            walkInOrderService.addCustomItem(id, itemName, price, category, operatorStaffId, operatorStaffId2, user.getUsername());
            ra.addFlashAttribute("successMsg", "已新增自訂項目「" + itemName + "」");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("errorMsg", "新增失敗：" + e.getMessage());
        }
        return "redirect:/admin/walk-in-orders/" + id + "/" + from;
    }

    // ── POST /admin/walk-in-orders/{id}/remove-item ──────────────────────
    // 結帳前任何項目都能移除（零售商品、服務項目、自訂項目）。
    @RequireRole({UserRole.ADMIN, UserRole.STAFF})
    @PostMapping("/{id}/remove-item")
    public String removeItem(@PathVariable Long id,
                             @RequestParam Long itemId,
                             @RequestParam(defaultValue = "checkout") String from,
                             RedirectAttributes ra,
                             @CurrentUser User user) {
        try {
            walkInOrderService.removeItem(id, itemId, user.getUsername());
            ra.addFlashAttribute("successMsg", "已移除項目");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("errorMsg", "移除失敗：" + e.getMessage());
        }
        return "redirect:/admin/walk-in-orders/" + id + "/" + from;
    }

    /** 區間價與現場評估的項目，結帳前由店員填上實際金額。 */
    @RequireRole({UserRole.ADMIN, UserRole.STAFF})
    @PostMapping("/{id}/adjust-price")
    public String adjustPrice(@PathVariable Long id, @RequestParam Long itemId, @RequestParam int price,
                              @RequestParam(defaultValue = "checkout") String from,
                              RedirectAttributes ra, @CurrentUser User user) {
        try {
            String change = walkInOrderService.adjustPrice(id, itemId, price);
            operationLogService.log(user, "WALKIN", "ADJUST_PRICE", "現場單 #" + id, change);
            ra.addFlashAttribute("successMsg", "已更新金額");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("errorMsg", e.getMessage());
        }
        return "redirect:/admin/walk-in-orders/" + id + "/" + ("final-check".equals(from) ? from : "checkout");
    }

    // ── POST /admin/walk-in-orders/{id}/checkout ────────────────────────────
    // 現場單串接結帳
    @RequireRole({UserRole.ADMIN, UserRole.STAFF})
    @PostMapping("/{id}/checkout")
    public String checkout(@PathVariable Long id,
                           @RequestParam PaymentMethod paymentMethod,
                           @RequestParam(defaultValue = "false") boolean useWalletBalance,
                           @RequestParam(required = false) List<Long> sellerProductIds,
                           @RequestParam(required = false) List<String> sellerStaffIds,
                           @RequestParam(required = false) String shampooFormula,
                           RedirectAttributes ra,
                           @CurrentUser User user) {
        try {
            retailSalesService.assignSellersAtCheckout(RetailSaleSource.WALK_IN, id, sellerProductIds, sellerStaffIds);
            if (shampooFormulaService.saveAtCheckoutForWalkIn(id, shampooFormula)) {
                operationLogService.log(user, "WALKIN", "SHAMPOO_FORMULA", "現場單 #" + id, shampooFormula.trim());
            }
            var result = walkInPaymentService.checkout(id, paymentMethod, useWalletBalance, user.getUsername());
            operationLogService.log(user, "WALKIN", "CHECKOUT", "現場單 #" + result.getId(),
                    result.getPaymentMethodLabel());
            ra.addFlashAttribute("successMsg",
                    "結帳完成！單號 #" + result.getId() + "，付款方式：" + result.getPaymentMethodLabel());

            CheckoutPageSupport.addWeightUpdateReminder(ra, walkInOrderService.getPetForOrder(id));

            return "redirect:/admin/walk-in-orders";
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("errorMsg", "結帳失敗：" + e.getMessage());
            return "redirect:/admin/walk-in-orders/" + id + "/checkout";
        }
    }

    // ── POST /admin/walk-in-orders/{id}/confirm-wire-transfer ────────────
    // 店員核對匯款到帳後點擊，現場單才正式轉為已完成
    @RequireRole({UserRole.ADMIN, UserRole.STAFF})
    @PostMapping("/{id}/confirm-wire-transfer")
    public String confirmWireTransfer(@PathVariable Long id, RedirectAttributes ra, @CurrentUser User user) {
        try {
            walkInPaymentService.confirmWireTransferPayment(id, user.getUsername());
            operationLogService.log(user, "WALKIN", "CONFIRM_WIRE_TRANSFER", "現場單 #" + id, null);
            ra.addFlashAttribute("successMsg", "已確認收款，現場單 #" + id + " 已完成");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("errorMsg", "確認收款失敗：" + e.getMessage());
        }
        return "redirect:/admin/walk-in-orders";
    }

    // ── GET /admin/walk-in-orders/{id}/final-check ──────────────────────
    @RequireRole({UserRole.ADMIN, UserRole.STAFF})
    @GetMapping("/{id}/final-check")
    public String finalCheckForm(@PathVariable Long id, Model model, @CurrentUser User loginUser) {
        model.addAttribute("user", loginUser);
        // 僅限既有客戶／適用物種，這隻寵物不符合資格的項目直接從選單濾掉
        boolean isExisting = walkInOrderService.isExistingCustomerPet(id);
        String petType = walkInOrderService.getPetTypeForOrder(id);
        model.addAttribute("groomingItems", groomingService.getAllItems().stream()
                .filter(i -> isExisting || !i.isRequiresExistingCustomer())
                .filter(i -> i.getApplicablePetType() == null || petType == null || i.getApplicablePetType().equalsIgnoreCase(petType))
                .toList()); // 核對頁也能直接編輯訂單項目
        model.addAttribute("retailProducts", retailProductService.listActive());
        // 自訂金額加購用的積分分類下拉選單
        model.addAttribute("performanceCategories", PerformanceCategory.values());
        try {
            var orderForCheck = walkInOrderService.getById(id);
            model.addAttribute("order", orderForCheck);
            checkSummaryService.forWalkIn(id).ifPresent(v -> model.addAttribute("checkSummary", v));
            model.addAttribute("shampooFormula", shampooFormulaService.getForWalkIn(id));
            model.addAttribute("shampooHistory", shampooFormulaService.recentForWalkIn(id, 3));
            model.addAttribute("formulaRequired", shampooFormulaPolicy.requiredForWalkIn(id));
            // 非會員單沒有毛孩檔案，不開放核對照片
            model.addAttribute("photoEnabled", orderForCheck.getMemberUsername() != null
                    && !orderForCheck.getMemberUsername().isBlank());
        } catch (IllegalArgumentException e) {
            model.addAttribute("errorMsg", e.getMessage());
        }
        model.addAttribute("staffList", userService.operatorOptions()); // 核對加項目可選經手人
        var draft = finalCheckDraftService.findForWalkIn(id);
        firstVisitService.questionForWalkIn(id)
                .ifPresent(q -> model.addAttribute("firstVisitQuestion", q.withSaved(draft.orElse(null))));
        draft.ifPresent(d -> {
            model.addAttribute("draftNote", d.note());
            model.addAttribute("draftShampoo", d.shampooFormula());
            model.addAttribute("draftPhotoUrls", d.photoUrls());
            model.addAttribute("draftPhotoIds", d.photoPublicIds());
            model.addAttribute("draftSavedLabel", d.savedLabel());
        });
        return "admin/walk-in-order-final-check";
    }

    // ── POST /admin/walk-in-orders/{id}/final-check/draft：先保存核對單 ──
    @RequireRole({UserRole.ADMIN, UserRole.STAFF})
    @PostMapping("/{id}/final-check/draft")
    public String finalCheckDraft(@PathVariable Long id,
                                  @RequestParam(required = false) String note,
                                  @RequestParam(required = false) String shampooFormula,
                                  @RequestParam(required = false) List<String> photoUrls,
                                  @RequestParam(required = false) List<String> photoPublicIds,
                                  @ModelAttribute FirstVisitReply firstVisitReply,
                                  RedirectAttributes ra, @CurrentUser User user) {
        try {
            finalCheckDraftService.saveForWalkIn(id, note, shampooFormula, photoUrls, photoPublicIds,
                    firstVisitReply, user.getUsername());
            operationLogService.log(user, "WALKIN", "FINAL_CHECK_DRAFT", "現場單 #" + id, note);
            ra.addFlashAttribute("successMsg", "核對單已保存，家長來接時打開核對頁簽名即可結帳");
            return "redirect:/admin/walk-in-orders";
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("errorMsg", "保存失敗：" + e.getMessage());
            return "redirect:/admin/walk-in-orders/" + id + "/final-check";
        }
    }

    // ── POST /admin/walk-in-orders/{id}/end-service ─────────────────────
    @RequireRole({UserRole.ADMIN, UserRole.STAFF})
    @PostMapping("/{id}/end-service")
    public String endService(@PathVariable Long id, RedirectAttributes ra, @CurrentUser User user) {
        try {
            walkInOrderCheckService.endService(id, user.getUsername());
            operationLogService.log(user, "WALKIN", "END_SERVICE", "現場單 #" + id, null);
            ra.addFlashAttribute("successMsg", notificationSettingService.endServiceDoneText());
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("errorMsg", "操作失敗：" + e.getMessage());
        }
        return "redirect:/admin/walk-in-orders";
    }

    // ── POST /admin/walk-in-orders/{id}/final-check ─────────────────────
    @RequireRole({UserRole.ADMIN, UserRole.STAFF})
    @PostMapping("/{id}/final-check")
    public String finalCheck(@PathVariable Long id,
                             @RequestParam String note,
                             @RequestParam(required = false) String shampooFormula,
                             @RequestParam(name = "signatureData") String signatureData,
                             @RequestParam(required = false) List<String> photoUrls,
                             @RequestParam(required = false) List<String> photoPublicIds,
                             @ModelAttribute FirstVisitReply firstVisitReply, RedirectAttributes ra,
                             @CurrentUser User user) {
        try {
            shampooFormulaService.keepAtFinalCheckForWalkIn(id, shampooFormula);
            walkInOrderCheckService.finalCheck(id, note, signatureData, user.getUsername(), photoUrls, photoPublicIds,
                    firstVisitReply);
            operationLogService.log(user, "WALKIN", "FINAL_CHECK", "現場單 #" + id, note);
            ra.addFlashAttribute("successMsg", "核對完成，已可進行結帳");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("errorMsg", "核對失敗：" + e.getMessage());
        }
        return "redirect:/admin/walk-in-orders";
    }

    // ── POST /admin/walk-in-orders/{id}/refund ───────────────────────────
    @RequireRole({UserRole.ADMIN, UserRole.STAFF})
    @PostMapping("/{id}/refund")
    public String refund(@PathVariable Long id, RedirectAttributes ra, @CurrentUser User user) {
        try {
            walkInPaymentService.refund(id, user.getUsername());
            operationLogService.log(user, "WALKIN", "REFUND", "現場單 #" + id, null);
            ra.addFlashAttribute("successMsg", "已退款並刪除此筆現場單，請重新開單");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("errorMsg", "退款失敗：" + e.getMessage());
        }
        return "redirect:/admin/walk-in-orders";
    }

    // ── POST /admin/walk-in-orders/{id}/cancel：還沒結帳的單直接取消刪除 ──
    @RequireRole({UserRole.ADMIN, UserRole.STAFF})
    @PostMapping("/{id}/cancel")
    public String cancel(@PathVariable Long id, RedirectAttributes ra, @CurrentUser User user) {
        try {
            walkInPaymentService.cancel(id, user.getUsername());
            operationLogService.log(user, "WALKIN", "CANCEL_WALKIN", "現場單 #" + id, null);
            ra.addFlashAttribute("successMsg", "已取消並刪除現場單 #" + id);
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("errorMsg", "取消失敗：" + e.getMessage());
        }
        return "redirect:/admin/walk-in-orders";
    }
}
