-- V25：補登匯入儲值餘額的異動紀錄（2026-12-02）
--
-- 批次匯入儲值餘額之前只把金額加進錢包、沒有寫異動，事後查不到匯入了多少。
-- 每個錢包的「目前餘額 − 所有異動加總」就是當初沒留紀錄的匯入金額，補一筆「匯入餘額」，
-- 時間放在該錢包第一筆異動之前（沒有異動就用錢包最後更新時間）。不改變任何人的餘額。
-- 只補差額不為 0 的錢包，重跑也不會重複（補完後差額就是 0）。

INSERT INTO wallet_transactions (wallet_id, type, amount, balance_after, note, appointment_id, created_at)
SELECT w.id,
       'IMPORT',
       w.balance - COALESCE(t.total, 0),
       w.balance - COALESCE(t.total, 0),
       '匯入儲值餘額（系統補登，依目前餘額回推）',
       NULL,
       COALESCE(t.first_at - INTERVAL 1 SECOND, w.updated_at, NOW())
FROM wallets w
LEFT JOIN (SELECT wallet_id, SUM(amount) AS total, MIN(created_at) AS first_at
           FROM wallet_transactions
           GROUP BY wallet_id) t ON t.wallet_id = w.id
WHERE w.balance - COALESCE(t.total, 0) <> 0;
