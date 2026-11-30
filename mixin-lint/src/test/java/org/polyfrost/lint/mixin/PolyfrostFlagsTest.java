package org.polyfrost.lint.mixin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.errorprone.ErrorProneFlags;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class PolyfrostFlagsTest {
    private static ErrorProneFlags flags(String... flags) {
        ErrorProneFlags.Builder builder = ErrorProneFlags.builder();
        for (String flag : flags) {
            builder.parseFlag(flag);
        }
        return builder.build();
    }

    @Test
    void readsTheModId() {
        assertEquals(Optional.of("polysprint"), PolyfrostFlags.modId(flags("-XepOpt:Polyfrost:ModId=polysprint")));
        assertEquals(Optional.empty(), PolyfrostFlags.modId(flags("-XepOpt:Polyfrost:ModId=")));
        assertEquals(Optional.empty(), PolyfrostFlags.modId(flags()));
    }

    @ParameterizedTest
    @CsvSource({
        "1.8.9, 1.8.9, true",
        "1.21.1, 1.21.1, true",
        "1.21.11, 1.21.11, true",
        "1.21.11-rc1, 1.21.11, true",
        "26.1, 26.1, false",
        "26.1-snapshot-1, 26.1, false",
        "26.1.2, 26.1.2, false",
        "26.3, 26.3, false"
    })
    void readsTheMinecraftVersion(String flag, String parsed, boolean obfuscated) {
        McVersion version = PolyfrostFlags.mcVersion(flags("-XepOpt:Polyfrost:McVersion=" + flag)).orElseThrow();
        assertEquals(parsed, version.toString());
        assertEquals(obfuscated, version.isObfuscated());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "latest", ".1"})
    void ignoresVersionsThatAreNotNumbers(String flag) {
        assertFalse(PolyfrostFlags.mcVersion(flags("-XepOpt:Polyfrost:McVersion=" + flag)).isPresent());
    }

    @Test
    void skipsWhenTheVersionIsAbsent() {
        assertFalse(PolyfrostFlags.mcVersion(flags()).isPresent());
    }

    @Test
    void ordersVersionsNumerically() {
        assertTrue(McVersion.parse("1.21.10").orElseThrow().compareTo(McVersion.parse("1.21.11").orElseThrow()) < 0);
        assertTrue(McVersion.parse("1.21.11").orElseThrow().compareTo(McVersion.parse("1.21.2").orElseThrow()) > 0);
        assertEquals(0, McVersion.parse("26.1").orElseThrow().compareTo(new McVersion(List.of(26, 1, 0))));
    }
}
