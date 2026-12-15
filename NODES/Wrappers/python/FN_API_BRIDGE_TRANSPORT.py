'''
*************** Name: Forge Node
*************** Part of: Python Wrapper libraries
*************** HTTPS (SSE + POST) transport targeting FN-API-BRIDGE.
'''

import http.client
import os
import ssl
import time
from urllib.parse import quote, urlparse
from TRANSPORT import TRANSPORT


class FN_API_BRIDGE_TRANSPORT(TRANSPORT):
    """Connects a Forge Node to FN-API-BRIDGE over HTTPS (SSE + POST /publish or single-socket POST /sync)."""

    def __init__(
        self,
        node,
        bridge_url: str = "https://127.0.0.1:10444",
        user: str = "",
        password: str = "",
        topic: str = "",
        certificate: str = "",
        verify_tls: bool = False,
        publish_interval: float = 1.0,
        mode: str = "sse",
        timeout_seconds: float = 15.0,
    ):
        resolved_topic = str(topic or user or "").strip()
        super().__init__(node=node, topic=resolved_topic, user=user, password=password, publish_interval=publish_interval)
        self.bridge_url = str(bridge_url or "https://127.0.0.1:10444").strip().rstrip("/")
        self.certificate = str(certificate or "").strip()
        self.verify_tls = bool(verify_tls)
        self.mode = str(mode or "sse").strip().lower()
        if self.mode not in ("sse", "sync"):
            self.mode = "sse"
        self.timeout_seconds = max(2.0, float(timeout_seconds))

        parsed = urlparse(self.bridge_url if "://" in self.bridge_url else f"https://{self.bridge_url}")
        self.scheme = (parsed.scheme or "https").lower()
        if self.scheme != "https":
            raise ValueError("FN_API_BRIDGE_TRANSPORT requires HTTPS (https://...)")
        self.host = parsed.hostname or "127.0.0.1"
        self.port = parsed.port or 443
        self.base_path = parsed.path.rstrip("/")

        self._ssl_context = self._buildSslContext()
        self._sse_conn = None

    def _buildSslContext(self):
        ctx = ssl.create_default_context()
        if self.verify_tls:
            if self.certificate:
                ctx.load_verify_locations(cafile=self.certificate)
        else:
            if self.certificate and os.path.isfile(self.certificate):
                ctx.load_verify_locations(cafile=self.certificate)
            ctx.check_hostname = False
            ctx.verify_mode = ssl.CERT_NONE
        return ctx

    def _openConnection(self, timeout: float):
        return http.client.HTTPSConnection(
            self.host,
            self.port,
            timeout=timeout,
            context=self._ssl_context,
        )

    def _authHeaders(self, content_type: str = "") -> dict:
        headers = {
            "X-Node-User": self.user or self.topic,
            "X-Node-Pass": self.password,
        }
        if content_type:
            headers["Content-Type"] = content_type
        return headers

    def _endpoint(self, action: str) -> str:
        encoded_topic = quote(self.topic, safe="")
        return f"{self.base_path}/api/node/{action}/{encoded_topic}"

    def connect(self):
        # Connection is established lazily per request / SSE worker loop; verify config only.
        if not self.topic:
            raise ValueError("Node topic (or user) is required for FN_API_BRIDGE_TRANSPORT")

    def disconnect(self):
        conn = self._sse_conn
        self._sse_conn = None
        if conn is not None:
            try:
                conn.close()
            except Exception:
                pass

    def publishPayload(self, payload: str) -> bool:
        clean = str(payload or "").strip()
        if not clean:
            return False
        conn = None
        try:
            conn = self._openConnection(self.timeout_seconds)
            conn.request("POST", self._endpoint("publish"), body=clean.encode("utf-8"), headers=self._authHeaders("text/plain; charset=utf-8"))
            resp = conn.getresponse()
            body = resp.read().decode("utf-8", errors="replace").strip()
            if resp.status >= 400:
                print(f"[BRIDGE] Publish HTTP {resp.status}: {body}")
                return False
            return True
        except Exception as exc:
            print(f"[BRIDGE] Publish error: {exc}")
            return False
        finally:
            if conn is not None:
                try:
                    conn.close()
                except Exception:
                    pass

    def syncOnce(self, payload: str = "") -> bool:
        """Single-request publish + drain queued instructions via POST /api/node/sync/{topic}."""
        conn = None
        try:
            body_bytes = str(payload or "").strip().encode("utf-8")
            conn = self._openConnection(self.timeout_seconds)
            conn.request("POST", self._endpoint("sync"), body=body_bytes, headers=self._authHeaders("text/plain; charset=utf-8"))
            resp = conn.getresponse()
            body = resp.read().decode("utf-8", errors="replace").strip()
            if resp.status >= 400:
                print(f"[BRIDGE] Sync HTTP {resp.status}: {body}")
                return False
            if body and not self.isEchoMessage(body):
                self.handleIncoming(body)
                print(f"[BRIDGE <-] {body}")
                confirm = self.nextOutboundMessage()
                if confirm:
                    self.publishPayload(confirm)
            return True
        except Exception as exc:
            print(f"[BRIDGE] Sync error: {exc}")
            return False
        finally:
            if conn is not None:
                try:
                    conn.close()
                except Exception:
                    pass

    def _consumeSseStream(self):
        conn = self._openConnection(timeout=60.0)
        self._sse_conn = conn
        try:
            headers = self._authHeaders()
            headers["Accept"] = "text/event-stream"
            conn.request("GET", self._endpoint("stream"), headers=headers)
            resp = conn.getresponse()
            if resp.status != 200:
                err_body = resp.read().decode("utf-8", errors="replace").strip()
                raise RuntimeError(f"SSE HTTP {resp.status}: {err_body}")

            print(f"[BRIDGE] SSE connected to {self.bridge_url} (topic={self.topic})")
            event_name = ""
            data_lines = []
            while self.getControl():
                raw_line = resp.readline()
                if not raw_line:
                    break
                line = raw_line.decode("utf-8", errors="replace").rstrip("\r\n")
                if line == "":
                    if data_lines:
                        payload = "\n".join(data_lines).strip()
                        if event_name == "instruction" or (not event_name and payload and not payload.startswith("CONNECTED ")):
                            if not self.isEchoMessage(payload):
                                self.handleIncoming(payload)
                                print(f"[BRIDGE <-] {payload}")
                                confirm = self.nextOutboundMessage()
                                if confirm:
                                    self.publishPayload(confirm)
                    event_name = ""
                    data_lines = []
                elif line.startswith(":"):
                    continue
                elif line.startswith("event:"):
                    event_name = line[6:].strip()
                elif line.startswith("data:"):
                    data_lines.append(line[5:].lstrip())
        finally:
            if self._sse_conn is conn:
                self._sse_conn = None
            try:
                conn.close()
            except Exception:
                pass

    def _sseLoop(self):
        while self.getControl():
            try:
                self._consumeSseStream()
            except Exception as exc:
                if self.getControl():
                    print(f"[BRIDGE] SSE reconnect in 2s ({exc})")
            self._sleepStep(2.0)

    def _publishLoop(self):
        while self.getControl():
            try:
                message = self.nextOutboundMessage()
                if message:
                    self.publishPayload(message)
            except Exception as exc:
                print(f"[BRIDGE] Publish error: {exc}")
            self._sleepStep(self.publish_interval)

    def _syncLoop(self):
        while self.getControl():
            try:
                message = self.nextOutboundMessage()
                self.syncOnce(message)
            except Exception as exc:
                print(f"[BRIDGE] Sync loop error: {exc}")
            self._sleepStep(self.publish_interval)

    def _workerTargets(self):
        if self.mode == "sync":
            return [("bridge-sync", self._syncLoop)]
        return [
            ("bridge-sse", self._sseLoop),
            ("bridge-publisher", self._publishLoop),
        ]
