'''
*************** Name: Forge Node
*************** Part of: Python Wrapper libraries
*************** Author: Aleksandar Damnjanovic AKA Kind Spirit
*************** YouTube channel: Kind Spirit Technology
*************** Date: 12.12.2026.
*************** Location: Kragujevac, Serbia
'''

from __future__ import annotations

import inspect
import json
import ssl
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path
from typing import Callable, Iterable, Optional, Union

try:
    import websocket  # websocket-client package
except ImportError:
    websocket = None

try:
    from websockets.sync.client import connect as websockets_sync_connect
except ImportError:
    websockets_sync_connect = None


class _WebsocketClientAdapter:
    """Thread-safe wrapper around `websocket-client` that preserves close status codes and reasons."""

    def __init__(self, ws) -> None:
        self._ws = ws
        self._send_lock = threading.Lock()

    def settimeout(self, timeout: Optional[float]) -> None:
        self._ws.settimeout(timeout)

    def recv(self):
        if hasattr(self._ws, "recv_data"):
            while True:
                opcode, data = self._ws.recv_data(control_frame=True)
                close_opcode = getattr(getattr(websocket, "ABNF", None), "OPCODE_CLOSE", 8)
                ping_opcode = getattr(getattr(websocket, "ABNF", None), "OPCODE_PING", 9)
                pong_opcode = getattr(getattr(websocket, "ABNF", None), "OPCODE_PONG", 10)
                if opcode == ping_opcode:
                    with self._send_lock:
                        if hasattr(self._ws, "pong"):
                            self._ws.pong(data)
                    continue
                if opcode == pong_opcode:
                    continue
                if opcode == close_opcode:
                    raw = bytes(data) if isinstance(data, (bytes, bytearray)) else b""
                    if len(raw) >= 2:
                        code = int.from_bytes(raw[:2], "big")
                        reason = raw[2:].decode("utf-8", "replace")
                        raise RuntimeError(f"close code={code} reason={reason!r}")
                    raise RuntimeError("close frame without status code")
                return data
        return self._ws.recv()

    def send(self, text: str) -> None:
        with self._send_lock:
            self._ws.send(text)

    def send_binary(self, data: bytes) -> None:
        with self._send_lock:
            self._ws.send_binary(bytes(data))

    def close(self) -> None:
        with self._send_lock:
            self._ws.close()


class _WebsocketsSyncAdapter:
    """Adapts `websockets.sync.client.ClientConnection` to the websocket-client interface used by STREAM."""

    def __init__(self, conn) -> None:
        self._conn = conn
        self._timeout: Optional[float] = None

    def settimeout(self, timeout: Optional[float]) -> None:
        self._timeout = timeout

    def recv(self):
        return self._conn.recv(timeout=self._timeout)

    def send(self, text: str) -> None:
        self._conn.send(text)

    def send_binary(self, data: bytes) -> None:
        self._conn.send(bytes(data))

    def close(self) -> None:
        self._conn.close()


OnceHandler = Callable[[], Union[bytes, bytearray, str]]
ContinuousHandler = Callable[[threading.Event], Iterable[Union[bytes, bytearray, str]]]


