import java.nio.file.*;
import java.util.*;
import org.objectweb.asm.*;

/**
 * Overrides of game methods the update made final under another descriptor, handing the call to a hook that takes
 * more, and of methods whose new form takes a value the mod's body must pass on or no longer gets; run on this JVM
 * against real classes of the new release (1.21.2's entities and reload listeners):
 * - e9.Entity.hurt(Dmg, float) gave a boolean and was overridden; now a final void hurt calls the abstract
 *   hurtServer(Server, Dmg, float). A mod entity overriding hurt (m9.Mob over e9.Living, m9.Box over e9.Entity) moves
 *   under hurtServer, its super.hurt going to the hook above (Living's hurtServer) or, where that is abstract, to what
 *   the game's own entities that relied on Entity.hurt write for it. A mod entity that never wrote hurt (m9.Seat) gets
 *   that too, though one game entity (e9.Fall) writes something else.
 * - e9.Entity.drop(String) became drop(Server, String): a mod override calling super.drop("paint") moves to the new
 *   signature and passes on the server it is given.
 * - e9.Listener.reload(String, Prof, Prof) dropped its two profilers, which e9.Profiler.get() (new) now gives: a mod
 *   listener that reads the second gets that, the first (unread) nothing.
 */
final class JarPortHookedTest {

    public static void main(String[] args) throws Exception {
        Path scratch = Files.createDirectories(Path.of(args.length > 0 ? args[0] : ".runs/hooked-test"));
        check(scratch);
        JarPortTest.finish("JarPortHookedTest");
    }

    static final String DMG = "Le9/Dmg;", SERVER = "Le9/Server;", PROF = "Le9/Prof;", STR = "Ljava/lang/String;";
    static final String HURT = "(" + DMG + "F)Z", HURT_NOW = "(" + DMG + "F)V", HURT_SERVER = "(" + SERVER + DMG + "F)Z";
    static final String DROP = "(" + STR + ")" + STR, DROP_NOW = "(" + SERVER + STR + ")" + STR;
    static final String RELOAD = "(" + STR + PROF + PROF + ")" + STR, RELOAD_NOW = "(" + STR + ")" + STR;

