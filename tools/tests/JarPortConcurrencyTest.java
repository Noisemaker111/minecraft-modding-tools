import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import org.objectweb.asm.*;

/**
 * Thread-safety regression test for parallel JarPort + Retype (shared caches across workers and intra-jar ForkJoin
 * chunks, including when PortVerifier.without sets routesDropped > 0 while Retype runs concurrently).
 */
final class JarPortConcurrencyTest {

    public static void main(String[] args) throws Exception {
        Path scratch = Files.createDirectories(Path.of(args[0]));
        check(scratch);
        JarPortTest.finish("JarPortConcurrencyTest");
    }

    static final String POSE = "Lg9/Pose;";
    static final String GFX = "Lg9/Graphics;";

    static void check(Path scratch) throws Exception {
        GameDiff.Snap a = new GameDiff.Snap("1.0");
        GameDiff.Snap b = new GameDiff.Snap("2.0");
        b.loaderVersion = "2.0.1";
        JarPortTest.snap(a, "g9/Pose", 0, null, "push()V");
        JarPortTest.snap(b, "g9/Pose", 0, null, "push()V");
        JarPortTest.snap(b, "g9/Graphics", 0, null, "pose()" + POSE);
        JarPortTest.snap(a, "g9/Screen", 0, null, "render(" + POSE + "I)V", "helper(" + POSE + ")V");
        JarPortTest.snap(b, "g9/Screen", 0, null, "render(" + GFX + "I)V", "helper(" + GFX + ")V");
        JarPortTest.snap(a, "g9/Title", 0, "g9/Screen", "render(" + POSE + "I)V");
        JarPortTest.snap(b, "g9/Title", 0, "g9/Screen", "render(" + GFX + "I)V");
        JarPortTest.snap(a, "g9/Row", 0, null, "draw(" + POSE + "I)V");
        JarPortTest.snap(b, "g9/Row", 0, null, "draw(" + GFX + "I)V");
        Path map = scratch.resolve("route-conc.json");
        Files.writeString(map, """
            {"signatures": [
              {"owner": "g9.Screen", "from": "render", "desc": "(Lg9/Pose;I)V", "to": "render", "newDesc": "(Lg9/Graphics;I)V"},
              {"owner": "g9.Screen", "from": "helper", "desc": "(Lg9/Pose;)V", "to": "helper", "newDesc": "(Lg9/Graphics;)V"},
              {"owner": "g9.Row", "from": "draw", "desc": "(Lg9/Pose;I)V", "to": "draw", "newDesc": "(Lg9/Graphics;I)V"}
            ]}
            """);
        Map<String, byte[]> oldGame = Map.of(
            "g9/Title", titleOld(),
            "g9/Screen", screenOld()
        );
        Map<String, byte[]> newGame = Map.of(
            "g9/Title", titleNew(),
            "g9/Screen", screenNew()
        );
        JarPort template = new JarPort(a, b, map);
        template.oldCode = new GameCode(oldGame::get, null, oldGame);
        template.oldCodeTried = true;
        template.newCode = new GameCode(newGame::get, null, newGame);
        template.newCodeTried = true;
        template.retype.shared = template.retype;
        // 1. Concurrent Retype.conversions + follow + pooled across 8 threads with routesDropped == 0 AND routesDropped == 1.
        for (int dropped : new int[] { 0, 1 }) {
            JarPort worker = new JarPort(template);
            worker.oldCode = template.oldCode;
            worker.oldCodeTried = true;
            worker.newCode = template.newCode;
            worker.newCodeTried = true;
            worker.routesDropped = dropped;
            int threads = 8;
            ExecutorService exec = Executors.newFixedThreadPool(threads);
            CyclicBarrier start = new CyclicBarrier(threads);
            AtomicReference<Throwable> boom = new AtomicReference<>();
            List<Future<?>> futures = new ArrayList<>();
            String[] movedRender = { "g9/Screen", "render", "(" + GFX + "I)V" };
            String[] movedDraw = { "g9/Row", "draw", "(" + GFX + "I)V" };
            int[] paired = { -2, 1 };
            for (int t = 0; t < threads; t++) {
                final int tid = t;
                futures.add(exec.submit(() -> {
                    try {
                        start.await();
                        for (int iter = 0; iter < 60; iter++) {
                            String[][] c1 = worker.retype.conversions("g9/Screen", "render", "(" + POSE + "I)V", movedRender, paired);
                            String[][] c2 = worker.retype.conversions("g9/Row", "draw", "(" + POSE + "I)V", movedDraw, paired);
                            String[] f1 = worker.retype.follow("g9/Screen", "render", "(" + POSE + "I)V", 0);
                            if (c1 == null || c1[0] == null || c1[0].length < 2 || !c1[0][1].contains("pose")) {
                                throw new AssertionError("bad conversion t=" + tid + " dropped=" + dropped);
                            }
                            if (c2 == null || c2[0] == null || c2[0].length < 2 || !c2[0][1].contains("pose")) {
                                throw new AssertionError("bad pooled conversion t=" + tid + " dropped=" + dropped);
                            }
                            if (f1 != null && f1.length == 0) {
                                throw new AssertionError("empty follow result");
                            }
                        }
                    } catch (Throwable err) {
                        boom.compareAndSet(null, err);
                    }
                }));
            }
            for (Future<?> f : futures) {
                f.get();
            }
            exec.shutdown();
            JarPortTest.expect(boom.get() == null, "concurrent Retype (routesDropped=" + dropped + ") threw " + boom.get());
        }
        // 2. Concurrent worker clones sharing template.retype while one worker mutates its own route (routesDropped > 0).
        int workers = 8;
        ExecutorService exec = Executors.newFixedThreadPool(workers);
        CyclicBarrier start = new CyclicBarrier(workers);
        AtomicReference<Throwable> boom = new AtomicReference<>();
        List<Future<?>> futures = new ArrayList<>();
        for (int w = 0; w < workers; w++) {
            final int wid = w;
            JarPort worker = new JarPort(template);
            worker.oldCode = template.oldCode;
            worker.oldCodeTried = true;
            worker.newCode = template.newCode;
            worker.newCodeTried = true;
            futures.add(exec.submit(() -> {
                try {
                    start.await();
                    for (int iter = 0; iter < 40; iter++) {
                        if (wid % 2 == 0) {
                            worker.routesDropped = 1;
                            worker.classMap.put("g9/Tmp" + wid + "_" + iter, "g9/Graphics");
                            worker.retype.conversions("g9/Row", "draw", "(" + POSE + "I)V", new String[] { "g9/Row", "draw", "(" + GFX + "I)V" }, new int[] { -2, 1 });
                            worker.classMap.remove("g9/Tmp" + wid + "_" + iter);
                            worker.routesDropped = 0;
                        } else {
                            String[][] got = worker.retype.conversions("g9/Screen", "render", "(" + POSE + "I)V", new String[] { "g9/Screen", "render", "(" + GFX + "I)V" }, new int[] { -2, 1 });
                            if (got == null || got[0] == null) {
                                throw new AssertionError("missing conversion on worker " + wid);
                            }
                        }
                    }
                } catch (Throwable err) {
                    boom.compareAndSet(null, err);
                }
            }));
        }
        for (Future<?> f : futures) {
            f.get();
        }
        exec.shutdown();
        JarPortTest.expect(boom.get() == null, "concurrent worker clones threw " + boom.get());
    }

