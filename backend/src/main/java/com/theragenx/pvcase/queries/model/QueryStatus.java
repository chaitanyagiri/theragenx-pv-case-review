package com.theragenx.pvcase.queries.model;

import com.fasterxml.jackson.annotation.JsonValue;

public enum QueryStatus {

    OPEN("open");

    private final String wire;

    QueryStatus(String wire) {
        this.wire = wire;
    }

    @JsonValue
    public String wire() {
        return wire;
    }
}
