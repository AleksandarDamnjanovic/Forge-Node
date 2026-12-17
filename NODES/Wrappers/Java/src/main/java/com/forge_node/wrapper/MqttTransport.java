package com.forge_node.wrapper;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.KeyManagementException;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.cert.CertificateException;

import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;

/**
 * Direct MQTT over TLS transport for Forge Node entities (uses JKS keystore certificates).
 */
public class MqttTransport extends AbstractNodeTransport {

    private final String ip;
    private final int port;
    private final String address;
    private final Object mqttLock = new Object();
    private final ExecutorService confirmExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "fn-mqtt-confirm");
        t.setDaemon(true);
        return t;
    });
    private MqttClient client;
    private MqttConnectOptions connectOptions;

    public MqttTransport(
            NODE node,
            String name,
            String password,
            String ip,
            int port,
            String keystorePath,
            String keystorePassword) {
        super(node, name, name, password);
        this.ip = ip == null ? "" : ip.trim();
        this.port = port;
        this.address = "ssl://" + this.ip + ":" + this.port;

        try {
            String clientId = (this.user.isEmpty() ? "fn-node" : this.user) + "-"
                    + UUID.randomUUID().toString().substring(0, 8);
            this.client = new MqttClient(this.address, clientId, new MemoryPersistence());
            SSLContext context = SSLContext.getInstance("TLS");
            if (keystorePath != null && !keystorePath.isBlank()) {
                TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
                KeyStore keyStore = KeyStore.getInstance("JKS");
                try (FileInputStream fis = new FileInputStream(keystorePath)) {
                    keyStore.load(fis, (keystorePassword == null ? "" : keystorePassword).toCharArray());
                }
                tmf.init(keyStore);
                context.init(null, tmf.getTrustManagers(), new SecureRandom());
            } else {
                context.init(null, null, new SecureRandom());
            }

            MqttConnectOptions options = new MqttConnectOptions();
            options.setSocketFactory(context.getSocketFactory());
            options.setUserName(this.user);
            options.setPassword(this.password.toCharArray());
            options.setCleanSession(true);
            options.setAutomaticReconnect(true);
            this.connectOptions = options;

            this.client.setCallback(new MqttCallbackExtended() {
                @Override
                public void connectComplete(boolean reconnect, String serverURI) {
                    if (topic == null || topic.isBlank()) {
                        return;
                    }
                    try {
                        client.subscribe(topic, 1);
                    } catch (MqttException e) {
                        e.printStackTrace();
                    }
                }

                @Override
                public void connectionLost(Throwable cause) {
                }

                @Override
                public void deliveryComplete(IMqttDeliveryToken token) {
                }

                @Override
                public void messageArrived(String incomingTopic, MqttMessage mqttMessage) {
                    String message = new String(mqttMessage.getPayload(), StandardCharsets.UTF_8);
                    handleIncoming(message);
                    if (!isEchoMessage(message) && getControl() && !confirmExecutor.isShutdown()) {
                        confirmExecutor.submit(() -> confirmAfterIncoming());
                    }
                }
            });

            this.client.connect(options);
        } catch (MqttException | NoSuchAlgorithmException | KeyStoreException | CertificateException | IOException | KeyManagementException e) {
            e.printStackTrace();
        }
    }

    private boolean ensureConnected() {
        if (this.client == null) {
            return false;
        }
        synchronized (this.mqttLock) {
            if (this.client.isConnected()) {
                return true;
            }
            if (this.connectOptions == null || !getControl()) {
                return false;
            }
            try {
                this.client.connect(this.connectOptions);
                return this.client.isConnected();
            } catch (MqttException e) {
                return false;
            }
        }
    }

    @Override
    public void startListening() {
        Thread listener = new Thread(() -> {
            if (this.client == null) {
                return;
            }
            if (ensureConnected() && this.topic != null && !this.topic.isBlank()) {
                synchronized (this.mqttLock) {
                    try {
                        if (this.client.isConnected()) {
                            this.client.subscribe(this.topic, 1);
                        }
                    } catch (MqttException e) {
                        e.printStackTrace();
                    }
                }
            }

            while (getControl()) {
                if (!this.client.isConnected()) {
                    ensureConnected();
                }
                sleepSafely(500L);
            }

            synchronized (this.mqttLock) {
                if (this.client != null && this.client.isConnected() && this.topic != null && !this.topic.isBlank()) {
                    try {
                        this.client.unsubscribe(this.topic);
                    } catch (MqttException e) {
                        e.printStackTrace();
                    }
                }
            }
        }, "fn-mqtt-listener");
        listener.setDaemon(true);
        listener.start();
    }

    @Override
    public void startPublishing() {
        Thread publisher = new Thread(() -> {
            while (getControl()) {
                if (ensureConnected()) {
                    String text = nextOutboundMessage();
                    if (!text.isEmpty()) {
                        publishPayload(text);
                    }
                }
                sleepSafely(getPublishIntervalMillis());
            }
        }, "fn-mqtt-publisher");
        publisher.setDaemon(true);
        publisher.start();
    }

    @Override
    public boolean publishPayload(String payload) {
        if (this.client == null || payload == null || payload.isBlank() || this.topic == null || this.topic.isBlank()) {
            return false;
        }
        if (!this.client.isConnected()) {
            return false;
        }
        MqttMessage message = new MqttMessage(payload.getBytes(StandardCharsets.UTF_8));
        message.setQos(1);
        synchronized (this.mqttLock) {
            if (!this.client.isConnected()) {
                return false;
            }
            try {
                this.client.publish(this.topic, message);
                return true;
            } catch (MqttException e) {
                e.printStackTrace();
                return false;
            }
        }
    }

    @Override
    public void stop() {
        setControl(false);
        this.confirmExecutor.shutdownNow();
        synchronized (this.mqttLock) {
            if (this.client != null) {
                try {
                    if (this.client.isConnected()) {
                        this.client.disconnect();
                    }
                } catch (MqttException ignored) {
                }
                try {
                    this.client.close();
                } catch (MqttException ignored) {
                }
            }
        }
    }
}
