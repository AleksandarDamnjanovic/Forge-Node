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

#define NODE_FINGERPRINT         ""
#define NODE_WLAN_SSID           ""
#define NODE_WLAN_PASSWORD       ""

#define NODE_SERVER_ADDRESS      ""
#define NODE_SERVER_PORT         8883

#define NODE_MQTT_USERNAME       ""
#define NODE_MQTT_PASSWORD       ""

#define NODE_AES_SECRET_KEY      ""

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
};

#endif
