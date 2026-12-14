/*
*************** Name: KS Node
*************** Part of: Forge Node
*************** HTTPS (POST /sync or SSE + POST /publish) transport targeting FN-API-BRIDGE.
*/

#include "api_bridge_transport.hpp"

FN_API_BRIDGE_TRANSPORT::FN_API_BRIDGE_TRANSPORT(
    NODE *node,
    const String &bridgeHost,
    uint16_t bridgePort,
    const String &username,
    const String &password,
    const String &topic,
    bool useHttps,
    const String &tlsFingerprintOrCa,
    bool insecureTls,
    bool sseMode,
    unsigned long publishIntervalMs,
    unsigned long syncPollIntervalMs
) : NODE_TRANSPORT(node, publishIntervalMs),
    bridgeHost(bridgeHost),
    bridgePort(bridgePort),
    username(username),
    password(password),
    topic(topic.length() > 0 ? topic : username),
    useHttps(useHttps),
    tlsFingerprintOrCa(tlsFingerprintOrCa),
    insecureTls(insecureTls),
    sseMode(sseMode),
    syncPollIntervalMs(syncPollIntervalMs < 250UL ? 250UL : syncPollIntervalMs),
    lastSyncMs(0),
    lastPublishMs(0),
    lastSseAttemptMs(0),
    sseClient(NULL),
    sseHeadersParsed(false) {
}

FN_API_BRIDGE_TRANSPORT::~FN_API_BRIDGE_TRANSPORT() {
    closeSseStream();
}

void FN_API_BRIDGE_TRANSPORT::setSseMode(bool enabled) {
    if (this->sseMode != enabled) {
        this->sseMode = enabled;
        if (!enabled) {
            closeSseStream();
        }
    }
}

bool FN_API_BRIDGE_TRANSPORT::isSseMode() const {
    return this->sseMode;
}

void FN_API_BRIDGE_TRANSPORT::setSyncPollInterval(unsigned long intervalMs) {
    this->syncPollIntervalMs = intervalMs < 250UL ? 250UL : intervalMs;
}

void FN_API_BRIDGE_TRANSPORT::begin() {
    this->lastSyncMs = 0;
    this->lastPublishMs = millis();
    this->lastSseAttemptMs = 0;
}

void FN_API_BRIDGE_TRANSPORT::configureSecureClient(WiFiClientSecure &sec) {
#if defined(ESP32)
    if (this->insecureTls || this->tlsFingerprintOrCa.length() == 0) {
        sec.setInsecure();
    } else {
        sec.setCACert(this->tlsFingerprintOrCa.c_str());
    }
#else
    if (!this->insecureTls && this->tlsFingerprintOrCa.length() > 0) {
        sec.setFingerprint(this->tlsFingerprintOrCa.c_str());
    } else {
        sec.setInsecure();
    }
#endif
}

Client *FN_API_BRIDGE_TRANSPORT::createClient(bool isStreamClient) {
    (void)isStreamClient;
    if (this->useHttps) {
        WiFiClientSecure *sec = new WiFiClientSecure();
        configureSecureClient(*sec);
        sec->setTimeout(6000);
        return sec;
    }
    WiFiClient *plain = new WiFiClient();
    plain->setTimeout(6000);
    return plain;
}

void FN_API_BRIDGE_TRANSPORT::destroyClient(Client *client) {
    if (client != NULL) {
        client->stop();
        delete client;
    }
}

String FN_API_BRIDGE_TRANSPORT::urlEncode(const String &raw) {
    String encoded = "";
    const char *hex = "0123456789ABCDEF";
    for (unsigned int i = 0; i < raw.length(); i++) {
        char c = raw.charAt(i);
        if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') ||
            (c >= '0' && c <= '9') || c == '-' || c == '_' || c == '.' || c == '~') {
            encoded += c;
        } else {
            encoded += '%';
            encoded += hex[(c >> 4) & 0x0F];
            encoded += hex[c & 0x0F];
        }
    }
    return encoded;
}

String FN_API_BRIDGE_TRANSPORT::buildEndpoint(const String &action) const {
    return "/api/node/" + action + "/" + urlEncode(this->topic);
}

