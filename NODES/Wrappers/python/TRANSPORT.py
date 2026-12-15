'''
*************** Name: Forge Node
*************** Part of: Python Wrapper libraries
*************** Base transport contract for node communication (direct MQTT or FN-API-BRIDGE).
'''

import threading
import time


class TRANSPORT:
    """Thread-safe base class shared by MQTT_TRANSPORT and FN_API_BRIDGE_TRANSPORT."""

    def __init__(self, node, topic: str, user: str, password: str, publish_interval: float = 1.0):
        self.node = node
        self.topic = str(topic or "").strip()
        self.user = str(user or "").strip()
        self.password = str(password or "")
        self.publish_interval = max(0.05, float(publish_interval))
        self.lock = threading.Lock()
        self._control = False
        self._threads: list[threading.Thread] = []

    def setControl(self, value: bool):
        with self.lock:
            self._control = bool(value)

    def getControl(self) -> bool:
        with self.lock:
            return self._control

    def isRunning(self) -> bool:
        return self.getControl()

    @staticmethod
    def isEchoMessage(message: str) -> bool:
        if not message:
            return True
        stripped = str(message).strip()
        if not stripped:
            return True
        return stripped.startswith("Cr") or stripped.startswith("Ci")

    def handleIncoming(self, raw_message: str):
        if not raw_message or self.isEchoMessage(raw_message):
            return
        with self.lock:
            if hasattr(self.node, "processInstructions"):
                self.node.processInstructions(raw_message)
            elif hasattr(self.node, "processMessage"):
                self.node.processMessage(raw_message)

    def nextOutboundMessage(self) -> str:
        with self.lock:
            if hasattr(self.node, "processSensors"):
                self.node.processSensors()
            if hasattr(self.node, "validate"):
                self.node.validate()
            if hasattr(self.node, "generateMessage"):
                return str(self.node.generateMessage() or "")
            if hasattr(self.node, "getMessage"):
                return str(self.node.getMessage() or "")
            if hasattr(self.node, "getResponse"):
                return str(self.node.getResponse() or "")
        return ""

    def connect(self):
        raise NotImplementedError

    def disconnect(self):
        raise NotImplementedError

    def publishPayload(self, payload: str) -> bool:
        raise NotImplementedError

    def _workerTargets(self):
        return []

    def start(self):
        if self.getControl():
            return
        self.connect()
        self.setControl(True)
        self._threads = []
        for name, target in self._workerTargets():
            t = threading.Thread(target=target, name=name, daemon=True)
            t.start()
            self._threads.append(t)

    def stop(self):
        self.setControl(False)
        try:
            self.disconnect()
        finally:
            current = threading.current_thread()
            for t in self._threads:
                if t is not current and t.is_alive():
                    t.join(timeout=2.0)
            self._threads = []

    def _sleepStep(self, total_seconds: float):
        deadline = time.monotonic() + max(0.0, total_seconds)
        while self.getControl() and time.monotonic() < deadline:
            time.sleep(min(0.1, max(0.01, deadline - time.monotonic())))
