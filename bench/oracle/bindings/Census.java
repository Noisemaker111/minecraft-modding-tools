import java.io.IOException;
import java.io.PrintWriter;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeDynamicInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.NewObjectInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDesc;
import java.lang.constant.DirectMethodHandleDesc;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Static native-boundary census from real classfiles (JDK 24+ ClassFile API, no dependencies).
 *
 * Reachability is rapid type analysis from the game's main: a virtual call reaches an override only once
 * reachable code creates that class, lambdas and method handles reach their implementation, class use reaches
 * its static initializer, and service providers named by loaded services are created. It is an upper bound
 * with blind spots (reflection, JNI upcalls); gen-bindings checks it against a real HotSpot boot.
 *
 * Usage: java Census.java --jdk JAVA_HOME --jar app.jar... --main a/b/Main --out census.json
 */
public final class Census {
    static final class Info {
        final String name;
        final ClassModel model;
        final String sup;
        final List<String> interfaces;
        final Map<String, MethodModel> methods = new LinkedHashMap<>();
        final boolean jdk;

        Info(ClassModel model, boolean jdk) {
            this.model = model;
            this.jdk = jdk;
            name = model.thisClass().asInternalName();
            sup = model.superclass().map(c -> c.asInternalName()).orElse(null);
            interfaces = model.interfaces().stream().map(c -> c.asInternalName()).toList();
            for (MethodModel m : model.methods())
                methods.put(m.methodName().stringValue() + m.methodType().stringValue(), m);
        }
    }

    record Ref(String owner, String nd) {
        String key() { return owner + "." + nd; }
    }

    final Map<String, ZipFile> appIndex = new HashMap<>();
    final Map<String, Path> jdkIndex = new HashMap<>();
    final Map<String, List<String>> services = new HashMap<>();
    final Map<String, Info> loaded = new HashMap<>();
    boolean packing;
    final Set<String> modClasses = new LinkedHashSet<>();
    final Set<String> byMods = new HashSet<>();

    Info info(String name) {
        Info hit = loaded.get(name);
        if (hit != null || loaded.containsKey(name)) return hit;
        Info made = null;
        try {
            ZipFile zip = appIndex.get(name);
            if (zip != null) {
                try (var in = zip.getInputStream(zip.getEntry(name + ".class"))) {
                    made = new Info(ClassFile.of().parse(in.readAllBytes()), false);
                }
            } else if (jdkIndex.containsKey(name)) {
                made = new Info(ClassFile.of().parse(Files.readAllBytes(jdkIndex.get(name))), true);
            }
        } catch (IOException | IllegalArgumentException e) {
            System.err.println("unreadable class " + name + ": " + e.getMessage());
        }
        loaded.put(name, made);
        return made;
    }