String FN_API_BRIDGE_TRANSPORT::decodeChunkedBody(const String &raw) {
    String out = "";
    int pos = 0;
    int len = raw.length();
    while (pos < len) {
        int lineEnd = raw.indexOf("\r\n", pos);
        if (lineEnd < 0) {
            break;
        }
        String sizeHex = raw.substring(pos, lineEnd);
        int semi = sizeHex.indexOf(';');
        if (semi >= 0) {
            sizeHex = sizeHex.substring(0, semi);
        }
        sizeHex.trim();
        long chunkSize = strtol(sizeHex.c_str(), NULL, 16);
        pos = lineEnd + 2;
        if (chunkSize <= 0) {
            break;
        }
        int endPos = pos + (int)chunkSize;
        if (endPos > len) {
            endPos = len;
        }
        out += raw.substring(pos, endPos);
        pos = endPos;
        if (pos + 2 <= len && raw.substring(pos, pos + 2) == "\r\n") {
            pos += 2;
        }
    }
    return out;
}

bool FN_API_BRIDGE_TRANSPORT::readHttpResponse(Client &client, int &statusCode, String &responseBody, unsigned long timeoutMs) {
    statusCode = 0;
    responseBody = "";

    unsigned long start = millis();
    String headers = "";
    bool headersDone = false;

    while (millis() - start < timeoutMs) {
        while (client.available()) {
            char c = (char)client.read();
            if (!headersDone) {
                headers += c;
                if (headers.endsWith("\r\n\r\n")) {
                    headersDone = true;
                    break;
                }
            } else {
                responseBody += c;
            }
            start = millis();
        }
        if (headersDone) {
            break;
        }
        if (!client.connected() && !client.available()) {
            break;
        }
        delay(5);
    }

    if (!headersDone) {
        return false;
    }

    int firstSpace = headers.indexOf(' ');
    if (firstSpace > 0) {
        statusCode = headers.substring(firstSpace + 1).toInt();
    }

    String lowerHeaders = headers;
    lowerHeaders.toLowerCase();
    bool isChunked = lowerHeaders.indexOf("transfer-encoding: chunked") >= 0;

    unsigned long bodyStart = millis();
    while (millis() - bodyStart < timeoutMs) {
        while (client.available()) {
            responseBody += (char)client.read();
            bodyStart = millis();
        }
        if (!client.connected() && !client.available()) {
            break;
        }
        delay(5);
    }

    if (isChunked) {
        responseBody = decodeChunkedBody(responseBody);
    }
    responseBody.trim();
    return statusCode > 0;
}

bool FN_API_BRIDGE_TRANSPORT::sendHttpPost(const String &action, const String &body, String &responseBody, int &statusCode) {
    statusCode = 0;
    responseBody = "";

    if (WiFi.status() != WL_CONNECTED || this->bridgeHost.length() == 0) {
        return false;
    }

    Client *client = createClient(false);
    if (client == NULL) {
        return false;
    }

    if (!client->connect(this->bridgeHost.c_str(), this->bridgePort)) {
        Serial.println("[BRIDGE] HTTPS connect failed");
        destroyClient(client);
        return false;
    }

    String authUser = this->username.length() > 0 ? this->username : this->topic;
    String request = "POST " + buildEndpoint(action) + " HTTP/1.1\r\n";
    request += "Host: " + this->bridgeHost + ":" + String(this->bridgePort) + "\r\n";
    request += "X-Node-User: " + authUser + "\r\n";
    request += "X-Node-Pass: " + this->password + "\r\n";
    request += "Content-Type: text/plain; charset=utf-8\r\n";
    request += "Accept-Encoding: identity\r\n";
    request += "Connection: close\r\n";
    request += "Content-Length: " + String(body.length()) + "\r\n\r\n";
    request += body;

    client->print(request);

    bool ok = readHttpResponse(*client, statusCode, responseBody);
    destroyClient(client);
    return ok && statusCode >= 200 && statusCode < 300;
}

bool FN_API_BRIDGE_TRANSPORT::publishPayload(const String &payload) {
    String clean = payload;
    clean.trim();
    if (clean.length() == 0) {
        return false;
    }
    String respBody;
    int statusCode = 0;
    bool ok = sendHttpPost("publish", clean, respBody, statusCode);
    if (!ok) {
        Serial.print("[BRIDGE] Publish failed HTTP ");
        Serial.println(statusCode);
        return false;
    }
    Serial.println("Message sent via FN-API-BRIDGE");
    return true;
}

bool FN_API_BRIDGE_TRANSPORT::syncOnce(const String &payload) {
    String clean = payload;
    clean.trim();
    String respBody;
    int statusCode = 0;
    bool ok = sendHttpPost("sync", clean, respBody, statusCode);
    if (!ok) {
        Serial.print("[BRIDGE] Sync failed HTTP ");
        Serial.println(statusCode);
        return false;
    }
    if (respBody.length() > 0 && !isEchoMessage(respBody)) {
        handleIncomingMessage(respBody);
        String confirm = nextOutboundMessage();
        if (confirm.length() > 0) {
            publishPayload(confirm);
            this->lastPublishMs = millis();
        }
    }
    return true;
}

