package com.talentflow_api.ifcam.domain;

public enum IfcamCategory {
    KLX_INT("KLx_Int"),
    KLX_EXT("KLx_Ext");

    private final String token;

    IfcamCategory(String token) {
        this.token = token;
    }

    public String token() {
        return token;
    }

    public static IfcamCategory fromToken(String token) {
        for (IfcamCategory value : values()) {
            if (value.token.equals(token)) {
                return value;
            }
        }
        throw new IllegalArgumentException("Unknown IFCAM category token: " + token);
    }
}
