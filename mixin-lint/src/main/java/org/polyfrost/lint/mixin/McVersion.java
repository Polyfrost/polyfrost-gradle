package org.polyfrost.lint.mixin;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public record McVersion(List<Integer> parts) implements Comparable<McVersion> {
    public static final McVersion FIRST_UNOBFUSCATED = new McVersion(List.of(26, 1));

    public McVersion {
        parts = List.copyOf(parts);
    }

    public static Optional<McVersion> parse(String text) {
        List<Integer> parts = new ArrayList<>();
        for (String segment : text.trim().split("\\.", -1)) {
            int digits = 0;
            while (digits < segment.length() && Character.isDigit(segment.charAt(digits))) {
                digits++;
            }
            if (digits == 0) {
                break;
            }
            try {
                parts.add(Integer.parseInt(segment.substring(0, digits)));
            } catch (NumberFormatException e) {
                break;
            }
            if (digits < segment.length()) {
                break;
            }
        }
        return parts.isEmpty() ? Optional.empty() : Optional.of(new McVersion(parts));
    }

    public boolean isObfuscated() {
        return compareTo(FIRST_UNOBFUSCATED) < 0;
    }

    @Override
    public int compareTo(McVersion other) {
        int length = Math.max(parts.size(), other.parts.size());
        for (int i = 0; i < length; i++) {
            int mine = i < parts.size() ? parts.get(i) : 0;
            int theirs = i < other.parts.size() ? other.parts.get(i) : 0;
            if (mine != theirs) {
                return Integer.compare(mine, theirs);
            }
        }
        return 0;
    }

    @Override
    public String toString() {
        StringBuilder builder = new StringBuilder();
        for (int part : parts) {
            if (!builder.isEmpty()) {
                builder.append('.');
            }
            builder.append(part);
        }
        return builder.toString();
    }
}
