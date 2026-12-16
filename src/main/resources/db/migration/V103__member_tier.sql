-- 會員卡等級改成店家設定。錢包的等級欄位若是 Hibernate 建出的 MySQL 原生 ENUM，只能存原本的代碼，
-- 店家自己新增的等級寫不進去，所以改成 VARCHAR；原本的內容不變，見 docs/adr/0006-varchar-enum.md。
ALTER TABLE wallets MODIFY COLUMN card_tier VARCHAR(20) NOT NULL DEFAULT 'NONE';

-- 既有店家原本寫在程式裡的五個等級。新店沒有預設等級，由店家自己建立，見 docs/adr/0019-member-tier.md。
INSERT INTO member_tier_config
    (code, name, min_amount, discount_percent, bonus, valid_months, member_price, retail_percent, available)
SELECT code, name, min_amount, discount_percent, bonus, valid_months, TRUE, NULL, TRUE
FROM (SELECT 'VILLAGE' AS code, '村民優惠方案' AS name, 5000 AS min_amount, 100 AS discount_percent,
             200 AS bonus, NULL AS valid_months
      UNION ALL SELECT 'NORMAL', '普卡', 8000, 95, 0, 12
      UNION ALL SELECT 'GOLD', '金卡', 15000, 90, 0, 12
      UNION ALL SELECT 'DIAMOND', '鑽石卡', 30000, 88, 0, 12
      UNION ALL SELECT 'VIP', '慕沐村VIP', 50000, 85, 0, 12) AS legacy_tiers
WHERE EXISTS (SELECT 1 FROM store_profile WHERE legacy_store = TRUE)
  AND NOT EXISTS (SELECT 1 FROM member_tier_config);
