/*
*************** Name: Forge Node
*************** Part of: Java Wrapper libraries
*************** Author: Aleksandar Damnjanovic AKA Kind Spirit
*************** YouTube channel: Kind Spirit Technology
*************** Date: 20.8.2026.
*************** Location: Kragujevac, Serbia
*/

package com.forge_node.wrapper;

import java.util.ArrayList;
import java.util.Locale;
import java.util.function.Consumer;

public class NODE {
    private int nodeIndex;
    private int numOfSwitches;
    private int numOfSensors;
    private int numOfTransmitters;
    private int numOfSignals;

    private boolean clientNodeSwitches[];
    private float clientNodeSensors[];
    private String clientNodeTransmitters[];
    private String clientNodeSignals[];
    private Consumer<NODE> sensorsHandler;
    private Consumer<NODE> transmittersHandler;

    private static String sanitizeSignal(String value) {
        if (value == null) return "";
        String clean = value.replace("\"", "").replace(" ", "").trim();
        return clean.length() > 10 ? clean.substring(0, 10) : clean;
    }

    public NODE(int nodeIndex, int numOfSwitches, int numOfSensors, int numOfTransmitters){
        this(nodeIndex, numOfSwitches, numOfSensors, numOfTransmitters, 0);
    }

    public NODE(int nodeIndex, int numOfSwitches, int numOfSensors, int numOfTransmitters, int numOfSignals){

        this.nodeIndex = nodeIndex;
        this.numOfSwitches = numOfSwitches;
        this.numOfSensors = numOfSensors;
        this.numOfTransmitters = numOfTransmitters;
        this.numOfSignals = Math.max(0, numOfSignals);

        boolean switches[]= new boolean[this.numOfSwitches];
        for(int i = 0 ; i < this.getNumOfSwitches(); i++)
            switches[i] = false;

        float sensors[]= new float[this.numOfSensors];
        for(int i = 0 ; i < this.getNumOfSensors(); i++)
            sensors[i] = 0;

        String transmitters[]= new String[this.numOfTransmitters];
        for(int i = 0 ; i < this.getNumOfTransmitters(); i++)
            transmitters[i] = "";

        String signals[] = new String[this.numOfSignals];
        for(int i = 0 ; i < this.numOfSignals; i++)
            signals[i] = "";

        this.clientNodeSwitches = switches;
        this.clientNodeSensors = sensors;
        this.clientNodeTransmitters= transmitters;
        this.clientNodeSignals = signals;

    }

    public NODE(int nodeIndex, int numOfSwitches, int numOfSensors, int numOfTransmitters,
        boolean clientNodeSwitches[], float clientNodeSensors[], String clientNodeTransmitters[]){
        this(nodeIndex, numOfSwitches, numOfSensors, numOfTransmitters, 0,
            clientNodeSwitches, clientNodeSensors, clientNodeTransmitters, new String[0]);
    }

    public NODE(int nodeIndex, int numOfSwitches, int numOfSensors, int numOfTransmitters, int numOfSignals,
        boolean clientNodeSwitches[], float clientNodeSensors[], String clientNodeTransmitters[], String clientNodeSignals[]){

        this.nodeIndex = nodeIndex;
        this.numOfSwitches = numOfSwitches;
        this.numOfSensors = numOfSensors;
        this.numOfTransmitters = numOfTransmitters;
        this.numOfSignals = clientNodeSignals != null ? Math.max(numOfSignals, clientNodeSignals.length) : Math.max(0, numOfSignals);

        this.clientNodeSwitches = clientNodeSwitches;
        this.clientNodeSensors = clientNodeSensors;
        this.clientNodeTransmitters= clientNodeTransmitters;
        if (clientNodeSignals != null) {
            this.clientNodeSignals = clientNodeSignals;
        } else {
            this.clientNodeSignals = new String[this.numOfSignals];
            for (int i = 0; i < this.numOfSignals; i++) this.clientNodeSignals[i] = "";
        }
    }

