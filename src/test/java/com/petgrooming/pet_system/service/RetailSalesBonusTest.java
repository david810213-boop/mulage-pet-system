package com.petgrooming.pet_system.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.petgrooming.pet_system.dto.FinancialPeriodReport;
import com.petgrooming.pet_system.dto.RetailReportView;
import com.petgrooming.pet_system.dto.WalkInOrderCreateRequest;
import com.petgrooming.pet_system.enums.PaymentMethod;
import com.petgrooming.pet_system.enums.RetailSaleSource;
import com.petgrooming.pet_system.model.RetailProduct;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.model.WalkInOrderItem;
import com.petgrooming.pet_system.repository.RetailProductRepository;
import com.petgrooming.pet_system.repository.WalkInOrderItemRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 零售銷售獎金：會員＋商品第一次買給銷售美容師毛利 20%，回購與散客依比例進團體獎金池；
 * 上線前的舊單不計獎金但算買過；退貨扣回。
 */
class RetailSalesBonusTest extends IntegrationTestBase {

    @Autowired private TestData testData;
    @Autowired private RetailProductRepository retailProductRepository;
    @Autowired private WalkInOrderRepository walkInOrderRepository;
    @Autowired private WalkInOrderItemRepository walkInOrderItemRepository;
    @Autowired private WalkInOrderService walkInOrderService;
    @Autowired private WalkInPaymentService walkInPaymentService;
    @Autowired private RetailSalesService retailSalesService;
    @Autowired private RetailReportService retailReportService;
    @Autowired private WalletService walletService;
    @Autowired private FinancialReportService financialReportService;

    private User staff;

    @BeforeEach
    void setUp() {
        staff = testData.staff();
        retailSalesService.setPoolRatePercent(10, "test");
    }

    @Test
    void firstPurchaseGivesPersonalBonusAndRepeatGoesToPool() {
        RetailProduct oil = product(1000, 600);
        RetailProduct bone = product(300, 100);
        User member = testData.customer();

        Long first = sell(member, oil, 3); // 首次買 3 件：整筆都算首次
        Long again = sell(member, oil, 1); // 回購
        Long other = sell(member, bone, 1); // 沒買過的商品＝首次

        RetailReportView report = report(oil);
        assertThat(line(report, first).firstPurchase()).isTrue();
        assertThat(line(report, first).profit()).isEqualTo(1200);
        assertThat(line(report, first).personalBonus()).isEqualTo(240);
        assertThat(line(report, first).poolBonus()).isZero();
        assertThat(line(report, first).sellerId()).isEqualTo(staff.getId());
        assertThat(line(report, again).firstPurchase()).isFalse();
        assertThat(line(report, again).personalBonus()).isZero();
        assertThat(line(report, again).poolBonus()).isEqualTo(40);
        assertThat(report.totals().revenue()).isEqualTo(4000);
        assertThat(report.totals().cost()).isEqualTo(2400);
        assertThat(report.totals().marginPercent()).isEqualTo(40.0);
        assertThat(report.totals().remainingProfit()).isEqualTo(1600 - 240 - 40);

        RetailReportView boneReport = report(bone);
        assertThat(line(boneReport, other).firstPurchase()).isTrue();
        assertThat(line(boneReport, other).personalBonus()).isEqualTo(40);

        // 改比例只影響之後結帳的單
        retailSalesService.setPoolRatePercent(50, "test");
        assertThat(line(report(oil), again).poolBonus()).isEqualTo(40);
        Long later = sell(member, oil, 1);
        assertThat(line(report(oil), later).poolBonus()).isEqualTo(200);

        // 成本事後調整也不影響已結帳的單
        oil.setUnitCost(900);
        retailProductRepository.save(oil);
        assertThat(line(report(oil), first).cost()).isEqualTo(1800);
    }

    @Test
    void guestPurchaseGoesToPool() {
        RetailProduct oil = product(500, 200);
        Long guest = sell(null, oil, 1);
        RetailReportView.Line l = line(report(oil), guest);
        assertThat(l.guest()).isTrue();
        assertThat(l.firstPurchase()).isFalse();
        assertThat(l.personalBonus()).isZero();
        assertThat(l.poolBonus()).isEqualTo(30);
    }

