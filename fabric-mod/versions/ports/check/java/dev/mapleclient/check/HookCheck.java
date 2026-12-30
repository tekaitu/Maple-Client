package dev.mapleclient.check;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.Mixins;
import org.spongepowered.asm.mixin.extensibility.IMixinConfig;
import org.spongepowered.asm.mixin.extensibility.IMixinErrorHandler;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Loads every Minecraft class that Maple hooks into and reports the hooks that find nothing to hook. Players' builds skip such a
 * hook silently, so a feature can be dead on one Minecraft release while everything compiles. Test runs only; it never ships.
 *
 * <p>Needs {@code -Dmixin.debug.countInjections=true}, which makes a hook without a target an error.
 */
public final class HookCheck implements PreLaunchEntrypoint {
    /** What Mixin only warns about, because Maple's hooks may be missing in a player's game. */
    public static final class Problems implements IMixinErrorHandler {
        static final List<String> FOUND = new ArrayList<>();

        @Override public ErrorAction onPrepareError(IMixinConfig config, Throwable problem, IMixinInfo mixin, ErrorAction action) { return add(mixin, "?", problem, action); }
        @Override public ErrorAction onApplyError(String target, Throwable problem, IMixinInfo mixin, ErrorAction action) { return add(mixin, target, problem, action); }

        private static ErrorAction add(IMixinInfo mixin, String target, Throwable problem, ErrorAction action) {
            String text = String.valueOf(problem.getMessage()).replace('\n', ' ');
            FOUND.add(mixin.getName() + " on " + target + ": " + (text.length() > 400 ? text.substring(0, 400) : text));
            return action;
        }
    }

    /** The mod file for 1.13.2 and older has a name of its own. */
    static final String MOD = FabricLoader.getInstance().isModLoaded("maple_core") ? "maple_core" : "maple_client_legacy";

    @Override public void onPreLaunch() {
        if (!Boolean.getBoolean("maple.check.hooks")) return;
        Mixins.registerErrorHandlerClass(Problems.class.getName());
        int failed = 0, classes = 0;
        try {
            String config = new String(read(MOD.equals("maple_core") ? "/maple_core.mixins.json" : "/maple-legacy.mixins.json"), "UTF-8");
            String folder = value(config, "package").replace('.', '/');
            Matcher names = Pattern.compile("\"([A-Za-z0-9_]+(?:Mixin|Accessor|Invoker))\"").matcher(config);
            List<String> done = new ArrayList<>();
            while (names.find()) {
                for (String target : targets(read("/" + folder + "/" + names.group(1) + ".class"))) {
                    if (done.contains(target)) continue;
                    done.add(target);
                    classes++;
                    try {
                        Class.forName(target, false, HookCheck.class.getClassLoader());
                    } catch (Throwable problem) {
                        failed++;
                        Throwable cause = problem;
                        while (cause.getCause() != null) cause = cause.getCause();
                        System.out.println("[maple-check] FAILED " + target + " by " + names.group(1) + ": " + String.valueOf(cause).replace('\n', ' '));
                    }
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        for (String problem : Problems.FOUND) System.out.println("[maple-check] FAILED " + problem);
        failed += Problems.FOUND.size();
        System.out.println("[maple-check] " + classes + " hooked classes, " + failed + " failed");
        LinkCheck links = new LinkCheck();
        try {
            links.run();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        links.missing.forEach((what, user) -> System.out.println("[maple-check] MISSING " + what + " used by " + user));
        System.out.println("[maple-check] " + links.uses + " uses of the game, " + links.missing.size() + " missing");
        failed += links.missing.size();
        Runtime.getRuntime().halt(failed == 0 && classes > 0 ? 0 : 3);
    }

    private static List<String> targets(byte[] mixin) {
        ClassNode node = new ClassNode();
        new ClassReader(mixin).accept(node, ClassReader.SKIP_CODE);
        List<String> found = new ArrayList<>();
        List<AnnotationNode> annotations = new ArrayList<>();
        if (node.invisibleAnnotations != null) annotations.addAll(node.invisibleAnnotations);
        if (node.visibleAnnotations != null) annotations.addAll(node.visibleAnnotations);
        for (AnnotationNode a : annotations) {
            if (!a.desc.endsWith("/Mixin;")) continue;
            for (int i = 0; i < a.values.size(); i += 2) {
                if (!"value".equals(a.values.get(i)) && !"targets".equals(a.values.get(i))) continue;
                for (Object target : (List<?>) a.values.get(i + 1)) {
                    found.add((target instanceof Type ? ((Type) target).getClassName() : (String) target).replace('/', '.'));
                }
            }
        }
        return found;
    }

    private static String value(String json, String key) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
        if (!m.find()) throw new IllegalStateException(key);
        return m.group(1);
    }

    private static byte[] read(String path) throws Exception {
        try (InputStream in = HookCheck.class.getResourceAsStream(path)) {
            if (in == null) throw new IllegalStateException("Missing " + path);
            return read(in);
        }
    }

    static byte[] read(InputStream in) throws java.io.IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] part = new byte[8192];
        for (int n; (n = in.read(part)) > 0; ) out.write(part, 0, n);
        return out.toByteArray();
    }
}
