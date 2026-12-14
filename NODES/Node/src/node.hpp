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

// Transport selection: set NODE_TRANSPORT_MODE to NODE_TRANSPORT_MODE_MQTT or NODE_TRANSPORT_MODE_API_BRIDGE
#define NODE_TRANSPORT_MODE_MQTT        0
#define NODE_TRANSPORT_MODE_API_BRIDGE  1
#ifndef NODE_TRANSPORT_MODE
#define NODE_TRANSPORT_MODE             NODE_TRANSPORT_MODE_MQTT
#endif

// Direct MQTT broker configuration
#define NODE_SERVER_ADDRESS      ""
#define NODE_SERVER_PORT         8883

#define NODE_MQTT_USERNAME       ""
#define NODE_MQTT_PASSWORD       ""

// FN-API-BRIDGE configuration (HTTPS port 10444 by default)
#define NODE_API_BRIDGE_HOST            NODE_SERVER_ADDRESS
#define NODE_API_BRIDGE_PORT            10444
#define NODE_API_BRIDGE_USE_HTTPS       true
#define NODE_API_BRIDGE_FINGERPRINT     ""
#define NODE_API_BRIDGE_CA_CERT         ""
#define NODE_API_BRIDGE_INSECURE_TLS    true
#define NODE_API_BRIDGE_SSE_MODE        false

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
