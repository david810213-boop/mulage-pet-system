package com.petgrooming.pet_system.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.petgrooming.pet_system.dto.DepositRequest;
import com.petgrooming.pet_system.dto.WalkInOrderCreateRequest;
import com.petgrooming.pet_system.enums.PaymentMethod;
import com.petgrooming.pet_system.exception.PaymentException;
import com.petgrooming.pet_system.model.RetailProduct;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 現場單取消（還沒結帳）與退款（已結帳）：單刪除，結帳時扣掉的零售庫存補回。
 */
class WalkInCancelTest extends IntegrationTestBase {

    @Autowired private WalkInOrderService walkInOrderService;
    @Autowired private WalkInPaymentService walkInPaymentService;
    @Autowired private RetailProductService retailProductService;
    @Autowired private WalkInOrderRepository walkInOrderRepository;
    @Autowired private TestData testData;
    @Autowired private WalletService walletService;

    @Test
    void unpaidRetailOnlyOrderCanBeCancelledWithoutTouchingStock() {
        RetailProduct product = product();
        Long id = retailOnlyOrder(product, 2);

        walkInPaymentService.cancel(id, staff());

        assertThat(walkInOrderRepository.findById(id)).isEmpty();
        assertThat(stock(product)).isEqualTo(10);
    }

    @Test
    void wirePendingOrderCancelRestoresStock() {
        RetailProduct product = product();
        Long id = retailOnlyOrder(product, 2);
        walkInPaymentService.checkout(id, PaymentMethod.WIRE_TRANSFER, staff());
        assertThat(stock(product)).isEqualTo(8);

        walkInPaymentService.cancel(id, staff());

        assertThat(walkInOrderRepository.findById(id)).isEmpty();
        assertThat(stock(product)).isEqualTo(10);
    }

    @Test
    void paidOrderMustUseRefundWhichRestoresStock() {
        RetailProduct product = product();
        Long id = retailOnlyOrder(product, 3);
        walkInPaymentService.checkout(id, PaymentMethod.CASH, staff());
        assertThat(stock(product)).isEqualTo(7);

        assertThatThrownBy(() -> walkInPaymentService.cancel(id, staff()))
                .isInstanceOf(PaymentException.class).hasMessageContaining("請改用退款");

        walkInPaymentService.refund(id, staff());
        assertThat(walkInOrderRepository.findById(id)).isEmpty();
        assertThat(stock(product)).isEqualTo(10);
    }

    @Test
    void walletPlusCashUsesUpBalanceAndRefundReturnsIt() {
        String member = testData.customer().getUsername();
        DepositRequest deposit = new DepositRequest();
        deposit.setAmount(15000);
        walletService.deposit(member, deposit);
        walletService.deduct(member, 14900, null, "測試消費");
        RetailProduct product = product();
        Long id = retailOnlyOrder(product, 3, member);

        walkInPaymentService.checkout(id, PaymentMethod.CASH, true, staff());

        var order = walkInOrderRepository.findById(id).orElseThrow();
        assertThat(order.getWalletPortion()).isEqualTo(100);
        assertThat(order.paymentLabel()).isEqualTo("儲值金 $100＋現金");
        assertThat(walletService.getWallet(member).getBalance()).isZero();

        walkInPaymentService.refund(id, staff());
        assertThat(walletService.getWallet(member).getBalance()).isEqualTo(100);
    }

    private Long retailOnlyOrder(RetailProduct product, int qty) {
        return retailOnlyOrder(product, qty, null);
    }

    private Long retailOnlyOrder(RetailProduct product, int qty, String member) {
        WalkInOrderCreateRequest req = new WalkInOrderCreateRequest();
        req.setMemberUsername(member);
        req.setPetName("零售客");
        req.setItems(new ArrayList<>());
        WalkInOrderCreateRequest.RetailItem line = new WalkInOrderCreateRequest.RetailItem();
        line.setRetailProductId(product.getId());
        line.setQuantity(qty);
        req.setRetailItems(new ArrayList<>(List.of(line)));
        return walkInOrderService.create(req, staff()).getId();
    }

    private RetailProduct product() {
        return retailProductService.create("取消測試商品-" + UUID.randomUUID().toString().substring(0, 6), 100, 10, null, 50);
    }

    private int stock(RetailProduct product) {
        return retailProductService.getById(product.getId()).getStockQuantity();
    }

    private String staff() {
        return testData.staff().getUsername();
    }
}
