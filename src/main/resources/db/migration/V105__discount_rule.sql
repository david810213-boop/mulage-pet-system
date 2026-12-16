-- 「大美容」（洗澡＋剪毛）原本用項目名稱判斷，改成標記在項目上；品種價目表的「洗澡＋剪毛」也算。
-- 之後新增的項目由程式標記，見 GroomingItem.markFullGroom。
UPDATE grooming_items
SET full_groom = (name LIKE '%大美容%'
                  OR (service_name IS NOT NULL AND performance_category = 'TRIM' AND tier_addon = FALSE))
WHERE full_groom IS NULL;

-- 既有店家原本寫在程式裡的四種優惠。新店沒有預設優惠，由店家到後台「優惠規則」自己新增，
-- 見 docs/adr/0021-discount-rule.md。
INSERT INTO discount_rule
    (type, name, public_name, pet_type, percent, scope, window_days, min_pets, full_groom_only, round_tail)
SELECT type, name, public_name, pet_type, 90, scope, window_days, min_pets, full_groom_only, round_tail
FROM (SELECT 'FIRST_VISIT' AS type, '首次體驗優惠' AS name, NULL AS public_name, 'DOG' AS pet_type,
             'BATH_AND_CARE' AS scope, NULL AS window_days, NULL AS min_pets,
             FALSE AS full_groom_only, FALSE AS round_tail
      UNION ALL SELECT 'FIRST_VISIT', '首次體驗優惠', NULL, 'CAT', 'BATH', NULL, NULL, FALSE, TRUE
      UNION ALL SELECT 'REWASH', '回洗優惠', '定期養護禮遇', 'CAT', 'BATH', 90, NULL, FALSE, TRUE
      UNION ALL SELECT 'MULTI_CAT', '多貓優惠', NULL, 'CAT', 'BATH', NULL, 2, TRUE, TRUE) AS legacy_rules
WHERE EXISTS (SELECT 1 FROM store_profile WHERE legacy_store = TRUE)
  AND NOT EXISTS (SELECT 1 FROM discount_rule);
