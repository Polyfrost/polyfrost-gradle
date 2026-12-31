package org.polyfrost.lint.mixin;

import com.google.errorprone.ErrorProneFlags;
import java.util.Optional;
import java.util.Set;

public final class PolyfrostFlags {
    public static final String MOD_ID = "Polyfrost:ModId";
    public static final String MC_VERSION = "Polyfrost:McVersion";
    public static final String LOADER = "Polyfrost:Loader";
    public static final String JAVA_PACKAGES = "Polyfrost:JavaPackages";
    public static final String NO_MIXIN_PACKAGES = "Polyfrost:NoMixinPackages";
    public static final String ALLOW_MIXIN_PACKAGES = "Polyfrost:AllowMixinPackages";

    private PolyfrostFlags() {}

    public static Optional<String> modId(ErrorProneFlags flags) {
        return flags.get(MOD_ID).map(String::trim).filter(id -> !id.isEmpty());
    }

    public static Optional<String> loader(ErrorProneFlags flags) {
        return flags.get(LOADER).map(String::trim).filter(id -> !id.isEmpty());
    }

    public static Set<String> javaPackages(ErrorProneFlags flags) {
        return flags.getSetOrEmpty(JAVA_PACKAGES);
    }

    public static Set<String> noMixinPackages(ErrorProneFlags flags) {
        return flags.getSetOrEmpty(NO_MIXIN_PACKAGES);
    }

    public static Set<String> allowMixinPackages(ErrorProneFlags flags) {
        return flags.getSetOrEmpty(ALLOW_MIXIN_PACKAGES);
    }

    public static Optional<McVersion> mcVersion(ErrorProneFlags flags) {
        return flags.get(MC_VERSION).flatMap(McVersion::parse);
    }
}
