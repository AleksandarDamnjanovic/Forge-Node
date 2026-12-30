package com.aleksandar_damnjanovic.forge_node;

import jakarta.annotation.PreDestroy;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tools.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Persistent SQLite telemetry & audit service backed by SHARED/monitor.sql.
 * Uses a single-threaded Python sqlite3 worker over stdin/stdout JSON lines so
 * no native JDBC driver is required and concurrent writes are cleanly serialized.
 */
@Service
public class MonitorService {

	private static final Pattern NODE_HEADER_PATTERN = Pattern.compile(
			"(?m)^\\s*([0-9]+)\\s*\\(\\s*\"([^\"]*)\"\\s*,\\s*\"([^\"]*)\"\\s*,\\s*\\[(MASTER|SLAVE|SHUNT|BRIDGE|DELEGATE|STREAM)\\]\\s*\\)\\s*\\{");

	private static final String PYTHON_WORKER_SCRIPT = """
import hashlib, json, re, sqlite3, sys
from datetime import datetime, timedelta, timezone
from pathlib import Path

db_path = Path(sys.argv[1])
db_path.parent.mkdir(parents=True, exist_ok=True)

conn = sqlite3.connect(str(db_path), timeout=10.0, isolation_level=None)
conn.row_factory = sqlite3.Row
conn.execute("PRAGMA foreign_keys = ON;")
conn.execute("PRAGMA busy_timeout = 5000;")
try:
    conn.execute("PRAGMA journal_mode = WAL;")
except Exception:
    pass

DEFAULT_TYPES = [
    ("Admin Logged In", "AUTH", "INFO", "Administrator authenticated via Web UI"),
    ("Admin Logged Out", "AUTH", "INFO", "Administrator explicitly logged out"),
    ("Admin Login Failed", "SECURITY", "WARNING", "Failed administrator login attempt"),
    ("User Access Delegate", "AUTH", "INFO", "User authenticated to a DELEGATE node or 2D Visual widget"),
    ("Delegate Logged Out", "AUTH", "INFO", "User logged out of a DELEGATE node or 2D Visual widget"),
    ("Delegate Login Failed", "SECURITY", "WARNING", "Failed delegate or 2D Visual login attempt"),
    ("Delegate Unauthorized Action", "SECURITY", "WARNING", "Delegate attempted unauthorized variable read or non-force write"),
    ("AU API Key Regenerated", "SECURITY", "WARNING", "Administrative Unit API key was regenerated"),
    ("Companion Auth Failed", "SECURITY", "WARNING", "Rejected node or delegate credentials on fn-streamer or fn-api-bridge"),
    ("Delegate Command Executed", "DELEGATE", "INFO", "Force variable written from DelegateAndroid or 2D Visual"),
    ("Visualization Created", "DELEGATE", "INFO", "2D Visualization widget created"),
    ("Visualization Updated", "DELEGATE", "INFO", "2D Visualization widget updated"),
    ("Visualization Deleted", "DELEGATE", "INFO", "2D Visualization widget deleted"),
    ("Visualization Pin Changed", "DELEGATE", "INFO", "2D Visualization widget pinned or unpinned on dashboard"),
    ("Node Added", "SCRIPT", "INFO", "New node block added to .fn script"),
    ("Node Edited", "SCRIPT", "INFO", "Existing node block modified in .fn script"),
    ("Node Removed", "SCRIPT", "WARNING", "Node block removed from .fn script"),
    ("Script Saved", "SCRIPT", "INFO", ".fn script saved to AAU/script"),
    ("Script Uploaded", "SCRIPT", "INFO", ".fn script uploaded via Web UI"),
    ("Default Script Changed", "SCRIPT", "INFO", "Active default operational .fn script changed"),
    ("Live Admin Command Applied", "SCRIPT", "INFO", "Live command pushed to AAU via Script Studio, AU, or admin topic"),
    ("Manual MQTT Published", "SCRIPT", "INFO", "Manual MQTT message published via MQTT Monitor"),
    ("AI Action Approved", "AI", "INFO", "User approved a Full Admin AI tool action"),
    ("AI Action Denied", "AI", "WARNING", "User denied a Full Admin AI tool action"),
    ("AI Tool Executed", "AI", "INFO", "AI Assistant or external AU client executed a tool or AU command"),
    ("AI Config Changed", "AI", "INFO", "AI provider, model, or access mode configuration updated"),
    ("AAU Started", "SERVICE", "INFO", "Local AAU process started"),
    ("AAU Stopped", "SERVICE", "WARNING", "Local AAU process stopped"),
    ("AAU Restarted", "SERVICE", "INFO", "AAU restarted locally or via remote admin command"),
    ("AAU Error", "SERVICE", "ERROR", "AAU startup failure, crash, or unexpected termination"),
    ("AU Started", "SERVICE", "INFO", "AU TCP server started"),
    ("AU Stopped", "SERVICE", "WARNING", "AU TCP server stopped"),
    ("AU Settings Changed", "SERVICE", "INFO", "AU exposure, port, or configuration updated"),
    ("Local MQTT Started", "SERVICE", "INFO", "Local Mosquitto MQTT broker started"),
    ("Local MQTT Stopped", "SERVICE", "WARNING", "Local Mosquitto MQTT broker stopped"),
    ("Local MQTT Config Applied", "SERVICE", "INFO", "Local Mosquitto configuration generated and applied"),
    ("Local MQTT Users Synced", "SERVICE", "INFO", "Local Mosquitto user credentials added or removed"),
    ("MQTT Bridge Started", "SERVICE", "INFO", "Web UI MQTT bridge started"),
    ("MQTT Bridge Stopped", "SERVICE", "WARNING", "Web UI MQTT bridge stopped"),
    ("MQTT Connection Error", "SERVICE", "ERROR", "MQTT client or bridge connection error"),
    ("Companion Service Connected", "SERVICE", "INFO", "Connected to fn-streamer or fn-api-bridge"),
    ("Companion Service Disconnected", "SERVICE", "WARNING", "Disconnected from fn-streamer or fn-api-bridge"),
    ("Companion Service Error", "SERVICE", "ERROR", "Error communicating with or syncing fn-streamer or fn-api-bridge"),
    ("Certificates Created", "SECURITY", "WARNING", "TLS CA and broker certificates generated in SHARED/"),
    ("Certificates Uploaded", "SECURITY", "WARNING", "TLS certificate or key uploaded to SHARED/"),
    ("Certificates Backed Up", "SECURITY", "INFO", "TLS certificates backed up in SHARED/backup"),
    ("Certificates Restored", "SECURITY", "WARNING", "TLS certificates restored from backup into SHARED/"),
    ("Certificates Deleted", "SECURITY", "CRITICAL", "TLS certificates deleted from SHARED/"),
    ("Certificate Expiration Warning", "SECURITY", "WARNING", "TLS certificate expired or nearing expiration"),
    ("Node Online", "RUNTIME", "INFO", "Hardware or wrapper node became reachable"),
    ("Node Offline", "RUNTIME", "ERROR", "Hardware or wrapper node missed presence timeout"),
    ("Confirmation Mismatch", "RUNTIME", "WARNING", "Node confirmation disagreed with AAU expected or force state"),
    ("AAU Runtime Warning", "RUNTIME", "WARNING", "Runtime warning or error logged by AAU"),
    ("Stream Channel Opened", "RUNTIME", "INFO", "STREAM node opened a media channel on fn-streamer"),
    ("Stream Channel Closed", "RUNTIME", "INFO", "STREAM node closed a media channel on fn-streamer"),
    ("API Bridge Session Evicted", "RUNTIME", "INFO", "fn-api-bridge closed an idle node session"),
    ("Program State Changed", "RUNTIME", "INFO", "Node program or phase transitioned state"),
    ("Element State Changed", "RUNTIME", "INFO", "Selected switch, trigger, list, sensor, or signal changed state"),
    ("Numpad Created", "DELEGATE", "INFO", "Numerical Numpad protection configured"),
    ("Numpad Updated", "DELEGATE", "INFO", "Numerical Numpad protection updated"),
    ("Numpad Deleted", "DELEGATE", "WARNING", "Numerical Numpad protection deleted"),
    ("Numpad Unlocked", "AUTH", "INFO", "Numerical Numpad unlocked protected delegate, visual, or dashboard"),
    ("Numpad Unlock Failed", "SECURITY", "WARNING", "Incorrect PIN entered on a Numerical Numpad"),
    ("Numpad Phase Executed", "SCRIPT", "INFO", "Phase routine triggered via Numerical Numpad"),
]

def ensure_schema():
    conn.execute("BEGIN IMMEDIATE")
    try:
        conn.execute('''
            CREATE TABLE IF NOT EXISTS "Type" (
                "ID"          INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
                "Name"        TEXT NOT NULL UNIQUE,
                "Category"    TEXT NOT NULL DEFAULT 'SYSTEM',
                "Severity"    TEXT NOT NULL DEFAULT 'INFO',
                "Description" TEXT NOT NULL DEFAULT '',
                "Enabled"     INTEGER NOT NULL DEFAULT 1
            )
        ''')
        type_cols = {r[1] for r in conn.execute('PRAGMA table_info("Type")').fetchall()}
        if "Category" not in type_cols:
            conn.execute('''ALTER TABLE "Type" ADD COLUMN "Category" TEXT NOT NULL DEFAULT 'SYSTEM' ''')
        if "Severity" not in type_cols:
            conn.execute('''ALTER TABLE "Type" ADD COLUMN "Severity" TEXT NOT NULL DEFAULT 'INFO' ''')
        if "Description" not in type_cols:
            conn.execute('''ALTER TABLE "Type" ADD COLUMN "Description" TEXT NOT NULL DEFAULT '' ''')
        if "Enabled" not in type_cols:
            conn.execute('ALTER TABLE "Type" ADD COLUMN "Enabled" INTEGER NOT NULL DEFAULT 1')

        conn.execute('''
            CREATE TABLE IF NOT EXISTS "Record" (
                "ID"        INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
                "Subject"   TEXT,
                "Value"     TEXT,
                "Type"      INTEGER NOT NULL,
                "Source"    TEXT NOT NULL DEFAULT '',
                "IPAddress" TEXT NOT NULL DEFAULT '',
                "Time"      TEXT NOT NULL,
                FOREIGN KEY("Type") REFERENCES "Type"("ID") ON DELETE RESTRICT ON UPDATE CASCADE
            )
        ''')
        rec_cols = {r[1] for r in conn.execute('PRAGMA table_info("Record")').fetchall()}
        if "Source" not in rec_cols:
            conn.execute('''ALTER TABLE "Record" ADD COLUMN "Source" TEXT NOT NULL DEFAULT '' ''')
        if "IPAddress" not in rec_cols:
            conn.execute('''ALTER TABLE "Record" ADD COLUMN "IPAddress" TEXT NOT NULL DEFAULT '' ''')

        conn.execute('CREATE INDEX IF NOT EXISTS "idx_record_time" ON "Record"("Time" DESC)')
        conn.execute('CREATE INDEX IF NOT EXISTS "idx_record_type" ON "Record"("Type")')
        conn.execute('CREATE INDEX IF NOT EXISTS "idx_record_subject" ON "Record"("Subject")')
        conn.execute('CREATE INDEX IF NOT EXISTS "idx_record_ip" ON "Record"("IPAddress")')
        conn.execute('CREATE INDEX IF NOT EXISTS "idx_type_category" ON "Type"("Category")')

        conn.execute('''
            CREATE TABLE IF NOT EXISTS "Setting" (
                "Key"   TEXT NOT NULL PRIMARY KEY,
                "Value" TEXT NOT NULL
            )
        ''')
        conn.execute('''
            CREATE TABLE IF NOT EXISTS "MonitoredDelegate" (
                "TargetKey"   TEXT NOT NULL PRIMARY KEY,
                "Kind"        TEXT NOT NULL,
                "DisplayName" TEXT NOT NULL DEFAULT '',
                "Username"    TEXT NOT NULL DEFAULT '',
                "Enabled"     INTEGER NOT NULL DEFAULT 1
            )
        ''')
        conn.execute('''
            CREATE TABLE IF NOT EXISTS "MonitoredElement" (
                "ElementKey"  TEXT NOT NULL PRIMARY KEY,
                "NodeIndex"   INTEGER NOT NULL,
                "NodeName"    TEXT NOT NULL DEFAULT '',
                "ElementKind" TEXT NOT NULL,
                "ElementName" TEXT NOT NULL,
                "HwIndex"     INTEGER NOT NULL DEFAULT 0,
                "Enabled"     INTEGER NOT NULL DEFAULT 0
            )
        ''')
        conn.executemany(
            'INSERT OR IGNORE INTO "Setting" ("Key", "Value") VALUES (?, ?)',
            [("telemetry_enabled", "1"), ("track_ip_address", "1"), ("max_records", "50000"), ("track_all_delegates", "1")],
        )
        conn.executemany(
            'INSERT OR IGNORE INTO "Type" ("Name", "Category", "Severity", "Description", "Enabled") VALUES (?, ?, ?, ?, 1)',
            DEFAULT_TYPES,
        )
        conn.execute("COMMIT")
    except Exception:
        conn.execute("ROLLBACK")
        raise

ensure_schema()

def get_settings_map():
    out = {}
    for row in conn.execute('SELECT "Key", "Value" FROM "Setting"').fetchall():
        out[row["Key"]] = row["Value"]
    return out

def get_types_list():
    rows = conn.execute(
        'SELECT "ID", "Name", "Category", "Severity", "Description", "Enabled" FROM "Type" ORDER BY "Category" ASC, "ID" ASC'
    ).fetchall()
    return [
        {
            "id": r["ID"],
            "name": r["Name"],
            "category": r["Category"],
            "severity": r["Severity"],
            "description": r["Description"],
            "enabled": bool(r["Enabled"]),
        }
        for r in rows
    ]

def _append_window_filter(where, params, window):
    if window == "today":
        local_midnight = datetime.now().astimezone().replace(hour=0, minute=0, second=0, microsecond=0)
        window_start = local_midnight.astimezone(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
        where.append('r."Time" >= ?')
        params.append(window_start)
        return window_start
    delta_map = {
        "1h": timedelta(hours=1),
        "6h": timedelta(hours=6),
        "24h": timedelta(hours=24),
        "7d": timedelta(days=7),
        "30d": timedelta(days=30),
    }
    if window in delta_map:
        window_start = (datetime.now(timezone.utc) - delta_map[window]).strftime("%Y-%m-%dT%H:%M:%SZ")
        where.append('r."Time" >= ?')
        params.append(window_start)
        return window_start
    return ""

def _append_element_filters(where, params, req):
    items = []
    raw_list = req.get("elementFilters")
    if isinstance(raw_list, list):
        for item in raw_list:
            s = str(item or "").strip()
            if s and s not in items:
                items.append(s)
    single = str(req.get("elementFilter") or "").strip()
    if single and single not in items:
        items.append(single)
    if items:
        placeholders = ", ".join(["?"] * len(items))
        where.append(f'''t."Name" = 'Element State Changed' AND r."Subject" IN ({placeholders})''')
        params.extend(items)

def _append_target_filter(where, params, raw_tf):
    tf = str(raw_tf or "").strip()
    if not tf:
        return
    if tf.startswith("delegate:"):
        d_idx = tf.split(":", 1)[1].strip()
        where.append('(r."Value" LIKE ? OR r."Value" LIKE ? OR r."Value" LIKE ?)')
        params.append(f"%(node={d_idx},%")
        params.append(f"%(node={d_idx})%")
        params.append(f"%delegateNode={d_idx}%")
    elif tf.startswith("visual:"):
        vid = tf.split(":", 1)[1].strip()
        where.append('r."Value" LIKE ?')
        params.append(f"%({vid})%")
    elif tf.startswith("dashboard:"):
        dsl = tf.split(":", 1)[1].strip()
        where.append('r."Value" LIKE ?')
        params.append(f"%/u/{dsl}%")
    elif tf.startswith("numpad:"):
        nid = tf.split(":", 1)[1].strip()
        where.append('r."Value" LIKE ?')
        params.append(f"%({nid})%")
    else:
        where.append('r."Value" LIKE ?')
        params.append(f"%{tf}%")

def _parse_table_row(r):
    raw_subj = str(r["Subject"] or "").strip()
    raw_val = str(r["Value"] or "").strip()
    t_name = str(r["TypeName"] or "").strip()
    cat = str(r["Category"] or "").strip()
    sev = str(r["Severity"] or "").strip()
    src = str(r["Source"] or "").strip()
    ip_addr = str(r["IPAddress"] or "").strip()
    ts = str(r["Time"] or "").strip()

    user_val = ""
    um = re.search(r'user="([^"]*)"', raw_val)
    if um:
        user_val = um.group(1).strip()
    else:
        bm = re.search(r'(?:^|,\\s*)by=([^,]+)', raw_val)
        if bm:
            user_val = bm.group(1).strip()
        elif t_name != "Element State Changed" and not t_name.startswith("Node "):
            user_val = raw_subj

    target_val = ""
    target_kind = ""
    elem_kind = ""
    elem_name = ""
    node_idx = ""
    old_val = ""
    new_val = ""
    action_val = t_name
    details_val = raw_val

    dm = re.search(r'delegate="([^"]*)"(?:\\s*\\(node=(\\d+)[^)]*\\))?', raw_val)
    dnm = re.search(r'delegateNode=(\\d+)', raw_val)
    vm = re.search(r'visual="([^"]*)"', raw_val)
    dbm = re.search(r'dashboard="([^"]*)"(?:\\s*\\((/u/[A-Za-z0-9_-]+)\\))?', raw_val)
    dbp = re.search(r'dashboard=(/u/[A-Za-z0-9_-]+)', raw_val)
    npm = re.search(r'numpad="([^"]*)"', raw_val)

    if t_name == "Element State Changed":
        em = re.search(r'^node:(\\d+)\\s+(\\w+)\\s+"([^"]*)"$', raw_subj)
        if em:
            node_idx, elem_kind, elem_name = em.group(1), em.group(2), em.group(3)
            target_val = f'Node #{node_idx} · {elem_kind} "{elem_name}"'
            target_kind = elem_kind
        else:
            target_val = raw_subj
            target_kind = "element"
        if " -> " in raw_val:
            old_p, new_p = raw_val.split(" -> ", 1)
            old_val = old_p.strip()
            new_val = new_p.strip()
        else:
            new_val = raw_val
        if elem_kind in ("switch", "trigger"):
            if new_val == "1":
                action_val = "Turned ON"
            elif new_val == "0":
                action_val = "Turned OFF"
            else:
                action_val = "State Changed"
        else:
            action_val = "Value Changed"
        details_val = f"{old_val} -> {new_val}" if old_val != "" else new_val
    else:
        if dm:
            n_part = f" (Node #{dm.group(2)})" if dm.group(2) else ""
            target_val = f"Delegate: {dm.group(1)}{n_part}"
            target_kind = "delegate"
        elif dnm:
            tm = re.search(r'topic="([^"]*)"', raw_val)
            t_part = f" ({tm.group(1)})" if tm else ""
            target_val = f"Delegate #{dnm.group(1)}{t_part}"
            target_kind = "delegate"
        elif vm:
            target_val = f"2D Visual: {vm.group(1)}"
            target_kind = "viz2d"
        elif dbm:
            slug_part = f" ({dbm.group(2)})" if dbm.group(2) else ""
            target_val = f"Dashboard: {dbm.group(1)}{slug_part}"
            target_kind = "dashboard"
        elif dbp:
            target_val = f"Dashboard: {dbp.group(1)}"
            target_kind = "dashboard"
        elif npm:
            target_val = f"Numpad: {npm.group(1)}"
            target_kind = "numpad"
        elif t_name.startswith("Admin "):
            target_val = "Admin Console"
            target_kind = "admin"
        elif t_name.startswith("Node "):
            target_val = raw_subj
            target_kind = "node"

        if t_name == "User Access Delegate":
            action_val = "Delegate Activated (Login)"
            details_val = target_val or raw_val
        elif t_name == "Delegate Logged Out":
            action_val = "Logged Out"
            details_val = target_val or raw_val
        elif t_name == "Delegate Login Failed":
            action_val = "Login Failed"
        elif t_name == "Delegate Command Executed":
            action_val = "Command Executed"
            cm = re.search(r'cmd=(.+)$', raw_val)
            if cm:
                details_val = cm.group(1).strip()
        elif t_name == "Delegate Unauthorized Action":
            action_val = "Unauthorized Blocked"
            blkm = re.search(r'(blocked(?:Prog)?=[^,]+)', raw_val)
            if blkm:
                details_val = blkm.group(1).strip()
        elif t_name == "Numpad Unlocked":
            action_val = "Numpad Unlocked"
            tgm = re.search(r'target=([^,]+)', raw_val)
            if tgm:
                details_val = tgm.group(1).strip()
        elif t_name == "Numpad Phase Executed":
            action_val = "Phase Executed"
            cm = re.search(r'cmd=(.+)$', raw_val)
            if cm:
                details_val = cm.group(1).strip()
        elif t_name == "Numpad Unlock Failed":
            action_val = "PIN Failed"

    return {
        "id": r["ID"],
        "time": ts,
        "typeName": t_name,
        "category": cat,
        "severity": sev,
        "user": user_val,
        "subject": raw_subj,
        "target": target_val,
        "targetKind": target_kind,
        "action": action_val,
        "details": details_val,
        "elementKind": elem_kind,
        "elementName": elem_name,
        "nodeIndex": node_idx,
        "oldValue": old_val,
        "newValue": new_val,
        "source": src,
        "ipAddress": ip_addr,
    }

def handle_cmd(req):
    action = req.get("action")
    if action == "get_config":
        return {
            "ok": True,
            "settings": get_settings_map(),
            "types": get_types_list(),
        }
    elif action == "get_status":
        settings = get_settings_map()
        total_records = conn.execute('SELECT COUNT(*) FROM "Record"').fetchone()[0]
        unique_ips = conn.execute('''SELECT COUNT(DISTINCT "IPAddress") FROM "Record" WHERE "IPAddress" != '' ''').fetchone()[0]
        total_types = conn.execute('SELECT COUNT(*) FROM "Type"').fetchone()[0]
        enabled_types = conn.execute('SELECT COUNT(*) FROM "Type" WHERE "Enabled" = 1').fetchone()[0]
        last_record = conn.execute('SELECT "Time" FROM "Record" ORDER BY "ID" DESC LIMIT 1').fetchone()
        return {
            "ok": True,
            "telemetryEnabled": settings.get("telemetry_enabled", "1") == "1",
            "trackIpAddress": settings.get("track_ip_address", "1") == "1",
            "maxRecords": int(settings.get("max_records", "50000") or 50000),
            "totalRecords": total_records,
            "uniqueIpCount": unique_ips,
            "totalTypesCount": total_types,
            "enabledTypesCount": enabled_types,
            "lastEventTime": last_record[0] if last_record else "",
        }
    elif action == "record":
        settings = get_settings_map()
        if settings.get("telemetry_enabled", "1") != "1":
            return {"ok": True, "skipped": "telemetry_disabled"}
        event_name = str(req.get("typeName") or "").strip()
        if not event_name:
            return {"ok": False, "error": "Missing typeName"}
        row = conn.execute('SELECT "ID", "Enabled" FROM "Type" WHERE "Name" = ?', (event_name,)).fetchone()
        if row is None:
            conn.execute('INSERT OR IGNORE INTO "Type" ("Name", "Category", "Severity", "Description", "Enabled") VALUES (?, ?, ?, ?, 1)', (event_name, "SYSTEM", "INFO", ""))
            row = conn.execute('SELECT "ID", "Enabled" FROM "Type" WHERE "Name" = ?', (event_name,)).fetchone()
        if row is None or not row["Enabled"]:
            return {"ok": True, "skipped": "type_disabled"}
        track_ip = settings.get("track_ip_address", "1") == "1"
        ip_val = str(req.get("ipAddress") or "").strip() if track_ip else ""
        subject = str(req.get("subject") or "").strip()
        value = str(req.get("value") or "").strip()
        source = str(req.get("source") or "").strip()
        ts = str(req.get("time") or "").strip()
        conn.execute(
            'INSERT INTO "Record" ("Subject", "Value", "Type", "Source", "IPAddress", "Time") VALUES (?, ?, ?, ?, ?, ?)',
            (subject, value, row["ID"], source, ip_val, ts),
        )
        max_rec = 50000
        try:
            max_rec = int(settings.get("max_records", "50000") or 50000)
        except Exception:
            max_rec = 50000
        if max_rec > 0:
            total = conn.execute('SELECT COUNT(*) FROM "Record"').fetchone()[0]
            if total > max_rec:
                to_del = total - max_rec
                conn.execute('DELETE FROM "Record" WHERE "ID" IN (SELECT "ID" FROM "Record" ORDER BY "ID" ASC LIMIT ?)', (to_del,))
        return {"ok": True, "recorded": True}
    elif action == "update_settings":
        conn.execute("BEGIN IMMEDIATE")
        try:
            if "telemetryEnabled" in req and req["telemetryEnabled"] is not None:
                val = "1" if bool(req["telemetryEnabled"]) else "0"
                conn.execute('INSERT INTO "Setting" ("Key", "Value") VALUES ("telemetry_enabled", ?) ON CONFLICT("Key") DO UPDATE SET "Value"=excluded."Value"', (val,))
            if "trackIpAddress" in req and req["trackIpAddress"] is not None:
                val = "1" if bool(req["trackIpAddress"]) else "0"
                conn.execute('INSERT INTO "Setting" ("Key", "Value") VALUES ("track_ip_address", ?) ON CONFLICT("Key") DO UPDATE SET "Value"=excluded."Value"', (val,))
            if "maxRecords" in req and req["maxRecords"] is not None:
                mr = max(100, min(1000000, int(req["maxRecords"])))
                conn.execute('INSERT INTO "Setting" ("Key", "Value") VALUES ("max_records", ?) ON CONFLICT("Key") DO UPDATE SET "Value"=excluded."Value"', (str(mr),))
            enabled_map = req.get("enabledTypes")
            if isinstance(enabled_map, dict):
                for k, v in enabled_map.items():
                    flag = 1 if bool(v) else 0
                    if str(k).isdigit():
                        conn.execute('UPDATE "Type" SET "Enabled" = ? WHERE "ID" = ?', (flag, int(k)))
                    else:
                        conn.execute('UPDATE "Type" SET "Enabled" = ? WHERE "Name" = ?', (flag, str(k)))
            conn.execute("COMMIT")
        except Exception:
            conn.execute("ROLLBACK")
            raise
        return {
            "ok": True,
            "settings": get_settings_map(),
            "types": get_types_list(),
        }
    elif action == "query_records":
        where = []
        params = []
        if req.get("typeId"):
            where.append('r."Type" = ?')
            params.append(int(req["typeId"]))
        if req.get("category"):
            where.append('t."Category" = ?')
            params.append(str(req["category"]).strip())
        if req.get("severity"):
            where.append('t."Severity" = ?')
            params.append(str(req["severity"]).strip())
        if req.get("source"):
            where.append('r."Source" = ?')
            params.append(str(req["source"]).strip())
        if req.get("search"):
            q = "%" + str(req["search"]).strip() + "%"
            where.append('(r."Subject" LIKE ? OR r."Value" LIKE ? OR r."IPAddress" LIKE ? OR r."Source" LIKE ? OR t."Name" LIKE ?)')
            params.extend([q, q, q, q, q])
        where_sql = ("WHERE " + " AND ".join(where)) if where else ""
        limit = max(1, min(1000, int(req.get("limit") or 100)))
        offset = max(0, int(req.get("offset") or 0))
        total = conn.execute(f'SELECT COUNT(*) FROM "Record" r JOIN "Type" t ON r."Type" = t."ID" {where_sql}', params).fetchone()[0]
        rows = conn.execute(
            f'''
            SELECT r."ID", r."Subject", r."Value", r."Type" AS "TypeId", t."Name" AS "TypeName",
                   t."Category", t."Severity", r."Source", r."IPAddress", r."Time"
            FROM "Record" r
            JOIN "Type" t ON r."Type" = t."ID"
            {where_sql}
            ORDER BY r."ID" DESC
            LIMIT ? OFFSET ?
            ''',
            params + [limit, offset],
        ).fetchall()
        records = [
            {
                "id": r["ID"],
                "subject": r["Subject"] or "",
                "value": r["Value"] or "",
                "typeId": r["TypeId"],
                "typeName": r["TypeName"],
                "category": r["Category"],
                "severity": r["Severity"],
                "source": r["Source"] or "",
                "ipAddress": r["IPAddress"] or "",
                "time": r["Time"],
            }
            for r in rows
        ]
        return {"ok": True, "total": total, "records": records}
    elif action == "clear_records":
        conn.execute('DELETE FROM "Record"')
        return {"ok": True}
    elif action == "get_targets":
        settings = get_settings_map()
        d_rows = conn.execute('SELECT "TargetKey", "Kind", "DisplayName", "Username", "Enabled" FROM "MonitoredDelegate"').fetchall()
        e_rows = conn.execute('SELECT "ElementKey", "NodeIndex", "NodeName", "ElementKind", "ElementName", "HwIndex", "Enabled" FROM "MonitoredElement"').fetchall()
        return {
            "ok": True,
            "trackAllDelegates": settings.get("track_all_delegates", "1") != "0",
            "monitoredDelegates": {
                r["TargetKey"]: {
                    "targetKey": r["TargetKey"],
                    "kind": r["Kind"],
                    "displayName": r["DisplayName"],
                    "username": r["Username"],
                    "enabled": bool(r["Enabled"]),
                }
                for r in d_rows
            },
            "monitoredElements": {
                r["ElementKey"]: {
                    "elementKey": r["ElementKey"],
                    "nodeIndex": r["NodeIndex"],
                    "nodeName": r["NodeName"],
                    "elementKind": r["ElementKind"],
                    "elementName": r["ElementName"],
                    "hwIndex": r["HwIndex"],
                    "enabled": bool(r["Enabled"]),
                }
                for r in e_rows
            },
        }
    elif action == "save_targets":
        conn.execute("BEGIN IMMEDIATE")
        try:
            if "trackAllDelegates" in req and req["trackAllDelegates"] is not None:
                val = "1" if bool(req["trackAllDelegates"]) else "0"
                conn.execute('INSERT INTO "Setting" ("Key", "Value") VALUES ("track_all_delegates", ?) ON CONFLICT("Key") DO UPDATE SET "Value"=excluded."Value"', (val,))
            delegates = req.get("delegates")
            if isinstance(delegates, list):
                for d in delegates:
                    if not isinstance(d, dict) or not d.get("targetKey"):
                        continue
                    conn.execute(
                        '''INSERT INTO "MonitoredDelegate" ("TargetKey", "Kind", "DisplayName", "Username", "Enabled")
                           VALUES (?, ?, ?, ?, ?)
                           ON CONFLICT("TargetKey") DO UPDATE SET
                             "Kind"=excluded."Kind",
                             "DisplayName"=excluded."DisplayName",
                             "Username"=excluded."Username",
                             "Enabled"=excluded."Enabled"''',
                        (
                            str(d.get("targetKey")).strip(),
                            str(d.get("kind") or "DELEGATE").strip(),
                            str(d.get("displayName") or "").strip(),
                            str(d.get("username") or "").strip(),
                            1 if bool(d.get("enabled")) else 0,
                        ),
                    )
            elements = req.get("elements")
            if isinstance(elements, list):
                for el in elements:
                    if not isinstance(el, dict) or not el.get("elementKey"):
                        continue
                    conn.execute(
                        '''INSERT INTO "MonitoredElement" ("ElementKey", "NodeIndex", "NodeName", "ElementKind", "ElementName", "HwIndex", "Enabled")
                           VALUES (?, ?, ?, ?, ?, ?, ?)
                           ON CONFLICT("ElementKey") DO UPDATE SET
                             "NodeIndex"=excluded."NodeIndex",
                             "NodeName"=excluded."NodeName",
                             "ElementKind"=excluded."ElementKind",
                             "ElementName"=excluded."ElementName",
                             "HwIndex"=excluded."HwIndex",
                             "Enabled"=excluded."Enabled"''',
                        (
                            str(el.get("elementKey")).strip(),
                            int(el.get("nodeIndex") or 0),
                            str(el.get("nodeName") or "").strip(),
                            str(el.get("elementKind") or "").strip(),
                            str(el.get("elementName") or "").strip(),
                            int(el.get("hwIndex") or 0),
                            1 if bool(el.get("enabled")) else 0,
                        ),
                    )
            conn.execute("COMMIT")
        except Exception:
            conn.execute("ROLLBACK")
            raise
        return {"ok": True}
    elif action == "get_analytics":
        window = str(req.get("window") or "24h").strip().lower()
        bucket = str(req.get("bucket") or "auto").strip().lower()
        scope = str(req.get("scope") or "").strip().lower()
        if scope not in ("element", "events"):
            scope = "full"
        agg_mode = str(req.get("agg") or "none").strip().lower()
        if agg_mode not in ("none", "line_bucket", "element_summary"):
            agg_mode = "none"
        if bucket not in ("minute", "hour", "day"):
            if window in ("1h", "6h"):
                bucket = "minute"
            elif window in ("24h", "today"):
                bucket = "hour"
            else:
                bucket = "day"

        where = []
        params = []
        window_start = _append_window_filter(where, params, window)
        if req.get("category"):
            where.append('t."Category" = ?')
            params.append(str(req["category"]).strip())
        if req.get("typeName"):
            where.append('t."Name" = ?')
            params.append(str(req["typeName"]).strip())
        if req.get("subject"):
            where.append('r."Subject" = ?')
            params.append(str(req["subject"]).strip())
        if req.get("ipAddress"):
            where.append('r."IPAddress" = ?')
            params.append(str(req["ipAddress"]).strip())
        _append_element_filters(where, params, req)
        if req.get("targetFilter"):
            _append_target_filter(where, params, req.get("targetFilter"))

        where_sql = ("WHERE " + " AND ".join(where)) if where else ""

        if bucket == "minute":
            bucket_expr = '''substr(r."Time", 1, 16) || ':00Z' '''
        elif bucket == "hour":
            bucket_expr = '''substr(r."Time", 1, 13) || ':00:00Z' '''
        else:
            bucket_expr = 'substr(r."Time", 1, 10)'

        summary_row = conn.execute(
            f'''
            SELECT COUNT(*) AS total,
                   COALESCE(MAX(r."ID"), 0) AS max_id,
                   COUNT(DISTINCT CASE WHEN COALESCE(r."Subject", '') != '' THEN r."Subject" END) AS subjects,
                   COUNT(DISTINCT CASE WHEN COALESCE(r."IPAddress", '') != '' THEN r."IPAddress" END) AS ips,
                   COUNT(DISTINCT t."ID") AS types
            FROM "Record" r
            JOIN "Type" t ON r."Type" = t."ID"
            {where_sql}
            ''',
            params,
        ).fetchone()

        elem_meta_row = None
        if scope != "events":
            elem_where = list(where)
            elem_where.append('''t."Name" = 'Element State Changed' ''')
            elem_where_sql = "WHERE " + " AND ".join(elem_where)
            elem_meta_row = conn.execute(
                f'''
                SELECT COUNT(*) AS cnt, COALESCE(MAX(r."ID"), 0) AS max_id
                FROM "Record" r
                JOIN "Type" t ON r."Type" = t."ID"
                {elem_where_sql}
                ''',
                params,
            ).fetchone()

        prior_max_id = 0
        if window_start and scope != "events":
            target_ef = sorted({
                str(x or "").strip()
                for x in (list(req.get("elementFilters") or []) + [req.get("elementFilter")])
                if str(x or "").strip()
            })
            if target_ef:
                ph = ", ".join(["?"] * len(target_ef))
                pm_row = conn.execute(
                    f'''
                    SELECT COALESCE(MAX(r."ID"), 0) AS max_id
                    FROM "Record" r
                    JOIN "Type" t ON r."Type" = t."ID"
                    WHERE t."Name" = 'Element State Changed'
                      AND r."Time" < ?
                      AND r."Subject" IN ({ph})
                    ''',
                    [window_start] + target_ef,
                ).fetchone()
                prior_max_id = pm_row["max_id"] if pm_row else 0

        ws_bucket_sig = window_start[:16] if window in ("1h", "6h", "24h", "today") else window_start[:10]
        latest_elem_id = int(elem_meta_row["max_id"] or 0) if elem_meta_row else 0
        try:
            since_id = int(req.get("sinceId") or 0)
        except Exception:
            since_id = 0
        etag_parts = [
            scope,
            agg_mode,
            window,
            bucket,
            ws_bucket_sig,
        ]
        if scope != "element":
            etag_parts.append(str(summary_row["total"]))
            etag_parts.append(str(summary_row["max_id"]))
        etag_parts.extend([
            str(elem_meta_row["cnt"] if elem_meta_row else 0),
            str(latest_elem_id),
            str(prior_max_id),
            str(req.get("category") or ""),
            str(req.get("typeName") or ""),
            str(req.get("subject") or ""),
            str(req.get("ipAddress") or ""),
            str(req.get("targetFilter") or ""),
            ",".join(sorted(str(x or "").strip() for x in (list(req.get("elementFilters") or []) + [req.get("elementFilter")]) if str(x or "").strip())),
        ])
        etag_src = "|".join(etag_parts)
        computed_etag = hashlib.sha256(etag_src.encode("utf-8")).hexdigest()[:16]
        weak_etag = f'W/"{computed_etag}"'
        client_inm = str(req.get("ifNoneMatch") or "").strip()
        if client_inm.startswith("W/"):
            client_inm = client_inm[2:].strip()
        client_inm = client_inm.strip('"')
        if client_inm and client_inm == computed_etag:
            return {"ok": True, "notModified": True, "etag": weak_etag}

        if scope == "element" and since_id > 0 and elem_meta_row is not None and latest_elem_id >= since_id:
            delta_where = list(where)
            delta_where.append('''t."Name" = 'Element State Changed' ''')
            delta_where.append('r."ID" > ?')
            delta_where_sql = "WHERE " + " AND ".join(delta_where)
            delta_rows = conn.execute(
                f'''
                SELECT r."ID", r."Subject", r."Value", r."Time"
                FROM "Record" r
                JOIN "Type" t ON r."Type" = t."ID"
                {delta_where_sql}
                ORDER BY r."ID" ASC
                LIMIT 501
                ''',
                params + [since_id],
            ).fetchall()
            if len(delta_rows) <= 500:
                delta_transitions = []
                for er in delta_rows:
                    raw_val = str(er["Value"] or "")
                    old_v, new_v = ("", raw_val)
                    if " -> " in raw_val:
                        old_v, new_v = raw_val.split(" -> ", 1)
                    num_val = None
                    try:
                        head_tok = new_v.strip().split(" ", 1)[0]
                        num_val = float(head_tok)
                    except Exception:
                        num_val = None
                    delta_transitions.append({
                        "id": er["ID"],
                        "element": er["Subject"] or "",
                        "oldValue": old_v.strip(),
                        "newValue": new_v.strip(),
                        "numericValue": num_val,
                        "time": er["Time"],
                    })
                return {
                    "ok": True,
                    "delta": True,
                    "etag": weak_etag,
                    "latestElementId": latest_elem_id,
                    "summary": {
                        "window": window,
                        "bucket": bucket,
                        "windowStart": window_start,
                        "windowEnd": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
                    },
                    "elementTransitions": delta_transitions,
                }

        timeline_rows = []
        type_rows = []
        cat_rows = []
        sev_rows = []
        actor_rows = []
        subj_opts = []
        ip_opts = []
        if scope != "element":
            timeline_rows = conn.execute(
                f'''
                SELECT {bucket_expr} AS bucket_time, t."Category", t."Name" AS type_name, COUNT(*) AS cnt
                FROM "Record" r
                JOIN "Type" t ON r."Type" = t."ID"
                {where_sql}
                GROUP BY bucket_time, t."Category", t."Name"
                ORDER BY bucket_time ASC
                LIMIT 2500
                ''',
                params,
            ).fetchall()

            type_rows = conn.execute(
                f'''
                SELECT t."Name" AS type_name, t."Category", t."Severity", COUNT(*) AS cnt
                FROM "Record" r
                JOIN "Type" t ON r."Type" = t."ID"
                {where_sql}
                GROUP BY t."ID", t."Name", t."Category", t."Severity"
                ORDER BY cnt DESC, t."Name" ASC
                LIMIT 50
                ''',
                params,
            ).fetchall()

            cat_rows = conn.execute(
                f'''
                SELECT t."Category", COUNT(*) AS cnt
                FROM "Record" r
                JOIN "Type" t ON r."Type" = t."ID"
                {where_sql}
                GROUP BY t."Category"
                ORDER BY cnt DESC
                ''',
                params,
            ).fetchall()

            sev_rows = conn.execute(
                f'''
                SELECT t."Severity", COUNT(*) AS cnt
                FROM "Record" r
                JOIN "Type" t ON r."Type" = t."ID"
                {where_sql}
                GROUP BY t."Severity"
                ORDER BY cnt DESC
                ''',
                params,
            ).fetchall()

            actor_rows = conn.execute(
                f'''
                SELECT COALESCE(NULLIF(r."Subject", ''), '(none)') AS subj,
                       COALESCE(NULLIF(r."IPAddress", ''), '(local/internal)') AS ip,
                       COALESCE(NULLIF(r."Source", ''), 'SYSTEM') AS src,
                       t."Name" AS type_name,
                       COUNT(*) AS cnt
                FROM "Record" r
                JOIN "Type" t ON r."Type" = t."ID"
                {where_sql}
                GROUP BY subj, ip, src, t."Name"
                ORDER BY cnt DESC
                LIMIT 100
                ''',
                params,
            ).fetchall()

            subj_opts = [
                r[0] for r in conn.execute(
                    '''SELECT DISTINCT r."Subject" FROM "Record" r WHERE COALESCE(r."Subject", '') != '' ORDER BY r."Subject" ASC LIMIT 200'''
                ).fetchall()
            ]
            ip_opts = [
                r[0] for r in conn.execute(
                    '''SELECT DISTINCT r."IPAddress" FROM "Record" r WHERE COALESCE(r."IPAddress", '') != '' ORDER BY r."IPAddress" ASC LIMIT 200'''
                ).fetchall()
            ]

        element_transitions = []
        element_summary = []
        prior_element_states = {}
        if scope != "events":
            elem_where = list(where)
            elem_where.append('''t."Name" = 'Element State Changed' ''')
            elem_where_sql = "WHERE " + " AND ".join(elem_where)
            if agg_mode == "element_summary":
                sum_rows = conn.execute(
                    f'''
                    SELECT r."Subject", r."Value"
                    FROM "Record" r
                    JOIN "Type" t ON r."Type" = t."ID"
                    {elem_where_sql}
                    ORDER BY r."ID" DESC
                    LIMIT 10000
                    ''',
                    params,
                ).fetchall()
                agg_by_subj = {}
                for er in sum_rows:
                    subj = str(er["Subject"] or "")
                    if not subj:
                        continue
                    entry = agg_by_subj.get(subj)
                    if entry is None:
                        entry = {"element": subj, "count": 0, "sum": 0.0, "numCount": 0, "minValue": None, "maxValue": None}
                        agg_by_subj[subj] = entry
                    entry["count"] += 1
                    raw_val = str(er["Value"] or "")
                    new_v = raw_val.split(" -> ", 1)[1] if " -> " in raw_val else raw_val
                    try:
                        nv = float(new_v.strip().split(" ", 1)[0])
                        entry["sum"] += nv
                        entry["numCount"] += 1
                        if entry["minValue"] is None or nv < entry["minValue"]:
                            entry["minValue"] = nv
                        if entry["maxValue"] is None or nv > entry["maxValue"]:
                            entry["maxValue"] = nv
                    except Exception:
                        pass
                for entry in agg_by_subj.values():
                    nc = entry.pop("numCount")
                    s_val = entry.pop("sum")
                    entry["avgValue"] = round(s_val / nc, 3) if nc > 0 else None
                    element_summary.append(entry)
                element_summary.sort(key=lambda x: x["count"], reverse=True)
            else:
                elem_rows = conn.execute(
                    f'''
                    SELECT r."ID", r."Subject", r."Value", r."Time"
                    FROM "Record" r
                    JOIN "Type" t ON r."Type" = t."ID"
                    {elem_where_sql}
                    ORDER BY r."ID" DESC
                    LIMIT 2000
                    ''',
                    params,
                ).fetchall()

                if agg_mode == "line_bucket" and len(elem_rows) > 300:
                    bucket_map = {}
                    latest_by_subj = {}
                    for er in reversed(elem_rows):
                        subj = str(er["Subject"] or "")
                        ts_str = str(er["Time"] or "")
                        raw_val = str(er["Value"] or "")
                        old_v, new_v = ("", raw_val)
                        if " -> " in raw_val:
                            old_v, new_v = raw_val.split(" -> ", 1)
                        num_val = None
                        try:
                            num_val = float(new_v.strip().split(" ", 1)[0])
                        except Exception:
                            num_val = None
                        row_obj = {
                            "id": er["ID"],
                            "element": subj,
                            "oldValue": old_v.strip(),
                            "newValue": new_v.strip(),
                            "numericValue": num_val,
                            "time": ts_str,
                        }
                        latest_by_subj[subj] = row_obj
                        if window in ("1h", "6h"):
                            b_key = ts_str[:16] + ":00Z" if len(ts_str) >= 16 else ts_str
                        elif window in ("24h", "today"):
                            b_key = ts_str[:15] + "0:00Z" if len(ts_str) >= 16 else ts_str
                        else:
                            b_key = ts_str[:13] + ":00:00Z" if len(ts_str) >= 13 else ts_str
                        k = (b_key, subj)
                        acc = bucket_map.get(k)
                        if acc is None:
                            bucket_map[k] = {
                                "id": er["ID"],
                                "element": subj,
                                "oldValue": old_v.strip(),
                                "newValue": new_v.strip(),
                                "sum": num_val if num_val is not None else 0.0,
                                "cnt": 1 if num_val is not None else 0,
                                "totalCnt": 1,
                                "time": b_key,
                            }
                        else:
                            acc["id"] = er["ID"]
                            acc["newValue"] = new_v.strip()
                            acc["totalCnt"] += 1
                            if num_val is not None:
                                acc["sum"] += num_val
                                acc["cnt"] += 1
                    for acc in bucket_map.values():
                        avg_num = round(acc["sum"] / acc["cnt"], 2) if acc["cnt"] > 0 else None
                        element_transitions.append({
                            "id": acc["id"],
                            "element": acc["element"],
                            "oldValue": acc["oldValue"],
                            "newValue": acc["newValue"],
                            "numericValue": avg_num,
                            "time": acc["time"],
                        })
                    seen_ids = {t["id"] for t in element_transitions}
                    for subj, latest_obj in latest_by_subj.items():
                        if latest_obj["id"] not in seen_ids:
                            element_transitions.append(latest_obj)
                    element_transitions.sort(key=lambda t: (t["time"], t["id"]))
                else:
                    for er in reversed(elem_rows):
                        raw_val = str(er["Value"] or "")
                        old_v, new_v = ("", raw_val)
                        if " -> " in raw_val:
                            old_v, new_v = raw_val.split(" -> ", 1)
                        num_val = None
                        try:
                            head_tok = new_v.strip().split(" ", 1)[0]
                            num_val = float(head_tok)
                        except Exception:
                            num_val = None
                        element_transitions.append({
                            "id": er["ID"],
                            "element": er["Subject"] or "",
                            "oldValue": old_v.strip(),
                            "newValue": new_v.strip(),
                            "numericValue": num_val,
                            "time": er["Time"],
                        })

            if window_start and agg_mode == "none":
                target_subjects = set()
                raw_ef_list = req.get("elementFilters")
                if isinstance(raw_ef_list, list):
                    for item in raw_ef_list:
                        s = str(item or "").strip()
                        if s:
                            target_subjects.add(s)
                single_ef = str(req.get("elementFilter") or "").strip()
                if single_ef:
                    target_subjects.add(single_ef)
                for er in elem_rows:
                    if er["Subject"]:
                        target_subjects.add(str(er["Subject"]))

                if target_subjects:
                    subj_list = sorted(target_subjects)
                    ph = ", ".join(["?"] * len(subj_list))
                    prior_rows = conn.execute(
                        f'''
                        SELECT r."Subject", r."Value", r."Time"
                        FROM "Record" r
                        WHERE r."ID" IN (
                            SELECT MAX(r2."ID")
                            FROM "Record" r2
                            JOIN "Type" t2 ON r2."Type" = t2."ID"
                            WHERE t2."Name" = 'Element State Changed'
                              AND r2."Time" < ?
                              AND r2."Subject" IN ({ph})
                            GROUP BY r2."Subject"
                        )
                        ''',
                        [window_start] + subj_list,
                    ).fetchall()
                    for pr in prior_rows:
                        raw_val = str(pr["Value"] or "")
                        new_v = raw_val.split(" -> ", 1)[1].strip() if " -> " in raw_val else raw_val.strip()
                        num_val = None
                        try:
                            num_val = float(new_v.split(" ", 1)[0])
                        except Exception:
                            num_val = None
                        prior_element_states[str(pr["Subject"])] = {
                            "value": new_v,
                            "numericValue": num_val,
                            "time": pr["Time"],
                        }

        return {
            "ok": True,
            "etag": weak_etag,
            "latestElementId": latest_elem_id,
            "summary": {
                "totalMatching": summary_row["total"],
                "uniqueSubjects": summary_row["subjects"],
                "uniqueIps": summary_row["ips"],
                "activeTypes": summary_row["types"],
                "window": window,
                "bucket": bucket,
                "windowStart": window_start,
                "windowEnd": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
            },
            "timeline": [
                {"time": r["bucket_time"], "category": r["Category"], "typeName": r["type_name"], "count": r["cnt"]}
                for r in timeline_rows
            ],
            "byEventType": [
                {"typeName": r["type_name"], "category": r["Category"], "severity": r["Severity"], "count": r["cnt"]}
                for r in type_rows
            ],
            "byCategory": [{"category": r["Category"], "count": r["cnt"]} for r in cat_rows],
            "bySeverity": [{"severity": r["Severity"], "count": r["cnt"]} for r in sev_rows],
            "byActorIp": [
                {"subject": r["subj"], "ipAddress": r["ip"], "source": r["src"], "typeName": r["type_name"], "count": r["cnt"]}
                for r in actor_rows
            ],
            "elementTransitions": element_transitions,
            "elementSummary": element_summary,
            "priorElementStates": prior_element_states,
            "filterOptions": {
                "subjects": subj_opts,
                "ipAddresses": ip_opts,
            },
        }
    elif action == "get_analytics_table":
        table_mode = str(req.get("tableMode") or "user_activity").strip().lower()
        if table_mode not in ("delegate_logins", "user_activity", "element_changes", "system_events"):
            table_mode = "user_activity"
        window = str(req.get("window") or "24h").strip().lower()
        limit = max(1, min(500, int(req.get("limit") or 50)))

        where = []
        params = []
        window_start = _append_window_filter(where, params, window)

        if table_mode == "delegate_logins":
            where.append('''t."Name" IN ('User Access Delegate', 'Delegate Logged Out', 'Delegate Login Failed', 'Numpad Unlocked', 'Numpad Unlock Failed')''')
        elif table_mode == "user_activity":
            scope = str(req.get("activityScope") or "all").strip().lower()
            if scope == "logins":
                where.append('''t."Name" IN ('User Access Delegate', 'Delegate Logged Out', 'Delegate Login Failed', 'Admin Logged In', 'Admin Logged Out', 'Numpad Unlocked', 'Numpad Unlock Failed')''')
            elif scope == "commands":
                where.append('''t."Name" IN ('Delegate Command Executed', 'Numpad Phase Executed', 'Live Admin Command Applied', 'Script Saved', 'Node Added', 'Node Edited', 'Node Removed', 'AI Tool Executed')''')
            elif scope == "security":
                where.append('''t."Name" IN ('Delegate Login Failed', 'Delegate Unauthorized Action', 'Numpad Unlock Failed', 'Admin Login Failed', 'Unauthorized Request')''')
            else:
                where.append('''(t."Category" IN ('AUTH', 'DELEGATE') OR t."Name" IN ('Numpad Phase Executed', 'Live Admin Command Applied', 'Script Saved', 'Node Added', 'Node Edited', 'Node Removed', 'AI Tool Executed'))''')
        elif table_mode == "element_changes":
            where.append('''t."Name" = 'Element State Changed' ''')
            el_filter = str(req.get("elementFilter") or "").strip()
            el_kind = str(req.get("elementKind") or "all").strip().lower()
            if el_filter:
                where.append('r."Subject" = ?')
                params.append(el_filter)
            elif el_kind in ("switch", "signal", "sensor", "trigger", "list"):
                where.append('r."Subject" LIKE ?')
                params.append(f'% {el_kind} "%')
        elif table_mode == "system_events":
            cat = str(req.get("category") or "").strip()
            if cat:
                where.append('t."Category" = ?')
                params.append(cat)

        if req.get("userFilter"):
            uf = str(req["userFilter"]).strip()
            where.append('(r."Subject" = ? OR r."Value" LIKE ? OR r."Value" LIKE ?)')
            params.extend([uf, f'%user="{uf}"%', f'%, by={uf}%'])
        if req.get("targetFilter"):
            _append_target_filter(where, params, req.get("targetFilter"))
        if req.get("ipAddress"):
            where.append('r."IPAddress" = ?')
            params.append(str(req["ipAddress"]).strip())
        if req.get("search"):
            q = "%" + str(req["search"]).strip() + "%"
            where.append('(r."Subject" LIKE ? OR r."Value" LIKE ? OR t."Name" LIKE ? OR r."IPAddress" LIKE ? OR r."Source" LIKE ?)')
            params.extend([q, q, q, q, q])

        where_sql = ("WHERE " + " AND ".join(where)) if where else ""
        total_cnt = conn.execute(
            f'SELECT COUNT(*) FROM "Record" r JOIN "Type" t ON r."Type" = t."ID" {where_sql}',
            params,
        ).fetchone()[0]
        rows = conn.execute(
            f'''
            SELECT r."ID", r."Subject", r."Value", t."Name" AS "TypeName",
                   t."Category", t."Severity", r."Source", r."IPAddress", r."Time"
            FROM "Record" r
            JOIN "Type" t ON r."Type" = t."ID"
            {where_sql}
            ORDER BY r."ID" DESC
            LIMIT ?
            ''',
            params + [limit],
        ).fetchall()

        return {
            "ok": True,
            "tableMode": table_mode,
            "window": window,
            "windowStart": window_start,
            "totalMatching": total_cnt,
            "rows": [_parse_table_row(r) for r in rows],
        }
    return {"ok": False, "error": f"Unknown action: {action}"}

for line in sys.stdin:
    line = line.strip()
    if not line:
        continue
    try:
        req = json.loads(line)
        res = handle_cmd(req)
    except Exception as e:
        res = {"ok": False, "error": str(e)}
    sys.stdout.write(json.dumps(res) + "\\n")
    sys.stdout.flush()
""";

