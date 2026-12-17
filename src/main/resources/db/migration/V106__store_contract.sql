-- 既有店家的定型化契約：2026-10-02 是封存的舊版（全文固定），2026-11-17 是目前使用的版本，
-- 店家的內容由程式填進 resources/contract 的範本，結果跟原本的頁面逐字相同。
-- 新店沒有契約，由店家到後台「契約設定」填好之後才能開始預約，見 docs/adr/0023-store-contract.md。
INSERT INTO store_contracts
    (version, template_version, short_name, legal_name, tax_id, owner_name, phone, email, instagram, line_id,
     business_hours, closed_days, address, public_url, court,
     pickup_hours, late_fee_per_hour, cancel_fee, cancel_fee_capped, created_at, created_by)
SELECT v.version, v.version, '慕沐村', '慕沐村寵物美容', '92739223', '洪薪茹', '0902-301-820', 'mulagepet@gmail.com',
       'mulage_pet', '@108dbaxm',
       '11:00–19:30', '週四、週五（採全預約制）', '新北市三重區三信路35號1樓',
       'https://mulage-pet.com/liff/contract.html', '新北地方法院',
       2, 200, 100, FALSE, v.created_at, 'migration'
FROM (SELECT '2026-10-02' AS version, '2026-10-02 00:00:00' AS created_at
      UNION ALL SELECT '2026-11-17', '2026-11-17 00:00:00') AS v
WHERE EXISTS (SELECT 1 FROM store_profile WHERE legacy_store = TRUE)
  AND NOT EXISTS (SELECT 1 FROM store_contracts)
ORDER BY v.version;

INSERT INTO store_contract_clinics (store_contract_id, position, name, phone, address)
SELECT c.id, 0, '台大頑皮動物醫院', '(02)2857-3578', '新北市三重區三賢街197號'
FROM store_contracts c
WHERE c.created_by = 'migration'
  AND EXISTS (SELECT 1 FROM store_profile WHERE legacy_store = TRUE)
  AND NOT EXISTS (SELECT 1 FROM store_contract_clinics);
