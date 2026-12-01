-- V24：貓咪超重加價（2026-12-01 店家確認）
--
-- 5.9～7.9 公斤 +200、8 公斤以上 +400，所有貓咪美容項目都適用。開單／核對時依毛孩檔案體重自動帶入，
-- 店員可以移除或用自訂價格改價（特殊貓種另外報價）。固定加價不打任何折扣、不計積分、不開放線上預約。

INSERT IGNORE INTO grooming_items
    (item_code, name, description, price, is_deleted, bookable, performance_category, points,
     discount_eligible, requires_existing_customer, applicable_pet_type, dog_weight_tier, dog_coat_length, tier_addon)
VALUES
('CATW01', '貓咪超重加價（5.9～7.9 公斤）', '體重 5.9～7.9 公斤的貓咪，依毛孩檔案體重自動帶入；固定加價不打折', 200.0,
 false, false, 'OTHER', 0.0, false, false, 'CAT', NULL, NULL, false),
('CATW02', '貓咪超重加價（8 公斤以上）', '體重 8 公斤以上的貓咪，依毛孩檔案體重自動帶入；固定加價不打折', 400.0,
 false, false, 'OTHER', 0.0, false, false, 'CAT', NULL, NULL, false);
