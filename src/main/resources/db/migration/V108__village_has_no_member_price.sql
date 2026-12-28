-- 店家確認村民優惠方案沒有商品會員價（2026-12-28）。V103 寫入既有店家的等級時照當時的程式全部開放，
-- 這裡更正；新店自己建立的等級不受影響。
UPDATE member_tier_config
SET member_price = FALSE
WHERE code = 'VILLAGE'
  AND EXISTS (SELECT 1 FROM store_profile WHERE legacy_store = TRUE);
