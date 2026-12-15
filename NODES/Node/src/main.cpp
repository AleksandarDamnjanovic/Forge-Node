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

// ============================================================================
// 1. NETWORK, TRANSPORT & CREDENTIALS (Edit here — no need to edit node.hpp)
// ============================================================================
#define NODE_WLAN_SSID                  ""
#define NODE_WLAN_PASSWORD              ""

// Transport mode:
//   NODE_TRANSPORT_MODE_MQTT       (0) -> direct MQTTS to broker (requires NODE_FINGERPRINT)
//   NODE_TRANSPORT_MODE_API_BRIDGE (1) -> HTTPS to fn-api-bridge (no fingerprint needed on node)
#ifndef NODE_TRANSPORT_MODE
#define NODE_TRANSPORT_MODE             NODE_TRANSPORT_MODE_MQTT
#endif

#define NODE_SERVER_ADDRESS             ""
#define NODE_SERVER_PORT                8883
#define NODE_MQTT_USERNAME              ""
#define NODE_MQTT_PASSWORD              ""
#define NODE_FINGERPRINT                ""      // Required for direct MQTT; unused in API Bridge mode

// FN-API-BRIDGE options (used when NODE_TRANSPORT_MODE == NODE_TRANSPORT_MODE_API_BRIDGE)
#define NODE_API_BRIDGE_HOST            NODE_SERVER_ADDRESS
#define NODE_API_BRIDGE_PORT            10444
#define NODE_API_BRIDGE_SSE_MODE        false   // Server-Sent Events over HTTPS: false = /sync polling, true = SSE stream

// Optional AES secret key (used by BRIDGE/SHUNT/DELEGATE encryption when enabled)
const char *NODE_AES_SECRET_KEY = "";

#include "node.hpp"
#include "transport.hpp"
#include "mqtt_transport.hpp"
#include "api_bridge_transport.hpp"

NODE *node;
NODE_TRANSPORT *transport;

// ============================================================================
// 2. HARDWARE ELEMENTS (Match counts with new NODE(...) in setup() and your .fn script)
// ============================================================================
#if defined(ESP32)
int switches[1] = {2};
#else
int switches[1] = {D8};
#endif
boolean states[1] = {false};
float sensors[1] = {0.0f};
String transmitters[0] = {};
String signals[0] = {};

// ============================================================================
// 3. USER HARDWARE LOGIC (Edit ONLY these two functions — do not edit node.cpp)
// ----------------------------------------------------------------------------
// - handleTransmitters(node): runs inside NODE::validate() right after switches
//   are written to GPIO pins (both on incoming commands and outbound sync).
//   Use node->getTransmitterByIndex(i) / node->getNumOfTransmitters() to drive
//   PWM outputs, servos, displays, motors, or custom peripherals.
//
// - sensorsAndSignals(node): runs inside NODE::processSensors() on incoming
//   instructions and before every outbound message.
//   Use node->setSensorValue(i, val) and node->setSignalValue(i, "EVENT") to
//   report sensor measurements and node-originated signals (<=10 chars, no spaces).
// ============================================================================
void handleTransmitters(NODE *node) {
    (void)node;
    // Example:
    // if (node->getNumOfTransmitters() > 0) {
    //     String speed = node->getTransmitterByIndex(0);
    //     analogWrite(D6, speed.toInt());
    // }
}

void sensorsAndSignals(NODE *node) {
    (void)node;
    // Example:
    // node->setSensorValue(0, analogRead(A0) * (3.3f / 1024.0f));
    // node->setSignalValue(0, digitalRead(D5) == LOW ? "BTN1" : "");
}
// ============================================================================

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

    node = new NODE(NODE_MASTER,            // Node role (NODE_MASTER, NODE_SLAVE, NODE_SHUNT, NODE_BRIDGE, NODE_DELEGATE)
                    NODE_NO_SLAVE,          // Parent node index if acting as SLAVE (NODE_NO_SLAVE if standalone)
                    switches,               // Array of GPIO pin numbers for switches (digital outputs)
                    1,                      // Node index matching your .fn script (e.g. 1("Lamp", ...))
                    states,                 // Boolean array holding current ON/OFF state of each switch
                    transmitters,           // String array holding incoming transmitter target values
                    sensors,                // Float array holding sensor readings reported to server
                    1,                      // Number of switches (length of switches[] and states[])
                    0,                      // Number of sensors (length of sensors[])
                    0,                      // Number of transmitters (length of transmitters[])
                    signals,                // String array holding node-originated event signals
                    0);                     // Number of signals (length of signals[])
    node->setHandlers(sensorsAndSignals, handleTransmitters);

    for (int i = 0; i < node->getNumOfSwitches(); i++) {
        pinMode(switches[i], OUTPUT);
        digitalWrite(switches[i], LOW);
    }

#if NODE_TRANSPORT_MODE == NODE_TRANSPORT_MODE_API_BRIDGE
    transport = new FN_API_BRIDGE_TRANSPORT(
        node,
        NODE_API_BRIDGE_HOST,
        NODE_API_BRIDGE_PORT,
        NODE_MQTT_USERNAME,
        NODE_MQTT_PASSWORD,
        NODE_MQTT_USERNAME,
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
        NODE_FINGERPRINT
    );
#endif

    transport->begin();
}

void loop() {
    transport->loop();
}