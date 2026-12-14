'''
*************** Name: Forge Node
*************** Part of: Python Wrapper libraries
*************** Author: Aleksandar Damnjanovic AKA Kind Spirit
*************** YouTube channel: Kind Spirit Technology
*************** Date: 22.8.2026.
*************** Location: Kragujevac, Serbia
'''

import time
import support
from MQTT_TRANSPORT import MQTT_TRANSPORT
from FN_API_BRIDGE_TRANSPORT import FN_API_BRIDGE_TRANSPORT


def buildTransport(mode: str = None, target_node=None):
    selected = str(mode or support.transport_mode or "mqtt").strip().lower()
    active_node = target_node if target_node is not None else support.node
    if selected in ("fn-api-bridge", "api-bridge", "api_bridge", "bridge", "http", "https"):
        return FN_API_BRIDGE_TRANSPORT(
            node=active_node,
            bridge_url=support.bridge_url,
            user=support.user,
            password=support.password,
            topic=support.topic,
            certificate=support.bridge_certificate,
            verify_tls=support.bridge_verify_tls,
            publish_interval=support.publish_interval,
            mode=support.bridge_mode,
        )
    return MQTT_TRANSPORT(
        node=active_node,
        address=support.address,
        port=support.port,
        user=support.user,
        password=support.password,
        topic=support.topic,
        certificate=support.certificate,
        verify_tls=support.verify_tls,
        publish_interval=support.publish_interval,
    )


if __name__ == "__main__":
    # Switch between direct MQTT ("mqtt") and FN-API-BRIDGE ("fn-api-bridge") in support.py
    # or instantiate MQTT_TRANSPORT(...) / FN_API_BRIDGE_TRANSPORT(...) directly.
    transport = buildTransport(support.transport_mode, support.node)
    transport.start()
    try:
        time.sleep(5)
    finally:
        transport.stop()
        support.control = False