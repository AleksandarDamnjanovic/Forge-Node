/*
*************** Name: Forge Node
*************** Part of: Java Wrapper libraries
*************** Author: Aleksandar Damnjanovic AKA Kind Spirit
*************** YouTube channel: Kind Spirit Technology
*************** Date: 20.8.2026.
*************** Location: Kragujevac, Serbia
*/

package com.forge_node.wrapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/*
Shunt is a special mode in FN system. It receives instructions through MQTT and then uses only those instructions 
meant for itself, while all other passes towards its bridge and slaves. Communication with bridge is through tcp/ip
but other mediums can be used... like uard or bluetooth.
*/
public class SHUNT {

    private Client client;
    private shuntNode node;
    private int master;
    private int bridge;
    private int[] bridges;

    public SHUNT(NODE node, int bridgePort){
        this(node, bridgePort, "");
    }

    public SHUNT(NODE node, int bridgePort, String aesSecretKey){
        this.node = new shuntNode(node, bridgePort, aesSecretKey);
        this.master = node != null ? node.getNodeIndex() : -1;
        this.bridge = -1;
        this.bridges = new int[0];
    }

    public SHUNT(NODE node, int master, int bridge, int bridgePort){
        this(node, master, bridge, bridgePort, "");
    }

    public SHUNT(NODE node, int master, int bridge, int bridgePort, String aesSecretKey){
        this.node = new shuntNode(node, bridgePort, aesSecretKey);
        this.master = master;
        this.bridge = bridge;
        this.bridges = bridge >= 0 ? new int[]{bridge} : new int[0];
    }

    public SHUNT(NODE node, int master, int[] bridges, int bridgePort){
        this(node, master, bridges, bridgePort, "");
    }

    public SHUNT(NODE node, int master, int[] bridges, int bridgePort, String aesSecretKey){
        this.node = new shuntNode(node, bridgePort, aesSecretKey);
        this.master = master;
        this.bridges = bridges != null ? bridges : new int[0];
        this.bridge = this.bridges.length > 0 ? this.bridges[0] : -1;
    }

    public void setupClient(String name, String password, String ip, int port, String keystorePath,
            String keystorePassword){
        this.client = new Client(this.node, name, password, ip, port, keystorePath, keystorePassword);
    }

    public void setupTransport(Transport transport){
        this.client = new Client(transport);
    }

    public void setupApiBridgeClient(String bridgeUrl, String name, String password){
        this.client = Client.apiBridge(this.node, bridgeUrl, name, password);
    }

    public void setupApiBridgeClient(String bridgeUrl, String name, String password,
            String topic, boolean syncMode){
        this.client = Client.apiBridge(this.node, bridgeUrl, name, password, topic, syncMode);
    }

    public void setupApiBridgeClient(String bridgeUrl, String name, String password,
            String certOrKeystorePath, String keystorePassword, boolean verifyTls){
        // FnApiBridgeTransport manages self-signed HTTPS TLS internally and takes (node, url, user, pass).
        this.client = Client.apiBridge(this.node, bridgeUrl, name, password);
    }

    public Client getClient(){
        return this.client;
    }

    public shuntNode getNode(){
        return this.node;
    }

    public int getMasterIndex(){
        return this.master;
    }

    public int getBridgeIndex(){
        return  this.bridge;
    }

    public int[] getBridgeIndices(){
        return this.bridges;
    }

    public class shuntNode extends NODE{

        private List<NODE_INSTRUCTION> instructions;
        private List<NODE_INSTRUCTION> towardsBridge;
        private List<NODE_INSTRUCTION> confirmations;

        private boolean bridgingControl = false;
        private final Object lock = new Object();

        private int bridgePort = 10001;
        private String aesKey = "";

        public shuntNode(NODE node, int bridgePort){
            this(node, bridgePort, "");
        }

        public shuntNode(NODE node, int bridgePort, String aesSecretKey){
            super(node.getNodeIndex(), node.getNumOfSwitches(), node.getNumOfSensors(), node.getNumOfTransmitters(), node.getNumOfSignals(),
            node.getClientNodeSwitches(), node.getClientNodeSensors(), node.getClientNodeTransmitters(), node.getClientNodeSignals());
            instructions = new ArrayList<>();
            confirmations = new ArrayList<>();
            towardsBridge = new ArrayList<>();
            this.bridgePort = bridgePort;
            this.aesKey = aesSecretKey == null ? "" : aesSecretKey;
        }

        public void setAesKey(String secretKey){
            synchronized(lock){
                this.aesKey = secretKey == null ? "" : secretKey;
            }
        }

        public String getAesKey(){
            synchronized(lock){
                return this.aesKey;
            }
        }

        public String exchangeBridgePayload(String encryptedIncomingFromBridge){
            String key = getAesKey();
            String decrypted = CRYPTO.decrypt(encryptedIncomingFromBridge, key).trim();
            if(decrypted.startsWith("Cr") || decrypted.startsWith("Ci"))
                appendBridgeConfirmations(decrypted);
            String plainForBridge = generateMessageForTheBridge();
            return CRYPTO.encrypt(plainForBridge, key);
        }

