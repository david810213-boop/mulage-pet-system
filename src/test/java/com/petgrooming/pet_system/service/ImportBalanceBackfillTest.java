package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.enums.WalletTransactionType;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.model.Wallet;
import com.petgrooming.pet_system.model.WalletTransaction;
import com.petgrooming.pet_system.repository.WalletRepository;
import com.petgrooming.pet_system.repository.WalletTransactionRepository;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.util.StreamUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ImportBalanceBackfillTest extends IntegrationTestBase {

    @Autowired private WalletRepository walletRepository;
    @Autowired private WalletTransactionRepository walletTransactionRepository;
    @Autowired private WalletService walletService;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private TestData testData;

    @Test
    void backfillAddsMissingImportAmountOnceAndKeepsBalances() throws Exception {
        User spent = testData.customer();
        User untouched = testData.customer();
        // 模擬舊版匯入：餘額直接寫進錢包、沒有異動紀錄
        walletRepository.save(Wallet.builder().user(spent).balance(19310).build());
        walletRepository.save(Wallet.builder().user(untouched).balance(5000).build());
        walletService.deduct(spent.getUsername(), 2936, null, "現場單 消費扣款");

        runBackfill();
        runBackfill();

        assertImport(spent, 19310, 16374);
        assertImport(untouched, 5000, 5000);
    }

    private void assertImport(User user, int imported, int balance) {
        Wallet wallet = walletRepository.findByUserId(user.getId()).orElseThrow();
        assertThat(wallet.getBalance()).isEqualTo(balance);
        List<WalletTransaction> txs = walletTransactionRepository.findByWalletIdOrderByCreatedAtDesc(wallet.getId());
        assertThat(txs).filteredOn(t -> t.getType() == WalletTransactionType.IMPORT)
                .singleElement()
                .satisfies(t -> assertThat(t.getAmount()).isEqualTo(imported));
        assertThat(txs.stream().mapToInt(WalletTransaction::getAmount).sum()).isEqualTo(balance);
    }

    private void runBackfill() throws Exception {
        String sql = StreamUtils.copyToString(new ClassPathResource(
                "db/migration/V25__backfill_import_wallet_transactions.sql").getInputStream(), StandardCharsets.UTF_8);
        String statement = sql.lines().filter(l -> !l.startsWith("--")).reduce("", (a, b) -> a + "\n" + b).trim();
        jdbcTemplate.update(statement.endsWith(";") ? statement.substring(0, statement.length() - 1) : statement);
    }
}
