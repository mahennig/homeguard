package com.markushennig.homeguard.core.inventory;

import java.util.List;

/** The inventory cannot be used. The message lists every problem with its location; it never contains secrets. */
public class InventoryException extends RuntimeException {

    private final List<String> problems;

    public InventoryException(String source, List<String> problems) {
        super("Invalid inventory " + source + ":\n  - " + String.join("\n  - ", problems));
        this.problems = List.copyOf(problems);
    }

    public List<String> problems() {
        return problems;
    }
}