    @Test
    void ordersBeforeLaunchCountAsBoughtButHaveNoBonus() {
        RetailProduct oil = product(1000, 600);
        User member = testData.customer();
        Long old = sell(member, oil, 1);
        // 模擬功能上線前結帳的舊單：沒有記下成本與提撥比例
        List<WalkInOrderItem> items = walkInOrderItemRepository.findByOrderIdAndRetailProductId(old, oil.getId());
        items.forEach(i -> {
            i.setRetailUnitCost(null);
            i.setRetailPoolRate(null);
        });
        walkInOrderItemRepository.saveAll(items);
        Long now = sell(member, oil, 1);

        RetailReportView report = report(oil);
        assertThat(line(report, old).bonusTracked()).isFalse();
        assertThat(line(report, old).personalBonus()).isZero();
        assertThat(line(report, old).poolBonus()).isZero();
        assertThat(line(report, now).firstPurchase()).isFalse();
        assertThat(line(report, now).poolBonus()).isEqualTo(40);
    }

    @Test
    void negativeProfitHasNoBonus() {
        RetailProduct promo = product(100, 150);
        Long order = sell(testData.customer(), promo, 1);
        RetailReportView.Line l = line(report(promo), order);
        assertThat(l.profit()).isEqualTo(-50);
        assertThat(l.personalBonus()).isZero();
    }

    @Test
    void returnDeductsBonusRestocksAndRefunds() {
        RetailProduct oil = product(1000, 600);
        User member = testData.customer();
        walletService.adjustBalance(member.getUsername(), 5000, "測試");
        Long first = sell(member, oil, 2);
        Long again = sell(member, oil, 1);
        int stock = retailProductRepository.findById(oil.getId()).orElseThrow().getStockQuantity();

        int refund = retailSalesService.returnItems(RetailSaleSource.WALK_IN, first, oil.getId(), 1,
                PaymentMethod.WALLET, staff.getUsername());
        assertThat(refund).isEqualTo(1000);
        assertThat(walletService.getWallet(member.getUsername()).getBalance()).isEqualTo(6000);
        assertThat(retailProductRepository.findById(oil.getId()).orElseThrow().getStockQuantity()).isEqualTo(stock + 1);
        RetailReportView.Line l = line(report(oil), first);
        assertThat(l.quantity()).isEqualTo(1);
        assertThat(l.returnedQuantity()).isEqualTo(1);
        assertThat(l.personalBonus()).isEqualTo(80);

        // 第一張單全部退掉：會員等於沒買過，下一張變成首次
        retailSalesService.returnItems(RetailSaleSource.WALK_IN, first, oil.getId(), 1, PaymentMethod.CASH,
                staff.getUsername());
        RetailReportView report = report(oil);
        assertThat(line(report, first).quantity()).isZero();
        assertThat(line(report, first).personalBonus()).isZero();
        assertThat(line(report, again).firstPurchase()).isTrue();
        assertThat(line(report, again).personalBonus()).isEqualTo(80);

        assertThatThrownBy(() -> retailSalesService.returnItems(RetailSaleSource.WALK_IN, first, oil.getId(), 1,
                PaymentMethod.CASH, staff.getUsername())).hasMessageContaining("沒有可以退貨");

        // 財務報表在退貨當天記負數
        FinancialPeriodReport fin = financialReportService.getPeriodReport(
                FinancialReportService.resolvePeriod("custom", LocalDate.now(), LocalDate.now(), LocalDate.now()));
        assertThat(fin.getDetails()).anyMatch(d -> d.getCode().contains("現場單#" + first + " 零售退貨")
                && d.getAmount() < 0);
    }

    @Test
    void fullRefundAfterItemReturnDoesNotRestockOrRefundTwice() {
        RetailProduct oil = product(1000, 600);
        User member = testData.customer();
        walletService.adjustBalance(member.getUsername(), 5000, "測試");
        Long order = sell(member, oil, 2, PaymentMethod.WALLET);
        int balanceAfterSale = walletService.getWallet(member.getUsername()).getBalance();
        int stockAfterSale = retailProductRepository.findById(oil.getId()).orElseThrow().getStockQuantity();
        retailSalesService.returnItems(RetailSaleSource.WALK_IN, order, oil.getId(), 1, PaymentMethod.WALLET,
                staff.getUsername());

        walkInPaymentService.refund(order, staff.getUsername());
        assertThat(walletService.getWallet(member.getUsername()).getBalance()).isEqualTo(balanceAfterSale + 2000);
        assertThat(retailProductRepository.findById(oil.getId()).orElseThrow().getStockQuantity())
                .isEqualTo(stockAfterSale + 2);
    }

