-- 大貓改為 5.9 公斤起算，已存在的 5.9～6 公斤貓咪改成大貓
UPDATE pets
SET size_category = 'LARGE_CAT'
WHERE pet_type = 'CAT'
  AND weight >= 5.9
  AND size_category = 'SMALL_CAT';