	private final ObjectMapper objectMapper = new ObjectMapper();
	private final ExecutorService dbExecutor = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "forge-node-monitor-db");
		t.setDaemon(true);
		return t;
	});

	private final Map<String, Boolean> enabledTypeCache = new ConcurrentHashMap<>();
	private final Map<String, Boolean> monitoredDelegateCache = new ConcurrentHashMap<>();
	private volatile boolean telemetryEnabledCache = true;
	private volatile boolean trackIpCache = true;
	private volatile boolean trackAllDelegatesCache = true;

	private Process workerProcess;
	private BufferedWriter workerStdin;
	private BufferedReader workerStdout;

	@org.springframework.beans.factory.annotation.Autowired(required = false)
	private TokenService tokenService;

	@Value("${admin.username:}")
	private String configuredAdminUsername;

	public MonitorService() {
		dbExecutor.submit(() -> {
			try {
				refreshCacheLocked();
			} catch (Exception ignored) {
			}
		});
	}

	@PreDestroy
	public void shutdown() {
		dbExecutor.shutdownNow();
		stopWorkerProcess();
	}

	private Path resolveProjectRoot() {
		Path cwd = Paths.get("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && cwd != null; i++) {
			if (Files.isDirectory(cwd.resolve("SHARED")) || Files.isDirectory(cwd.resolve("AAU"))) {
				return cwd;
			}
			cwd = cwd.getParent();
		}
		return Paths.get("").toAbsolutePath().normalize();
	}

	public Path resolveDbPath() {
		return resolveProjectRoot().resolve("SHARED").resolve("monitor.sql").toAbsolutePath().normalize();
	}

	private void ensureWorkerStarted() throws Exception {
		if (workerProcess != null && workerProcess.isAlive() && workerStdin != null && workerStdout != null) {
			return;
		}
		stopWorkerProcess();
		Path dbPath = resolveDbPath();
		Files.createDirectories(dbPath.getParent());
		ProcessBuilder pb = new ProcessBuilder("python3", "-u", "-c", PYTHON_WORKER_SCRIPT, dbPath.toString());
		pb.redirectErrorStream(false);
		workerProcess = pb.start();
		workerStdin = new BufferedWriter(new OutputStreamWriter(workerProcess.getOutputStream(), StandardCharsets.UTF_8));
		workerStdout = new BufferedReader(new InputStreamReader(workerProcess.getInputStream(), StandardCharsets.UTF_8));
	}

	private void stopWorkerProcess() {
		try {
			if (workerStdin != null) workerStdin.close();
		} catch (Exception ignored) {
		}
		try {
			if (workerStdout != null) workerStdout.close();
		} catch (Exception ignored) {
		}
		if (workerProcess != null) {
			workerProcess.destroy();
			try {
				if (!workerProcess.waitFor(800, TimeUnit.MILLISECONDS)) {
					workerProcess.destroyForcibly();
				}
			} catch (InterruptedException ignored) {
				Thread.currentThread().interrupt();
			}
		}
		workerProcess = null;
		workerStdin = null;
		workerStdout = null;
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> callWorkerLocked(Map<String, Object> request) throws Exception {
		ensureWorkerStarted();
		String json = objectMapper.writeValueAsString(request);
		workerStdin.write(json);
		workerStdin.newLine();
		workerStdin.flush();
		String line = workerStdout.readLine();
		if (line == null) {
			stopWorkerProcess();
			ensureWorkerStarted();
			workerStdin.write(json);
			workerStdin.newLine();
			workerStdin.flush();
			line = workerStdout.readLine();
		}
		if (line == null) {
			throw new IllegalStateException("Monitor SQLite worker returned EOF");
		}
		return objectMapper.readValue(line, LinkedHashMap.class);
	}

	@SuppressWarnings("unchecked")
	private void refreshCacheLocked() throws Exception {
		Map<String, Object> cfg = callWorkerLocked(Map.of("action", "get_config"));
		if (Boolean.TRUE.equals(cfg.get("ok"))) {
			if (cfg.get("settings") instanceof Map<?, ?> s) {
				telemetryEnabledCache = !"0".equals(String.valueOf(s.get("telemetry_enabled")));
				trackIpCache = !"0".equals(String.valueOf(s.get("track_ip_address")));
			}
			if (cfg.get("types") instanceof List<?> list) {
				for (Object o : list) {
					if (o instanceof Map<?, ?> t) {
						String name = String.valueOf(t.get("name"));
						boolean enabled = Boolean.TRUE.equals(t.get("enabled"));
						enabledTypeCache.put(name, enabled);
					}
				}
			}
		}
		Map<String, Object> targets = callWorkerLocked(Map.of("action", "get_targets"));
		if (Boolean.TRUE.equals(targets.get("ok"))) {
			trackAllDelegatesCache = !Boolean.FALSE.equals(targets.get("trackAllDelegates"));
			monitoredDelegateCache.clear();
			if (targets.get("monitoredDelegates") instanceof Map<?, ?> mdMap) {
				for (Map.Entry<?, ?> e : mdMap.entrySet()) {
					if (e.getValue() instanceof Map<?, ?> item) {
						monitoredDelegateCache.put(String.valueOf(e.getKey()), Boolean.TRUE.equals(item.get("enabled")));
					}
				}
			}
		}
	}

	public boolean isDelegateMonitored(String targetKey) {
		if (!telemetryEnabledCache) {
			return false;
		}
		if (targetKey == null || targetKey.isBlank()) {
			return trackAllDelegatesCache;
		}
		Boolean explicit = monitoredDelegateCache.get(targetKey);
		if (trackAllDelegatesCache) {
			return !Boolean.FALSE.equals(explicit);
		}
		return Boolean.TRUE.equals(explicit);
	}

	public static HttpServletRequest currentRequest() {
		if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
			return attrs.getRequest();
		}
		return null;
	}

	public static String extractClientIp(HttpServletRequest request) {
		if (request == null) {
			return "";
		}
		String xff = request.getHeader("X-Forwarded-For");
		if (xff != null && !xff.isBlank()) {
			String first = xff.split(",")[0].trim();
			if (!first.isEmpty() && !"unknown".equalsIgnoreCase(first)) {
				return normalizeIp(first);
			}
		}
		String realIp = request.getHeader("X-Real-IP");
		if (realIp != null && !realIp.isBlank() && !"unknown".equalsIgnoreCase(realIp.trim())) {
			return normalizeIp(realIp.trim());
		}
		return normalizeIp(request.getRemoteAddr());
	}

	private static String normalizeIp(String raw) {
		if (raw == null) return "";
		String ip = raw.trim();
		if ("0:0:0:0:0:0:0:1".equals(ip) || "::1".equals(ip)) {
			return "127.0.0.1";
		}
		return ip;
	}

	public static String detectAdminSource(HttpServletRequest request) {
		if (request == null) {
			return "WEB_UI";
		}
		String appHeader = request.getHeader("X-Forge-Client");
		if (appHeader != null && !appHeader.isBlank()) {
			return appHeader.trim();
		}
		return "WEB_UI";
	}

	public static String detectDelegateSource(HttpServletRequest request, String fallback) {
		if (request == null) {
			return fallback;
		}
		String ua = request.getHeader("User-Agent");
		if (ua != null) {
			String lower = ua.toLowerCase(Locale.ROOT);
			if (lower.contains("okhttp") || lower.contains("dalvik") || lower.contains("android")) {
				return "DELEGATE_ANDROID";
			}
		}
		return fallback;
	}

	public String resolveAdminActor(HttpServletRequest request) {
		if (request != null && tokenService != null) {
			String sub = tokenService.validateAndGetSubject(AuthController.extractToken(request));
			if (sub != null && !sub.isBlank()) {
				return sub;
			}
		}
		return request == null ? "system" : "admin";
	}

	public void recordAdminAction(String typeName, String value) {
		HttpServletRequest req = currentRequest();
		String actor = resolveAdminActor(req);
		String source = req == null ? "SYSTEM" : detectAdminSource(req);
		recordEvent(typeName, actor, value, source, extractClientIp(req));
	}

	public void recordAdminEvent(String typeName, String subject, String value) {
		HttpServletRequest req = currentRequest();
		recordEvent(typeName, subject, value, detectAdminSource(req), extractClientIp(req));
	}

	public void recordEvent(String typeName, String subject, String value, String source, HttpServletRequest request) {
		recordEvent(typeName, subject, value, source, extractClientIp(request));
	}

	public void recordEvent(String typeName, String subject, String value, String source, String ipAddress) {
		recordEvent(typeName, subject, value, source, ipAddress, null);
	}

	/**
	 * Records a telemetry event using an explicit UTC ISO timestamp (defaults to now when blank).
	 */
	public void recordEvent(String typeName, String subject, String value, String source, String ipAddress, String timeIso) {
		if (typeName == null || typeName.isBlank()) {
			return;
		}
		if (!telemetryEnabledCache) {
			return;
		}
		Boolean cachedEnabled = enabledTypeCache.get(typeName);
		if (Boolean.FALSE.equals(cachedEnabled)) {
			return;
		}
		final String ts = (timeIso != null && !timeIso.isBlank())
				? timeIso.trim()
				: DateTimeFormatter.ISO_INSTANT.format(Instant.now());
		final String cleanIp = trackIpCache ? (ipAddress == null ? "" : ipAddress) : "";
		final Map<String, Object> cmd = new LinkedHashMap<>();
		cmd.put("action", "record");
		cmd.put("typeName", typeName);
		cmd.put("subject", subject == null ? "" : subject);
		cmd.put("value", value == null ? "" : value);
		cmd.put("source", source == null ? "" : source);
		cmd.put("ipAddress", cleanIp);
		cmd.put("time", ts);

		try {
			dbExecutor.submit(() -> {
				try {
					callWorkerLocked(cmd);
				} catch (Exception ignored) {
				}
			});
		} catch (Exception ignored) {
		}
	}

	public void diffAndRecordNodeChanges(
			String fileName,
			String oldContent,
			String newContent,
			String actor,
			String source,
			HttpServletRequest request) {
		String ip = extractClientIp(request);
		Map<Integer, ParsedNode> oldNodes = parseNodeBlocks(oldContent);
		Map<Integer, ParsedNode> newNodes = parseNodeBlocks(newContent);

		for (Map.Entry<Integer, ParsedNode> entry : newNodes.entrySet()) {
			Integer idx = entry.getKey();
			ParsedNode next = entry.getValue();
			ParsedNode prev = oldNodes.get(idx);
			if (prev == null) {
				recordEvent("Node Added", "node:" + idx,
						"file=" + fileName + ", name=\"" + next.name + "\", topic=\"" + next.topic + "\", type=" + next.type + ", by=" + actor,
						source, ip);
			} else if (!prev.normalizedBody.equals(next.normalizedBody)) {
				recordEvent("Node Edited", "node:" + idx,
						"file=" + fileName + ", name=\"" + next.name + "\", topic=\"" + next.topic + "\", type=" + next.type + ", by=" + actor,
						source, ip);
			}
		}

		for (Map.Entry<Integer, ParsedNode> entry : oldNodes.entrySet()) {
			Integer idx = entry.getKey();
			if (!newNodes.containsKey(idx)) {
				ParsedNode prev = entry.getValue();
				recordEvent("Node Removed", "node:" + idx,
						"file=" + fileName + ", name=\"" + prev.name + "\", topic=\"" + prev.topic + "\", type=" + prev.type + ", by=" + actor,
						source, ip);
			}
		}
	}

	private static final class ParsedNode {
		final String name;
		final String topic;
		final String type;
		final String normalizedBody;

		ParsedNode(String name, String topic, String type, String normalizedBody) {
			this.name = name;
			this.topic = topic;
			this.type = type;
			this.normalizedBody = normalizedBody;
		}
	}

	private static Map<Integer, ParsedNode> parseNodeBlocks(String content) {
		if (content == null || content.isBlank()) {
			return Collections.emptyMap();
		}
		Map<Integer, ParsedNode> map = new LinkedHashMap<>();
		Matcher m = NODE_HEADER_PATTERN.matcher(content);
		while (m.find()) {
			int idx;
			try {
				idx = Integer.parseInt(m.group(1));
			} catch (NumberFormatException e) {
				continue;
			}
			String name = m.group(2);
			String topic = m.group(3);
			String type = m.group(4);
			int openBrace = m.end() - 1;
			int depth = 0;
			boolean inQuotes = false;
			int closeIdx = -1;
			for (int i = openBrace; i < content.length(); i++) {
				char c = content.charAt(i);
				if (c == '"' && (i == 0 || content.charAt(i - 1) != '\\')) {
					inQuotes = !inQuotes;
				} else if (!inQuotes) {
					if (c == '{') {
						depth++;
					} else if (c == '}') {
						depth--;
						if (depth == 0) {
							closeIdx = i;
							break;
						}
					}
				}
			}
			int end = closeIdx >= 0 ? closeIdx + 1 : content.length();
			String block = content.substring(m.start(), end).replace("\r\n", "\n").trim();
			map.put(idx, new ParsedNode(name, topic, type, block));
		}
		return map;
	}

	public Map<String, Object> getStatus() throws Exception {
		Future<Map<String, Object>> f = dbExecutor.submit(() -> callWorkerLocked(Map.of("action", "get_status")));
		Map<String, Object> res = f.get(10, TimeUnit.SECONDS);
		res.put("dbPath", "SHARED/monitor.sql");
		return res;
	}

	public Map<String, Object> getConfig() throws Exception {
		Future<Map<String, Object>> f = dbExecutor.submit(() -> {
			Map<String, Object> cfg = callWorkerLocked(Map.of("action", "get_config"));
			refreshCacheLocked();
			return cfg;
		});
		return f.get(10, TimeUnit.SECONDS);
	}

	public Map<String, Object> updateSettings(Map<String, Object> payload) throws Exception {
		Map<String, Object> cmd = new LinkedHashMap<>();
		cmd.put("action", "update_settings");
		if (payload.containsKey("telemetryEnabled")) {
			cmd.put("telemetryEnabled", payload.get("telemetryEnabled"));
		}
		if (payload.containsKey("trackIpAddress")) {
			cmd.put("trackIpAddress", payload.get("trackIpAddress"));
		}
		if (payload.containsKey("maxRecords")) {
			cmd.put("maxRecords", payload.get("maxRecords"));
		}
		if (payload.containsKey("enabledTypes")) {
			cmd.put("enabledTypes", payload.get("enabledTypes"));
		}
		Future<Map<String, Object>> f = dbExecutor.submit(() -> {
			Map<String, Object> res = callWorkerLocked(cmd);
			refreshCacheLocked();
			return res;
		});
		return f.get(10, TimeUnit.SECONDS);
	}

	public Map<String, Object> queryRecords(Map<String, Object> filters) throws Exception {
		Map<String, Object> cmd = new LinkedHashMap<>(filters);
		cmd.put("action", "query_records");
		Future<Map<String, Object>> f = dbExecutor.submit(() -> callWorkerLocked(cmd));
		return f.get(10, TimeUnit.SECONDS);
	}

	public Map<String, Object> getAnalytics(Map<String, Object> filters) throws Exception {
		Map<String, Object> cmd = new LinkedHashMap<>(filters);
		cmd.put("action", "get_analytics");
		Future<Map<String, Object>> f = dbExecutor.submit(() -> callWorkerLocked(cmd));
		return f.get(10, TimeUnit.SECONDS);
	}

	public Map<String, Object> getAnalyticsTable(Map<String, Object> filters) throws Exception {
		Map<String, Object> cmd = new LinkedHashMap<>(filters);
		cmd.put("action", "get_analytics_table");
		Future<Map<String, Object>> f = dbExecutor.submit(() -> callWorkerLocked(cmd));
		return f.get(10, TimeUnit.SECONDS);
	}

	public Map<String, Object> clearRecords() throws Exception {
		Future<Map<String, Object>> f = dbExecutor.submit(() -> callWorkerLocked(Map.of("action", "clear_records")));
		return f.get(10, TimeUnit.SECONDS);
	}

	@SuppressWarnings("unchecked")
	public Map<String, Object> getTargets() throws Exception {
		Future<Map<String, Object>> f = dbExecutor.submit(() -> {
			Map<String, Object> res = callWorkerLocked(Map.of("action", "get_targets"));
			refreshCacheLocked();
			return res;
		});
		Map<String, Object> dbTargets = f.get(10, TimeUnit.SECONDS);
		boolean trackAll = !Boolean.FALSE.equals(dbTargets.get("trackAllDelegates"));
		Map<String, Map<String, Object>> savedDelegates = dbTargets.get("monitoredDelegates") instanceof Map<?, ?> m
				? (Map<String, Map<String, Object>>) m : Collections.emptyMap();
		Map<String, Map<String, Object>> savedElements = dbTargets.get("monitoredElements") instanceof Map<?, ?> m
				? (Map<String, Map<String, Object>>) m : Collections.emptyMap();

		List<Map<String, Object>> delegateList = new ArrayList<>();
		List<Map<String, Object>> elementList = new ArrayList<>();

		Path workingFn = resolveProjectRoot().resolve("AAU").resolve("script").resolve("working.fn");
		if (Files.isRegularFile(workingFn)) {
			String content = Files.readString(workingFn, StandardCharsets.UTF_8);
			Map<Integer, ParsedNode> parsedNodes = parseNodeBlocks(content);
			for (Map.Entry<Integer, ParsedNode> entry : parsedNodes.entrySet()) {
				int idx = entry.getKey();
				ParsedNode node = entry.getValue();
				if ("DELEGATE".equals(node.type)) {
					String targetKey = "delegate:" + idx;
					List<String> delUsers = extractDelegateUsers(node.normalizedBody);
					Map<String, Object> saved = savedDelegates.get(targetKey);
					boolean enabled = saved != null
							? Boolean.TRUE.equals(saved.get("enabled"))
							: trackAll;
					Map<String, Object> item = new LinkedHashMap<>();
					item.put("targetKey", targetKey);
					item.put("kind", "DELEGATE");
					item.put("nodeIndex", idx);
					item.put("displayName", node.name.isEmpty() ? ("Delegate #" + idx) : node.name);
					item.put("topic", node.topic);
					item.put("username", String.join(", ", delUsers));
					item.put("users", delUsers);
					item.put("enabled", enabled);
					delegateList.add(item);
				} else if (!"STREAM".equals(node.type)) {
					collectNodeElements(idx, node, savedElements, elementList);
				}
			}
		}

		Path widgetsFile = resolveProjectRoot().resolve("AAU").resolve("script").resolve("visualizations").resolve("widgets.json");
		if (Files.isRegularFile(widgetsFile)) {
			try {
				String raw = Files.readString(widgetsFile, StandardCharsets.UTF_8).trim();
				if (!raw.isEmpty()) {
					Object parsed = objectMapper.readValue(raw, Object.class);
					if (parsed instanceof List<?> list) {
						for (Object o : list) {
							if (!(o instanceof Map<?, ?> w)) continue;
							String wid = w.get("id") != null ? String.valueOf(w.get("id")).trim() : "";
							if (wid.isEmpty()) continue;
							String wName = w.get("name") != null ? String.valueOf(w.get("name")).trim() : wid;
							List<String> visUsers = new ArrayList<>();
							String wUser = w.get("username") != null ? String.valueOf(w.get("username")).trim() : "";
							if (!wUser.isEmpty()) visUsers.add(wUser);
							if (w.get("users") instanceof List<?> extraUsers) {
								for (Object euObj : extraUsers) {
									if (euObj instanceof Map<?, ?> eum && eum.get("username") != null) {
										String eu = String.valueOf(eum.get("username")).trim();
										if (!eu.isEmpty() && !visUsers.contains(eu)) visUsers.add(eu);
									}
								}
							}
							String targetKey = "visual:" + wid;
							Map<String, Object> saved = savedDelegates.get(targetKey);
							boolean enabled = saved != null
									? Boolean.TRUE.equals(saved.get("enabled"))
									: trackAll;
							Map<String, Object> item = new LinkedHashMap<>();
							item.put("targetKey", targetKey);
							item.put("kind", "VISUAL_2D");
							item.put("widgetId", wid);
							item.put("displayName", wName);
							item.put("topic", wid);
							item.put("username", String.join(", ", visUsers));
							item.put("users", visUsers);
							item.put("enabled", enabled);
							delegateList.add(item);
						}
					}
				}
			} catch (Exception ignored) {
			}
		}

		Path dashboardsFile = resolveProjectRoot().resolve("AAU").resolve("script").resolve("user-dashboards").resolve("dashboards.json");
		if (Files.isRegularFile(dashboardsFile)) {
			try {
				String raw = Files.readString(dashboardsFile, StandardCharsets.UTF_8).trim();
				if (!raw.isEmpty()) {
					Object parsed = objectMapper.readValue(raw, Object.class);
					if (parsed instanceof List<?> list) {
						for (Object o : list) {
							if (!(o instanceof Map<?, ?> d)) continue;
							String did = d.get("id") != null ? String.valueOf(d.get("id")).trim() : "";
							String slug = d.get("slug") != null ? String.valueOf(d.get("slug")).trim() : "";
							if (did.isEmpty() || slug.isEmpty()) continue;
							String dTitle = d.get("title") != null ? String.valueOf(d.get("title")).trim() : slug;
							List<String> dashUsers = new ArrayList<>();
							String dUser = d.get("username") != null ? String.valueOf(d.get("username")).trim() : "";
							if (!dUser.isEmpty()) dashUsers.add(dUser);
							if (d.get("users") instanceof List<?> extraUsers) {
								for (Object euObj : extraUsers) {
									if (euObj instanceof Map<?, ?> eum && eum.get("username") != null) {
										String eu = String.valueOf(eum.get("username")).trim();
										if (!eu.isEmpty() && !dashUsers.contains(eu)) dashUsers.add(eu);
									}
								}
							}
							String targetKey = "dashboard:" + did;
							Map<String, Object> saved = savedDelegates.get(targetKey);
							boolean enabled = saved != null
									? Boolean.TRUE.equals(saved.get("enabled"))
									: trackAll;
							Map<String, Object> item = new LinkedHashMap<>();
							item.put("targetKey", targetKey);
							item.put("kind", "USER_DASHBOARD");
							item.put("dashboardId", did);
							item.put("slug", slug);
							item.put("displayName", dTitle);
							item.put("topic", "/u/" + slug);
							item.put("username", String.join(", ", dashUsers));
							item.put("users", dashUsers);
							item.put("enabled", enabled);
							delegateList.add(item);
						}
					}
				}
			} catch (Exception ignored) {
			}
		}

		Map<String, Object> out = new LinkedHashMap<>();
		out.put("ok", true);
		out.put("trackAllDelegates", trackAll);
		out.put("delegates", delegateList);
		out.put("elements", elementList);
		out.put("analyticsCatalog", buildAnalyticsCatalog(delegateList, elementList));
		return out;
	}

	@SuppressWarnings("unchecked")
	public Map<String, Object> getAnalyticsCatalog() {
		try {
			Map<String, Object> targets = getTargets();
			Object cat = targets.get("analyticsCatalog");
			if (cat instanceof Map<?, ?> m) {
				return (Map<String, Object>) m;
			}
		} catch (Exception ignored) {
		}
		return buildAnalyticsCatalog(List.of(), List.of());
	}

	private Map<String, Object> buildAnalyticsCatalog(
			List<Map<String, Object>> delegateList,
			List<Map<String, Object>> elementList) {
		List<Map<String, Object>> users = new ArrayList<>();
		String effectiveAdmin = (configuredAdminUsername == null || configuredAdminUsername.isBlank())
				? "admin"
				: configuredAdminUsername.trim();
		Map<String, Object> adminEntry = new LinkedHashMap<>();
		adminEntry.put("value", effectiveAdmin);
		adminEntry.put("label", "Main / Supreme Administrator (" + effectiveAdmin + ")");
		adminEntry.put("role", "admin");
		adminEntry.put("isAdmin", true);
		users.add(adminEntry);

		List<Map<String, Object>> targetsOut = new ArrayList<>();
		for (Map<String, Object> d : delegateList) {
			String kind = String.valueOf(d.getOrDefault("kind", "DELEGATE"));
			String tKey = String.valueOf(d.getOrDefault("targetKey", ""));
			String dName = String.valueOf(d.getOrDefault("displayName", tKey));
			String topic = String.valueOf(d.getOrDefault("topic", ""));
			String roleTag = "VISUAL_2D".equals(kind) ? "viz2d" : ("USER_DASHBOARD".equals(kind) ? "dashboard" : "delegate");
			String roleLabel = "VISUAL_2D".equals(kind) ? "2D Visual" : ("USER_DASHBOARD".equals(kind) ? "User Dashboard" : "Delegate");

			String filterKey = "USER_DASHBOARD".equals(kind) ? ("dashboard:" + topic) : tKey;
			Map<String, Object> tItem = new LinkedHashMap<>();
			tItem.put("value", filterKey);
			tItem.put("kind", roleTag);
			tItem.put("label", roleLabel + ": " + dName + (topic.isEmpty() ? "" : (" (" + ("USER_DASHBOARD".equals(kind) ? "/u/" + topic : topic) + ")")));
			targetsOut.add(tItem);

			if (d.get("users") instanceof List<?> uList) {
				for (Object uObj : uList) {
					String u = uObj == null ? "" : String.valueOf(uObj).trim();
					if (u.isEmpty()) continue;
					Map<String, Object> uEntry = new LinkedHashMap<>();
					uEntry.put("value", u);
					uEntry.put("label", roleLabel + " User: " + u + " (" + dName + ")");
					uEntry.put("role", roleTag);
					uEntry.put("isAdmin", false);
					users.add(uEntry);
				}
			}
		}

		Path numpadsFile = resolveProjectRoot().resolve("AAU").resolve("script").resolve("numpads").resolve("numpads.json");
		if (Files.isRegularFile(numpadsFile)) {
			try {
				String raw = Files.readString(numpadsFile, StandardCharsets.UTF_8).trim();
				if (!raw.isEmpty()) {
					Object parsed = objectMapper.readValue(raw, Object.class);
					if (parsed instanceof List<?> npList) {
						for (Object o : npList) {
							if (!(o instanceof Map<?, ?> np)) continue;
							String nid = np.get("id") != null ? String.valueOf(np.get("id")).trim() : "";
							String nName = np.get("name") != null ? String.valueOf(np.get("name")).trim() : nid;
							if (nid.isEmpty()) continue;
							String tType = np.get("targetType") != null ? String.valueOf(np.get("targetType")).trim() : "";

							Map<String, Object> npTarget = new LinkedHashMap<>();
							npTarget.put("value", "numpad:" + nid);
							npTarget.put("kind", "numpad");
							npTarget.put("label", "Numpad: " + nName + (tType.isEmpty() ? "" : (" [" + tType + "]")));
							targetsOut.add(npTarget);

							Map<String, Object> npUser = new LinkedHashMap<>();
							npUser.put("value", "numpad:" + nName);
							npUser.put("label", "Numpad: " + nName);
							npUser.put("role", "numpad");
							npUser.put("isAdmin", false);
							users.add(npUser);
						}
					}
				}
			} catch (Exception ignored) {
			}
		}

		List<Map<String, Object>> elementsOut = new ArrayList<>();
		for (Map<String, Object> el : elementList) {
			Map<String, Object> item = new LinkedHashMap<>();
			item.put("value", el.getOrDefault("recordSubject", ""));
			item.put("elementKey", el.getOrDefault("elementKey", ""));
			item.put("nodeIndex", el.getOrDefault("nodeIndex", 0));
			item.put("nodeName", el.getOrDefault("nodeName", ""));
			item.put("elementKind", el.getOrDefault("elementKind", ""));
			item.put("elementName", el.getOrDefault("elementName", ""));
			item.put("label", "Node #" + el.getOrDefault("nodeIndex", 0)
					+ " (" + el.getOrDefault("nodeName", "") + ") · "
					+ el.getOrDefault("elementKind", "") + ": " + el.getOrDefault("elementName", ""));
			elementsOut.add(item);
		}

		Map<String, Object> catalog = new LinkedHashMap<>();
		catalog.put("adminUsername", effectiveAdmin);
		catalog.put("users", users);
		catalog.put("targets", targetsOut);
		catalog.put("elements", elementsOut);
		return catalog;
	}

	public Map<String, Object> saveTargets(Map<String, Object> payload) throws Exception {
		Map<String, Object> cmd = new LinkedHashMap<>();
		cmd.put("action", "save_targets");
		if (payload.containsKey("trackAllDelegates")) {
			cmd.put("trackAllDelegates", payload.get("trackAllDelegates"));
		}
		if (payload.containsKey("delegates")) {
			cmd.put("delegates", payload.get("delegates"));
		}
		if (payload.containsKey("elements")) {
			cmd.put("elements", payload.get("elements"));
		}
		Future<Map<String, Object>> f = dbExecutor.submit(() -> {
			Map<String, Object> res = callWorkerLocked(cmd);
			refreshCacheLocked();
			return res;
		});
		Map<String, Object> saveRes = f.get(10, TimeUnit.SECONDS);
		if (Boolean.TRUE.equals(saveRes.get("ok"))) {
			return getTargets();
		}
		return saveRes;
	}

	private static List<String> extractDelegateUsers(String body) {
		List<String> users = new ArrayList<>();
		String meta = extractTagBlock(body, "meta");
		if (meta != null) {
			for (String rawLine : meta.split("\\R")) {
				String line = rawLine.trim();
				if (line.startsWith("user") && !line.contains("=")) {
					Matcher m = Pattern.compile("^user\\s+\"([^\"]+)\"\\s+\"[^\"]*\"\\s*$").matcher(line);
					if (m.matches()) {
						String extra = m.group(1).trim();
						if (!extra.isEmpty() && !users.contains(extra)) users.add(extra);
					}
				}
			}
		}
		String primary = extractMetaField(body, "username");
		if (!primary.isEmpty() && !users.contains(primary)) users.add(primary);
		return users;
	}

	private static String extractMetaField(String body, String key) {
		String meta = extractTagBlock(body, "meta");
		if (meta == null) return "";
		for (String rawLine : meta.split("\\R")) {
			String line = rawLine.trim();
			if (line.startsWith(key) && line.contains("=")) {
				String lhs = line.substring(0, line.indexOf('=')).trim();
				if (lhs.equals(key)) {
					String val = line.substring(line.indexOf('=') + 1).trim();
					if (val.length() >= 2 && val.startsWith("\"") && val.endsWith("\"")) {
						val = val.substring(1, val.length() - 1);
					}
					return val;
				}
			}
		}
		return "";
	}

	private static String extractTagBlock(String text, String tag) {
		if (text == null) return null;
		String open = "<" + tag + ">";
		String close = "</" + tag + ">";
		int b = text.indexOf(open);
		int e = text.indexOf(close);
		if (b < 0 || e <= b) return null;
		return text.substring(b + open.length(), e);
	}

	private static void collectNodeElements(
			int nodeIndex,
			ParsedNode node,
			Map<String, Map<String, Object>> savedElements,
			List<Map<String, Object>> out) {
		String elementsBlock = extractTagBlock(node.normalizedBody, "elements");
		if (elementsBlock != null) {
			for (String rawLine : elementsBlock.split("\\R")) {
				String line = rawLine.trim();
				if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) continue;
				String kind = null;
				if (line.startsWith("switch")) kind = "switch";
				else if (line.startsWith("trigger")) kind = "trigger";
				else if (line.startsWith("list")) kind = "list";
				if (kind == null) continue;
				Matcher nm = Pattern.compile("^" + kind + "\\s*\\(\\s*\"([^\"]+)\"\\s*,\\s*([0-9]+)").matcher(line);
				if (nm.find()) {
					String elName = nm.group(1).trim();
					int hwIdx = Integer.parseInt(nm.group(2));
					addDiscoveredElement(nodeIndex, node, kind, elName, hwIdx, savedElements, out);
				}
			}
		}
		String sensorsBlock = extractTagBlock(node.normalizedBody, "sensors");
		if (sensorsBlock != null) {
			for (String rawLine : sensorsBlock.split("\\R")) {
				String line = rawLine.trim();
				if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) continue;
				String kind = null;
				if (line.startsWith("signal")) kind = "signal";
				else if (line.startsWith("sensor")) kind = "sensor";
				if (kind == null) continue;
				Matcher nm = Pattern.compile("^" + kind + "\\s*\\(\\s*\"([^\"]+)\"\\s*,\\s*([0-9]+)").matcher(line);
				if (nm.find()) {
					String elName = nm.group(1).trim();
					int hwIdx = Integer.parseInt(nm.group(2));
					addDiscoveredElement(nodeIndex, node, kind, elName, hwIdx, savedElements, out);
				}
			}
		}
	}

	private static void addDiscoveredElement(
			int nodeIndex,
			ParsedNode node,
			String elementKind,
			String elementName,
			int hwIndex,
			Map<String, Map<String, Object>> savedElements,
			List<Map<String, Object>> out) {
		String elementKey = "node:" + nodeIndex + ":" + elementKind + ":" + elementName;
		Map<String, Object> saved = savedElements.get(elementKey);
		boolean enabled = saved != null && Boolean.TRUE.equals(saved.get("enabled"));
		Map<String, Object> item = new LinkedHashMap<>();
		item.put("elementKey", elementKey);
		item.put("recordSubject", "node:" + nodeIndex + " " + elementKind + " \"" + elementName + "\"");
		item.put("nodeIndex", nodeIndex);
		item.put("nodeName", node.name);
		item.put("nodeTopic", node.topic);
		item.put("nodeType", node.type);
		item.put("elementKind", elementKind);
		item.put("elementName", elementName);
		item.put("hwIndex", hwIndex);
		item.put("enabled", enabled);
		out.add(item);
	}

	public static boolean isMonitorArtifactFile(String fileName) {
		if (fileName == null) return false;
		String lower = fileName.trim().toLowerCase(Locale.ROOT);
		return lower.equals("monitor.sql")
				|| lower.equals("monitor.sql-wal")
				|| lower.equals("monitor.sql-shm")
				|| lower.equals("monitor.sql-journal")
				|| lower.equals("monitor.sqbpro")
				|| lower.endsWith(".sql")
				|| lower.endsWith(".sqbpro");
	}
}