    public String getMessage(){
        String message= new String();

        for(int i = 0; i < getNumOfSwitches(); i++)
            message = message + "Cr_" + getNodeIndex() + "_C_" + i + "_" + (getSwitchValue(i)?"1":"0") + " ";
        
        for(int i = 0; i < getNumOfSensors(); i++)
            message = message + "Cr_" + getNodeIndex() + "_R_" + i + "_" + String.format(Locale.US, "%.2f", getSensorValue(i)) + " ";

        for(int i = 0; i < getNumOfSignals(); i++){
            String sigVal = sanitizeSignal(getSignalValue(i));
            if(!sigVal.isEmpty())
                message = message + "Ci_" + getNodeIndex() + "_SI_" + i + "_" + sigVal + " ";
        }
        
        message = message + "\n";

        return message;
    }

    public void processInstructions(String rawMessage){
        if(rawMessage == null || rawMessage.startsWith("Cr") || rawMessage.startsWith("Ci"))
            return;
        ArrayList<NODE_INSTRUCTION> lista= NODE_INSTRUCTION.getListOfInstructions(rawMessage);
        for(int i = 0; i < lista.size(); i++){
            if(lista.get(i).getNodeIndex() != this.getNodeIndex())
                continue;
            else{
                if(lista.get(i).getType()=='C')
                    this.writeSwitch(lista.get(i).getElementIndex(), (lista.get(i).getIntValue()==1? true : false));
                else if(lista.get(i).getType()=='T')
                    this.writeTransmitter(lista.get(i).getElementIndex(), lista.get(i).getStringValue());
            }
        }
        this.processSensors();
        this.validate();
    }

    public void setSensorsHandler(Consumer<NODE> handler) {
        this.sensorsHandler = handler;
    }

    public void setTransmittersHandler(Consumer<NODE> handler) {
        this.transmittersHandler = handler;
    }

    public void setHandlers(Consumer<NODE> sensorsAndSignalsFn, Consumer<NODE> handleTransmittersFn) {
        this.sensorsHandler = sensorsAndSignalsFn;
        this.transmittersHandler = handleTransmittersFn;
    }

    public boolean processSensors() {
        if (this.sensorsHandler != null) {
            this.sensorsHandler.accept(this);
        }
        return true;
    }

    public boolean validate() {
        if (this.transmittersHandler != null) {
            this.transmittersHandler.accept(this);
        }
        return true;
    }

    public int getNodeIndex() {
        return nodeIndex;
    }

    public int getNumOfSwitches() {
        return numOfSwitches;
    }

    public int getNumOfSensors() {
        return numOfSensors;
    }

    public int getNumOfTransmitters() {
        return numOfTransmitters;
    }

    public int getNumOfSignals() {
        return numOfSignals;
    }

    public boolean[] getClientNodeSwitches() {
        return clientNodeSwitches;
    }

    public float[] getClientNodeSensors() {
        return clientNodeSensors;
    }

    public String[] getClientNodeTransmitters() {
        return clientNodeTransmitters;
    }

    public String[] getClientNodeSignals() {
        return clientNodeSignals;
    }

    public void writeSwitch(int index, boolean value){
        if(index < this.getNumOfSwitches()  && index > -1)
            this.getClientNodeSwitches()[index]= value;
    }

    public void writeSensor(int index, float value){
        if(index < this.getNumOfSensors()  && index > -1)
            this.getClientNodeSensors()[index]= value;
    }

    public void writeTransmitter(int index, String value){
        if(index < this.getNumOfTransmitters()  && index > -1)
            this.getClientNodeTransmitters()[index]= value;
    }

    public void writeSignal(int index, String value){
        if(this.clientNodeSignals != null && index < this.getNumOfSignals() && index > -1)
            this.clientNodeSignals[index] = sanitizeSignal(value);
    }

    public boolean getSwitchValue(int index){
        if(index < this.getNumOfSwitches() && index > -1)
            return this.getClientNodeSwitches()[index];
        else
            return false;
    }

    public float getSensorValue(int index){
        if(index < this.getNumOfSensors() && index > -1)
            return this.getClientNodeSensors()[index];
        else
            return -1;
    }

    public String getTransmitterValue(int index){
        if(index < this.getNumOfTransmitters() && index > -1)
            return this.getClientNodeTransmitters()[index];
        else
            return "";
    }

    public String getSignalValue(int index){
        if(this.clientNodeSignals != null && index < this.getNumOfSignals() && index > -1)
            return this.clientNodeSignals[index];
        else
            return "";
    }

}