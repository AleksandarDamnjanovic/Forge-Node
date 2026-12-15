package com.forge_node.wrapper;

/**
 * Common transport contract for Forge Node clients (direct MQTT or FN-API-BRIDGE).
 */
public interface Transport {

    void startListening();

    void startPublishing();

    void stop();

    boolean publishPayload(String payload);

    void setControl(boolean value);

    boolean getControl();

    NODE getNode();

    Object getLock();

    void writeSwitch(int index, boolean value);

    void writeSensor(int index, float value);

    void writeTransmitter(int index, String value);

    void writeSignal(int index, String value);

    boolean getSwitchValue(int index);

    float getSensorValue(int index);

    String getTransmitterValue(int index);

    String getSignalValue(int index);
}
