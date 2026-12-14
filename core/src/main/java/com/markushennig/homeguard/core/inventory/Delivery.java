package com.markushennig.homeguard.core.inventory;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Locale;

/** When an alert of a given severity is delivered. */
public enum Delivery {
    IMMEDIATE, DAILY, WEEKLY, OFF;

    @JsonCreator
    public static Delivery parse(String value) {
        return valueOf(value.toUpperCase(Locale.ROOT));
    }

    @JsonValue
    public String value() {
        return name().toLowerCase(Locale.ROOT);
    }
}
