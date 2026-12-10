import java.nio.file.*;
import java.util.*;
import org.objectweb.asm.*;

/**
 * A mod constructor whose super(...) passes a value of a class the release ported to has not got. On a port back,
 * 1.19.3's Button(x, y, w, h, message, onPress, createNarration) is 1.19.2's Button(x, y, w, h, message, onPress):
 * 1.19.2 has no Button.CreateNarration, so the narration has nowhere to go and the call drops it. Here w3/Plate took
 * (int, w3/Narration) and takes (int); a mod's subclass passes both and must call the one-argument constructor. A value
 * of a class the release still has (String) is never dropped: w3/Sign's (int, String) stays a break.
 */
final class JarPortDroppedArgumentTest {

    public static void main(String[] args) throws Exception {
        Path scratch = Files.createDirectories(Path.of(args.length > 0 ? args[0] : ".runs/dropped-argument-test"));
        GameDiff.Snap a = new GameDiff.Snap("2.0"), b = new GameDiff.Snap("1.0");
        JarPortTest.snap(a, "w3/Narration", Opcodes.ACC_INTERFACE, null);
        JarPortTest.snap(a, "w3/Plate", 0, null, "<init>(ILw3/Narration;)V");
        JarPortTest.snap(b, "w3/Plate", 0, null, "<init>(I)V");
        JarPortTest.snap(a, "w3/Sign", 0, null, "<init>(ILjava/lang/String;)V");
        JarPortTest.snap(b, "w3/Sign", 0, null, "<init>(I)V");
        Path map = scratch.resolve("route-dropped.json");
        Files.writeString(map, "{}");
        JarPort port = new JarPort(a, b, map);

        List<Map<String, Object>> runs = new ArrayList<>();
        byte[] out = port.port(JarPortTest.jar(Map.of(
            "n15/MyPlate.class", sub("n15/MyPlate", "w3/Plate", "Lw3/Narration;"),
            "n15/MySign.class", sub("n15/MySign", "w3/Sign", "Ljava/lang/String;"))), "dropped.jar", runs);
        List<String> unlinked = Json.array(runs.get(0).get("unlinked")).stream().map(String::valueOf).toList();
        JarPortTest.expect(unlinked.stream().noneMatch(u -> u.contains("w3.Plate.<init>")),
            "a super call passing a value of a class the release lacks links without it: " + unlinked);
        JarPortTest.expect(unlinked.stream().anyMatch(u -> u.contains("w3.Sign.<init>")),
            "a value of a class the release has is not dropped: " + unlinked);
        String calls = superCall(JarPortTest.entries(out).get("n15/MyPlate.class"));
        JarPortTest.expect(calls.equals("w3/Plate(I)V"), "the subclass calls the older constructor without the value: " + calls);
        if (JarPortTest.failures > 0) {
            throw new AssertionError(JarPortTest.failures + " check(s) failed");
        }
        System.out.println("jar-port: dropped constructor arguments checked");
    }

    /** A subclass whose constructor (int) calls super(int, null as extra). */
    static byte[] sub(String name, String sup, String extra) {
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        w.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, name, null, sup, null);
        MethodVisitor m = w.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "(I)V", null, null);
        m.visitCode();
        m.visitVarInsn(Opcodes.ALOAD, 0);
        m.visitVarInsn(Opcodes.ILOAD, 1);
        m.visitInsn(Opcodes.ACONST_NULL);
        m.visitMethodInsn(Opcodes.INVOKESPECIAL, sup, "<init>", "(I" + extra + ")V", false);
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        w.visitEnd();
        return w.toByteArray();
    }

    /** The owner and descriptor of the constructor call a class's constructor makes. */
    static String superCall(byte[] bytes) {
        StringBuilder out = new StringBuilder();
        new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String n, String d, String s, String[] e) {
                return !n.equals("<init>") ? null : new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitMethodInsn(int op, String owner, String name, String desc, boolean itf) {
                        if (name.equals("<init>")) {
                            out.append(owner).append(desc);
                        }
                    }
                };
            }
        }, 0);
        return out.toString();
    }
}
