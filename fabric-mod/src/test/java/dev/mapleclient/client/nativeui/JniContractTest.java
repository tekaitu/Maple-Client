package dev.mapleclient.client.nativeui;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * JNI links native methods by name only: a declaration whose parameters differ from the Rust export still loads and then passes the
 * wrong arguments. Every adapter's declarations are therefore checked against the list Maple-UI generates from its exports.
 */
class JniContractTest {
    private static final Pattern NATIVE = Pattern.compile("\\bnative\\s+[\\w\\[\\]]+\\s+(native\\w+)\\(([^)]*)\\)");

    @ParameterizedTest
    @ValueSource(strings = {"src/client/java", "versions/legacy-1.8.9/src/main/java"})
    void declarationsMatchTheRustExports(String sourceRoot) throws IOException {
        Set<String> exports = new TreeSet<>(Files.readAllLines(Path.of("src/test/resources/maple-ui/jni_signatures.txt")));
        Matcher declarations = NATIVE.matcher(Files.readString(
            Path.of(sourceRoot, "dev/mapleclient/client/nativeui/MapleUiNative.java")));
        Set<String> declared = new TreeSet<>();
        while (declarations.find()) {
            declared.add(declarations.group(1) + "(" + Arrays.stream(declarations.group(2).split(","))
                .map(String::trim).filter(parameter -> !parameter.isEmpty())
                .map(parameter -> parameter.substring(0, parameter.lastIndexOf(' ')))
                .collect(Collectors.joining(",")) + ")");
        }
        assertFalse(declared.isEmpty(), "no native declarations found in " + sourceRoot);
        declared.removeAll(exports);
        assertTrue(declared.isEmpty(), "Java declarations without a matching Rust export: " + declared);
    }
}
