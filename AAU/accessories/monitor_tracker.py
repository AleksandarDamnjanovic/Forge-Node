import json
import os
import queue
import sqlite3
import threading
import time
import urllib.request
from datetime import datetime, timezone
from pathlib import Path

_state_lock = threading.Lock()
_last_values = {}
_monitored_elements = set()
_telemetry_enabled = True
_element_event_enabled = True
_last_stat_check = 0.0
_last_mtime_ns = -1

_event_queue = queue.Queue(maxsize=1000)
_worker_started = False


def _resolve_db_path():
    base = Path(__file__).resolve().parent.parent.parent / "SHARED" / "monitor.sql"
    return base


def _ensure_sender_thread():
    global _worker_started
    if _worker_started:
        return
    _worker_started = True

    def _sender_loop():
        ui_base = os.environ.get("FN_UI_URL", "http://127.0.0.1:10001").rstrip("/")
        url = f"{ui_base}/api/monitor/internal/event"
        while True:
            item = _event_queue.get()
            try:
                data = json.dumps(item).encode("utf-8")
                req = urllib.request.Request(
                    url,
                    data=data,
                    headers={"Content-Type": "application/json"},
                    method="POST",
                )
                try:
                    with urllib.request.urlopen(req, timeout=2) as resp:
                        resp.read()
                    continue
                except Exception:
                    pass

                db_path = _resolve_db_path()
                if db_path.is_file():
                    conn = sqlite3.connect(str(db_path), timeout=5.0)
                    try:
                        conn.execute("PRAGMA busy_timeout = 5000;")
                        row = conn.execute(
                            'SELECT "ID", "Enabled" FROM "Type" WHERE "Name" = ?',
                            (item["typeName"],),
                        ).fetchone()
                        if row and row[1]:
                            ts = datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
                            conn.execute(
                                'INSERT INTO "Record" ("Subject", "Value", "Type", "Source", "IPAddress", "Time") VALUES (?, ?, ?, ?, ?, ?)',
                                (item["subject"], item["value"], row[0], item["source"], "", ts),
                            )
                            conn.commit()
                    finally:
                        conn.close()
            except Exception:
                pass
            finally:
                _event_queue.task_done()

    t = threading.Thread(target=_sender_loop, name="aau-monitor-sender", daemon=True)
    t.start()


def _refresh_config_if_needed():
    global _last_stat_check, _last_mtime_ns, _telemetry_enabled, _element_event_enabled, _monitored_elements
    now = time.monotonic()
    if now - _last_stat_check < 1.0:
        return
    _last_stat_check = now

    db_path = _resolve_db_path()
    if not db_path.is_file():
        return
    try:
        wal_path = Path(str(db_path) + "-wal")
        mtime_ns = os.stat(db_path).st_mtime_ns
        if wal_path.is_file():
            mtime_ns ^= os.stat(wal_path).st_mtime_ns
    except Exception:
        return

    if mtime_ns == _last_mtime_ns:
        return

    try:
        conn = sqlite3.connect(f"file:{db_path}?mode=ro", uri=True, timeout=2.0)
        try:
            s_row = conn.execute(
                'SELECT "Value" FROM "Setting" WHERE "Key" = \'telemetry_enabled\''
            ).fetchone()
            t_row = conn.execute(
                'SELECT "Enabled" FROM "Type" WHERE "Name" = \'Element State Changed\''
            ).fetchone()
            rows = conn.execute(
                'SELECT "NodeIndex", "ElementKind", "ElementName" FROM "MonitoredElement" WHERE "Enabled" = 1'
            ).fetchall()
            _telemetry_enabled = (s_row is None or s_row[0] != "0")
            _element_event_enabled = (t_row is None or bool(t_row[0]))
            _monitored_elements = {(int(r[0]), str(r[1]), str(r[2])) for r in rows}
            _last_mtime_ns = mtime_ns
        finally:
            conn.close()
    except Exception:
        pass


def _clean_val(raw):
    if raw is None:
        return ""
    s = str(raw).replace('"', "").strip()
    if s.lower() == "null":
        return ""
    return s


def _effective_switch_or_trigger(node_obj, item):
    force = _clean_val(node_obj.getVariableValueByName(item.getForce()))
    if force != "":
        return force
    return _clean_val(node_obj.getVariableValueByName(item.getValue()))


def _effective_list(node_obj, item):
    force = _clean_val(node_obj.getVariableValueByName(item.getForce()))
    idx_str = force if force != "" else _clean_val(node_obj.getVariableValueByName(item.getState()))
    if idx_str == "":
        return ""
    try:
        idx = int(float(idx_str))
        names = node_obj.getVariableValueByName(item.getListNames())
        if isinstance(names, list) and 0 <= idx < len(names):
            lbl = str(names[idx]).replace('"', "").strip()
            if lbl:
                return f"{idx} ({lbl})"
        return str(idx)
    except Exception:
        return idx_str


