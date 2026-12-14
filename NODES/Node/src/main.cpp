/*
*************** Name: KS Node
*************** Part of: KS Smart Systems
*************** Author: Aleksandar Damnjanovic AKA Kind Spirit
*************** YouTube channel: Kind Spirit Technology
*************** Date: 26.11.2024.
*************** Location: Kragujevac, Serbia
*/

#include <Arduino.h>
#if defined(ESP32)
#include <WiFi.h>
#else
#include <ESP8266WiFi.h>
#endif
#include "node.hpp"
#include "transport.hpp"
#include "mqtt_transport.hpp"
#include "api_bridge_transport.hpp"

NODE *node;
NODE_TRANSPORT *transport;

int switches[1] = {D8};
boolean states[1] = {false};
float sensors[1] = {0.0f};
String transmitters[0] = {};
String signals[0] = {};

void setup() {
    Serial.begin(9600);
    Serial.println();
    Serial.println("Connecting...");

    WiFi.begin(NODE_WLAN_SSID, NODE_WLAN_PASSWORD);
    while (WiFi.status() != WL_CONNECTED) {
        delay(500);
        Serial.print("*");
    }
    Serial.println();
    Serial.print("Connected to wifi with address of ");
    Serial.println(WiFi.localIP());

    for (int n : switches) {
        pinMode(n, OUTPUT);
        digitalWrite(n, LOW);
    }

    node = new NODE(NODE_MASTER,
                    NODE_NO_SLAVE,
                    switches,
                    1,
                    states,
                    transmitters,
                    sensors,
                    1,
                    0,
                    0,
                    signals,
                    0);

#if NODE_TRANSPORT_MODE == NODE_TRANSPORT_MODE_API_BRIDGE
    transport = new FN_API_BRIDGE_TRANSPORT(
        node,
        NODE_API_BRIDGE_HOST,
        NODE_API_BRIDGE_PORT,
        NODE_MQTT_USERNAME,
        NODE_MQTT_PASSWORD,
        NODE_MQTT_USERNAME,
        NODE_API_BRIDGE_USE_HTTPS,
        NODE_API_BRIDGE_FINGERPRINT,
        NODE_API_BRIDGE_INSECURE_TLS,
        NODE_API_BRIDGE_SSE_MODE
    );
#else
    transport = new MQTT_TRANSPORT(
        node,
        NODE_SERVER_ADDRESS,
        NODE_SERVER_PORT,
        NODE_MQTT_USERNAME,
        NODE_MQTT_PASSWORD,
        NODE_MQTT_USERNAME,
        NODE_FINGERPRINT,
        String(NODE_FINGERPRINT).length() == 0
    );
#endif

    transport->begin();
}

void loop() {
    transport->loop();
}