    void indexJar(Path jar) throws IOException {
        ZipFile zip = new ZipFile(jar.toFile());
        var entries = zip.entries();
        while (entries.hasMoreElements()) {
            ZipEntry e = entries.nextElement();
            String n = e.getName();
            if (n.endsWith(".class") && !n.startsWith("META-INF/")) {
                String cls = n.substring(0, n.length() - 6);
                if (appIndex.putIfAbsent(cls, zip) == null && packing) modClasses.add(cls);
            } else if ((n.startsWith("META-INF/jarjar/") || n.startsWith("META-INF/jars/")) && n.endsWith(".jar")) {
                Path nested = Files.createTempFile("mmt-nested", ".jar");
                nested.toFile().deleteOnExit();
                try (var in = zip.getInputStream(e)) {
                    Files.copy(in, nested, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
                indexJar(nested);
            } else if (n.startsWith("META-INF/services/") && !e.isDirectory()) {
                String service = n.substring("META-INF/services/".length()).replace('.', '/');
                try (var in = zip.getInputStream(e)) {
                    for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
                        String p = line.replaceAll("#.*", "").trim();
                        if (!p.isEmpty()) services.computeIfAbsent(service, k -> new ArrayList<>()).add(p.replace('.', '/'));
                    }
                }
            }
        }
    }

    void indexJdk(Path home) throws IOException {
        FileSystem fs = FileSystems.newFileSystem(URI.create("jrt:/"), Map.of("java.home", home.toString()));
        try (Stream<Path> modules = Files.list(fs.getPath("modules"))) {
            for (Path module : modules.toList()) {
                try (Stream<Path> files = Files.walk(module)) {
                    files.filter(p -> p.toString().endsWith(".class")).forEach(p -> {
                        String rel = module.relativize(p).toString();
                        if (rel.equals("module-info.class")) {
                            try {
                                ClassFile.of().parse(Files.readAllBytes(p)).findAttribute(java.lang.classfile.Attributes.module())
                                        .ifPresent(a -> a.provides().forEach(pr -> {
                                            var list = services.computeIfAbsent(pr.provides().asInternalName(), k -> new ArrayList<>());
                                            pr.providesWith().forEach(w -> list.add(w.asInternalName()));
                                        }));
                            } catch (IOException e) {
                                throw new java.io.UncheckedIOException(e);
                            }
                        } else jdkIndex.put(rel.substring(0, rel.length() - 6), p);
                    });
                }
            }
        }
    }

    // ── rapid type analysis ────────────────────────────────────────────────

    final Set<String> reached = new HashSet<>();
    final ArrayDeque<Ref> work = new ArrayDeque<>();
    final Map<String, Ref> parent = new HashMap<>();
    final Set<String> instantiated = new HashSet<>();
    final Set<String> touched = new HashSet<>();
    final Map<String, Set<String>> instancesUnder = new HashMap<>();
    final Map<String, Set<String>> pending = new HashMap<>();
    /** Boundary method key -> static call sites in reachable code. */
    final Map<String, Integer> callSites = new HashMap<>();
    Ref current;

    Set<String> supertypes(String name) {
        Set<String> out = new LinkedHashSet<>();
        ArrayDeque<String> q = new ArrayDeque<>(List.of(name));
        while (!q.isEmpty()) {
            String c = q.pop();
            if (!out.add(c)) continue;
            Info i = info(c);
            if (i == null) continue;
            if (i.sup != null) q.add(i.sup);
            q.addAll(i.interfaces);
        }
        return out;
    }

    /** JVMS method resolution: the class chain first, then interface defaults. */
    Ref resolve(String owner, String nd) {
        for (String c = owner; c != null; ) {
            Info i = info(c);
            if (i == null) return null;
            if (i.methods.containsKey(nd)) return new Ref(c, nd);
            c = i.sup;
        }
        Ref abstractHit = null;
        for (String s : supertypes(owner)) {
            Info i = info(s);
            if (i == null) continue;
            MethodModel m = i.methods.get(nd);
            if (m == null) continue;
            if ((m.flags().flagsMask() & ClassFile.ACC_ABSTRACT) == 0) return new Ref(s, nd);
            abstractHit = new Ref(s, nd);
        }
        return abstractHit;
    }

    void enqueue(Ref r) {
        if (r == null || !reached.add(r.key())) return;
        parent.put(r.key(), current);
        work.add(r);
    }

    void touch(String name) {
        if (name == null || name.startsWith("[") || !touched.add(name)) return;
        Info i = info(name);
        if (i == null) return;
        if (i.methods.containsKey("<clinit>()V")) enqueue(new Ref(name, "<clinit>()V"));
        touch(i.sup);
    }

    void instantiate(String name) {
        if (name.startsWith("[") || !instantiated.add(name)) return;
        touch(name);
        for (String s : supertypes(name)) {
            instancesUnder.computeIfAbsent(s, k -> new LinkedHashSet<>()).add(name);
            for (String nd : List.copyOf(pending.getOrDefault(s, Set.of()))) enqueue(resolve(name, nd));
        }
    }

    void virtualCall(String owner, String nd) {
        if (owner.startsWith("[")) owner = "java/lang/Object";
        if (!pending.computeIfAbsent(owner, k -> new LinkedHashSet<>()).add(nd)) return;
        for (String c : List.copyOf(instancesUnder.getOrDefault(owner, Set.of()))) enqueue(resolve(c, nd));
    }

    void handle(DirectMethodHandleDesc h) {
        String owner = internal(h.owner());
        String nd = h.methodName() + h.lookupDescriptor();
        switch (h.kind()) {
            case CONSTRUCTOR -> {
                instantiate(owner);
                enqueue(resolve(owner, "<init>" + h.lookupDescriptor().replaceAll("\\).*", ")V")));
            }
            case STATIC, INTERFACE_STATIC -> {
                touch(owner);
                note(owner, nd);
                enqueue(resolve(owner, nd));
            }
            case VIRTUAL, INTERFACE_VIRTUAL -> {
                virtualCall(owner, nd);
                note(owner, nd);
                enqueue(resolve(owner, nd));
            }
            case SPECIAL, INTERFACE_SPECIAL -> enqueue(resolve(owner, nd));
            default -> touch(owner);
        }
    }

    static String internal(ClassDesc d) {
        String s = d.descriptorString();
        return s.startsWith("L") ? s.substring(1, s.length() - 1) : s;
    }

    void note(String owner, String nd) {
        Ref r = resolve(owner, nd);
        if (r != null) callSites.merge(r.key(), 1, Integer::sum);
    }

    void constant(ConstantDesc c) {
        if (c instanceof DirectMethodHandleDesc h) handle(h);
        else if (c instanceof ClassDesc d) {
            String n = internal(d);
            if (services.containsKey(n)) {
                for (String p : services.get(n)) {
                    instantiate(p);
                    enqueue(resolve(p, "<init>()V"));
                    enqueue(resolve(p, "provider()L" + n + ";"));
                }
            }
        }
    }

    void walk(Ref r) {
        Info owner = info(r.owner());
        MethodModel m = owner == null ? null : owner.methods.get(r.nd());
        if (m == null) return;
        current = r;
        // Calls the VM or native code makes back into Java.
        if (r.key().equals("java/lang/Thread.start0()V")) virtualCall("java/lang/Thread", "run()V");
        CodeModel code = m.code().orElse(null);
        if (code == null) return;
        String lastString = null;
        for (CodeElement e : code) {
            switch (e) {
                case InvokeInstruction i -> {
                    String o = i.owner().asInternalName();
                    String nd = i.name().stringValue() + i.type().stringValue();
                    switch (i.opcode()) {
                        case INVOKESTATIC -> {
                            touch(o);
                            enqueue(resolve(o, nd));
                        }
                        case INVOKESPECIAL -> enqueue(resolve(o, nd));
                        default -> {
                            virtualCall(o, nd);
                            // Natives and finals on the declared owner run without any instance seen here (Object, Class, String).
                            Ref d = resolve(o, nd);
                            if (d != null) {
                                MethodModel dm = info(d.owner()).methods.get(nd);
                                if ((dm.flags().flagsMask() & (ClassFile.ACC_NATIVE | ClassFile.ACC_FINAL)) != 0
                                        || (info(d.owner()).model.flags().flagsMask() & ClassFile.ACC_FINAL) != 0) enqueue(d);
                            }
                        }
                    }
                    note(o, nd);
                    if (lastString != null && (nd.startsWith("forName(Ljava/lang/String;") || nd.startsWith("loadClass(Ljava/lang/String;"))) {
                        String n = lastString.replace('.', '/');
                        if (info(n) != null) {
                            instantiate(n);
                            enqueue(resolve(n, "<init>()V"));
                        }
                    }
                }
                case InvokeDynamicInstruction d -> {
                    String bsm = internal(d.bootstrapMethod().owner());
                    if (bsm.equals("java/lang/invoke/StringConcatFactory")) virtualCall("java/lang/Object", "toString()Ljava/lang/String;");
                    if (bsm.equals("java/lang/runtime/ObjectMethods")) {
                        virtualCall("java/lang/Object", "toString()Ljava/lang/String;");
                        virtualCall("java/lang/Object", "hashCode()I");
                        virtualCall("java/lang/Object", "equals(Ljava/lang/Object;)Z");
                    }
                    for (ConstantDesc c : d.bootstrapArgs()) constant(c);
                }
                case NewObjectInstruction n -> instantiate(n.className().asInternalName());
                case FieldInstruction f -> {
                    if (f.opcode() == java.lang.classfile.Opcode.GETSTATIC || f.opcode() == java.lang.classfile.Opcode.PUTSTATIC)
                        touch(f.owner().asInternalName());
                }
                case ConstantInstruction c -> {
                    if (c.constantValue() instanceof String s) lastString = s;
                    constant(c.constantValue());
                }
                default -> {}
            }
        }
    }

    void run(String main) {
        touch(main);
        enqueue(new Ref(main, "main([Ljava/lang/String;)V"));
        // What HotSpot runs before main and every program depends on.
        for (String boot : List.of("java/lang/String", "java/lang/System", "java/lang/Thread", "java/lang/ThreadGroup", "java/lang/Class")) touch(boot);
        enqueue(resolve("java/lang/System", "initPhase1()V"));
        instantiate("java/lang/String");
        instantiate("java/lang/Class");
        instantiate("java/lang/Thread");
        while (!work.isEmpty()) walk(work.pop());
    }

    public static void main(String[] args) throws IOException {
        Census c = new Census();
        String mainClass = "net/minecraft/client/main/Main";
        Path out = null;
        Path jdk = Path.of(System.getProperty("java.home"));
        List<Path> jars = new ArrayList<>();
        List<Path> pack = new ArrayList<>();
        for (int i = 0; i < args.length; i += 2) {
            switch (args[i]) {
                case "--jar" -> jars.add(Path.of(args[i + 1]));
                case "--pack" -> pack.add(Path.of(args[i + 1]));
                case "--jdk" -> jdk = Path.of(args[i + 1]);
                case "--main" -> mainClass = args[i + 1].replace('.', '/');
                case "--out" -> out = Path.of(args[i + 1]);
                default -> throw new IllegalArgumentException("unknown option " + args[i]);
            }
        }
        long t0 = System.nanoTime();
        for (Path j : jars) c.indexJar(j);
        c.packing = true;
        for (Path j : pack) c.indexJar(j);
        c.indexJdk(jdk);
        if (c.info(mainClass) == null) throw new IllegalArgumentException("main class not found: " + mainClass);
        c.run(mainClass);
        c.runMods();
        Lwjgl lw = new Lwjgl(c);
        lw.scan();
        c.write(out, lw, t0);
    }

    /** A pack's mods are entered by their loader, not by main: every platform call they make is a root. */
    void runMods() {
        Set<String> before = new HashSet<>(reached);
        for (String name : modClasses) {
            Info info = info(name);
            if (info == null) continue;
            for (MethodModel m : info.methods.values()) {
                current = new Ref(name, m.methodName().stringValue() + m.methodType().stringValue());
                for (CodeElement e : m.code().map(c -> (Iterable<CodeElement>) c).orElse(List.of())) {
                    if (!(e instanceof InvokeInstruction i)) continue;
                    String o = i.owner().asInternalName();
                    if (!(o.startsWith("org/lwjgl/") || o.startsWith("java/") || o.startsWith("jdk/") || o.startsWith("sun/"))) continue;
                    String nd = i.name().stringValue() + i.type().stringValue();
                    switch (i.opcode()) {
                        case INVOKESTATIC -> {
                            touch(o);
                            enqueue(resolve(o, nd));
                        }
                        case INVOKESPECIAL -> enqueue(resolve(o, nd));
                        default -> {
                            virtualCall(o, nd);
                            enqueue(resolve(o, nd));
                        }
                    }
                    note(o, nd);
                }
            }
        }
        while (!work.isEmpty()) walk(work.pop());
        for (String k : reached) if (!before.contains(k)) byMods.add(k);
    }

    // ── output ─────────────────────────────────────────────────────────────

    String chain(String key) {
        List<String> parts = new ArrayList<>();
        Ref p = parent.get(key);
        while (p != null && parts.size() < 6) {
            parts.add(p.owner() + "." + p.nd().replaceAll("\\(.*", ""));
            p = parent.get(p.key());
        }
        Collections.reverse(parts);
        return String.join(" > ", parts);
    }

    static String json(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '"' || ch == '\\') b.append('\\').append(ch);
            else if (ch < 32) b.append(String.format("\\u%04x", (int) ch));
            else b.append(ch);
        }
        return b.append('"').toString();
    }

    void write(Path out, Lwjgl lw, long t0) throws IOException {
        try (PrintWriter w = out == null ? new PrintWriter(System.out) : new PrintWriter(Files.newBufferedWriter(out))) {
            long classes = reached.stream().map(k -> k.substring(0, k.indexOf('.'))).distinct().count();
            w.println("{\"stats\":{\"appClasses\":" + appIndex.size() + ",\"jdkClasses\":" + jdkIndex.size()
                    + ",\"modClasses\":" + modClasses.size() + ",\"reachableMethods\":" + reached.size() + ",\"reachableClasses\":" + classes
                    + ",\"ms\":" + (System.nanoTime() - t0) / 1_000_000 + "},");
            // Every reachable JDK and library native outside LWJGL.
            w.println("\"natives\":[");
            boolean first = true;
            for (String key : reached.stream().sorted().toList()) {
                int dot = key.indexOf('.');
                String owner = key.substring(0, dot), nd = key.substring(dot + 1);
                if (owner.startsWith("org/lwjgl/")) continue;
                MethodModel m = info(owner).methods.get(nd);
                if (m == null || (m.flags().flagsMask() & ClassFile.ACC_NATIVE) == 0) continue;
                int p = nd.indexOf('(');
                w.println((first ? "" : ",") + "{\"owner\":" + json(owner) + ",\"name\":" + json(nd.substring(0, p)) + ",\"desc\":" + json(nd.substring(p))
                        + ",\"jdk\":" + info(owner).jdk + ",\"byMods\":" + byMods.contains(key) + ",\"callSites\":" + callSites.getOrDefault(key, 0) + ",\"chain\":" + json(chain(key)) + "}");
                first = false;
            }
            w.println("],\"lwjgl\":[");
            first = true;
            for (Lwjgl.Binding b : lw.bindings) {
                String key = b.owner + "." + b.name + b.desc;
                w.println((first ? "" : ",") + "{\"owner\":" + json(b.owner) + ",\"name\":" + json(b.name) + ",\"desc\":" + json(b.desc)
                        + ",\"kind\":" + json(b.kind) + ",\"symbol\":" + json(b.symbol) + ",\"cdesc\":" + json(b.cdesc)
                        + ",\"pointers\":" + b.pointers + ",\"byMods\":" + byMods.contains(key) + ",\"reachable\":" + reached.contains(key)
                        + ",\"callSites\":" + callSites.getOrDefault(key, 0) + ",\"chain\":" + json(reached.contains(key) ? chain(key) : "") + "}");
                first = false;
            }
            w.println("],\"glNames\":[" + String.join(",", lw.capabilityNames.stream().sorted().map(Census::json).toList()) + "]}");
        }
    }
}
