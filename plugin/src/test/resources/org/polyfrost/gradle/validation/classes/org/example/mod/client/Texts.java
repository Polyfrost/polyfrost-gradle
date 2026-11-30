package org.example.mod.client;

public class Texts {
    public static final String TITLE = "example.title";
    private static final String CONFIG = "example.json";

    @Label("example.label.annotated")
    public String mode(boolean on, String suffix) {
        String prefix = "example.mode.";
        return prefix + (on ? "on" : "off") + suffix;
    }

    public String missing() {
        return "example.missing";
    }

    public String concat(String name) {
        return "example.dynamic." + name + "!";
    }

    public String vanilla() {
        return "key.example.toggle";
    }

    public @interface Label {
        String value();
    }
}
