#!/usr/bin/env bash
set -euo pipefail

mkdir -p /app/conf
if [ ! -f /app/conf/api-bridge.crt ] || [ ! -f /app/conf/api-bridge.key ]; then
    openssl req -x509 -nodes -days 3650 -newkey rsa:2048 \
        -keyout /app/conf/api-bridge.key \
        -out /app/conf/api-bridge.crt \
        -subj "/CN=fn-api-bridge"
fi

nginx
exec java -jar /app/fn-api-bridge.jar
