package dev.lapidary.update;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VersionTest {

    private static Version v(String text) {
        return Version.parse(text).orElseThrow();
    }

    @Test
    void versionsAndTagsAreRead() {
        assertEquals(List.of(1, 2, 0), v("1.2.0").numbers());
        assertEquals(List.of(1, 3), v("v1.3").numbers());
        assertEquals(List.of(2), v(" 2 ").numbers());
        assertEquals("1.2.0", v("v1.2.0").toString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "v", "1.", ".1", "1..2", "1.2.3.4.5", "1.3.0-rc1", "nightly", "V1.2", "1.2 beta",
            "-1.2", "1234567890.1"})
    void anythingElseIsNotAReleaseVersion(String text) {
        assertEquals(Optional.empty(), Version.parse(text));
    }

    @Test
    void nothingIsNotAVersion() {
        assertEquals(Optional.empty(), Version.parse(null));
        assertThrows(IllegalArgumentException.class, () -> new Version(List.of()));
        assertThrows(IllegalArgumentException.class, () -> new Version(List.of(1, -2)));
    }

    @Test
    void versionsCompareNumberByNumber() {
        assertTrue(v("1.10.0").isNewerThan(v("1.9.0")), "1.10 comes after 1.9");
        assertTrue(v("2.0").isNewerThan(v("1.99.99")));
        assertTrue(v("1.2.1").isNewerThan(v("1.2")));
        assertFalse(v("1.2").isNewerThan(v("1.2.0")));
        assertFalse(v("1.2.0").isNewerThan(v("1.2")));
        assertEquals(0, v("1.2").compareTo(v("v1.2.0")), "trailing zeros do not matter");
        assertTrue(v("1.2.0").compareTo(v("1.3.0")) < 0);
    }
}
