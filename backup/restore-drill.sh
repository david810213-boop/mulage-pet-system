#!/bin/bash
# 還原演練：把一份備份還原到本機 Docker MySQL 的 restore_test 資料庫，列出筆數後刪除，不會動到 petdb。
# 用法（Git Bash）：bash backup/restore-drill.sh mulage-20261216-0300.sql.gz.enc
set -euo pipefail

FILE="${1:?請指定備份檔，例如 bash backup/restore-drill.sh mulage-20261216-0300.sql.gz.enc}"
CONTAINER="${MYSQL_CONTAINER:-pet-mysql}"
DB=restore_test
[ -f "${FILE}" ] || { echo "[還原] 找不到檔案：${FILE}" >&2; exit 1; }

# 密碼用輸入的，不放在指令列（避免留在指令紀錄與程序清單）
if [ -z "${BACKUP_PASSPHRASE:-}" ]; then
    read -rsp "備份加密密碼（BACKUP_PASSPHRASE）：" BACKUP_PASSPHRASE; echo
fi
if [ -z "${MYSQL_PWD:-}" ]; then
    read -rsp "本機 MySQL 的 root 密碼：" MYSQL_PWD; echo
fi
export BACKUP_PASSPHRASE MYSQL_PWD

sql() { docker exec -i -e MYSQL_PWD "${CONTAINER}" mysql -uroot --default-character-set=utf8mb4 "$@"; }
cleanup() { sql -e "DROP DATABASE IF EXISTS ${DB}" || true; }

echo "[還原] 檢查密碼與檔案"
openssl enc -d -aes-256-cbc -pbkdf2 -iter 200000 -pass env:BACKUP_PASSPHRASE -in "${FILE}" 2>/dev/null | gzip -t \
    || { echo "[還原] 失敗：密碼不對，或檔案下載不完整" >&2; exit 1; }

# 解密後直接匯入，不把顧客個資寫成明文檔案
sql -e "DROP DATABASE IF EXISTS ${DB}; CREATE DATABASE ${DB} CHARACTER SET utf8mb4"
trap cleanup EXIT
echo "[還原] 匯入 ${DB}，資料多時要幾分鐘"
openssl enc -d -aes-256-cbc -pbkdf2 -iter 200000 -pass env:BACKUP_PASSPHRASE -in "${FILE}" | gunzip | sql "${DB}"

echo "[還原] 完成，請跟正式站畫面核對："
sql -t "${DB}" -e "
SELECT '會員數' AS 項目, COUNT(*) AS 結果 FROM users WHERE role = 'CUSTOMER'
UNION ALL SELECT '毛孩數', COUNT(*) FROM pets
UNION ALL SELECT '預約數', COUNT(*) FROM appointments
UNION ALL SELECT '現場單數', COUNT(*) FROM walk_in_orders
UNION ALL SELECT '服務項目數', COUNT(*) FROM grooming_items
UNION ALL SELECT '儲值金餘額合計', COALESCE(SUM(balance), 0) FROM wallets
UNION ALL SELECT '最後一筆操作紀錄', MAX(created_at) FROM operation_logs;"
read -rp "核對完按 Enter，會刪除 ${DB}：" _ || true
echo "[還原] 已刪除 ${DB}，演練結束"
