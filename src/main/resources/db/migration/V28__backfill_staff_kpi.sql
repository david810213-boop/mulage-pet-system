-- V28：補登員工 KPI 要用的紀錄
--
-- 代客預約的操作人與「確認第一次來店」之前只寫在操作紀錄，60 天後會自動清除，這裡搬到單據上永久保存。
-- 只補還沒有值的單，重跑也不會改到已經有的資料。

-- 代客預約操作人（2026-12-20 之前記成 BOOK，備註以「代客建立」開頭）
UPDATE appointments a
JOIN operation_logs l
  ON l.target_desc = CONCAT('預約 AP', LPAD(a.id, GREATEST(3, CHAR_LENGTH(a.id)), '0'))
 AND (l.action = 'STAFF_BOOK' OR (l.action = 'BOOK' AND l.detail LIKE '代客建立%'))
JOIN users u ON u.username = l.actor_username
SET a.booked_by_staff_id = u.id
WHERE a.booked_by_staff_id IS NULL
  AND a.user_id <> u.id;

-- 初體驗：核對時店員確認過是第一次來店、而且已結帳的單。確認功能上線（2026-12-16）前的單無法判斷，不補。
-- 毛孩後來被標記成老客戶的排除
UPDATE appointments a
JOIN operation_logs l ON l.action = 'FIRST_VISIT_CONFIRMED' AND l.detail = CONCAT('預約 #', a.id)
LEFT JOIN pets p ON p.user_id = a.user_id AND p.name = a.pet_name AND p.visited_before_system = 1
SET a.first_visit = 1
WHERE a.paid = 1
  AND a.first_visit IS NULL
  AND p.id IS NULL;

UPDATE walk_in_orders o
JOIN operation_logs l ON l.action = 'FIRST_VISIT_CONFIRMED' AND l.detail = CONCAT('現場單 #', o.id)
LEFT JOIN pets p ON p.user_id = o.member_id AND p.name = o.pet_name AND p.visited_before_system = 1
SET o.first_visit = 1
WHERE o.paid = 1
  AND o.first_visit IS NULL
  AND p.id IS NULL;
