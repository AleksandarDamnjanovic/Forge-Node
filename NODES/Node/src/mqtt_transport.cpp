/*
*************** Name: KS Node
*************** Part of: Forge Node
*************** Direct MQTT over TLS transport implementation.
*/

#include "mqtt_transport.hpp"

#if defined(ESP32)
namespace {
int hexNibble(char c) {
    if (c >= '0' && c <= '9') {
        return c - '0';
    }
    if (c >= 'a' && c <= 'f') {
        return 10 + (c - 'a');
    }
    if (c >= 'A' && c <= 'F') {
        return 10 + (c - 'A');
    }
    return -1;
}
}  // namespace

FingerprintWiFiClientSecure::FingerprintWiFiClientSecure()
    : WiFiClientSecure(), expectedLen(0), fingerprintConfigured(false) {
    memset(this->expectedDigest, 0, sizeof(this->expectedDigest));
}

bool FingerprintWiFiClientSecure::setFingerprint(const char *fingerprintStr) {
    this->fingerprintConfigured = false;
    this->expectedLen = 0;
    memset(this->expectedDigest, 0, sizeof(this->expectedDigest));

    if (fingerprintStr == nullptr) {
        return false;
    }

    size_t outLen = 0;
    int highNibble = -1;
    for (const char *p = fingerprintStr; *p != '\0'; ++p) {
        char ch = *p;
        if (ch == ':' || ch == ' ' || ch == '\t' || ch == '\r' || ch == '\n') {
            continue;
        }
        int nib = hexNibble(ch);
        if (nib < 0) {
            return false;
        }
        if (highNibble < 0) {
            highNibble = nib;
        } else {
            if (outLen >= sizeof(this->expectedDigest)) {
                return false;
            }
            this->expectedDigest[outLen++] = static_cast<uint8_t>((highNibble << 4) | nib);
            highNibble = -1;
        }
    }

    if (highNibble >= 0 || (outLen != 20 && outLen != 32)) {
        return false;
    }

    this->expectedLen = outLen;
    this->fingerprintConfigured = true;
    // Skip CA chain validation (self-signed broker certs); server cert fingerprint is verified in connect().
    this->setInsecure();
    return true;
}

bool FingerprintWiFiClientSecure::verifyPeerFingerprint() {
    if (!this->fingerprintConfigured || (this->expectedLen != 20 && this->expectedLen != 32)) {
        Serial.println("[MQTT ERROR] TLS fingerprint not configured. Refusing connection.");
        return false;
    }

    const mbedtls_x509_crt *peerCert = this->getPeerCertificate();
    if (peerCert == nullptr || peerCert->raw.p == nullptr || peerCert->raw.len == 0) {
        Serial.println("[MQTT ERROR] Missing broker certificate during TLS handshake. Refusing connection.");
        return false;
    }

    mbedtls_md_type_t mdType = (this->expectedLen == 32) ? MBEDTLS_MD_SHA256 : MBEDTLS_MD_SHA1;
    const mbedtls_md_info_t *mdInfo = mbedtls_md_info_from_type(mdType);
    if (mdInfo == nullptr) {
        Serial.println("[MQTT ERROR] Required mbedTLS digest algorithm unavailable. Refusing connection.");
        return false;
    }

    uint8_t actualDigest[32];
    memset(actualDigest, 0, sizeof(actualDigest));
    if (mbedtls_md(mdInfo, peerCert->raw.p, peerCert->raw.len, actualDigest) != 0) {
        Serial.println("[MQTT ERROR] Failed to compute broker certificate fingerprint. Refusing connection.");
        return false;
    }

    uint8_t diff = 0;
    for (size_t i = 0; i < this->expectedLen; i++) {
        diff |= static_cast<uint8_t>(actualDigest[i] ^ this->expectedDigest[i]);
    }
    if (diff != 0) {
        Serial.println("[MQTT ERROR] Broker certificate fingerprint mismatch! Refusing connection.");
        return false;
    }
    return true;
}

int FingerprintWiFiClientSecure::connect(IPAddress ip, uint16_t port) {
    if (!WiFiClientSecure::connect(ip, port)) {
        return 0;
    }
    if (!verifyPeerFingerprint()) {
        this->stop();
        return 0;
    }
    return 1;
}

int FingerprintWiFiClientSecure::connect(IPAddress ip, uint16_t port, int32_t timeout) {
    if (!WiFiClientSecure::connect(ip, port, timeout)) {
        return 0;
    }
    if (!verifyPeerFingerprint()) {
        this->stop();
        return 0;
    }
    return 1;
}

int FingerprintWiFiClientSecure::connect(const char *host, uint16_t port) {
    if (!WiFiClientSecure::connect(host, port)) {
        return 0;
    }
    if (!verifyPeerFingerprint()) {
        this->stop();
        return 0;
    }
    return 1;
}

int FingerprintWiFiClientSecure::connect(const char *host, uint16_t port, int32_t timeout) {
    if (!WiFiClientSecure::connect(host, port, timeout)) {
        return 0;
    }
    if (!verifyPeerFingerprint()) {
        this->stop();
        return 0;
    }
    return 1;
}
#endif

MQTT_TRANSPORT::MQTT_TRANSPORT(
    NODE *node,
    const String &serverHost,
    uint16_t serverPort,
    const String &username,
    const String &password,
    const String &topic,
    const String &tlsFingerprint,
    unsigned long publishIntervalMs
) : NODE_TRANSPORT(node, publishIntervalMs),
    serverHost(serverHost),
    serverPort(serverPort),
    username(username),
    password(password),
    topic(topic.length() > 0 ? topic : username),
    tlsFingerprint(tlsFingerprint),
    tlsConfigured(false),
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
    String tlsCred = this->tlsFingerprint;
    tlsCred.trim();
    this->tlsConfigured = false;

    if (tlsCred.length() == 0) {
        Serial.println("[MQTT ERROR] Broker SHA-1 fingerprint (NODE_FINGERPRINT) is required. Refusing unpinned MQTT connection.");
        return;
    }
    if (!this->wifiClient.setFingerprint(tlsCred.c_str())) {
        Serial.println("[MQTT ERROR] Invalid SHA-1 fingerprint format in NODE_FINGERPRINT. Refusing unpinned MQTT connection.");
        return;
    }
    this->tlsConfigured = true;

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
    if (!this->tlsConfigured || this->mqtt == NULL || this->mqtt->connected()) {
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
    if (!this->tlsConfigured || this->mqtt == NULL || this->publishing == NULL || payload.length() == 0) {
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
    if (!this->tlsConfigured || this->mqtt == NULL) {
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
