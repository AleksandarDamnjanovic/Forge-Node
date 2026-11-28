/*
*************** Name: KS Node - TELEMETRY
*************** Part of: Forge Node
*************** Author: Aleksandar Damnjanovic AKA Kind Spirit
*************** YouTube channel: Kind Spirit Technology
*************** Date: 28.11.2026.
*************** Location: Kragujevac, Serbia
*/

#include "telemetry.hpp"

TELEMETRY::TELEMETRY(int nodeIndex, int epohSeconds) {
    this->nodeIndex = nodeIndex;
    this->epohSeconds = epohSeconds > 0 ? epohSeconds : 1;
}

String TELEMETRY::stripLeadingDollar(String name) {
    name.trim();
    while (name.startsWith("$")) {
        name = name.substring(1);
    }
    return name;
}

void TELEMETRY::addVariable(int targetNodeIndex, String varName) {
    String cleanName = stripLeadingDollar(varName);
    if (targetNodeIndex <= 0 || cleanName.length() == 0)
        return;

    String canonicalRef = "$" + String(targetNodeIndex) + "$" + cleanName;
    for (size_t i = 0; i < this->variables.size(); i++) {
        if (this->variables[i].ref == canonicalRef)
            return;
    }

    TELEMETRY_VARIABLE tv;
    tv.targetNodeIndex = targetNodeIndex;
    tv.varName = cleanName;
    tv.ref = canonicalRef;
    tv.value = "";
    this->variables.push_back(tv);
}

void TELEMETRY::addVariable(String varRef) {
    varRef.trim();
    if (!varRef.startsWith("$"))
        return;
    int secondDollar = varRef.indexOf('$', 1);
    if (secondDollar <= 1)
        return;
    int targetIdx = varRef.substring(1, secondDollar).toInt();
    String name = varRef.substring(secondDollar + 1);
    addVariable(targetIdx, name);
}

String TELEMETRY::getRequest() const {
    String req = "";
    for (size_t i = 0; i < this->variables.size(); i++) {
        if (i > 0)
            req += " ";
        req += "TL_" + String(this->variables[i].targetNodeIndex) + "_" + this->variables[i].varName;
    }
    return req;
}

String TELEMETRY::getResponse() const {
    return getRequest();
}

void TELEMETRY::processMessage(String rawMessage) {
    rawMessage.trim();
    if (rawMessage.length() == 0 || rawMessage.startsWith("TL_"))
        return;

    size_t varPos = 0;
    int start = 0;
    int len = rawMessage.length();

    while (start < len) {
        while (start < len && rawMessage.charAt(start) == ' ')
            start++;
        if (start >= len)
            break;
        int end = rawMessage.indexOf(' ', start);
        if (end == -1)
            end = len;

        String token = rawMessage.substring(start, end);
        start = end + 1;

        if (!token.startsWith("RD_"))
            continue;

        int secondUnderscore = token.indexOf('_', 3);
        if (secondUnderscore == -1)
            continue;

        int respNodeIdx = token.substring(3, secondUnderscore).toInt();
        String respValue = token.substring(secondUnderscore + 1);

        if (varPos < this->variables.size() && this->variables[varPos].targetNodeIndex == respNodeIdx) {
            this->variables[varPos].value = respValue;
            varPos++;
        } else {
            for (size_t i = varPos; i < this->variables.size(); i++) {
                if (this->variables[i].targetNodeIndex == respNodeIdx) {
                    this->variables[i].value = respValue;
                    varPos = i + 1;
                    break;
                }
            }
        }
    }
}

int TELEMETRY::getNodeIndex() const {
    return this->nodeIndex;
}

int TELEMETRY::getEpoh() const {
    return this->epohSeconds;
}

void TELEMETRY::setEpoh(int epohSeconds) {
    if (epohSeconds > 0)
        this->epohSeconds = epohSeconds;
}

int TELEMETRY::getVariableCount() const {
    return (int)this->variables.size();
}

String TELEMETRY::getValueByIndex(int index) const {
    if (index >= 0 && index < (int)this->variables.size())
        return this->variables[index].value;
    return "";
}

String TELEMETRY::getValue(int targetNodeIndex, String varName) const {
    String cleanName = stripLeadingDollar(varName);
    for (size_t i = 0; i < this->variables.size(); i++) {
        if (this->variables[i].targetNodeIndex == targetNodeIndex && this->variables[i].varName == cleanName)
            return this->variables[i].value;
    }
    return "";
}

String TELEMETRY::getValue(String varRef) const {
    varRef.trim();
    for (size_t i = 0; i < this->variables.size(); i++) {
        if (this->variables[i].ref == varRef)
            return this->variables[i].value;
    }
    return "";
}

float TELEMETRY::getFloatValue(String varRef) const {
    return getValue(varRef).toFloat();
}

int TELEMETRY::getIntValue(String varRef) const {
    return getValue(varRef).toInt();
}

const std::vector<TELEMETRY_VARIABLE>& TELEMETRY::getVariables() const {
    return this->variables;
}
