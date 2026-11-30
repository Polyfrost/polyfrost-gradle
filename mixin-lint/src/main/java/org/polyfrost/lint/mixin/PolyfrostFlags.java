package org.polyfrost.lint.mixin;

import com.google.errorprone.ErrorProneFlags;
import java.util.Optional;

public final class PolyfrostFlags {
    public static final String MOD_ID = "Polyfrost:ModId";
    public static final String MC_VERSION = "Polyfrost:McVersion";

    private PolyfrostFlags() {}

    public static Optional<String> modId(ErrorProneFlags flags) {
        return flags.get(MOD_ID).map(String::trim).filter(id -> !id.isEmpty());
    }

    public static Optional<McVersion> mcVersion(ErrorProneFlags flags) {
        return flags.get(MC_VERSION).flatMap(McVersion::parse);
    }
}
