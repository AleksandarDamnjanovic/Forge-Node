'''
*************** Name: Forge Node
*************** Part of: Python Wrapper libraries
*************** Direct MQTT over TLS transport for Forge Node entities.
'''

import os
import ssl
import paho.mqtt.client as mqttClient
from TRANSPORT import TRANSPORT


class MQTT_TRANSPORT(TRANSPORT):
    """Connects a Forge Node (NODE, SHUNT, DELEGATE, etc.) directly to the MQTT broker over TLS."""

    def __init__(
        self,
        node,
        address: str,
        port: int = 8883,
        user: str = "",
        password: str = "",
        topic: str = "",
        certificate: str = "./ca.crt",
        verify_tls: bool = False,
        publish_interval: float = 1.0,
        client_id: str = "",
    ):
        resolved_topic = str(topic or user or "").strip()
        super().__init__(node=node, topic=resolved_topic, user=user, password=password, publish_interval=publish_interval)
        self.address = str(address or "").strip()
        self.port = int(port)
        self.certificate = certificate
        self.verify_tls = bool(verify_tls)
        self.client_id = str(client_id or "").strip()
        self.client = None
        self.connected = False

    def _onConnect(self, client, userdata, flags, return_code):
        if return_code == 0:
            self.connected = True
            print(f"[MQTT] Connected to {self.address}:{self.port} (topic={self.topic})")
            if self.topic:
                client.subscribe(self.topic)
        else:
            self.connected = False
            print(f"[MQTT] Connection error code={return_code}")

    def _onDisconnect(self, client, userdata, return_code):
        self.connected = False

    def _onMessage(self, client, userdata, message):
        try:
            text = message.payload.decode("utf-8", errors="replace")
        except Exception:
            return
        if self.isEchoMessage(text):
            return
        self.handleIncoming(text)
        print(f"[MQTT <-] {text}")
        confirm = self.nextOutboundMessage()
        if confirm:
            self.publishPayload(confirm)

    def connect(self):
        client = mqttClient.Client(client_id=self.client_id) if self.client_id else mqttClient.Client()
        client.on_connect = self._onConnect
        client.on_disconnect = self._onDisconnect
        client.on_message = self._onMessage

        if self.certificate and (self.verify_tls or os.path.isfile(self.certificate)):
            client.tls_set(ca_certs=self.certificate, cert_reqs=ssl.CERT_REQUIRED if self.verify_tls else ssl.CERT_NONE)
        else:
            client.tls_set(cert_reqs=ssl.CERT_NONE)

        client.tls_insecure_set(not self.verify_tls)
        if self.user:
            client.username_pw_set(self.user, self.password)

        client.connect(self.address, self.port)
        client.loop_start()
        self.client = client

    def disconnect(self):
        client = self.client
        self.client = None
        self.connected = False
        if client is not None:
            try:
                client.loop_stop()
            except Exception:
                pass
            try:
                client.disconnect()
            except Exception:
                pass

    def publishPayload(self, payload: str) -> bool:
        clean = str(payload or "").strip()
        if not clean or self.client is None:
            return False
        info = self.client.publish(self.topic, clean)
        return getattr(info, "rc", 0) == 0

    def _publishLoop(self):
        while self.getControl():
            try:
                message = self.nextOutboundMessage()
                if message:
                    self.publishPayload(message)
            except Exception as exc:
                print(f"[MQTT] Publish error: {exc}")
            self._sleepStep(self.publish_interval)

    def _workerTargets(self):
        return [("mqtt-publisher", self._publishLoop)]
