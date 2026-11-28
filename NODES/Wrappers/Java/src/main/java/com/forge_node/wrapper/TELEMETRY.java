/*
*************** Name: Forge Node
*************** Part of: Java Wrapper libraries
*************** Author: Aleksandar Damnjanovic AKA Kind Spirit
*************** YouTube channel: Kind Spirit Technology
*************** Date: 28.11.2026.
*************** Location: Kragujevac, Serbia
*/

package com.forge_node.wrapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class TELEMETRY {

    public static class TelemetryVariable {
        private final int targetNodeIndex;
        private final String varName;
        private final String ref;
        private String value;

        public TelemetryVariable(int targetNodeIndex, String varName) {
            this.targetNodeIndex = targetNodeIndex;
            this.varName = varName;
            this.ref = "$" + targetNodeIndex + "$" + varName;
            this.value = "";
        }

        public int getTargetNodeIndex() {
            return targetNodeIndex;
        }

        public String getVarName() {
            return varName;
        }

        public String getRef() {
            return ref;
        }

        public String getValue() {
            return value;
        }

        public void setValue(String value) {
            this.value = value != null ? value : "";
        }
    }

    private final int nodeIndex;
    private int epoh;
    private final List<TelemetryVariable> variables = new ArrayList<>();
    private final Object lock = new Object();

    public TELEMETRY(int nodeIndex, int epoh) {
        this.nodeIndex = nodeIndex;
        this.epoh = epoh > 0 ? epoh : 1;
    }

    public TELEMETRY(int nodeIndex, int epoh, List<String> variableRefs) {
        this(nodeIndex, epoh);
        if (variableRefs != null) {
            for (String ref : variableRefs) {
                addVariable(ref);
            }
        }
    }

    public void addVariable(String varRef) {
        if (varRef == null)
            return;
        String trimmed = varRef.trim();
        if (!trimmed.startsWith("$"))
            return;
        int secondDollar = trimmed.indexOf('$', 1);
        if (secondDollar <= 1)
            return;
        try {
            int targetIdx = Integer.parseInt(trimmed.substring(1, secondDollar));
            String name = trimmed.substring(secondDollar + 1);
            addVariable(targetIdx, name);
        } catch (NumberFormatException ignored) {
        }
    }

    public void addVariable(int targetNodeIndex, String varName) {
        if (varName == null)
            return;
        String cleanName = varName.trim();
        while (cleanName.startsWith("$")) {
            cleanName = cleanName.substring(1);
        }
        if (targetNodeIndex <= 0 || cleanName.isEmpty())
            return;
        String canonicalRef = "$" + targetNodeIndex + "$" + cleanName;
        synchronized (lock) {
            for (TelemetryVariable tv : variables) {
                if (tv.getRef().equals(canonicalRef))
                    return;
            }
            variables.add(new TelemetryVariable(targetNodeIndex, cleanName));
        }
    }

    public String getMessage() {
        synchronized (lock) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < variables.size(); i++) {
                if (i > 0)
                    sb.append(" ");
                TelemetryVariable tv = variables.get(i);
                sb.append("TL_").append(tv.getTargetNodeIndex()).append("_").append(tv.getVarName());
            }
            return sb.toString();
        }
    }

    public void processInstructions(String rawMessage) {
        if (rawMessage == null)
            return;
        String trimmed = rawMessage.trim();
        if (trimmed.isEmpty() || trimmed.startsWith("TL_"))
            return;

        String[] tokens = trimmed.split("\\s+");
        synchronized (lock) {
            int varPos = 0;
            for (String tok : tokens) {
                if (!tok.startsWith("RD_"))
                    continue;
                int secondUnderscore = tok.indexOf('_', 3);
                if (secondUnderscore == -1)
                    continue;
                int respNodeIdx;
                try {
                    respNodeIdx = Integer.parseInt(tok.substring(3, secondUnderscore));
                } catch (NumberFormatException e) {
                    continue;
                }
                String respVal = tok.substring(secondUnderscore + 1);

                if (varPos < variables.size() && variables.get(varPos).getTargetNodeIndex() == respNodeIdx) {
                    variables.get(varPos).setValue(respVal);
                    varPos++;
                } else {
                    for (int i = varPos; i < variables.size(); i++) {
                        if (variables.get(i).getTargetNodeIndex() == respNodeIdx) {
                            variables.get(i).setValue(respVal);
                            varPos = i + 1;
                            break;
                        }
                    }
                }
            }
        }
    }

    public int getNodeIndex() {
        return nodeIndex;
    }

    public int getEpoh() {
        synchronized (lock) {
            return epoh;
        }
    }

    public void setEpoh(int epoh) {
        if (epoh > 0) {
            synchronized (lock) {
                this.epoh = epoh;
            }
        }
    }

    public String getValue(String varRef) {
        if (varRef == null)
            return "";
        String trimmed = varRef.trim();
        synchronized (lock) {
            for (TelemetryVariable tv : variables) {
                if (tv.getRef().equals(trimmed))
                    return tv.getValue();
            }
        }
        return "";
    }

    public String getValue(int targetNodeIndex, String varName) {
        if (varName == null)
            return "";
        String cleanName = varName.trim();
        while (cleanName.startsWith("$")) {
            cleanName = cleanName.substring(1);
        }
        synchronized (lock) {
            for (TelemetryVariable tv : variables) {
                if (tv.getTargetNodeIndex() == targetNodeIndex && tv.getVarName().equals(cleanName))
                    return tv.getValue();
            }
        }
        return "";
    }

    public String getValueByIndex(int index) {
        synchronized (lock) {
            if (index >= 0 && index < variables.size())
                return variables.get(index).getValue();
        }
        return "";
    }

    public Map<String, String> getValuesMap() {
        synchronized (lock) {
            Map<String, String> map = new LinkedHashMap<>();
            for (TelemetryVariable tv : variables) {
                map.put(tv.getRef(), tv.getValue());
            }
            return map;
        }
    }
}
