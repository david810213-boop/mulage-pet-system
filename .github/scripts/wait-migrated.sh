#!/bin/bash
# 等資料遷移跑完，最多 1 分鐘。網站通過健康檢查時，遷移檔可能還在執行。用法：wait-migrated.sh <log>
for _ in $(seq 30); do
    if grep -qE '資料遷移\] (本次啟動執行了|沒有新的遷移檔案)' "$1"; then
        exit 0
    fi
    sleep 2
done
echo "::error::資料遷移在 1 分鐘內沒有完成"
tail -80 "$1" | cut -c1-400
exit 1
