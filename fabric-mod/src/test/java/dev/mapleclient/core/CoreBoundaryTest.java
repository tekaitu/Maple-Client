package dev.mapleclient.core;

import org.junit.jupiter.api.Test;
import dev.mapleclient.compat.PlatformCapability;
import dev.mapleclient.compat.PlatformDescriptor;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The architecture boundary for Step 2 (Fabric Dependency Isolation).
 *
 * <ul>
 *   <li>{@code src/core/java} (package {@code dev.mapleclient.core}): Java 8 bytecode, zero external dependencies.</li>
 *   <li>{@code src/services/java}: pure Java 21 + Gson only, zero Minecraft, Fabric, Mixin, SLF4J, or LWJGL.</li>
 *   <li>{@code src/client/java} (and {@code src/main/java} if present): zero {@code net.fabricmc} or {@code org.spongepowered}.</li>
 *   <li>{@code src/fabric/java}: {@code net.fabricmc} confined to {@code MapleFabricClient} and {@code FabricRuntimeEnv};
 *       {@code org.spongepowered} confined to {@code mixin/}.</li>
 *   <li>{@code src/gametest/java}: isolated Fabric API game tests, never packaged into the production jar.</li>
 * </ul>
 */
class CoreBoundaryTest {
    private static final List<String> FORBIDDEN_CORE = List.of(
        "net.minecraft", "com.mojang", "net.fabricmc", "net.minecraftforge", "net.neoforged",
        "org.spongepowered", "org.lwjgl", "org.slf4j", "org.apache.logging", "com.google",
        "dev.mapleclient.client"
    );

    private static final List<String> FORBIDDEN_SERVICES = List.of(
        "net.minecraft", "com.mojang", "net.fabricmc", "net.minecraftforge", "net.neoforged",
        "org.spongepowered", "org.lwjgl", "org.slf4j", "org.apache.logging"
    );

    private static Path coreRoot() {
        Path p = Paths.get("src/core/java").toAbsolutePath();
        for (int i = 0; i < 4 && !Files.isDirectory(p); i++) p = Paths.get("fabric-mod/src/core/java").toAbsolutePath();
        assertTrue(Files.isDirectory(p), "src/core/java not found from " + Paths.get("").toAbsolutePath());
        return p;
    }

    private static Path moduleRoot() {
        return coreRoot().getParent().getParent().getParent();
    }

    private static Path compatibilityApiRoot() {
        return moduleRoot().resolve("src/compatApi/java");
    }

    private static List<Path> javaFiles(Path root) throws IOException {
        if (!Files.isDirectory(root)) return List.of();
        try (Stream<Path> s = Files.walk(root)) {
            return s.filter(f -> f.toString().endsWith(".java")).sorted().collect(Collectors.toList());
        }
    }