    static byte[] screenOld() {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "g9/Screen", null, "java/lang/Object", null);
        MethodVisitor m = cw.visitMethod(Opcodes.ACC_PUBLIC, "render", "(" + POSE + "I)V", null, null);
        m.visitCode();
        m.visitVarInsn(Opcodes.ALOAD, 0);
        m.visitVarInsn(Opcodes.ALOAD, 1);
        m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "g9/Screen", "helper", "(" + POSE + ")V", false);
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        MethodVisitor h = cw.visitMethod(Opcodes.ACC_PUBLIC, "helper", "(" + POSE + ")V", null, null);
        h.visitCode();
        h.visitVarInsn(Opcodes.ALOAD, 1);
        h.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "g9/Pose", "push", "()V", false);
        h.visitInsn(Opcodes.RETURN);
        h.visitMaxs(0, 0);
        h.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    static byte[] screenNew() {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "g9/Screen", null, "java/lang/Object", null);
        MethodVisitor m = cw.visitMethod(Opcodes.ACC_PUBLIC, "render", "(" + GFX + "I)V", null, null);
        m.visitCode();
        m.visitVarInsn(Opcodes.ALOAD, 0);
        m.visitVarInsn(Opcodes.ALOAD, 1);
        m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "g9/Screen", "helper", "(" + GFX + ")V", false);
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        MethodVisitor h = cw.visitMethod(Opcodes.ACC_PUBLIC, "helper", "(" + GFX + ")V", null, null);
        h.visitCode();
        h.visitVarInsn(Opcodes.ALOAD, 1);
        h.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "g9/Graphics", "pose", "()" + POSE, false);
        h.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "g9/Pose", "push", "()V", false);
        h.visitInsn(Opcodes.RETURN);
        h.visitMaxs(0, 0);
        h.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    static byte[] titleOld() {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "g9/Title", null, "g9/Screen", null);
        MethodVisitor m = cw.visitMethod(Opcodes.ACC_PUBLIC, "render", "(" + POSE + "I)V", null, null);
        m.visitCode();
        m.visitVarInsn(Opcodes.ALOAD, 1);
        m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "g9/Pose", "push", "()V", false);
        m.visitVarInsn(Opcodes.ALOAD, 1);
        m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "g9/Pose", "push", "()V", false);
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    static byte[] titleNew() {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "g9/Title", null, "g9/Screen", null);
        MethodVisitor m = cw.visitMethod(Opcodes.ACC_PUBLIC, "render", "(" + GFX + "I)V", null, null);
        m.visitCode();
        m.visitVarInsn(Opcodes.ALOAD, 1);
        m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "g9/Graphics", "pose", "()" + POSE, false);
        m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "g9/Pose", "push", "()V", false);
        m.visitVarInsn(Opcodes.ALOAD, 1);
        m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "g9/Graphics", "pose", "()" + POSE, false);
        m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "g9/Pose", "push", "()V", false);
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }
}
