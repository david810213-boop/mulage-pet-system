-- V26：員工的 LINE 綁定改存「通知用 LINE」（2026-12-06）
--
-- 原本員工綁 LINE 跟顧客登入共用 line_user_id（唯一），老闆的 LINE 已經是會員帳號時就綁不上員工帳號，
-- 已綁 LINE 的員工打開 LINE 會員頁也會被當成員工帳號登入。現在員工通知改用 notify_line_user_id，
-- 把既有員工、管理員的綁定搬過去並清掉 line_user_id，之後他們用 LINE 會員頁就是以顧客身分登入。
-- 只處理還沒有通知用 LINE 的帳號，重跑不會重複搬。

UPDATE users
SET notify_line_user_id = line_user_id,
    line_user_id = NULL
WHERE role IN ('STAFF', 'ADMIN')
  AND line_user_id IS NOT NULL
  AND line_user_id <> ''
  AND (notify_line_user_id IS NULL OR notify_line_user_id = '');
