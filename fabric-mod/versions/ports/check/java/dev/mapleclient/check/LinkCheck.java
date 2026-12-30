package dev.mapleclient.check;

import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Looks for everything that Maple's finished classes use of Minecraft in the Minecraft that is running. One mod file serves several
 * releases, and Java only notices a method that is missing there when it is called, which may be in a corner no test reaches.
 */
final class LinkCheck {
    private static final String MIXINS = "/mixin/";

    /** A class of the game: its members with their access, and what it extends. */
    private static final class Game {
        final Map<String, Integer> members = new HashMap<>();
        String parent;
        String[] interfaces = {};
    }

    private final Map<String, Game> known = new HashMap<>();
    /** What is missing, and one class that uses it. */
    final Map<String, String> missing = new TreeMap<>();
    int uses;

    void run() throws Exception {
        for (Path root : FabricLoader.getInstance().getModContainer(HookCheck.MOD).get().getRootPaths()) {
            try (Stream<Path> files = Files.walk(root)) {
                for (Iterator<Path> all = files.iterator(); all.hasNext(); ) {
                    Path file = all.next();
                    if (file.toString().endsWith(".class")) check(Files.readAllBytes(file));
                }
            }
        }
    }

    private void check(byte[] bytes) {
        new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
            private String self;

            @Override public void visit(int version, int access, String name, String signature, String parent, String[] interfaces) {
                self = name;
                type(name, parent);
                for (String one : interfaces) type(name, one);
            }

            @Override public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override public void visitTypeInsn(int opcode, String type) { type(self, type); }
                    @Override public void visitFieldInsn(int opcode, String owner, String name, String type) { member(self, owner, name + " " + type); }
                    @Override public void visitMethodInsn(int opcode, String owner, String name, String type, boolean open) { member(self, owner, name + type); }
                    @Override public void visitLdcInsn(Object value) { if (value instanceof Type && ((Type) value).getSort() == Type.OBJECT) type(self, ((Type) value).getInternalName()); }
                    @Override public void visitInvokeDynamicInsn(String name, String type, Handle maker, Object... arguments) {
                        for (Object argument : arguments) {
                            if (!(argument instanceof Handle)) continue;
                            Handle used = (Handle) argument;
                            member(self, used.getOwner(), used.getTag() <= Opcodes.H_PUTSTATIC ? used.getName() + " " + used.getDesc() : used.getName() + used.getDesc());
                        }
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
    }

    private static boolean ofGame(String type) { return type != null && (type.startsWith("net/minecraft/") || type.startsWith("com/mojang/")); }

    private void type(String user, String type) {
        if (type != null && type.startsWith("[")) type = Type.getType(type).getElementType().getInternalName();
        if (!ofGame(type)) return;
        uses++;
        if (game(type) == null) missing.putIfAbsent(type, user);
    }

    private void member(String user, String owner, String member) {
        if (!ofGame(owner)) return;
        uses++;
        if (game(owner) == null) { missing.putIfAbsent(owner, user); return; }
        String[] place = {null};
        Integer access = find(owner, member, place);
        if (access == null) missing.putIfAbsent(owner + "." + member, user);
        // Mixin moves its classes into the game's, where closed members are open to them.
        else if (!user.contains(MIXINS) && ((access & Opcodes.ACC_PRIVATE) != 0 || (access & (Opcodes.ACC_PUBLIC | Opcodes.ACC_PROTECTED)) == 0))
            missing.putIfAbsent(owner + "." + member + " is closed", user);
    }

    private Integer find(String owner, String member, String[] place) {
        Game type = game(owner);
        if (type == null) return null;
        Integer access = type.members.get(member);
        if (access == null && type.parent != null) access = find(type.parent, member, place);
        for (int i = 0; access == null && i < type.interfaces.length; i++) access = find(type.interfaces[i], member, place);
        return access;
    }

    private Game game(String name) {
        if (known.containsKey(name)) return known.get(name);
        Game found = null;
        try (InputStream in = LinkCheck.class.getClassLoader().getResourceAsStream(name + ".class")) {
            InputStream bytes = in == null ? ClassLoader.getSystemResourceAsStream(name + ".class") : in;
            if (bytes != null) {
                Game type = found = new Game();
                new ClassReader(HookCheck.read(bytes)).accept(new ClassVisitor(Opcodes.ASM9) {
                    @Override public void visit(int version, int access, String name, String signature, String parent, String[] interfaces) { type.parent = parent; type.interfaces = interfaces; }
                    @Override public FieldVisitor visitField(int access, String name, String descriptor, String signature, Object value) { type.members.put(name + " " + descriptor, access); return null; }
                    @Override public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) { type.members.put(name + descriptor, access); return null; }
                }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            }
        } catch (Exception unreadable) {
            throw new IllegalStateException(name, unreadable);
        }
        known.put(name, found);
        return found;
    }
}
