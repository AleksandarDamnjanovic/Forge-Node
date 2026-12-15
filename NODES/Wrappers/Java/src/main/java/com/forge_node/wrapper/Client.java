/*
*************** Name: Forge Node
*************** Part of: Java Wrapper libraries
*************** Author: Aleksandar Damnjanovic AKA Kind Spirit
*************** YouTube channel: Kind Spirit Technology
*************** Date: 20.8.2026.
*************** Location: Kragujevac, Serbia
*/

package com.forge_node.wrapper;

/**
 * Node communication facade delegating to a chosen Transport (MqttTransport or FnApiBridgeTransport).
 */
public class Client {

    private final Transport transport;

    public Client(NODE node, String name, String password, String ip, int port, String keystorePath,
            String keystorePassword) {
        this(new MqttTransport(node, name, password, ip, port, keystorePath, keystorePassword));
    }

    public Client(Transport transport) {
        if (transport == null) {
            throw new IllegalArgumentException("transport must not be null");
        }
        this.transport = transport;
    }

    public NODE getNode() {
        return this.transport.getNode();
    }

    public static Client mqtt(NODE node, String name, String password, String ip, int port, String keystorePath,
            String keystorePassword) {
        return new Client(new MqttTransport(node, name, password, ip, port, keystorePath, keystorePassword));
    }

    public static Client apiBridge(NODE node, String bridgeUrl, String name, String password) {
        return new Client(new FnApiBridgeTransport(node, bridgeUrl, name, password));
    }

    public static Client apiBridge(NODE node, String bridgeUrl, String name, String password,
            String topic, boolean syncMode) {
        return new Client(new FnApiBridgeTransport(node, bridgeUrl, name, password, topic, syncMode));
    }

    public Transport getTransport() {
        return this.transport;
    }

    public void startListening() {
        this.transport.startListening();
    }

    public void startPublishing() {
        this.transport.startPublishing();
    }

    public void stop() {
        this.transport.stop();
    }

    public boolean publishPayload(String payload) {
        return this.transport.publishPayload(payload);
    }

    public void setControl(boolean value) {
        this.transport.setControl(value);
    }

    public boolean getControl() {
        return this.transport.getControl();
    }

    public void writeSwitch(int index, boolean value) {
        this.transport.writeSwitch(index, value);
    }

    public void writeSensor(int index, float value) {
        this.transport.writeSensor(index, value);
    }

    public void writeTransmitter(int index, String value) {
        this.transport.writeTransmitter(index, value);
    }

    public void writeSignal(int index, String value) {
        this.transport.writeSignal(index, value);
    }

    public boolean getSwitchValue(int index) {
        return this.transport.getSwitchValue(index);
    }

    public float getSensorValue(int index) {
        return this.transport.getSensorValue(index);
    }

    public String getTransmitterValue(int index) {
        return this.transport.getTransmitterValue(index);
    }

    public String getSignalValue(int index) {
        return this.transport.getSignalValue(index);
    }
}