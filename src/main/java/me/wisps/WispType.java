package me.wisps;

import java.util.Locale;

public enum WispType {
    SPARKLE("sparkle", "Спаркл"),
    ENERGY("energy", "Энергосфера");

    private final String id;
    private final String displayName;

    WispType(String id, String displayName) {
        this.id = id;
        this.displayName = displayName;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public static WispType fromId(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.toLowerCase(Locale.ROOT);
        return switch (s) {
            case "sparkle", "sparkl", "allay", "спаркл" -> SPARKLE;
            case "energy", "energosphere", "vex", "энергосфера" -> ENERGY;
            default -> null;
        };
    }
}
