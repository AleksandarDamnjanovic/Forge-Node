#!/usr/bin/env bash
set -euo pipefail

mkdir -p /app/conf
if [ ! -f /app/conf/streamer.crt ] || [ ! -f /app/conf/streamer.key ]; then
    openssl req -x509 -nodes -days 3650 -newkey rsa:2048 \
        -keyout /app/conf/streamer.key \
        -out /app/conf/streamer.crt \
        -subj "/CN=fn-streamer"
fi

nginx
exec java -jar /app/fn-streamer.jar
