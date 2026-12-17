-- V1～V24 的種子菜單是既有店家（慕沐村）的項目與價格，新店不能沿用：在新店把它們下架，
-- 由店家自己在「品種價目表」與「服務項目」建立菜單。既有店家不受影響，見 docs/adr/0018-price-sheet.md。
-- 只列種子資料用過的代碼，店家自己新增的項目（GS027 以後）不動；
-- CHECKIN、CHECKOUT、COMPLETE 是計算積分用的內部項目，要保留。
UPDATE grooming_items
SET is_deleted = TRUE
WHERE NOT EXISTS (SELECT 1 FROM store_profile WHERE legacy_store = TRUE)
  AND (item_code IN ('BATH_S', 'BATH_L', 'BATH_CS', 'BATH_CL', 'BLOW_S', 'BLOW_L', 'BLOW_CS', 'BLOW_CL',
                     'TRIM', 'BASIC', 'AD', 'HC', 'PARTIAL', 'SPECIAL', 'CATW01', 'CATW02')
    OR item_code REGEXP '^CAT0[0-2][0-9]$'
    OR item_code REGEXP '^CUT0[0-3][0-9]$'
    OR item_code REGEXP '^DOG[01][0-9][0-9]$'
    OR item_code REGEXP '^GS0(0[1-9]|1[0-9]|2[0-6])$');
