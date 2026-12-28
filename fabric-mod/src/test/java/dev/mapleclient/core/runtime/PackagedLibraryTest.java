package dev.mapleclient.core.runtime;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PackagedLibraryTest {
    private static final byte[] FIRST = {1, 2, 3};
    private static final byte[] SECOND = {4, 5, 6};

    @TempDir Path directory;

    @Test
    void reusesAnIntactCopyAndRepairsAChangedOne() throws IOException {
        Path library = PackagedLibrary.install(FIRST, directory, "lib.so");
        Files.setLastModifiedTime(library, FileTime.fromMillis(1000));
        assertEquals(library, PackagedLibrary.install(FIRST, directory, "lib.so"));
        assertEquals(1000, Files.getLastModifiedTime(library).toMillis());

        Files.write(library, SECOND);
        assertArrayEquals(FIRST, Files.readAllBytes(PackagedLibrary.install(FIRST, directory, "lib.so")));
    }

    @Test
    void removesOlderVersionsButNothingElse() throws IOException {
        Path old = PackagedLibrary.install(FIRST, directory, "lib.so");
        Path unrelated = Files.createDirectories(directory.resolve("notes"));
        Path current = PackagedLibrary.install(SECOND, directory, "lib.so");
        try (Stream<Path> left = Files.list(directory)) {
            assertEquals(2, left.count());
        }
        assertTrue(Files.notExists(old));
        assertTrue(Files.exists(unrelated));
        try (Stream<Path> files = Files.list(current.getParent())) {
            assertEquals(1, files.count(), "no partial files left behind");
        }
    }

    @Test
    void namesPlatformsAsTheBuildPackagesThem() {
        assertEquals("windows-x86_64", PackagedLibrary.platform("Windows 11", "amd64"));
        assertEquals("macos-aarch64", PackagedLibrary.platform("Mac OS X", "aarch64"));
        assertEquals("macos-x86_64", PackagedLibrary.platform("Darwin", "x86_64"));
        assertEquals("linux-x86_64", PackagedLibrary.platform("Linux", "amd64"));
        assertEquals("maple_ui_ffi.dll", PackagedLibrary.fileName("Windows 11"));
        assertEquals("libmaple_ui_ffi.dylib", PackagedLibrary.fileName("Mac OS X"));
    }

    @Test
    void reportsAPlatformWithoutALibraryAsAbsent() throws IOException {
        assertNull(PackagedLibrary.extract(String.class, directory));
    }
}
