/*
*************** Name: Forge Node
*************** Part of: Java Wrapper libraries
*************** Author: Aleksandar Damnjanovic AKA Kind Spirit
*************** YouTube channel: Kind Spirit Technology
*************** Date: 29.11.2026.
*************** Location: Kragujevac, Serbia
*/

package com.forge_node.wrapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class DELEGATE {

    public static class DelegateVariable {
        private final int targetNodeIndex;
        private final String varName;
        private final String ref;
        private String varType;
        private boolean writable;
        private String value;

        public DelegateVariable(int targetNodeIndex, String varName, String varType, boolean writable) {
            this.targetNodeIndex = targetNodeIndex;
            this.varName = varName;
            this.ref = "$" + targetNodeIndex + "$" + varName;
            this.varType = varType != null && !varType.isEmpty() ? varType : "auto";
            this.writable = writable;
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

        public String getVarType() {
            return varType;
        }

        public void setVarType(String varType) {
            this.varType = varType;
        }

        public boolean isWritable() {
            return writable;
        }

        public void setWritable(boolean writable) {
            this.writable = writable;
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
    private final List<DelegateVariable> variables = new ArrayList<>();
    private final Object lock = new Object();

    public DELEGATE(int nodeIndex, int epoh) {
        this.nodeIndex = nodeIndex;
        this.epoh = epoh > 0 ? epoh : 1;
    }

    public DELEGATE(int nodeIndex, int epoh, List<String> readingRefs) {
        this(nodeIndex, epoh);
        if (readingRefs != null) {
            for (String ref : readingRefs) {
                addReadingVariable(ref);
            }
        }
    }

    private static boolean validateValueForType(String varType, String value) {
        if (varType == null)
            return true;
        String vt = varType.trim();
        String val = value == null ? "" : value.trim();
        try {
            if ("int".equals(vt) || "fun".equals(vt)) {
                Integer.parseInt(val);
            } else if ("float".equals(vt)) {
                Float.parseFloat(val);
            }
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    public void addReadingVariable(String varRef) {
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
            addReadingVariable(targetIdx, name);
        } catch (NumberFormatException ignored) {
        }
    }

    public void addReadingVariable(int targetNodeIndex, String varName) {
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
            for (DelegateVariable dv : variables) {
                if (dv.getRef().equals(canonicalRef))
                    return;
            }
            variables.add(new DelegateVariable(targetNodeIndex, cleanName, "auto", false));
        }
    }

    public void addWritingVariable(String varType, String varRef) {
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
            addWritingVariable(varType, targetIdx, name);
        } catch (NumberFormatException ignored) {
        }
    }

    public void addWritingVariable(String varType, int targetNodeIndex, String varName) {
        if (varName == null)
            return;
        String cleanName = varName.trim();
        while (cleanName.startsWith("$")) {
            cleanName = cleanName.substring(1);
        }
        String cleanType = (varType == null || varType.trim().isEmpty()) ? "string" : varType.trim();
        if (targetNodeIndex <= 0 || cleanName.isEmpty())
            return;
        String canonicalRef = "$" + targetNodeIndex + "$" + cleanName;
        synchronized (lock) {
            for (DelegateVariable dv : variables) {
                if (dv.getRef().equals(canonicalRef)) {
                    dv.setVarType(cleanType);
                    dv.setWritable(true);
                    return;
                }
            }
            variables.add(new DelegateVariable(targetNodeIndex, cleanName, cleanType, true));
        }
    }

    public String getMessage() {
        synchronized (lock) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < variables.size(); i++) {
                if (i > 0)
                    sb.append(" ");
                DelegateVariable dv = variables.get(i);
                sb.append("TL_").append(dv.getTargetNodeIndex()).append("_").append(dv.getVarName());
            }
            return sb.toString();
        }
    }

    public String writeValue(String varRef, String newValue) {
        if (varRef == null || newValue == null)
            return "";
        String trimmedRef = varRef.trim();
        synchronized (lock) {
            for (DelegateVariable dv : variables) {
                if (dv.getRef().equals(trimmedRef)) {
                    if (!dv.isWritable()) {
                        throw new IllegalStateException("Variable " + trimmedRef + " is not declared in <writing>");
                    }
                    if (!validateValueForType(dv.getVarType(), newValue)) {
                        throw new IllegalArgumentException("Invalid value '" + newValue + "' for type " + dv.getVarType());
                    }
                    dv.setValue(newValue);
                    return "RI_" + dv.getTargetNodeIndex() + "_" + dv.getVarName() + "_" + newValue;
                }
            }
        }
        throw new IllegalArgumentException("Variable " + trimmedRef + " not found on DELEGATE node");
    }

    public String writeValue(int targetNodeIndex, String varName, String newValue) {
        String cleanName = varName == null ? "" : varName.trim();
        while (cleanName.startsWith("$")) {
            cleanName = cleanName.substring(1);
        }
        return writeValue("$" + targetNodeIndex + "$" + cleanName, newValue);
    }

    public void processInstructions(String rawMessage) {
        if (rawMessage == null)
            return;
        String trimmed = rawMessage.trim();
        if (trimmed.isEmpty() || trimmed.startsWith("TL_") || trimmed.startsWith("RI_"))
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
            for (DelegateVariable dv : variables) {
                if (dv.getRef().equals(trimmed))
                    return dv.getValue();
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
            for (DelegateVariable dv : variables) {
                if (dv.getTargetNodeIndex() == targetNodeIndex && dv.getVarName().equals(cleanName))
                    return dv.getValue();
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
            for (DelegateVariable dv : variables) {
                map.put(dv.getRef(), dv.getValue());
            }
            return map;
        }
    }
}
