/*
*************** Name: KS Node
*************** Part of: KS Smart Systems
*************** Author: Aleksandar Damnjanovic AKA Kind Spirit
*************** YouTube channel: Kind Spirit Technology
*************** Date: 26.11.2024.
*************** Location: Kragujevac, Serbia
*/

#ifndef NODE_H
#define NODE_H

#include <Arduino.h>

#define NODE_NO_SLAVE   -1
#define NODE_MASTER      0
#define NODE_SLAVE       1
#define NODE_SHUNT       2
#define NODE_BRIDGE      3
#define NODE_DELEGATE    4

// Transport mode constants (user network/credential config lives in main.cpp)
#define NODE_TRANSPORT_MODE_MQTT        0
#define NODE_TRANSPORT_MODE_API_BRIDGE  1

// Defined in main.cpp (used as default AES key argument by SHUNT/BRIDGE)
extern const char *NODE_AES_SECRET_KEY;

class NODE;
typedef void (*NodeHookCallback)(NODE *node);

class NODE{
    public:
        NODE(int type, 
            int slaveTo, 
            int *switches,
            int nodeIndex, 
            boolean *switchStates, 
            String *transmitters, 
            float *sensors,
            int numOfSwitches,
            int numOfSensors,
            int numOfTransmitters,
            String *signals = NULL,
            int numOfSignals = 0);

        virtual ~NODE() {}

        int getSwitchByIndex(int index);
        boolean getSwitchStateByIndex(int index);
        String getTransmitterByIndex(int index);
        float getSensorByIndex(int index);
        String getSignalByIndex(int index);
        int *getSwitches();
        boolean *getSwitchStates();
        String *getTransmitters();
        float *getSensors();
        String *getSignals();
        int getNumOfSwitches();
        int getNumOfSensors();
        int getNumOfTransmitters();
        int getNumOfSignals();
        String compileMessage();
        int getNodeIndex();
        int getType();
        int getSlaveTo();

        virtual String getResponse();
        boolean validate();
        boolean processSensors();
        boolean processSwitches(int index, char* value);
        boolean processTransmitters(int index, char* value);
        boolean processInstruction(char* instruction);
        virtual void processMessage(String message);
        void setSwitchState(int index, int value);
        void setTransmitterValue(int index, String value);
        void setSensorValue(int index, float value);
        void setSignalValue(int index, String value);
        void sensorRead(int index);
        void setSensorsHandler(NodeHookCallback handler);
        void setTransmittersHandler(NodeHookCallback handler);
        void setHandlers(NodeHookCallback sensorsAndSignalsFn, NodeHookCallback handleTransmittersFn);

    private:
        int numOfSwitches;
        int numOfSensors;
        int numOfTransmitters;
        int numOfSignals;
        boolean *switchStates;
        int *switches;
        String *transmitters;
        float *sensors;
        String *signals;
        int type;
        int slaveTo;
        int nodeIndex;
        NodeHookCallback sensorsHandler;
        NodeHookCallback transmittersHandler;
};

#endif
