# 架構決策紀錄（ADR）

記錄專案中「為什麼這樣做」的重要設計決策。程式碼註解只保留一行指向對應的 ADR，完整背景與取捨寫在這裡。
變更歷史（何時、因為哪個需求改過）屬於 Git commit 訊息，不寫在程式碼裡，也不寫在 ADR 裡。

| 編號 | 標題 |
|---|---|
| [0001](0001-flyway-after-hibernate.md) | 服務項目種子資料用 Flyway，但在 Hibernate 建表之後才執行 |
| [0002](0002-pessimistic-locking.md) | 儲值金、時段名額、零售庫存以悲觀鎖防止超扣／超賣 |
| [0003](0003-business-exception.md) | 業務例外繼承 IllegalArgumentException，錯誤回應統一格式 |
| [0004](0004-discount-strategy.md) | 折扣逐項目擇優、不疊加，由 DiscountCalculator 統一計算 |
| [0005](0005-snapshot-and-pet-pairing.md) | 項目名稱存快照；以（會員, 寵物名）識別同一隻寵物 |
| [0006](0006-varchar-enum.md) | 列舉一律存成 VARCHAR，不用 MySQL 原生 ENUM |
| [0007](0007-csv-encoding.md) | CSV 匯入先偵測編碼（UTF-8 BOM／UTF-8／Big5／GBK） |
| [0008](0008-duplicate-submission.md) | 金流操作防重複送出：狀態列加鎖＋請求識別碼 |
| [0009](0009-booking-deposit.md) | 預約訂金以「同一會員同一天」為一組計算，份額記在每筆預約上，人工核帳 |
| [0010](0010-muma-assistant.md) | 慕馬 AI 小助手：Claude Haiku 加唯讀工具，題數與預算雙重上限，按鈕只來自白名單 |
| [0011](0011-dog-tier-addons.md) | 狗狗改為精緻洗＋依體型加購，加購也依體重級距與毛長篩選 |
| [0012](0012-staff-part-time-and-custom-lock.md) | 代班員工只記積分不能登入、員工停用、狗狗固定組合價格固定 |
| [0013](0013-signature-records.md) | 簽名留存獨立成只能新增的資料表，記錄版本、時間、操作帳號與內容雜湊 |
| [0014](0014-first-visit-confirmation.md) | 首次體驗資格由店員在核對時確認，老客戶標記在毛孩上 |
| [0015](0015-tail-rounding.md) | 貓咪服務促銷打折後去尾數，差額記為尾數折讓 |
| [0016](0016-store-profile.md) | 店家設定存成單筆資料；遷移檔只替既有店家寫入初始內容 |
| [0017](0017-message-template.md) | 顧客通知文案存成範本，只做變數取代 |
| [0018](0018-price-sheet.md) | 品種價目表的每一格都是一筆服務項目 |
| [0019](0019-member-tier.md) | 會員卡等級存成設定，錢包只記等級代碼 |
| [0020](0020-booking-policy.md) | 預約與訂金規則存成一筆設定，說明文字由規則產生 |
| [0021](0021-discount-rule.md) | 服務優惠存成設定，資格與擇優計算仍集中在一處 |
| [0022](0022-points-switch.md) | 員工積分是店家設定裡的開關，關閉時不寫入紀錄 |
| [0023](0023-store-contract.md) | 契約條文共用一份範本，店家的內容存成只能新增的版本 |
| [0024](0024-retail-sales-bonus.md) | 零售商品銷售獎金以會員＋商品判定首次，獎金在報表即時計算 |
| [0025](0025-photo-share-consent.md) | 照片分享同意：毛孩資料先問，簽契約才算數 |
| [0026](0026-staff-kpi.md) | 員工 KPI 的統計口徑，操作人與初體驗在當下記在單上 |
| [0027](0027-dog-first-visit-switch.md) | 狗狗首次體驗 9 折的暫停：先用開關，合併後改成優惠規則的結束日期 |
| [0028](0028-mobile-switch-user.md) | 手機版在每一頁右上角切換使用者，切換後不換頁，閒置一段時間再確認一次 |
| [0029](0029-no-web-registration.md) | 會員只能從 LINE 加入，移除網頁註冊 |
| [0030](0030-revocable-sessions.md) | 登入憑證可以立即失效 |

新增 ADR：複製任一份的格式（背景、決策、後果），編號接續，並更新上表。
