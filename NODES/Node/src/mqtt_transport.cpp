/*
*************** Name: KS Node
*************** Part of: Forge Node
*************** Direct MQTT over TLS transport implementation.
*/

#include "mqtt_transport.hpp"

MQTT_TRANSPORT::MQTT_TRANSPORT(
    NODE *node,
    const String &serverHost,
    uint16_t serverPort,
    const String &username,
    const String &password,
    const String &topic,
    const String &tlsFingerprintOrCa,
    bool insecureTls,
    unsigned long publishIntervalMs
) : NODE_TRANSPORT(node, publishIntervalMs),
    serverHost(serverHost),
    serverPort(serverPort),
    username(username),
    password(password),
    topic(topic.length() > 0 ? topic : username),
    tlsFingerprintOrCa(tlsFingerprintOrCa),
    insecureTls(insecureTls),
    mqtt(NULL),
    publishing(NULL),
    subscribing(NULL),
    lastPublishMs(0) {
}

MQTT_TRANSPORT::~MQTT_TRANSPORT() {
    if (this->subscribing != NULL) {
        delete this->subscribing;
        this->subscribing = NULL;
    }
    if (this->publishing != NULL) {
        delete this->publishing;
        this->publishing = NULL;
    }
    if (this->mqtt != NULL) {
        this->mqtt->disconnect();
        delete this->mqtt;
        this->mqtt = NULL;
    }
}

void MQTT_TRANSPORT::begin() {
#if defined(ESP32)
    if (this->insecureTls || this->tlsFingerprintOrCa.length() == 0) {
        this->wifiClient.setInsecure();
    } else {
        this->wifiClient.setCACert(this->tlsFingerprintOrCa.c_str());
    }
#else
    if (!this->insecureTls && this->tlsFingerprintOrCa.length() > 0) {
        this->wifiClient.setFingerprint(this->tlsFingerprintOrCa.c_str());
    } else {
        this->wifiClient.setInsecure();
    }
#endif

    if (this->mqtt == NULL) {
        this->mqtt = new Adafruit_MQTT_Client(
            &this->wifiClient,
            this->serverHost.c_str(),
            this->serverPort,
            this->username.c_str(),
            this->password.c_str()
        );
        this->publishing = new Adafruit_MQTT_Publish(this->mqtt, this->topic.c_str(), 1);
        this->subscribing = new Adafruit_MQTT_Subscribe(this->mqtt, this->topic.c_str(), 1);
        this->mqtt->subscribe(this->subscribing);
    }
    this->lastPublishMs = millis();
}

void MQTT_TRANSPORT::ensureConnected() {
    if (this->mqtt == NULL || this->mqtt->connected()) {
        return;
    }

    int counter = 5;
    int ret;
    while ((ret = this->mqtt->connect()) != 0) {
        Serial.println(this->mqtt->connectErrorString(ret));
        Serial.print("Return code: ");
        Serial.println(ret);
#if !defined(ESP32)
        Serial.println(this->wifiClient.getLastSSLError());
#endif
        this->mqtt->disconnect();
        delay(3000);
        counter--;
        if (counter == 0) {
            return;
        }
    }

    Serial.println("MQTT connection is established...");
}

bool MQTT_TRANSPORT::publishPayload(const String &payload) {
    if (this->mqtt == NULL || this->publishing == NULL || payload.length() == 0) {
        return false;
    }
    ensureConnected();
    if (!this->mqtt->connected()) {
        return false;
    }
    if (!this->publishing->publish(payload.c_str())) {
        Serial.println("error posting to mqtt");
        return false;
    }
    Serial.println("Message sent");
    return true;
}

void MQTT_TRANSPORT::loop() {
    if (this->mqtt == NULL) {
        return;
    }

    ensureConnected();
    if (!this->mqtt->connected()) {
        return;
    }

    Adafruit_MQTT_Subscribe *sub;
    while ((sub = this->mqtt->readSubscription(1000))) {
        if (sub == this->subscribing) {
            String message = String((char *)this->subscribing->lastread);
            if (isEchoMessage(message)) {
                break;
            }
            handleIncomingMessage(message);
            String response = nextOutboundMessage();
            if (response.length() > 0) {
                publishPayload(response);
            }
            this->lastPublishMs = millis();
        }
    }

    if (millis() - this->lastPublishMs > this->publishIntervalMs) {
        String response = nextOutboundMessage();
        if (response.length() > 0) {
            publishPayload(response);
        }
        this->lastPublishMs = millis();
    }
}