    static void check(Path scratch) throws Exception {
        GameDiff.Snap a = new GameDiff.Snap("1.0"), b = new GameDiff.Snap("2.0");
        for (GameDiff.Snap s : List.of(a, b)) {
            JarPortTest.snap(s, "e9/Dmg", 0, null, "<init>()V");
            JarPortTest.snap(s, "e9/Server", 0, null, "<init>()V");
            JarPortTest.snap(s, "e9/Prof", Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT, null, "push(Ljava/lang/String;)V");
        }
        GameDiff.Cls entityOld = JarPortTest.snap(a, "e9/Entity", 0, null, "<init>()V", "hurt" + HURT, "drop" + DROP);
        entityOld.flags |= Opcodes.ACC_ABSTRACT;
        GameDiff.Cls entity = JarPortTest.snap(b, "e9/Entity", Opcodes.ACC_ABSTRACT, null, "<init>()V", "drop" + DROP_NOW);
        method(entity, "hurt", HURT_NOW, Opcodes.ACC_FINAL);
        method(entity, "hurtServer", HURT_SERVER, Opcodes.ACC_ABSTRACT);
        JarPortTest.snap(a, "e9/Living", 0, "e9/Entity", "<init>()V", "hurt" + HURT);
        JarPortTest.snap(b, "e9/Living", 0, "e9/Entity", "<init>()V", "hurtServer" + HURT_SERVER);
        // The game's own entities that relied on Entity.hurt: most write hurtServer as false, one otherwise.
        for (String e : List.of("e9/Marker", "e9/Cloud", "e9/Fall")) {
            JarPortTest.snap(a, e, 0, "e9/Entity", "<init>()V");
            JarPortTest.snap(b, e, 0, "e9/Entity", "<init>()V", "hurtServer" + HURT_SERVER);
        }
        JarPortTest.snap(a, "e9/Listener", Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT, null, "reload" + RELOAD);
        JarPortTest.snap(b, "e9/Listener", Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT, null, "reload" + RELOAD_NOW);
        GameDiff.Cls profiler = JarPortTest.snap(b, "e9/Profiler", Opcodes.ACC_FINAL, null);
        method(profiler, "get", "()" + PROF, Opcodes.ACC_STATIC);
        Path map = scratch.resolve("route-hooked.json");
        Files.writeString(map, """
            {"signatures": [{"owner": "e9.Entity", "from": "hurt", "desc": "%s", "to": "hurt", "newDesc": "%s"},
                            {"owner": "e9.Living", "from": "hurt", "desc": "%s"},
                            {"owner": "e9.Entity", "from": "drop", "desc": "%s", "to": "drop", "newDesc": "%s"},
                            {"owner": "e9.Listener", "from": "reload", "desc": "%s", "to": "reload", "newDesc": "%s"}]}
            """.formatted(HURT, HURT_NOW, HURT, DROP, DROP_NOW, RELOAD, RELOAD_NOW));
        JarPort port = new JarPort(a, b, map);
        Map<String, byte[]> game = game();
        port.newCode = new GameCode(game::get, null);
        port.oldCode = new GameCode(Map.<String, byte[]>of()::get, null);

        List<String> mods = List.of("m9/Mob", "m9/Box", "m9/Seat", "m9/Paint", "m9/Sounds");
        Map<String, byte[]> jar = new HashMap<>();
        jar.put("m9/Mob.class", hurter("m9/Mob", "e9/Living", "mob"));
        jar.put("m9/Box.class", hurter("m9/Box", "e9/Entity", "box"));
        jar.put("m9/Seat.class", JarPortRetypeTest.writer("m9/Seat", "e9/Entity").toByteArray());
        jar.put("m9/Paint.class", paint());
        jar.put("m9/Sounds.class", sounds());
        List<Map<String, Object>> runs = new ArrayList<>();
        Map<String, byte[]> ported = JarPortTest.entries(port.port(JarPortTest.jar(jar), "hooked.jar", runs));
        List<String> unlinked = Json.array(runs.get(0).get("unlinked")).stream().map(String::valueOf).toList();
        JarPortTest.expect(unlinked.isEmpty(), "overrides of hurt, drop and reload move to the game's new methods, and an entity that never wrote hurt gets hurtServer: " + unlinked);

        Map<String, byte[]> classes = new HashMap<>(JarPortTest.newGame());
        classes.putAll(game);
        for (String c : mods) {
            classes.put(c, ported.get(c + ".class"));
        }
        ClassLoader loader = new ClassLoader(null) {
            @Override
            protected Class<?> findClass(String name) throws ClassNotFoundException {
                byte[] bytes = classes.get(name.replace('.', '/'));
                if (bytes == null) {
                    return Class.forName(name, false, ClassLoader.getPlatformClassLoader());
                }
                return defineClass(name, bytes, 0, bytes.length);
            }
        };
        String trace;
        try {
            Class<?> e = loader.loadClass("e9.Entity"), dmg = loader.loadClass("e9.Dmg"), server = loader.loadClass("e9.Server");
            Object d = dmg.getConstructor().newInstance(), s = server.getConstructor().newInstance();
            for (String c : List.of("m9.Mob", "m9.Box", "m9.Seat")) {
                Object it = loader.loadClass(c).getConstructor().newInstance();
                e.getMethod("hurt", dmg, float.class).invoke(it, d, 2f);
                log(loader, "hurt=" + e.getMethod("hurtServer", server, dmg, float.class).invoke(it, s, d, 3f) + ";");
            }
            log(loader, e.getMethod("drop", server, String.class).invoke(loader.loadClass("m9.Paint").getConstructor().newInstance(), s, "x") + ";");
            Class<?> listener = loader.loadClass("e9.Listener");
            log(loader, listener.getMethod("reload", String.class).invoke(loader.loadClass("m9.Sounds").getConstructor().newInstance(), "rm") + ";");
            trace = String.valueOf(loader.loadClass("g2.Log").getField("out").get(null));
        } catch (ReflectiveOperationException | LinkageError failed) {
            trace = "failed: " + (failed.getCause() == null ? failed : failed.getCause());
        }
        JarPortTest.expect(trace.equals("mob2.0;living2.0;mob3.0;living3.0;hurt=true;box2.0;box3.0;hurt=false;hurt=false;drop:paint;push:apply;rm;"),
            "the moved overrides run under the final methods, their super calls reaching the hook above or the game's default, "
                + "the server passed on and the profiler supplied: " + trace);
    }

    static void log(ClassLoader loader, String what) throws ReflectiveOperationException {
        ((StringBuilder) loader.loadClass("g2.Log").getField("out").get(null)).append(what);
    }

    static void method(GameDiff.Cls c, String name, String desc, int flags) {
        c.methods.put(name + desc, new GameDiff.Meth(c, name, desc, Opcodes.ACC_PUBLIC | flags));
    }

