package com.forge_node.wrapper;

/**
 * Shared thread-safe base class for Forge Node transport implementations.
 */
public abstract class AbstractNodeTransport implements Transport {

    protected final NODE node;
    protected final String user;
    protected final String password;
    protected final String topic;
    protected final Object lock = new Object();
    protected volatile boolean control = true;
    protected volatile long publishIntervalMillis = 1000L;

    protected AbstractNodeTransport(NODE node, String topic, String user, String password) {
        this.node = node;
        this.user = user == null ? "" : user.trim();
        this.password = password == null ? "" : password;
        String cleanTopic = topic == null ? "" : topic.trim();
        this.topic = cleanTopic.isEmpty() ? this.user : cleanTopic;
    }

    public void setPublishIntervalMillis(long intervalMillis) {
        this.publishIntervalMillis = Math.max(50L, intervalMillis);
    }

    public long getPublishIntervalMillis() {
        return this.publishIntervalMillis;
    }

    protected static boolean isEchoMessage(String message) {
        if (message == null) {
            return true;
        }
        String trimmed = message.trim();
        return trimmed.isEmpty() || trimmed.startsWith("Cr") || trimmed.startsWith("Ci");
    }

    protected void handleIncoming(String rawMessage) {
        if (isEchoMessage(rawMessage) || this.node == null) {
            return;
        }
        synchronized (this.lock) {
            this.node.processInstructions(rawMessage);
        }
    }

    protected String nextOutboundMessage() {
        if (this.node == null) {
            return "";
        }
        synchronized (this.lock) {
            this.node.processSensors();
            this.node.validate();
            String msg = this.node.getMessage();
            return msg == null ? "" : msg.trim();
        }
    }

    protected void confirmAfterIncoming() {
        String confirm = nextOutboundMessage();
        if (!confirm.isEmpty()) {
            publishPayload(confirm);
        }
    }

    protected void sleepSafely(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void setControl(boolean value) {
        synchronized (this.lock) {
            this.control = value;
        }
    }

    @Override
    public boolean getControl() {
        synchronized (this.lock) {
            return this.control;
        }
    }

    @Override
    public NODE getNode() {
        return this.node;
    }

    @Override
    public Object getLock() {
        return this.lock;
    }

    @Override
    public void writeSwitch(int index, boolean value) {
        synchronized (this.lock) {
            this.node.writeSwitch(index, value);
        }
    }

    @Override
    public void writeSensor(int index, float value) {
        synchronized (this.lock) {
            this.node.writeSensor(index, value);
        }
    }

    @Override
    public void writeTransmitter(int index, String value) {
        synchronized (this.lock) {
            this.node.writeTransmitter(index, value);
        }
    }

    @Override
    public void writeSignal(int index, String value) {
        synchronized (this.lock) {
            this.node.writeSignal(index, value);
        }
    }

    @Override
    public boolean getSwitchValue(int index) {
        synchronized (this.lock) {
            return this.node.getSwitchValue(index);
        }
    }

    @Override
    public float getSensorValue(int index) {
        synchronized (this.lock) {
            return this.node.getSensorValue(index);
        }
    }

    @Override
    public String getTransmitterValue(int index) {
        synchronized (this.lock) {
            return this.node.getTransmitterValue(index);
        }
    }

    @Override
    public String getSignalValue(int index) {
        synchronized (this.lock) {
            return this.node.getSignalValue(index);
        }
    }
}
