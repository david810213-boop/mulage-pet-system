-- 標記「改成多店家版之前就在營運的店家」。新店部署後就會有管理員帳號，升級時不能再用「有沒有帳號」判斷，
-- 之後的遷移檔要寫入原本寫死的規則時，一律檢查 legacy_store，見 docs/adr/0016-store-profile.md。
UPDATE store_profile SET legacy_store = TRUE WHERE line_official_id = '@108dbaxm';

-- 既有店家目前的通知文案：這兩則有自己的店規（停車、逾時費用、取消扣款等），不適用其他店，所以存成店家自訂的內容；
-- 其他顧客通知跟系統預設文字相同，不用寫入，見 docs/adr/0017-message-template.md。
-- 每個參數是一行文字。文案裡不要出現「$」緊接「{」，Flyway 會當成自己的變數而執行失敗。
INSERT INTO message_template (notification_type, body, updated_at, updated_by)
SELECT 'BOOKING_CONFIRMED',
       CONCAT_WS('\n',
           '【{storeName}】',
           '〔✓ 預約確認〕',
           '{date}  {time}',
           '{petName}的美容預約已確認 ♡',
           '',
           '⏰ 預約提醒',
           '{reminderNotice}',
           '如24小時內臨時取消，下次預約將收取部分訂金 !',
           '',
           '𓂃 預約時間',
           '・狗狗最早可於預約時間前 30 分鐘抵達',
           '・遲到超過 20 分鐘，將自動取消當日預約，並視同臨時取消',
           '・本店採全預約制，如需改期請提前告知',
           '',
           '⌂ 接回時間',
           '美容完成後請於 {pickupHours} 小時內接回',
           '逾時將酌收一次性延遲服務費$200',
           '如有特殊情況，請提前與我們詢問ɞ',
           '',
           '୨୧ 取消／異動',
           '已付訂金的預約，預約前72小時以上取消退還全額、72小時內退還50%、24小時內恕不退還；未赴約訂金恕不退還。',
           '會員臨時取消，當次取消費用（美容費用30%）將直接由儲值金扣除。',
           '',
           '🐾 美容小提醒',
           '・腳底毛皆採平剃，如有特殊需求請提前告知',
           '・為確保毛孩安全，現場採門禁管理，恕不開放家長等候',
           '',
           '✦ 營業時間',
           '最後接狗／貓時間為 {lastPickupTime}',
           '',
           '感謝家長的配合與理解',
           '期待與您和寶貝們相見♡'),
       NOW(), 'migration'
FROM DUAL
WHERE EXISTS (SELECT 1 FROM store_profile WHERE legacy_store = TRUE)
  AND NOT EXISTS (SELECT 1 FROM message_template WHERE notification_type = 'BOOKING_CONFIRMED');

INSERT INTO message_template (notification_type, body, updated_at, updated_by)
SELECT 'TOMORROW_REMINDER',
       CONCAT_WS('\n',
           '【{storeName}】',
           '🔔預約提醒 🔔',
           '***明天 {fullDate} {time}',
           '{petName}有預約洗香香 𓈒𓏸',
           '🚗開車前來的家長',
           '可於社區大門外短暫停靠接送',
           '請勿停放於「車道出入口」',
           '明天見 ʚ'),
       NOW(), 'migration'
FROM DUAL
WHERE EXISTS (SELECT 1 FROM store_profile WHERE legacy_store = TRUE)
  AND NOT EXISTS (SELECT 1 FROM message_template WHERE notification_type = 'TOMORROW_REMINDER');
