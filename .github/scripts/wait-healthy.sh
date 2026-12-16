#!/bin/bash
# 等服務通過健康檢查，最多 2 分鐘；失敗時印出 log 結尾。用法：wait-healthy.sh <port> <log>
for _ in $(seq 60); do
    if curl -fsS "http://127.0.0.1:$1/actuator/health" 2>/dev/null | grep -q '"UP"'; then
        echo "port $1 健康檢查通過"
        exit 0
    fi
    sleep 2
done
echo "::error::port $1 在 2 分鐘內沒有通過健康檢查"
tail -80 "$2" | cut -c1-400
exit 1
