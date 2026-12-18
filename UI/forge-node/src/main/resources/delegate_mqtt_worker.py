#!/usr/bin/env python3
"""
Forge Node — Lightweight per-delegate MQTT stdio worker.
Reads publish payloads (one line per message) from stdin, publishes to --topic,
and writes received MQTT messages on --topic as JSON lines to stdout.
"""

import argparse
import glob
import json
import os
import ssl
import sys
import threading

_extra_site_dirs = (
    glob.glob(os.path.expanduser("~/.local/lib/python*/site-packages"))
    + glob.glob(os.path.expanduser("~/.var/app/*/data/python/lib/python*/site-packages"))
)
for _p in _extra_site_dirs:
    if _p not in sys.path:
        sys.path.insert(0, _p)

import paho.mqtt.client as mqttClient


def emit(obj):
    sys.stdout.write(json.dumps(obj, ensure_ascii=False) + "\n")
    sys.stdout.flush()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--host", required=True)
    parser.add_argument("--port", type=int, default=8883)
    parser.add_argument("--user", default="")
    parser.add_argument("--password", default="")
    parser.add_argument("--ca", default="")
    parser.add_argument("--topic", default="")
    parser.add_argument("--topics", default="")
    args = parser.parse_args()

    topics = []
    if args.topics:
        for raw_t in args.topics.split(","):
            t = raw_t.strip()
            if t and t not in topics:
                topics.append(t)
    if args.topic:
        t = args.topic.strip()
        if t and t not in topics:
            topics.insert(0, t)
    if not topics:
        raise SystemExit("Either --topic or --topics must be provided")
    default_topic = topics[0]

    client = mqttClient.Client()
    if args.user:
        client.username_pw_set(args.user, args.password)

    if args.ca and os.path.isfile(args.ca):
        ctx = ssl._create_unverified_context()
        try:
            ctx.load_verify_locations(cafile=args.ca)
        except Exception:
            pass
        client.tls_set_context(ctx)
        client.tls_insecure_set(True)
    else:
        ctx = ssl._create_unverified_context()
        client.tls_set_context(ctx)
        client.tls_insecure_set(True)

    connected_event = threading.Event()

    def on_connect(c, userdata, flags, rc):
        if rc == 0:
            for t in topics:
                c.subscribe(t)
            connected_event.set()
            emit({"type": "status", "connected": True, "rc": rc})
        else:
            emit({"type": "status", "connected": False, "rc": rc})

    def on_message(c, userdata, msg):
        try:
            payload = msg.payload.decode("utf-8", errors="replace")
        except Exception:
            payload = ""
        emit({"type": "message", "topic": msg.topic, "payload": payload})

    def on_disconnect(c, userdata, rc):
        connected_event.clear()
        emit({"type": "status", "connected": False, "rc": rc})

    client.on_connect = on_connect
    client.on_message = on_message
    client.on_disconnect = on_disconnect
    client.reconnect_delay_set(min_delay=1, max_delay=3)

    client.connect(args.host, args.port, keepalive=60)
    client.loop_start()
    connected_event.wait(timeout=3.0)

    try:
        for line in sys.stdin:
            payload = line.rstrip("\r\n")
            if payload:
                if not connected_event.is_set():
                    connected_event.wait(timeout=3.0)
                target_topic = default_topic
                out_payload = payload
                if payload.startswith("{"):
                    try:
                        obj = json.loads(payload)
                        if isinstance(obj, dict) and "topic" in obj and "payload" in obj:
                            target_topic = str(obj["topic"])
                            out_payload = str(obj["payload"])
                    except Exception:
                        pass
                client.publish(target_topic, out_payload)
    except Exception:
        pass
    finally:
        client.loop_stop()
        client.disconnect()


if __name__ == "__main__":
    main()
