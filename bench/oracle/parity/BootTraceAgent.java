import java.io.BufferedWriter;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.nio.charset.StandardCharsets;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Lightweight real-HotSpot boot tracer for `mmt dev oracle blood-compat --hotspot-trace`.
 * Records loaded classes in exact boot order and intercepts runtime-reached boundary calls
 * from application/game/loader/mod bytecode into JDK, reflection/Unsafe, NIO/IO/Net, LWJGL,
 * and loader APIs. Periodically flushes to disk so brief timed traces remain intact.
 */
public final class BootTraceAgent {
    private static final AtomicInteger CLASS_SEQ = new AtomicInteger();
    private static final AtomicInteger CALL_SEQ = new AtomicInteger();
    private static final ConcurrentHashMap<String, Integer> CLASSES = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, CallEntry> CALLS = new ConcurrentHashMap<>();
    private static volatile String outPath;

    private static final String[] BOUNDARY_PREFIXES = {
        "java/lang/Thread",
        "java/lang/ref/",
        "java/lang/ClassLoader",
        "java/lang/System",
        "java/lang/Runtime",
        "java/lang/Process",
        "java/lang/String",
        "java/lang/Class",
        "java/lang/Module",
        "java/lang/reflect/",
        "java/lang/invoke/",
        "java/util/concurrent/",
        "java/nio/",
        "java/io/",
        "java/net/",
        "sun/misc/Unsafe",
        "jdk/internal/misc/",
        "sun/nio/",
        "org/lwjgl/",
        "org/slf4j/",
        "org/apache/logging/",
        "com/mojang/logging/",
        "com/mojang/blaze3d/",
        "cpw/mods/",
        "net/neoforged/",
        "net/minecraftforge/",
        "net/fabricmc/",
        "org/quiltmc/",
        "org/bukkit/",
        "io/papermc/",
        "org/spigotmc/",
    };

    private static final class CallEntry {
        final int firstSeq;
        final String owner;
        final String name;
        final String desc;
        final AtomicLong count = new AtomicLong(1L);

        CallEntry(int firstSeq, String owner, String name, String desc) {
            this.firstSeq = firstSeq;
            this.owner = owner;
            this.name = name;
            this.desc = desc;
        }
    }

    public static void premain(String agentArgs, Instrumentation inst) {
        if (agentArgs == null || agentArgs.isBlank()) return;
        outPath = agentArgs.trim();

        Runtime.getRuntime().addShutdownHook(new Thread(BootTraceAgent::flushQuietly, "mmt-boot-trace-shutdown"));
        Thread flusher = new Thread(() -> {
            while (true) {
                try {
                    Thread.sleep(500L);
                } catch (InterruptedException ignored) {
                    return;
                }
                flushQuietly();
            }
        }, "mmt-boot-trace-flusher");
        flusher.setDaemon(true);
        flusher.start();

        inst.addTransformer(new Transformer(), false);
    }

    public static void hit(String owner, String name, String desc) {
        String key = owner + "\t" + name + "\t" + desc;
        CallEntry existing = CALLS.get(key);
        if (existing != null) {
            existing.count.incrementAndGet();
            return;
        }
        CALLS.computeIfAbsent(key, k -> new CallEntry(CALL_SEQ.incrementAndGet(), owner, name, desc));
    }

    static boolean isBoundaryOwner(String owner) {
        if (owner == null || owner.isEmpty()) return false;
        for (String prefix : BOUNDARY_PREFIXES) {
            if (owner.startsWith(prefix)) return true;
        }
        return false;
    }

    private static boolean skipInstrumentation(String className) {
        return className == null
            || className.startsWith("BootTraceAgent")
            || className.startsWith("java/")
            || className.startsWith("javax/")
            || className.startsWith("jdk/")
            || className.startsWith("sun/")
            || className.startsWith("com/sun/")
            || className.startsWith("org/objectweb/asm/");
    }

    private static final class Transformer implements ClassFileTransformer {
        @Override
        public byte[] transform(
                ClassLoader loader,
                String className,
                Class<?> classBeingRedefined,
                ProtectionDomain protectionDomain,
                byte[] classfileBuffer) {
            if (className != null) {
                CLASSES.computeIfAbsent(className, k -> CLASS_SEQ.incrementAndGet());
            }
            if (skipInstrumentation(className) || classfileBuffer == null || classfileBuffer.length < 16) {
                return null;
            }
            try {
                ClassReader cr = new ClassReader(classfileBuffer);
                ClassWriter cw = new ClassWriter(cr, 0);
                final boolean[] touched = {false};
                ClassVisitor cv = new ClassVisitor(Opcodes.ASM9, cw) {
                    @Override
                    public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] ex) {
                        MethodVisitor mv = super.visitMethod(access, name, desc, sig, ex);
                        if (mv == null) return null;
                        return new MethodVisitor(Opcodes.ASM9, mv) {
                            @Override
                            public void visitMethodInsn(int opcode, String owner, String mName, String mDesc, boolean itf) {
                                if (isBoundaryOwner(owner)) {
                                    touched[0] = true;
                                    super.visitLdcInsn(owner);
                                    super.visitLdcInsn(mName);
                                    super.visitLdcInsn(mDesc);
                                    super.visitMethodInsn(
                                        Opcodes.INVOKESTATIC,
                                        "BootTraceAgent",
                                        "hit",
                                        "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V",
                                        false);
                                }
                                super.visitMethodInsn(opcode, owner, mName, mDesc, itf);
                            }

                            @Override
                            public void visitMaxs(int maxStack, int maxLocals) {
                                super.visitMaxs(maxStack + 4, maxLocals);
                            }
                        };
                    }
                };
                cr.accept(cv, 0);
                return touched[0] ? cw.toByteArray() : null;
            } catch (Throwable ignored) {
                return null;
            }
        }
    }

    private static synchronized void flushQuietly() {
        String target = outPath;
        if (target == null) return;
        try (BufferedWriter w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(target), StandardCharsets.UTF_8))) {
            List<Map.Entry<String, Integer>> cls = new ArrayList<>(CLASSES.entrySet());
            cls.sort(Comparator.comparingInt(Map.Entry::getValue));
            for (Map.Entry<String, Integer> e : cls) {
                w.write("CLASS\t" + e.getValue() + "\t" + e.getKey() + "\n");
            }
            List<CallEntry> calls = new ArrayList<>(CALLS.values());
            calls.sort(Comparator.comparingInt(a -> a.firstSeq));
            for (CallEntry c : calls) {
                w.write("CALL\t" + c.firstSeq + "\t" + c.count.get() + "\t" + c.owner + "\t" + c.name + "\t" + c.desc + "\n");
            }
        } catch (Throwable ignored) {
        }
    }
}
