UPDATE users SET must_change_password = FALSE WHERE username = 'admin@pet.com';
INSERT INTO users (username, password, name, role, phone, created_at, is_active)
VALUES ('demo1@example.com', 'x', '示範會員一', 'CUSTOMER', '0900000001', NOW(), TRUE),
       ('demo2@example.com', 'x', '示範會員二', 'CUSTOMER', '0900000002', NOW(), TRUE),
       ('demo3@example.com', 'x', '示範會員三', 'CUSTOMER', '0900000003', NOW(), TRUE);
INSERT INTO wallets (user_id, balance, card_tier, card_activated_at, card_expires_at)
SELECT id, 1000, IF(username = 'demo3@example.com', 'NORMAL', 'GOLD'), CURDATE(), DATE_ADD(CURDATE(), INTERVAL 1 YEAR)
FROM users WHERE username LIKE 'demo%@example.com';
INSERT INTO pets (name, pet_type, breed, weight, age, size_category, coat_type, has_separation_anxiety, is_neutered,
                  birthday, food_allergy, food_allergy_note, treats_allowed, photo_share_consent, user_id)
SELECT '示範毛孩', 'DOG', '貴賓', 4.5, 3, 'SMALL_DOG', 'SHORT', FALSE, TRUE,
       '2023-05-20', TRUE, '雞肉', TRUE, TRUE, id
FROM users WHERE username = 'demo1@example.com';
-- 慕沐村目前暫停狗狗首次優惠，合併後會是已經結束的狀態
UPDATE discount_rule SET start_date = '2026-11-22', end_date = '2026-12-26'
WHERE type = 'FIRST_VISIT' AND pet_type = 'DOG';