        @Override 
        public String getMessage(){
            String message = super.getMessage();
            message = message.replace("\n", "");
            synchronized(lock){
                for(NODE_INSTRUCTION n : this.confirmations){
                    if(n.getType()=='I'){
                        message = message + "Ci_" + n.getNodeIndex() + "_SI_" + n.getElementIndex() + "_" + n.getStringValue() + " ";
                        continue;
                    }
                    message = message + "Cr_" + n.getNodeIndex() + "_" + n.getType() + "_" + 
                    n.getElementIndex() + "_";
                    if(n.getType()=='C')
                        message = message + n.getIntValue() + " ";
                    else if (n.getType()=='R')
                        message = message + String.format(java.util.Locale.US, "%.2f", n.getFloatValue()) + " ";
                }
                this.confirmations = new ArrayList<>();
            }
            message = message + "\n";
            return message;
        }

        @Override 
        public void processInstructions(String rawMessage){
            if(rawMessage == null)
                return;
            String trimmed = rawMessage.trim();
            if(trimmed.isEmpty() || trimmed.startsWith("Cr") || trimmed.startsWith("Ci"))
                return;
            this.instructions= NODE_INSTRUCTION.getListOfInstructions(trimmed);
            for(int i = 0; i < instructions.size(); i++){
                NODE_INSTRUCTION incoming = this.instructions.get(i);
                if(incoming.getNodeIndex() != this.getNodeIndex()){
                    synchronized(lock){
                        this.towardsBridge.removeIf(existing ->
                            existing.getNodeIndex() == incoming.getNodeIndex()
                            && existing.getType() == incoming.getType()
                            && existing.getElementIndex() == incoming.getElementIndex()
                        );
                        this.towardsBridge.add(incoming);
                    }
                }else{
                    if(incoming.getType()=='C')
                        this.writeSwitch(incoming.getElementIndex(), (incoming.getIntValue()==1? true : false));
                    else if(incoming.getType()=='T')
                        this.writeTransmitter(incoming.getElementIndex(), incoming.getStringValue());
                }
            }
            this.processSensors();
            this.validate();
        }

        public void startBridging(){
            new Thread(new Runnable() {
                @Override
                public void run() {
                    try (ServerSocket server = new ServerSocket()) {
                        server.setReuseAddress(true);
                        server.bind(new java.net.InetSocketAddress(bridgePort));
                        server.setSoTimeout(1000);
                        while(getBridgingControl()){
                            try (Socket client = server.accept()) {
                                client.setSoTimeout(60000);
                                InputStream is = client.getInputStream();
                                OutputStream os = client.getOutputStream();
                                byte data[] = new byte[4096];
                                int bytesRead = is.read(data);
                                String incoming = bytesRead > 0 ? new String(data, 0, bytesRead, StandardCharsets.UTF_8).trim() : "";

                                String encryptedReply = exchangeBridgePayload(incoming);

                                byte bm[] = encryptedReply.getBytes(StandardCharsets.UTF_8);
                                if(bm.length > 0){
                                    os.write(bm, 0, bm.length);
                                    os.flush();
                                }
                                Thread.sleep(200);
                            } catch (SocketTimeoutException ignored) {
                                // Periodic wakeup to re-check getBridgingControl()
                            } catch (IOException | InterruptedException t) {
                                if (t instanceof InterruptedException) {
                                    Thread.currentThread().interrupt();
                                    break;
                                }
                                t.printStackTrace();
                            }
                        }
                    } catch (IOException e) {
                        e.printStackTrace();
                    }
                }
            }, "fn-shunt-bridge").start();
        }

        public String generateMessageForTheBridge(){
            String message = "";
            
            synchronized(lock){
                for(NODE_INSTRUCTION n : this.towardsBridge){
                    message = message + "I_" + n.getNodeIndex() + "_" + n.getType() + "_" + 
                    n.getElementIndex();
                    
                    if(n.getType()!='S')
                        message = message + "_";
                    else
                        message = message + " ";

                    if(n.getType()=='C')
                        message = message + n.getIntValue() + " ";
                    else if (n.getType()=='T')
                        message = message + n.getStringValue() + " ";
                }
                message = message + "\n";
            }
           
            return message;
        }

        public void appendBridgeConfirmations(String rawMessage){
            List<NODE_INSTRUCTION>lista = NODE_INSTRUCTION.getListOfInstructions(rawMessage);
            synchronized(lock){
                for(NODE_INSTRUCTION incoming : lista){
                    this.confirmations.removeIf(existing ->
                        existing.getNodeIndex() == incoming.getNodeIndex()
                        && existing.getType() == incoming.getType()
                        && existing.getElementIndex() == incoming.getElementIndex()
                    );
                    this.confirmations.add(incoming);
                }
            }
        }

        public boolean getBridgingControl(){
            boolean toReturn = false;
            synchronized(lock){
                toReturn = this.bridgingControl;
            }
            return toReturn;
        }

        public void setBridgingControl(boolean value){
            synchronized(lock){
                this.bridgingControl = value;
            }
        }

    }

}