-- 既有店家原本寫在程式裡的預約與訂金規則。新店沒有這一筆，用程式的預設值（不收訂金、不限制），
-- 由店家到後台「預約與訂金規則」自己打開，見 docs/adr/0020-booking-policy.md。
INSERT INTO booking_policy
    (id, online_min_days_ahead, first_visit_assessment, weekend_packages_only, large_coated_gap_minutes,
     deposit_per_pet, deposit_large_dog_first_visit, deposit_large_dog_min_kg, deposit_after_no_show,
     deposit_wallet_exempt, deposit_payment_hours, full_refund_hours, partial_refund_hours,
     partial_refund_percent, max_reschedules, late_cancel_percent, late_cancel_hours, late_cancel_base_name,
     large_dog_from_kg, large_cat_from_kg, updated_at, updated_by)
SELECT 1, 3, TRUE, TRUE, 120,
       500, 1000, 23, 0,
       TRUE, 24, 72, 24,
       50, 1, 30, 24, '精緻洗',
       16, 5.9, NOW(), 'migration'
FROM DUAL
WHERE EXISTS (SELECT 1 FROM store_profile WHERE legacy_store = TRUE)
  AND NOT EXISTS (SELECT 1 FROM booking_policy);
