/*
*************** Name: KS Node
*************** Part of: Forge Node
*************** HTTPS (POST /sync or SSE + POST /publish) transport targeting FN-API-BRIDGE.
*/

#ifndef API_BRIDGE_TRANSPORT_H
#define API_BRIDGE_TRANSPORT_H

#include <Arduino.h>
#if defined(ESP32)
#include <WiFi.h>
#else
#include <ESP8266WiFi.h>
#endif
#include <WiFiClient.h>
#include <WiFiClientSecure.h>
#include "transport.hpp"

class FN_API_BRIDGE_TRANSPORT : public NODE_TRANSPORT {
    public:
        FN_API_BRIDGE_TRANSPORT(
            NODE *node,
            const String &bridgeHost,
            uint16_t bridgePort,
            const String &username,
            const String &password,
            const String &topic = "",
            bool useHttps = true,
            const String &tlsFingerprintOrCa = "",
            bool insecureTls = true,
            bool sseMode = false,
            unsigned long publishIntervalMs = 10000UL,
            unsigned long syncPollIntervalMs = 1500UL
        );

        virtual ~FN_API_BRIDGE_TRANSPORT();

        virtual void begin() override;
        virtual void loop() override;
        virtual bool publishPayload(const String &payload) override;

        bool syncOnce(const String &payload);
        void setSseMode(bool enabled);
        bool isSseMode() const;
        void setSyncPollInterval(unsigned long intervalMs);

    private:
        Client *createClient(bool isStreamClient);
        void destroyClient(Client *client);
        void configureSecureClient(WiFiClientSecure &sec);
        bool sendHttpPost(const String &action, const String &body, String &responseBody, int &statusCode);
        String buildEndpoint(const String &action) const;
        static String urlEncode(const String &raw);
        static String decodeChunkedBody(const String &raw);
        static bool readHttpResponse(Client &client, int &statusCode, String &responseBody, unsigned long timeoutMs = 6000UL);

        void ensureSseConnected();
        void closeSseStream();
        void pollSseStream();

        String bridgeHost;
        uint16_t bridgePort;
        String username;
        String password;
        String topic;
        bool useHttps;
        String tlsFingerprintOrCa;
        bool insecureTls;
        bool sseMode;

        unsigned long syncPollIntervalMs;
        unsigned long lastSyncMs;
        unsigned long lastPublishMs;
        unsigned long lastSseAttemptMs;

        Client *sseClient;
        bool sseHeadersParsed;
        String sseEventName;
        String sseDataBuf;
        String sseLineBuf;
};

#endif
