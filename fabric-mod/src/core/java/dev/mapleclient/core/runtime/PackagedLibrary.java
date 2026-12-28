package dev.mapleclient.core.runtime;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Locale;

/**
 * Finds the Maple-UI library for this computer inside the mod jar and copies it to a stable place it can be loaded from.
 *
 * <p>The folder is named after the library's SHA-256, so each version is written once, and an existing copy is only reused when
 * its contents still match. A temporary file per launch would pile up on Windows, which cannot delete a library while it is loaded.
 */
public final class PackagedLibrary {
    private PackagedLibrary() { }

    /** Name used both for the folder in the jar and in the build scripts, such as {@code windows-x86_64}. */
    public static String platform() { return platform(System.getProperty("os.name", ""), System.getProperty("os.arch", "")); }

    static String platform(String osName, String osArch) {
        String arch = osArch.toLowerCase(Locale.ROOT);
        if (arch.equals("amd64")) arch = "x86_64";
        else if (arch.equals("arm64")) arch = "aarch64";
        return family(osName) + "-" + arch;
    }

    static String fileName(String osName) {
        String family = family(osName);
        return family.equals("windows") ? "maple_ui_ffi.dll" : family.equals("macos") ? "libmaple_ui_ffi.dylib" : "libmaple_ui_ffi.so";
    }

    private static String family(String osName) {
        String os = osName.toLowerCase(Locale.ROOT);
        // "Darwin" also contains "win", so macOS is matched first.
        return os.contains("mac") || os.contains("darwin") ? "macos" : os.contains("win") ? "windows" : "linux";
    }

    /** The extracted library, or null when the jar holds none for this computer. */
    public static Path extract(Class<?> owner, Path directory) throws IOException {
        String name = fileName(System.getProperty("os.name", ""));
        InputStream packaged = owner.getResourceAsStream("/natives/" + platform() + "/" + name);
        if (packaged == null) return null;
        try (InputStream in = packaged) {
            return install(readAll(in), directory, name);
        }
    }

    static Path install(byte[] library, Path directory, String name) throws IOException {
        String version = sha256(library);
        Path folder = directory.resolve(version);
        Path target = folder.resolve(name);
        if (!Files.isRegularFile(target) || !Arrays.equals(Files.readAllBytes(target), library)) {
            Files.createDirectories(folder);
            Path partial = Files.createTempFile(folder, name, ".part");
            try {
                Files.write(partial, library);
                move(partial, target);
            } finally {
                Files.deleteIfExists(partial);
            }
        }
        removeOtherVersions(directory, version);
        return target;
    }

    private static void move(Path partial, Path target) throws IOException {
        try {
            Files.move(partial, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException unsupported) {
            Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** Best effort: a version still loaded by another running game cannot be deleted on Windows and goes next time. */
    private static void removeOtherVersions(Path directory, String keep) {
        try (DirectoryStream<Path> versions = Files.newDirectoryStream(directory)) {
            for (Path version : versions) {
                String name = version.getFileName().toString();
                // Only folders this class creates: 64 hexadecimal characters.
                if (name.equals(keep) || !name.matches("[0-9a-f]{64}")) continue;
                try (DirectoryStream<Path> files = Files.newDirectoryStream(version)) {
                    for (Path file : files) Files.deleteIfExists(file);
                    Files.deleteIfExists(version);
                } catch (IOException inUse) {
                    // Left for the next launch.
                }
            }
        } catch (IOException unreadable) {
            // Cleaning up is optional; the library itself is in place.
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[16384];
        for (int read; (read = in.read(buffer)) >= 0;) out.write(buffer, 0, read);
        return out.toByteArray();
    }

    private static String sha256(byte[] bytes) throws IOException {
        try {
            StringBuilder hex = new StringBuilder(64);
            for (byte value : MessageDigest.getInstance("SHA-256").digest(bytes)) hex.append(String.format("%02x", value & 0xFF));
            return hex.toString();
        } catch (NoSuchAlgorithmException missing) {
            throw new IOException("SHA-256 is unavailable", missing);
        }
    }
}
