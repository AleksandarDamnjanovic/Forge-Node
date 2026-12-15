/*
*************** Name: KS Node
*************** Part of: Forge Node
*************** Direct MQTT over TLS transport implementation.
*/

#ifndef MQTT_TRANSPORT_H
#define MQTT_TRANSPORT_H

#include <Arduino.h>
#include <Adafruit_MQTT.h>
#include <Adafruit_MQTT_Client.h>
#if defined(ESP32)
#include <WiFi.h>
#include <mbedtls/md.h>
#include <mbedtls/x509_crt.h>
#else
#include <ESP8266WiFi.h>
#endif
#include <WiFiClientSecure.h>
#include "transport.hpp"

#if defined(ESP32)
class FingerprintWiFiClientSecure : public WiFiClientSecure {
    public:
        FingerprintWiFiClientSecure();

        bool setFingerprint(const char *fingerprintStr);

        using WiFiClientSecure::connect;
        int connect(IPAddress ip, uint16_t port) override;
        int connect(IPAddress ip, uint16_t port, int32_t timeout) override;
        int connect(const char *host, uint16_t port) override;
        int connect(const char *host, uint16_t port, int32_t timeout) override;

    private:
        bool verifyPeerFingerprint();

        uint8_t expectedDigest[32];
        size_t expectedLen;
        bool fingerprintConfigured;
};
#endif

class MQTT_TRANSPORT : public NODE_TRANSPORT {
    public:
        MQTT_TRANSPORT(
            NODE *node,
            const String &serverHost,
            uint16_t serverPort,
            const String &username,
            const String &password,
            const String &topic = "",
            const String &tlsFingerprint = "",
            unsigned long publishIntervalMs = 10000UL
        );

        virtual ~MQTT_TRANSPORT();

        virtual void begin() override;
        virtual void loop() override;
        virtual bool publishPayload(const String &payload) override;

    private:
        void ensureConnected();

        String serverHost;
        uint16_t serverPort;
        String username;
        String password;
        String topic;
        String tlsFingerprint;
        bool tlsConfigured;

#if defined(ESP32)
        FingerprintWiFiClientSecure wifiClient;
#else
        WiFiClientSecure wifiClient;
#endif
        Adafruit_MQTT_Client *mqtt;
        Adafruit_MQTT_Publish *publishing;
        Adafruit_MQTT_Subscribe *subscribing;
        unsigned long lastPublishMs;
};

#endif