    @Test
    void sellerCanBeBackfilledAndStaffSeeOnlyTheirOwn() {
        RetailProduct oil = product(1000, 600);
        User member = testData.customer();
        Long order = sellWithoutSeller(member, oil, 1);
        assertThat(line(retailReportService.report(LocalDate.now(), LocalDate.now(), oil.getId(),
                RetailReportService.UNASSIGNED), order).sellerId()).isNull();

        retailSalesService.assignSeller(RetailSaleSource.WALK_IN, order, oil.getId(), staff.getId());
        RetailReportView mine = retailReportService.mine(staff, LocalDate.now(), LocalDate.now());
        assertThat(mine.lines()).anyMatch(l -> l.orderId().equals(order) && l.personalBonus() == 80);
        User other = testData.staff();
        assertThat(retailReportService.mine(other, LocalDate.now(), LocalDate.now()).lines())
                .noneMatch(l -> l.orderId().equals(order));
    }

    @Test
    void productNameShowsDescriptionToTellSameNamesApart() {
        RetailProduct blue = product(1000, 600);
        blue.setDescription("藍色");
        retailProductRepository.save(blue);
        Long order = sell(testData.customer(), blue, 1);

        assertThat(line(report(blue), order).productName()).isEqualTo(blue.getName() + "（藍色）");
        assertThat(report(blue).products()).singleElement()
                .satisfies(r -> assertThat(r.productName()).isEqualTo(blue.getName() + "（藍色）"));
        assertThat(retailReportService.productOptions())
                .anyMatch(o -> o.get("id").equals(blue.getId()) && o.get("name").equals(blue.getName() + "（藍色）"));
    }

    // ── 測試資料 ─────────────────────────────

    private RetailProduct product(int price, int cost) {
        return retailProductRepository.save(RetailProduct.builder()
                .name("獎金測試商品" + UUID.randomUUID().toString().substring(0, 8))
                .price(price).unitCost(cost).stockQuantity(100).build());
    }

    private Long sell(User member, RetailProduct product, int qty) {
        return sell(member, product, qty, PaymentMethod.CASH);
    }

    private Long sell(User member, RetailProduct product, int qty, PaymentMethod method) {
        Long id = create(member, product, qty);
        retailSalesService.assignSellers(RetailSaleSource.WALK_IN, id, List.of(product.getId()),
                List.of(String.valueOf(staff.getId())));
        walkInPaymentService.checkout(id, method, false, staff.getUsername());
        return id;
    }

    private Long sellWithoutSeller(User member, RetailProduct product, int qty) {
        Long id = create(member, product, qty);
        walkInPaymentService.checkout(id, PaymentMethod.CASH, false, staff.getUsername());
        return id;
    }

    private Long create(User member, RetailProduct product, int qty) {
        WalkInOrderCreateRequest.RetailItem line = new WalkInOrderCreateRequest.RetailItem();
        line.setRetailProductId(product.getId());
        line.setQuantity(qty);
        WalkInOrderCreateRequest req = new WalkInOrderCreateRequest();
        req.setMemberUsername(member == null ? null : member.getUsername());
        req.setPetName(member == null ? null : "測試毛孩");
        req.setItems(new ArrayList<>());
        req.setRetailItems(new ArrayList<>(List.of(line)));
        return walkInOrderService.create(req, staff.getUsername()).getId();
    }

    private RetailReportView report(RetailProduct product) {
        return retailReportService.report(LocalDate.now(), LocalDate.now(), product.getId(), null);
    }

    private static RetailReportView.Line line(RetailReportView report, Long orderId) {
        return report.lines().stream()
                .filter(l -> l.source() == RetailSaleSource.WALK_IN && l.orderId().equals(orderId))
                .findFirst().orElseThrow();
    }
}
