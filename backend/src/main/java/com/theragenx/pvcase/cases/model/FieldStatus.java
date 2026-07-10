package com.theragenx.pvcase.cases.model;

import com.fasterxml.jackson.annotation.JsonValue;

public enum FieldStatus {

    UNCHANGED("unchanged"),
    OVERRIDDEN("overridden"),
    NEW("new"),
    UNTOUCHED("untouched");

    private final String wire;

    FieldStatus(String wire) {
        this.wire = wire;
    }

    @JsonValue
    public String wire() {
        return wire;
    }
}