class STREAM:
    """
    Python wrapper for a Forge Node [STREAM] node connecting to UI/fn-streamer.

    Supports both Forge Node stream modes:
      - once:       waits for channel open, invokes handler -> POST /stream/<topic>/<varName>
      - continuous: waits for channel open, opens WSS /ws/ingest/<topic>/<varName> and streams frames
    """

    def __init__(
        self,
        streamer_url: str,
        topic: str,
        user: str,
        password: str,
        ca_cert: Optional[str] = None,
        tls_insecure: bool = True,
        poll_interval: float = 0.25,
        request_timeout: float = 10.0,
        on_log: Optional[Callable[[str], None]] = None,
        on_status: Optional[Callable[[bool, str], None]] = None,
    ):
        if not streamer_url or not str(streamer_url).strip():
            raise ValueError("streamer_url is required")
        if not topic or not str(topic).strip():
            raise ValueError("topic is required")
        if not user or not str(user).strip():
            raise ValueError("user is required")
        if password is None or str(password) == "":
            raise ValueError("password is required")

        self.streamer_url = self._normalize_http_url(streamer_url)
        self.topic = str(topic).strip()
        self.user = str(user).strip()
        self.password = str(password)
        self.ca_cert = ca_cert
        self.tls_insecure = bool(tls_insecure)
        self.poll_interval = max(0.05, float(poll_interval))
        self.request_timeout = max(1.0, float(request_timeout))
        self._on_log = on_log
        self._on_status = on_status

        self._lock = threading.Lock()
        self._once_handlers: dict[str, OnceHandler] = {}
        self._continuous_handlers: dict[str, ContinuousHandler] = {}
        self._once_inflight: set[str] = set()
        self._once_cooldown: dict[str, float] = {}
        self._continuous_workers: dict[str, dict] = {}
        self._continuous_cooldown: dict[str, float] = {}
        self._stop_event = threading.Event()
        self._poll_thread: Optional[threading.Thread] = None

    @staticmethod
    def clean_var_name(var_name: str) -> str:
        return str(var_name or "").strip().lstrip("$")

    @staticmethod
    def _normalize_http_url(raw_url: str) -> str:
        u = str(raw_url).strip()
        if not (u.startswith("http://") or u.startswith("https://")):
            u = "https://" + u
        return u.rstrip("/")

    def _log(self, message: str) -> None:
        if self._on_log is not None:
            self._on_log(message)
        else:
            print(f"[STREAM:{self.topic}] {message}", flush=True)

    def _build_ssl_context(self) -> Optional[ssl.SSLContext]:
        if not self.streamer_url.startswith("https://"):
            return None
        if self.tls_insecure:
            ctx = ssl.create_default_context()
            ctx.check_hostname = False
            ctx.verify_mode = ssl.CERT_NONE
            return ctx
        if self.ca_cert:
            return ssl.create_default_context(cafile=self.ca_cert)
        return ssl.create_default_context()

    def _build_ws_sslopt(self) -> dict:
        if not self.streamer_url.startswith("https://"):
            return {}
        if self.tls_insecure:
            return {"cert_reqs": ssl.CERT_NONE, "check_hostname": False}
        if self.ca_cert:
            return {"ca_certs": self.ca_cert, "cert_reqs": ssl.CERT_REQUIRED}
        return {"cert_reqs": ssl.CERT_REQUIRED}

    def _auth_headers(self) -> dict[str, str]:
        return {
            "X-Stream-User": self.user,
            "X-Stream-Pass": self.password,
        }

    def _http_request(
        self,
        method: str,
        path: str,
        body: Optional[bytes] = None,
        headers: Optional[dict[str, str]] = None,
    ) -> tuple[int, bytes]:
        url = f"{self.streamer_url}{path}"
        req_headers = self._auth_headers()
        if headers:
            req_headers.update(headers)
        req = urllib.request.Request(url, data=body, headers=req_headers, method=method)
        ctx = self._build_ssl_context()
        try:
            with urllib.request.urlopen(req, timeout=self.request_timeout, context=ctx) as resp:
                return resp.status, resp.read()
        except urllib.error.HTTPError as e:
            return e.code, e.read()

    def register_once(self, var_name: str, handler: OnceHandler) -> None:
        """Register a one-time event handler: () -> bytes | str."""
        clean = self.clean_var_name(var_name)
        if not clean:
            raise ValueError("var_name is required")
        if not callable(handler):
            raise TypeError("handler must be callable")
        with self._lock:
            self._once_handlers[clean] = handler

    def register_once_file(self, var_name: str, file_path: Union[str, Path]) -> None:
        """Convenience registration for sending a file (e.g. JPEG image) on a once trigger."""
        target = Path(file_path)

        def _read_file() -> bytes:
            return target.read_bytes()

        self.register_once(var_name, _read_file)

    def register_continuous(self, var_name: str, stream_fn: ContinuousHandler) -> None:
        """
        Register a continuous stream producer:
          - generator / iterable: stream_fn(stop_event) yielding bytes/str frames
          - or callable taking (stop_event) that returns an iterable of bytes/str frames
        """
        clean = self.clean_var_name(var_name)
        if not clean:
            raise ValueError("var_name is required")
        if not callable(stream_fn):
            raise TypeError("stream_fn must be callable")
        with self._lock:
            self._continuous_handlers[clean] = stream_fn

    def get_status(self) -> list[dict]:
        """Fetch status of all channels on this [STREAM] topic from fn-streamer."""
        encoded_topic = urllib.parse.quote(self.topic, safe="")
        status, raw = self._http_request("GET", f"/stream/status/{encoded_topic}")
        if status != 200:
            raise RuntimeError(f"Status request failed (HTTP {status}): {raw.decode('utf-8', 'replace')}")
        data = json.loads(raw.decode("utf-8"))
        return list(data.get("channels") or [])

    def get_channel_status(self, var_name: str) -> dict:
        clean = self.clean_var_name(var_name)
        encoded_topic = urllib.parse.quote(self.topic, safe="")
        encoded_var = urllib.parse.quote(clean, safe="")
        status, raw = self._http_request("GET", f"/stream/status/{encoded_topic}/{encoded_var}")
        if status != 200:
            raise RuntimeError(f"Channel status failed (HTTP {status}): {raw.decode('utf-8', 'replace')}")
        return json.loads(raw.decode("utf-8"))

    def send_once(self, var_name: str, payload: Union[bytes, bytearray, str]) -> dict:
        """Upload a single payload for a 'once' channel to fn-streamer."""
        clean = self.clean_var_name(var_name)
        data = payload.encode("utf-8") if isinstance(payload, str) else bytes(payload)
        encoded_topic = urllib.parse.quote(self.topic, safe="")
        encoded_var = urllib.parse.quote(clean, safe="")
        status, raw = self._http_request(
            "POST",
            f"/stream/{encoded_topic}/{encoded_var}",
            body=data,
            headers={"Content-Type": "application/octet-stream"},
        )
        if status != 200:
            raise RuntimeError(f"Once ingest failed for {clean} (HTTP {status}): {raw.decode('utf-8', 'replace')}")
        return json.loads(raw.decode("utf-8"))

    def build_ingest_ws_url(self, var_name: str) -> str:
        clean = self.clean_var_name(var_name)
        ws_base = (
            "wss://" + self.streamer_url[len("https://"):]
            if self.streamer_url.startswith("https://")
            else "ws://" + self.streamer_url[len("http://"):]
        )
        encoded_topic = urllib.parse.quote(self.topic, safe="")
        encoded_var = urllib.parse.quote(clean, safe="")
        query = urllib.parse.urlencode({"user": self.user, "pass": self.password})
        return f"{ws_base}/ws/ingest/{encoded_topic}/{encoded_var}?{query}"

    def open_continuous_ws(self, var_name: str):
        """Open a WebSocket connection to /ws/ingest/<topic>/<varName> using websockets or websocket-client."""
        ws_url = self.build_ingest_ws_url(var_name)
        if websockets_sync_connect is not None:
            ssl_ctx = self._build_ssl_context() if ws_url.startswith("wss://") else None
            conn = websockets_sync_connect(
                ws_url,
                ssl=ssl_ctx,
                open_timeout=self.request_timeout,
                compression=None,
                max_size=32 * 1024 * 1024,
            )
            return _WebsocketsSyncAdapter(conn)
        if websocket is not None and hasattr(websocket, "create_connection"):
            try:
                ws = websocket.create_connection(
                    ws_url,
                    timeout=self.request_timeout,
                    sslopt=self._build_ws_sslopt(),
                    enable_multithread=True,
                )
            except TypeError:
                ws = websocket.create_connection(
                    ws_url,
                    timeout=self.request_timeout,
                    sslopt=self._build_ws_sslopt(),
                )
            return _WebsocketClientAdapter(ws)
        raise RuntimeError(
            "A WebSocket client library is required for continuous mode "
            "(neither 'websocket-client' nor 'websockets' was found in this Python environment). "
            "Install one with: pip install websocket-client  (or: pip install websockets)"
        )

    def _run_once_worker(self, var_name: str, handler: OnceHandler) -> None:
        try:
            self._log(f"Channel '{var_name}' opened [once] -> capturing payload")
            payload = handler()
            if payload is None:
                self._log(f"Handler for '{var_name}' returned None; skipping upload")
                return
            result = self.send_once(var_name, payload)
            self._log(
                f"Uploaded '{var_name}' ({result.get('bytes', len(payload))} bytes) [mode={result.get('mode', 'once')}]"
            )
        except Exception as e:
            self._log(f"Once worker error for '{var_name}': {e}")
        finally:
            with self._lock:
                self._once_inflight.discard(var_name)
                self._once_cooldown[var_name] = time.monotonic()

    def _run_continuous_worker(self, var_name: str, stream_fn: ContinuousHandler, worker_stop: threading.Event) -> None:
        ws = None
        recv_stop = threading.Event()
        normal_close = False
        try:
            self._log(f"Channel '{var_name}' opened [continuous] -> connecting WebSocket")
            ws = self.open_continuous_ws(var_name)

            def _watch_server_close() -> None:
                nonlocal normal_close
                ws_timeout_types = (TimeoutError,)
                if websocket is not None and hasattr(websocket, "WebSocketTimeoutException"):
                    ws_timeout_types = (websocket.WebSocketTimeoutException, TimeoutError)
                while not worker_stop.is_set() and not recv_stop.is_set():
                    try:
                        ws.settimeout(0.5)
                        frame = ws.recv()
                        if frame == "" or frame is None:
                            if not recv_stop.is_set():
                                self._log(f"WebSocket closed by server for '{var_name}'")
                            break
                    except ws_timeout_types:
                        continue
                    except Exception as exc:
                        err_txt = str(exc)
                        if "1000" in err_txt and "Stream channel closed" in err_txt:
                            normal_close = True
                        if not recv_stop.is_set() and not worker_stop.is_set():
                            self._log(f"WebSocket closed for '{var_name}': {exc}")
                        break
                worker_stop.set()

            watcher = threading.Thread(target=_watch_server_close, daemon=True)
            watcher.start()

            frames = stream_fn(worker_stop)
            if inspect.isgenerator(frames) or hasattr(frames, "__iter__"):
                for chunk in frames:
                    if worker_stop.is_set() or self._stop_event.is_set():
                        break
                    if chunk is None:
                        continue
                    if isinstance(chunk, str):
                        ws.send(chunk)
                    else:
                        ws.send_binary(bytes(chunk))
            self._log(f"Continuous stream ended for '{var_name}'")
        except Exception as e:
            self._log(f"Continuous worker error for '{var_name}': {e}")
        finally:
            recv_stop.set()
            worker_stop.set()
            if ws is not None:
                try:
                    ws.close()
                except Exception:
                    pass
            with self._lock:
                cur = self._continuous_workers.get(var_name)
                if cur is not None and cur.get("stop_event") is worker_stop:
                    self._continuous_workers.pop(var_name, None)
                if normal_close:
                    self._continuous_cooldown.pop(var_name, None)
                else:
                    self._continuous_cooldown[var_name] = time.monotonic()

    def poll_once(self) -> None:
        """Single poll cycle against fn-streamer; dispatches handlers for open channels."""
        channels = self.get_status()
        open_continuous: set[str] = set()

        for ch in channels:
            var_name = self.clean_var_name(ch.get("varName", ""))
            is_open = bool(ch.get("open", False))
            mode = str(ch.get("mode", "once")).strip().lower()
            if not var_name:
                continue

            if mode.startswith("continu"):
                if is_open:
                    open_continuous.add(var_name)
                    with self._lock:
                        handler = self._continuous_handlers.get(var_name)
                        already_running = var_name in self._continuous_workers
                        last_ended = self._continuous_cooldown.get(var_name, 0.0)
                        cooling = (time.monotonic() - last_ended) < 0.75
                        if handler is not None and not already_running and not cooling:
                            w_stop = threading.Event()
                            t = threading.Thread(
                                target=self._run_continuous_worker,
                                args=(var_name, handler, w_stop),
                                daemon=True,
                            )
                            self._continuous_workers[var_name] = {"thread": t, "stop_event": w_stop}
                            t.start()
            else:
                if is_open:
                    with self._lock:
                        handler = self._once_handlers.get(var_name)
                        in_flight = var_name in self._once_inflight
                        last_done = self._once_cooldown.get(var_name, 0.0)
                        cooling = (time.monotonic() - last_done) < 0.5
                        if handler is not None and not in_flight and not cooling:
                            self._once_inflight.add(var_name)
                            t = threading.Thread(
                                target=self._run_once_worker,
                                args=(var_name, handler),
                                daemon=True,
                            )
                            t.start()

        # Stop any continuous workers whose channel was closed on fn-streamer
        with self._lock:
            to_stop = [
                (vn, entry["stop_event"])
                for vn, entry in self._continuous_workers.items()
                if vn not in open_continuous
            ]
        for vn, w_stop in to_stop:
            with self._lock:
                self._continuous_cooldown.pop(vn, None)
            if not w_stop.is_set():
                self._log(f"Channel '{vn}' closed -> stopping continuous stream")
                w_stop.set()

    def _notify_status(self, ok: bool, detail: str) -> None:
        if self._on_status is not None:
            try:
                self._on_status(ok, detail)
            except Exception:
                pass

    def _poll_loop(self) -> None:
        self._log(f"Listening for stream triggers at {self.streamer_url} (poll={self.poll_interval}s)")
        last_err: Optional[str] = None
        connected_logged = False
        while not self._stop_event.is_set():
            try:
                self.poll_once()
                if last_err is not None:
                    self._log(f"Poll connection restored to {self.streamer_url}")
                    last_err = None
                elif not connected_logged:
                    self._log(f"Connected to {self.streamer_url}")
                connected_logged = True
                self._notify_status(True, f"Connected ({self.topic})")
            except Exception as e:
                err_str = str(e)
                if err_str != last_err:
                    self._log(f"Poll error ({self.streamer_url}): {err_str}")
                    last_err = err_str
                self._notify_status(False, f"Error ({self.topic}): {err_str}")
            self._stop_event.wait(self.poll_interval)

    def start(self, blocking: bool = False) -> None:
        """Start polling fn-streamer for open channels."""
        if self._poll_thread is not None and self._poll_thread.is_alive():
            if blocking:
                self._poll_thread.join()
            return
        self._stop_event.clear()
        self._poll_thread = threading.Thread(target=self._poll_loop, daemon=not blocking)
        self._poll_thread.start()
        if blocking:
            try:
                while self._poll_thread.is_alive() and not self._stop_event.is_set():
                    self._poll_thread.join(timeout=0.5)
            except KeyboardInterrupt:
                self.stop()

    def stop(self) -> None:
        """Stop polling and signal all active continuous streams to shut down."""
        self._stop_event.set()
        with self._lock:
            workers = list(self._continuous_workers.values())
        for w in workers:
            w["stop_event"].set()
        if self._poll_thread is not None and self._poll_thread.is_alive():
            self._poll_thread.join(timeout=2.0)