    /**
     * Strips line ({@code //}) and block ({@code /* ... * /}) comments accurately across multiple lines
     * while preserving string literals and character literals intact so forbidden string references are still caught.
     */
    private static String stripComments(String src) {
        StringBuilder out = new StringBuilder(src.length());
        int n = src.length();
        boolean inLine = false;
        boolean inBlock = false;
        boolean inString = false;
        boolean inChar = false;
        for (int i = 0; i < n; i++) {
            char c = src.charAt(i);
            char next = i + 1 < n ? src.charAt(i + 1) : '\0';
            if (inLine) {
                if (c == '\n') {
                    inLine = false;
                    out.append('\n');
                }
                continue;
            }
            if (inBlock) {
                if (c == '*' && next == '/') {
                    inBlock = false;
                    i++;
                } else if (c == '\n') {
                    out.append('\n');
                }
                continue;
            }
            if (inString) {
                out.append(c);
                if (c == '\\' && i + 1 < n) {
                    out.append(next);
                    i++;
                } else if (c == '"') {
                    inString = false;
                }
                continue;
            }
            if (inChar) {
                out.append(c);
                if (c == '\\' && i + 1 < n) {
                    out.append(next);
                    i++;
                } else if (c == '\'') {
                    inChar = false;
                }
                continue;
            }
            if (c == '/' && next == '/') {
                inLine = true;
                i++;
            } else if (c == '/' && next == '*') {
                inBlock = true;
                i++;
            } else if (c == '"') {
                inString = true;
                out.append(c);
            } else if (c == '\'') {
                inChar = true;
                out.append(c);
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    private static void checkNoTokens(Path root, List<String> forbidden, String message) throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path f : javaFiles(root)) {
            String code = stripComments(Files.readString(f, StandardCharsets.UTF_8));
            String[] lines = code.split("\n", -1);
            String rel = moduleRoot().relativize(f).toString().replace('\\', '/');
            for (int i = 0; i < lines.length; i++) {
                String line = lines[i].trim();
                for (String bad : forbidden) {
                    if (line.contains(bad)) {
                        violations.add(rel + ":" + (i + 1) + ": " + line);
                    }
                }
            }
        }
        assertTrue(violations.isEmpty(), message + ":\n" + String.join("\n", violations));
    }

    @Test void coreHasSources() throws IOException {
        List<Path> core = javaFiles(coreRoot());
        assertTrue(core.size() >= 20, "expected the Core sources to exist, found " + core.size());
        assertTrue(javaFiles(compatibilityApiRoot()).size() >= 3, "compatibility API sources are missing");
    }

    @Test void everyCoreFileLivesInTheCorePackage() throws IOException {
        Path root = coreRoot();
        Pattern pkg = Pattern.compile("^package\\s+([\\w.]+);", Pattern.MULTILINE);
        for (Path f : javaFiles(root)) {
            String text = stripComments(Files.readString(f, StandardCharsets.UTF_8));
            Matcher m = pkg.matcher(text);
            assertTrue(m.find(), f + " has no package");
            String expected = root.relativize(f.getParent()).toString().replace('/', '.').replace('\\', '.');
            assertEquals(expected, m.group(1), f + " is in the wrong package");
            assertTrue(m.group(1).startsWith("dev.mapleclient.core"), f + " must be in dev.mapleclient.core");
        }
    }

    @Test void coreNeverReferencesMinecraftLoadersGraphicsOrTheClientCode() throws IOException {
        checkNoTokens(coreRoot(), FORBIDDEN_CORE, "Core must stay free of Minecraft, loader, Mixin, and client code");
    }

    /** Compiles the compatibility contract and Core together (empty classpath) at Java 8 level. */
    @Test void sharedFoundationCompilesAloneAtJava8() throws IOException {
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        assertNotNull(javac, "tests must run on a JDK");
        Path out = Files.createTempDirectory("core-java8");
        Path emptyClasspath = Files.createTempDirectory("empty-classpath");
        List<String> args = new ArrayList<>(List.of("--release", "8", "-proc:none", "-implicit:none",
            "-classpath", emptyClasspath.toString(), "-d", out.toString()));
        for (Path f : javaFiles(compatibilityApiRoot())) args.add(f.toString());
        for (Path f : javaFiles(coreRoot())) args.add(f.toString());
        ByteArrayOutputStream log = new ByteArrayOutputStream();
        int code = javac.run(null, log, log, args.toArray(new String[0]));
        assertEquals(0, code, "Shared foundation does not compile alone at Java 8:\n" + new String(log.toByteArray(), StandardCharsets.UTF_8));

        List<Path> classes;
        try (Stream<Path> files = Files.walk(out)) {
            classes = files.filter(file -> file.toString().endsWith(".class")).toList();
        }
        assertFalse(classes.isEmpty(), "Core compilation produced no class files");
        for (Path file : classes) {
            byte[] header = Files.readAllBytes(file);
            int major = ((header[6] & 0xff) << 8) | (header[7] & 0xff);
            assertEquals(52, major, file + " must target Java 8 class-file version 52");
        }
    }

    @Test void compatibilityDescriptorCopiesCapabilitiesAndReportsThemExplicitly() {
        java.util.Set<PlatformCapability> source = java.util.EnumSet.of(PlatformCapability.GUI_RENDERING);
        PlatformDescriptor descriptor = new PlatformDescriptor("1.8.9", "legacy-fabric", 8, source);
        source.add(PlatformCapability.NATIVE_UI);
        assertTrue(descriptor.supports(PlatformCapability.GUI_RENDERING));
        assertFalse(descriptor.supports(PlatformCapability.NATIVE_UI));
        assertEquals("1.8.9", descriptor.minecraftVersion());
        assertEquals(8, descriptor.javaMajorVersion());
        assertThrows(UnsupportedOperationException.class,
            () -> descriptor.capabilities().add(PlatformCapability.CLIPBOARD));
    }

    @Test void servicesStayFreeOfMinecraftLoadersAndMixin() throws IOException {
        Path servicesRoot = moduleRoot().resolve("src/services/java");
        assertTrue(Files.isDirectory(servicesRoot), "src/services/java not found at " + servicesRoot);
        List<Path> files = javaFiles(servicesRoot);
        assertTrue(files.size() >= 4, "expected shared Services sources, found " + files.size());
        checkNoTokens(servicesRoot, FORBIDDEN_SERVICES, "Services must depend only on Core and Gson");

        // Ensure Services imports stay strictly within java.*, com.google.gson.*, core, and its own packages.
        List<String> importViolations = new ArrayList<>();
        Pattern imp = Pattern.compile("^import\\s+(?:static\\s+)?([\\w.*]+);", Pattern.MULTILINE);
        for (Path f : files) {
            String code = stripComments(Files.readString(f, StandardCharsets.UTF_8));
            String rel = moduleRoot().relativize(f).toString().replace('\\', '/');
            Matcher m = imp.matcher(code);
            while (m.find()) {
                String target = m.group(1);
                boolean allowed = target.startsWith("java.")
                    || target.startsWith("com.google.gson.")
                    || target.startsWith("dev.mapleclient.core.")
                    || target.startsWith("dev.mapleclient.client.bridge.")
                    || target.startsWith("dev.mapleclient.client.dashboard.");
                if (!allowed) {
                    importViolations.add(rel + ": import " + target);
                }
            }
        }
        assertTrue(importViolations.isEmpty(), "Services contain disallowed imports:\n" + String.join("\n", importViolations));
    }

    /** Shared client (and main, if present) must contain zero net.fabricmc or org.spongepowered references. */
    @Test void sharedClientAndMainHaveZeroFabricOrMixinReferences() throws IOException {
        Path clientRoot = moduleRoot().resolve("src/client/java");
        assertTrue(Files.isDirectory(clientRoot), "src/client/java not found at " + clientRoot);
        assertTrue(javaFiles(clientRoot.resolve("dev/mapleclient/client/gametest")).isEmpty(),
            "gametest/ must stay isolated in src/gametest/java");
        assertFalse(Files.exists(clientRoot.resolve("dev/mapleclient/client/mixin")),
            "mixin/ must stay isolated in src/fabric/java");

        List<String> forbidden = List.of("net.fabricmc", "org.spongepowered");
        checkNoTokens(clientRoot, forbidden, "Shared client code must not reference Fabric or Mixin");
        checkNoTokens(moduleRoot().resolve("src/main/java"), forbidden, "Shared main code must not reference Fabric or Mixin");
    }

    /** Inside src/fabric/java, Fabric Loader is restricted to the 2 shim classes and Mixin to mixin/. */
    @Test void fabricShimAndMixinStayStrictlyConfined() throws IOException {
        Path fabricRoot = moduleRoot().resolve("src/fabric/java");
        assertTrue(Files.isDirectory(fabricRoot), "src/fabric/java not found at " + fabricRoot);
        List<String> allowedFabric = List.of(
            "dev/mapleclient/client/MapleFabricClient.java",
            "dev/mapleclient/client/FabricRuntimeEnv.java"
        );
        List<String> violations = new ArrayList<>();
        for (Path f : javaFiles(fabricRoot)) {
            String rel = fabricRoot.relativize(f).toString().replace('\\', '/');
            String code = stripComments(Files.readString(f, StandardCharsets.UTF_8));
            String[] lines = code.split("\n", -1);
            boolean isShim = allowedFabric.contains(rel);
            boolean isMixin = rel.startsWith("dev/mapleclient/client/mixin/");
            for (int i = 0; i < lines.length; i++) {
                String line = lines[i].trim();
                if (line.contains("net.fabricmc.fabric")) {
                    violations.add(rel + ":" + (i + 1) + " (Fabric API forbidden in src/fabric): " + line);
                }
                if (line.contains("net.fabricmc") && !isShim) {
                    violations.add(rel + ":" + (i + 1) + " (Fabric Loader outside shim): " + line);
                }
                if (line.contains("org.spongepowered") && !isMixin) {
                    violations.add(rel + ":" + (i + 1) + " (Mixin outside mixin/): " + line);
                }
            }
        }
        assertTrue(violations.isEmpty(), "Fabric integration layer boundary violated:\n" + String.join("\n", violations));
    }

    /** Verifies production fabric.mod.json, isolated gametest manifest, and Gradle dependency rules. */
    @Test void manifestsAndGradleKeepFabricApiAndGameTestsIsolated() throws IOException {
        Path prodManifest = moduleRoot().resolve("src/fabric/resources/fabric.mod.json");
        assertTrue(Files.isRegularFile(prodManifest), "production fabric.mod.json not found at " + prodManifest);
        assertFalse(Files.exists(moduleRoot().resolve("src/main/resources/fabric.mod.json")),
            "fabric.mod.json must live in src/fabric/resources, not src/main/resources");
        assertFalse(Files.exists(moduleRoot().resolve("src/client/resources/maple_core.mixins.json")),
            "maple_core.mixins.json must live in src/fabric/resources, not src/client/resources");
        assertTrue(Files.isRegularFile(moduleRoot().resolve("src/fabric/resources/maple_core.mixins.json")),
            "maple_core.mixins.json missing from src/fabric/resources");

        String prodText = Files.readString(prodManifest, StandardCharsets.UTF_8);
        assertFalse(prodText.contains("\"accessWidener\""), "production fabric.mod.json must not declare accessWidener");
        assertFalse(prodText.contains("\"fabric-api\""), "production fabric.mod.json must not depend on fabric-api");
        assertFalse(prodText.contains("\"fabric-client-gametest\""), "production fabric.mod.json must not declare fabric-client-gametest");

        Path testManifest = moduleRoot().resolve("src/gametest/resources/fabric.mod.json");
        assertTrue(Files.isRegularFile(testManifest), "isolated gametest fabric.mod.json missing at " + testManifest);
        String testText = Files.readString(testManifest, StandardCharsets.UTF_8);
        assertTrue(testText.contains("\"maple_core_test\""), "gametest manifest must declare its own mod id");
        assertTrue(testText.contains("\"fabric-client-gametest\""), "gametest manifest must declare fabric-client-gametest entrypoint");

        Path gradle = moduleRoot().resolve("build.gradle");
        String gradleText = stripComments(Files.readString(gradle, StandardCharsets.UTF_8));
        assertFalse(Pattern.compile("(?m)^\\s*modImplementation\\s+['\"]net\\.fabricmc\\.fabric-api:").matcher(gradleText).find(),
            "build.gradle must not add fabric-api to production modImplementation");
        assertTrue(gradleText.contains("modGametestImplementation"),
            "build.gradle must isolate fabric-api to modGametestImplementation");
        assertTrue(gradleText.contains("verifyClientWithoutFabric"),
            "build.gradle must define verifyClientWithoutFabric");
        assertTrue(gradleText.contains("verifyServicesIndependent"),
            "build.gradle must define verifyServicesIndependent");
        assertTrue(gradleText.contains("verifyRemapJarIsolation"),
            "build.gradle must define verifyRemapJarIsolation");
    }
}
