/*
*************** Name: KS Node - DELEGATE
*************** Part of: Forge Node
*************** Author: Aleksandar Damnjanovic AKA Kind Spirit
*************** YouTube channel: Kind Spirit Technology
*************** Date: 29.11.2026.
*************** Location: Kragujevac, Serbia
*/

#ifndef DELEGATE_H
#define DELEGATE_H

#include <Arduino.h>
#include <vector>
#include "node.hpp"

struct DELEGATE_VARIABLE {
    int targetNodeIndex;
    String varName;
    String ref;
    String varType;
    bool writable;
    String value;
};

/*
DELEGATE node reads both <reading> and <writing> variables from AAU every epoh seconds
using TL_<nodeIndex>_<varName> -> RD_<nodeIndex>_<value>, and can immediately write new values
for variables declared in <writing> using RI_<nodeIndex>_<varName>_<value> with data type validation.
*/
class DELEGATE {
    public:
        DELEGATE(int nodeIndex, int epohSeconds = 1);
        ~DELEGATE() {}

        void addReadingVariable(int targetNodeIndex, String varName);
        void addReadingVariable(String varRef);

        void addWritingVariable(String varType, int targetNodeIndex, String varName);
        void addWritingVariable(String varType, String varRef);

        String getRequest() const;
        String getResponse() const;
        void processMessage(String rawMessage);

        // Validates value against declared varType in <writing>, updates local value, and returns "RI_<nodeIdx>_<varName>_<value>"
        String writeValue(String varRef, String newValue);
        String writeValue(int targetNodeIndex, String varName, String newValue);

        int getNodeIndex() const;
        int getEpoh() const;
        void setEpoh(int epohSeconds);
        int getVariableCount() const;

        String getValueByIndex(int index) const;
        String getValue(int targetNodeIndex, String varName) const;
        String getValue(String varRef) const;
        float getFloatValue(String varRef) const;
        int getIntValue(String varRef) const;

        const std::vector<DELEGATE_VARIABLE>& getVariables() const;

    private:
        static String stripLeadingDollar(String name);
        static bool validateValueForType(String varType, String value);
        int nodeIndex;
        int epohSeconds;
        std::vector<DELEGATE_VARIABLE> variables;
};

#endif
