/*
*************** Name: KS Node
*************** Part of: Forge Node
*************** Base transport contract for microcontroller nodes (direct MQTT or FN-API-BRIDGE).
*/

#ifndef NODE_TRANSPORT_H
#define NODE_TRANSPORT_H

#include <Arduino.h>
#include "node.hpp"

class NODE_TRANSPORT {
    public:
        NODE_TRANSPORT(NODE *node, unsigned long publishIntervalMs = 10000UL)
            : node(node), publishIntervalMs(publishIntervalMs < 100UL ? 100UL : publishIntervalMs) {}

        virtual ~NODE_TRANSPORT() {}

        virtual void begin() = 0;
        virtual void loop() = 0;
        virtual bool publishPayload(const String &payload) = 0;

        void setPublishInterval(unsigned long intervalMs) {
            this->publishIntervalMs = intervalMs < 100UL ? 100UL : intervalMs;
        }

        unsigned long getPublishInterval() const {
            return this->publishIntervalMs;
        }

        NODE *getNode() const {
            return this->node;
        }

    protected:
        static bool isEchoMessage(const String &message) {
            String trimmed = message;
            trimmed.trim();
            if (trimmed.length() == 0) {
                return true;
            }
            return trimmed.startsWith("Cr") || trimmed.startsWith("Ci");
        }

        void handleIncomingMessage(const String &rawMessage) {
            if (this->node == NULL || isEchoMessage(rawMessage)) {
                return;
            }
            this->node->processMessage(rawMessage);
        }

        String nextOutboundMessage() {
            if (this->node == NULL) {
                return "";
            }
            this->node->processSensors();
            this->node->validate();
            String resp = this->node->getResponse();
            resp.trim();
            return resp;
        }

        NODE *node;
        unsigned long publishIntervalMs;
};

#endif