    /** Appends text then the float in local slot (when not -1) and ";" to g2.Log.out. */
    static void append(MethodVisitor m, String text, int floatSlot) {
        m.visitFieldInsn(Opcodes.GETSTATIC, "g2/Log", "out", "Ljava/lang/StringBuilder;");
        m.visitLdcInsn(text);
        m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/StringBuilder", "append", "(Ljava/lang/String;)Ljava/lang/StringBuilder;", false);
        if (floatSlot >= 0) {
            m.visitVarInsn(Opcodes.FLOAD, floatSlot);
            m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/StringBuilder", "append", "(F)Ljava/lang/StringBuilder;", false);
            m.visitLdcInsn(";");
            m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/StringBuilder", "append", "(Ljava/lang/String;)Ljava/lang/StringBuilder;", false);
        }
        m.visitInsn(Opcodes.POP);
    }

    /** name extends sup: hurt(d, f) = log(what f); return super.hurt(d, f). */
    static byte[] hurter(String name, String sup, String what) {
        ClassWriter w = JarPortRetypeTest.writer(name, sup);
        MethodVisitor m = w.visitMethod(Opcodes.ACC_PUBLIC, "hurt", HURT, null, null);
        m.visitCode();
        append(m, what, 2);
        m.visitVarInsn(Opcodes.ALOAD, 0);
        m.visitVarInsn(Opcodes.ALOAD, 1);
        m.visitVarInsn(Opcodes.FLOAD, 2);
        m.visitMethodInsn(Opcodes.INVOKESPECIAL, sup, "hurt", HURT, false);
        m.visitInsn(Opcodes.IRETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        w.visitEnd();
        return w.toByteArray();
    }

    /** m9.Paint extends e9.Entity: drop(item) = super.drop("paint"). */
    static byte[] paint() {
        ClassWriter w = JarPortRetypeTest.writer("m9/Paint", "e9/Entity");
        MethodVisitor m = w.visitMethod(Opcodes.ACC_PUBLIC, "drop", DROP, null, null);
        m.visitCode();
        m.visitVarInsn(Opcodes.ALOAD, 0);
        m.visitLdcInsn("paint");
        m.visitMethodInsn(Opcodes.INVOKESPECIAL, "e9/Entity", "drop", DROP, false);
        m.visitInsn(Opcodes.ARETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        w.visitEnd();
        return w.toByteArray();
    }

    /** m9.Sounds implements e9.Listener: reload(rm, prepare, apply) = apply.push("apply"); return rm. */
    static byte[] sounds() {
        return JarPortTest.real("m9/Sounds", "java/lang/Object", 0, new String[] { "e9/Listener" }, w -> {
            MethodVisitor m = w.visitMethod(Opcodes.ACC_PUBLIC, "reload", RELOAD, null, null);
            m.visitCode();
            m.visitVarInsn(Opcodes.ALOAD, 3);
            m.visitLdcInsn("apply");
            m.visitMethodInsn(Opcodes.INVOKEINTERFACE, "e9/Prof", "push", "(Ljava/lang/String;)V", true);
            m.visitVarInsn(Opcodes.ALOAD, 1);
            m.visitInsn(Opcodes.ARETURN);
            m.visitMaxs(0, 0);
            m.visitEnd();
        });
    }

    /** hurtServer(s, d, f) returning the constant, as the game's own entities write it. */
    static void hurtServer(ClassWriter w, boolean result) {
        MethodVisitor m = w.visitMethod(Opcodes.ACC_PUBLIC, "hurtServer", HURT_SERVER, null, null);
        m.visitCode();
        m.visitInsn(result ? Opcodes.ICONST_1 : Opcodes.ICONST_0);
        m.visitInsn(Opcodes.IRETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
    }

    /** The new release as real classes. */
    static Map<String, byte[]> game() {
        Map<String, byte[]> out = new HashMap<>();
        out.put("e9/Dmg", JarPortTest.real("e9/Dmg", "java/lang/Object", 0, new String[0], w -> { }));
        out.put("e9/Server", JarPortTest.real("e9/Server", "java/lang/Object", 0, new String[0], w -> { }));
        out.put("e9/Prof", JarPortTest.real("e9/Prof", "java/lang/Object", Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT, new String[0],
            w -> w.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "push", "(Ljava/lang/String;)V", null, null).visitEnd()));
        out.put("e9/Logged", JarPortTest.real("e9/Logged", "java/lang/Object", 0, new String[] { "e9/Prof" }, w -> {
            MethodVisitor m = w.visitMethod(Opcodes.ACC_PUBLIC, "push", "(Ljava/lang/String;)V", null, null);
            m.visitCode();
            append(m, "push:", -1);
            m.visitFieldInsn(Opcodes.GETSTATIC, "g2/Log", "out", "Ljava/lang/StringBuilder;");
            m.visitVarInsn(Opcodes.ALOAD, 1);
            m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/StringBuilder", "append", "(Ljava/lang/String;)Ljava/lang/StringBuilder;", false);
            m.visitLdcInsn(";");
            m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/StringBuilder", "append", "(Ljava/lang/String;)Ljava/lang/StringBuilder;", false);
            m.visitInsn(Opcodes.POP);
            m.visitInsn(Opcodes.RETURN);
            m.visitMaxs(0, 0);
            m.visitEnd();
        }));
        out.put("e9/Profiler", JarPortTest.real("e9/Profiler", "java/lang/Object", Opcodes.ACC_FINAL, new String[0], w -> {
            MethodVisitor m = w.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "get", "()" + PROF, null, null);
            m.visitCode();
            m.visitTypeInsn(Opcodes.NEW, "e9/Logged");
            m.visitInsn(Opcodes.DUP);
            m.visitMethodInsn(Opcodes.INVOKESPECIAL, "e9/Logged", "<init>", "()V", false);
            m.visitInsn(Opcodes.ARETURN);
            m.visitMaxs(0, 0);
            m.visitEnd();
        }));
        out.put("e9/Listener", JarPortTest.real("e9/Listener", "java/lang/Object", Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT, new String[0],
            w -> w.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "reload", RELOAD_NOW, null, null).visitEnd()));
        out.put("e9/Entity", JarPortTest.real("e9/Entity", "java/lang/Object", Opcodes.ACC_ABSTRACT, new String[0], w -> {
            MethodVisitor m = w.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL, "hurt", HURT_NOW, null, null);
            m.visitCode();
            m.visitVarInsn(Opcodes.ALOAD, 0);
            m.visitTypeInsn(Opcodes.NEW, "e9/Server");
            m.visitInsn(Opcodes.DUP);
            m.visitMethodInsn(Opcodes.INVOKESPECIAL, "e9/Server", "<init>", "()V", false);
            m.visitVarInsn(Opcodes.ALOAD, 1);
            m.visitVarInsn(Opcodes.FLOAD, 2);
            m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "e9/Entity", "hurtServer", HURT_SERVER, false);
            m.visitInsn(Opcodes.POP);
            m.visitInsn(Opcodes.RETURN);
            m.visitMaxs(0, 0);
            m.visitEnd();
            w.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "hurtServer", HURT_SERVER, null, null).visitEnd();
            m = w.visitMethod(Opcodes.ACC_PUBLIC, "drop", DROP_NOW, null, null);
            m.visitCode();
            m.visitFieldInsn(Opcodes.GETSTATIC, "g2/Log", "out", "Ljava/lang/StringBuilder;");
            m.visitLdcInsn("drop:");
            m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/StringBuilder", "append", "(Ljava/lang/String;)Ljava/lang/StringBuilder;", false);
            m.visitInsn(Opcodes.POP);
            m.visitVarInsn(Opcodes.ALOAD, 2);
            m.visitInsn(Opcodes.ARETURN);
            m.visitMaxs(0, 0);
            m.visitEnd();
        }));
        out.put("e9/Living", JarPortTest.real("e9/Living", "e9/Entity", 0, new String[0], w -> {
            MethodVisitor m = w.visitMethod(Opcodes.ACC_PUBLIC, "hurtServer", HURT_SERVER, null, null);
            m.visitCode();
            append(m, "living", 3);
            m.visitInsn(Opcodes.ICONST_1);
            m.visitInsn(Opcodes.IRETURN);
            m.visitMaxs(0, 0);
            m.visitEnd();
        }));
        out.put("e9/Marker", JarPortTest.real("e9/Marker", "e9/Entity", 0, new String[0], w -> hurtServer(w, false)));
        out.put("e9/Cloud", JarPortTest.real("e9/Cloud", "e9/Entity", 0, new String[0], w -> hurtServer(w, false)));
        out.put("e9/Fall", JarPortTest.real("e9/Fall", "e9/Entity", 0, new String[0], w -> hurtServer(w, true)));
        return out;
    }
}