def _collect_node_snapshots(nodes):
    snap = {}
    if not nodes:
        return snap
    for n in nodes:
        if n is None or n.getType() in ("DELEGATE", "STREAM"):
            continue
        n_idx = n.getNodeIndex()
        for sw in n.getElementSwitches():
            snap[(n_idx, "switch", sw.getName())] = _effective_switch_or_trigger(n, sw)
        for tr in n.getElementTriggers():
            snap[(n_idx, "trigger", tr.getName())] = _effective_switch_or_trigger(n, tr)
        for ls in n.getElementLists():
            snap[(n_idx, "list", ls.getName())] = _effective_list(n, ls)
        for sen in n.getSensors():
            snap[(n_idx, "sensor", sen.getName())] = _clean_val(n.getVariableValueByName(sen.getReadings()))
        for sig in n.getSignals():
            snap[(n_idx, "signal", sig.getName())] = _clean_val(n.getVariableValueByName(sig.getReadings()))
    return snap


def seed_baseline(nodes):
    snap = _collect_node_snapshots(nodes)
    with _state_lock:
        _last_values.clear()
        _last_values.update(snap)


def check_element_changes(nodes):
    if not nodes:
        return
    snap = _collect_node_snapshots(nodes)
    to_emit = []

    with _state_lock:
        _refresh_config_if_needed()
        can_emit = _telemetry_enabled and _element_event_enabled and bool(_monitored_elements)
        for key, cur_val in snap.items():
            prev_val = _last_values.get(key)
            _last_values[key] = cur_val
            if can_emit and key in _monitored_elements and prev_val is not None and cur_val != prev_val:
                to_emit.append((key, prev_val, cur_val))

    if to_emit:
        _ensure_sender_thread()
        for (n_idx, kind, name), prev_val, cur_val in to_emit:
            try:
                _event_queue.put_nowait({
                    "typeName": "Element State Changed",
                    "subject": f'node:{n_idx} {kind} "{name}"',
                    "value": f"{prev_val} -> {cur_val}",
                    "source": "AAU",
                    "ipAddress": "",
                })
            except queue.Full:
                break


_mqtt_lock = threading.Lock()
_mqtt_rx_acc = 0
_mqtt_tx_acc = 0
_mqtt_reporter_started = False


def _is_local_broker_addr():
    try:
        import support
        addr = str(getattr(support, "address", "") or "").strip().lower()
        return addr in ("", "localhost", "127.0.0.1", "::1") or addr.startswith("127.")
    except Exception:
        return True


def _ensure_mqtt_reporter_thread():
    global _mqtt_reporter_started
    if _mqtt_reporter_started:
        return
    _mqtt_reporter_started = True

    def _reporter_loop():
        global _mqtt_rx_acc, _mqtt_tx_acc
        ui_base = os.environ.get("FN_UI_URL", "http://127.0.0.1:10001").rstrip("/")
        url = f"{ui_base}/api/system/internal/aau-mqtt-traffic"
        while True:
            time.sleep(2.0)
            with _mqtt_lock:
                rx = _mqtt_rx_acc
                tx = _mqtt_tx_acc
                if rx == 0 and tx == 0:
                    continue
                _mqtt_rx_acc = 0
                _mqtt_tx_acc = 0
            try:
                body = json.dumps({
                    "rxBytes": int(rx),
                    "txBytes": int(tx),
                    "internal": _is_local_broker_addr(),
                }).encode("utf-8")
                req = urllib.request.Request(
                    url,
                    data=body,
                    headers={"Content-Type": "application/json"},
                    method="POST",
                )
                with urllib.request.urlopen(req, timeout=2) as resp:
                    resp.read()
            except Exception:
                pass

    t = threading.Thread(target=_reporter_loop, name="aau-mqtt-traffic-reporter", daemon=True)
    t.start()


def record_mqtt_rx(topic, payload):
    global _mqtt_rx_acc
    try:
        t_len = len(str(topic or "").encode("utf-8"))
        p_len = len(payload) if isinstance(payload, (bytes, bytearray)) else len(str(payload or "").encode("utf-8"))
        total = t_len + p_len + 8
        _ensure_mqtt_reporter_thread()
        with _mqtt_lock:
            _mqtt_rx_acc += total
    except Exception:
        pass


def record_mqtt_tx(topic, payload):
    global _mqtt_tx_acc
    try:
        t_len = len(str(topic or "").encode("utf-8"))
        p_len = len(payload) if isinstance(payload, (bytes, bytearray)) else len(str(payload or "").encode("utf-8"))
        total = t_len + p_len + 8
        _ensure_mqtt_reporter_thread()
        with _mqtt_lock:
            _mqtt_tx_acc += total
    except Exception:
        pass
