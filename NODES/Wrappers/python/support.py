'''
*************** Name: Forge Node
*************** Part of: Python Wrapper libraries
*************** Author: Aleksandar Damnjanovic AKA Kind Spirit
*************** YouTube channel: Kind Spirit Technology
*************** Date: 22.8.2026.
*************** Location: Kragujevac, Serbia
'''

import paho.mqtt.client as mqttClient
from NODE import NODE

# Transport mode selection: "mqtt" (direct broker) or "fn-api-bridge" (HTTPS SSE + POST)
transport_mode = "mqtt"

# Direct MQTT settings
address= "192.168.0.24"
port = 8883
user = "1f"
password = "00004444"
topic = user
certificate = "./ca.crt"
verify_tls = False

# FN-API-BRIDGE settings (used when transport_mode == "fn-api-bridge")
bridge_url = "https://192.168.0.24:10444"
bridge_certificate = "./api-bridge.crt"
bridge_verify_tls = False
bridge_mode = "sse" # "sse" (GET /stream + POST /publish) or "sync" (POST /sync)
publish_interval = 1.0

control= True
client = mqttClient.Client()

switches = [False, False]
sensors = [float(0.1), float(24.5)]
transmitters = ["", ""]
node = NODE(1, 2, 2, 2, switches, sensors, transmitters)