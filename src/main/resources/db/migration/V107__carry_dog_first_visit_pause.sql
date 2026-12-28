-- 狗狗首次體驗 9 折的暫停開關併入優惠規則：V105 寫入的狗狗首次優惠沒有結束日期，
-- 已經暫停的店要以暫停那天為最後一天，否則升級後會自動恢復打折。見 docs/adr/0027-dog-first-visit-switch.md。
-- 開關的資料表只有用過開關的店才有，沒有時不做任何事。
SET @carry_pause = IF(
    (SELECT COUNT(*) FROM information_schema.tables
     WHERE table_schema = DATABASE() AND table_name = 'dog_first_visit_discount_settings') = 0,
    'DO 0',
    'UPDATE discount_rule r
     JOIN (SELECT enabled, COALESCE(DATE(updated_at), CURDATE() - INTERVAL 1 DAY) AS last_day
           FROM dog_first_visit_discount_settings ORDER BY id LIMIT 1) s
     SET r.end_date = s.last_day
     WHERE s.enabled = 0 AND r.type = ''FIRST_VISIT'' AND r.pet_type = ''DOG'' AND r.end_date IS NULL');
PREPARE carry_pause FROM @carry_pause;
EXECUTE carry_pause;
DEALLOCATE PREPARE carry_pause;
