-- 店家設定的初始內容。
-- 全新資料庫在執行到這裡時還沒有任何帳號（第一個管理員在遷移之後才建立），所以新店不會寫入，
-- 由管理員到後台「店家設定」自己填；已經在營運的店家維持原本畫面上的內容。見 docs/adr/0015-store-profile.md
INSERT INTO store_profile (id, short_name, display_name, english_name, legal_name, phone, address,
                           line_official_id, website_url, opening_time, closing_time, last_pickup_time,
                           logo_url, icon_url, updated_at, updated_by)
SELECT 1, '慕沐村', '慕沐村 Mulage pet', 'Mulage Pet', '慕沐村寵物美容', '0902-301-820', '新北市三重區三信路35號1樓',
       '@108dbaxm', 'https://mulage-pet.com', '11:00', '19:00', '19:30',
       '/liff/mulage-logo-mark.png', '/favicon.svg?v=2', NOW(), 'migration'
FROM DUAL
WHERE EXISTS (SELECT 1 FROM users)
  AND NOT EXISTS (SELECT 1 FROM store_profile);

INSERT INTO store_liff_ids (store_profile_id, page, liff_id)
SELECT 1, ids.page, ids.liff_id
FROM (SELECT 'INDEX' AS page, '2011761209-7mlMwId2' AS liff_id
      UNION ALL SELECT 'NEW_CUSTOMER', '2011761209-K1QAmgkg'
      UNION ALL SELECT 'BIND_LINE', '2011761209-LIdswF56'
      UNION ALL SELECT 'MY_PROFILE', '2011761209-AmthA3Jh'
      UNION ALL SELECT 'ADD_PET', '2011761209-kPLBy41P'
      UNION ALL SELECT 'MY_PETS', '2011761209-VlzcCJu0'
      UNION ALL SELECT 'BOOKING', '2011761209-zY3Vv8XX'
      UNION ALL SELECT 'MY_APPOINTMENTS', '2011761209-qvAijr91'
      UNION ALL SELECT 'WALLET', '2011761209-skJUHYun') AS ids
WHERE EXISTS (SELECT 1 FROM store_profile WHERE id = 1 AND updated_by = 'migration');