void FN_API_BRIDGE_TRANSPORT::closeSseStream() {
    if (this->sseClient != NULL) {
        destroyClient(this->sseClient);
        this->sseClient = NULL;
    }
    this->sseHeadersParsed = false;
    this->sseEventName = "";
    this->sseDataBuf = "";
    this->sseLineBuf = "";
}

void FN_API_BRIDGE_TRANSPORT::ensureSseConnected() {
    if (this->sseClient != NULL && this->sseClient->connected()) {
        return;
    }
    closeSseStream();

    unsigned long now = millis();
    if (this->lastSseAttemptMs != 0 && now - this->lastSseAttemptMs < 2000UL) {
        return;
    }
    this->lastSseAttemptMs = now;

    if (WiFi.status() != WL_CONNECTED || this->bridgeHost.length() == 0) {
        return;
    }

    Client *client = createClient(true);
    if (client == NULL || !client->connect(this->bridgeHost.c_str(), this->bridgePort)) {
        Serial.println("[BRIDGE] SSE connect failed");
        destroyClient(client);
        return;
    }

    String authUser = this->username.length() > 0 ? this->username : this->topic;
    String req = "GET " + buildEndpoint("stream") + " HTTP/1.1\r\n";
    req += "Host: " + this->bridgeHost + ":" + String(this->bridgePort) + "\r\n";
    req += "X-Node-User: " + authUser + "\r\n";
    req += "X-Node-Pass: " + this->password + "\r\n";
    req += "Accept: text/event-stream\r\n";
    req += "Accept-Encoding: identity\r\n";
    req += "Connection: keep-alive\r\n\r\n";
    client->print(req);

    this->sseClient = client;
    this->sseHeadersParsed = false;
    this->sseEventName = "";
    this->sseDataBuf = "";
    this->sseLineBuf = "";
    Serial.println("[BRIDGE] SSE stream opened");
}

void FN_API_BRIDGE_TRANSPORT::pollSseStream() {
    ensureSseConnected();
    if (this->sseClient == NULL) {
        return;
    }

    while (this->sseClient->available()) {
        char c = (char)this->sseClient->read();
        if (c == '\r') {
            continue;
        }
        if (c != '\n') {
            this->sseLineBuf += c;
            continue;
        }

        String line = this->sseLineBuf;
        this->sseLineBuf = "";

        if (!this->sseHeadersParsed) {
            if (line.length() == 0) {
                this->sseHeadersParsed = true;
            }
            continue;
        }

        if (line.length() == 0) {
            this->sseDataBuf.trim();
            if (this->sseDataBuf.length() > 0) {
                if (this->sseEventName == "instruction" ||
                    (this->sseEventName.length() == 0 && !this->sseDataBuf.startsWith("CONNECTED "))) {
                    if (!isEchoMessage(this->sseDataBuf)) {
                        handleIncomingMessage(this->sseDataBuf);
                        String confirm = nextOutboundMessage();
                        if (confirm.length() > 0) {
                            publishPayload(confirm);
                            this->lastPublishMs = millis();
                        }
                    }
                }
            }
            this->sseEventName = "";
            this->sseDataBuf = "";
        } else if (line.startsWith(":")) {
            continue;
        } else if (line.startsWith("event:")) {
            this->sseEventName = line.substring(6);
            this->sseEventName.trim();
        } else if (line.startsWith("data:")) {
            String chunk = line.substring(5);
            chunk.trim();
            if (this->sseDataBuf.length() > 0) {
                this->sseDataBuf += "\n";
            }
            this->sseDataBuf += chunk;
        }
    }
}

void FN_API_BRIDGE_TRANSPORT::loop() {
    if (WiFi.status() != WL_CONNECTED) {
        return;
    }

    unsigned long now = millis();
    if (this->sseMode) {
        pollSseStream();
        if (now - this->lastPublishMs >= this->publishIntervalMs) {
            String outbound = nextOutboundMessage();
            if (outbound.length() > 0) {
                publishPayload(outbound);
            }
            this->lastPublishMs = millis();
        }
        return;
    }

    // Default ESP8266-friendly single-socket sync loop
    bool publishDue = (now - this->lastPublishMs >= this->publishIntervalMs);
    bool pollDue = (this->lastSyncMs == 0 || now - this->lastSyncMs >= this->syncPollIntervalMs);
    if (publishDue || pollDue) {
        String outbound = publishDue ? nextOutboundMessage() : "";
        if (syncOnce(outbound) && publishDue) {
            this->lastPublishMs = millis();
        }
        this->lastSyncMs = millis();
    }
}
