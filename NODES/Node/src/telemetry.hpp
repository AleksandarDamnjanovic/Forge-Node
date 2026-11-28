/*
*************** Name: KS Node - TELEMETRY
*************** Part of: Forge Node
*************** Author: Aleksandar Damnjanovic AKA Kind Spirit
*************** YouTube channel: Kind Spirit Technology
*************** Date: 28.11.2026.
*************** Location: Kragujevac, Serbia
*/

#ifndef TELEMETRY_H
#define TELEMETRY_H

#include <Arduino.h>
#include <vector>
#include "node.hpp"

struct TELEMETRY_VARIABLE {
    int targetNodeIndex;
    String varName;
    String ref;
    String value;
};

/*
TELEMETRY node serves strictly to read variable values from AAU every epoh seconds.
It sends space-separated requests: TL_<nodeIndex>_<varName> ...
and parses space-separated responses: RD_<nodeIndex>_<value> ...
holding the received values in their respective variable slots.
*/
class TELEMETRY {
    public:
        TELEMETRY(int nodeIndex, int epohSeconds = 1);
        ~TELEMETRY() {}

        void addVariable(int targetNodeIndex, String varName);
        void addVariable(String varRef);

        String getRequest() const;
        String getResponse() const;
        void processMessage(String rawMessage);

        int getNodeIndex() const;
        int getEpoh() const;
        void setEpoh(int epohSeconds);
        int getVariableCount() const;

        String getValueByIndex(int index) const;
        String getValue(int targetNodeIndex, String varName) const;
        String getValue(String varRef) const;
        float getFloatValue(String varRef) const;
        int getIntValue(String varRef) const;

        const std::vector<TELEMETRY_VARIABLE>& getVariables() const;

    private:
        static String stripLeadingDollar(String name);
        int nodeIndex;
        int epohSeconds;
        std::vector<TELEMETRY_VARIABLE> variables;
};

#endif
