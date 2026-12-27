-- V29：補登代客預約的建立時間
--
-- 代客預約 KPI 改成依操作當天統計，但預約以前沒有記建立時間，從操作紀錄補（操作紀錄 60 天後會自動清除）。
-- 只補還沒有值的單，重跑也不會改到已經有的資料。
UPDATE appointments a
JOIN (
    SELECT target_desc, MIN(created_at) AS booked_at
    FROM operation_logs
    WHERE action = 'STAFF_BOOK' OR (action = 'BOOK' AND detail LIKE '代客建立%')
    GROUP BY target_desc
) l ON l.target_desc = CONCAT('預約 AP', LPAD(a.id, GREATEST(3, CHAR_LENGTH(a.id)), '0'))
SET a.booked_at = l.booked_at
WHERE a.booked_at IS NULL
  AND a.booked_by_staff_id IS NOT NULL;

-- 操作紀錄已經清掉的，用預約日期當作操作日，避免從報表上消失
UPDATE appointments
SET booked_at = LEAST(TIMESTAMP(date), NOW())
WHERE booked_at IS NULL
  AND booked_by_staff_id IS NOT NULL;
