import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;

/**
 * ModNames - a mod jar in the game's Mojang names, so the port and the link check read every loader's mods alike.
 *
 * Fabric mods for releases before 26.1 ship in Fabric's intermediary names (net/minecraft/class_1234, method_5678,
 * field_9012), which Fabric's loader maps to the running game. Intermediary and Mojang's own mappings both name the
 * obfuscated game, so joined through it (VersionMap.Table) every intermediary class and member has its Mojang name.
 * A jar is rewritten into those names: classes, members, lambda targets, generic signatures, the strings its mixins
 * name targets with (through the refmap the mixin processor wrote, as Mixin reads them at run time), its access
 * widener (also written as an access transformer, the form the port checks) and the mods nested in it.
 *
 *   java ModNames --version 1.21.1 --out DIR [--report R.json] IN.jar ...
 *
 * A jar is written to DIR under its own file name. The report lists per jar what was renamed, or why it could not be read.
 */
public final class ModNames {

    static final String ACCESSOR = "Lorg/spongepowered/asm/mixin/gen/Accessor;";
    static final String INVOKER = "Lorg/spongepowered/asm/mixin/gen/Invoker;";

    final Exposure.Intermediary names;
    final Map<String, String> classes;
    final Map<String, String> members;
    final boolean hasM;

    ModNames(Exposure.Intermediary names) {
        this.names = names;
        classes = names.classes;
        members = names.members;
        boolean m = false;
        for (String k : members.keySet()) {
            if (k.startsWith("m_")) {
                m = true;
                break;
            }
        }
        hasM = m;
    }

    public static void main(String[] args) throws Exception {
        String version = null, out = null, report = null, loader = "fabric";
        List<Path> jars = new ArrayList<>();
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--version" -> version = args[++i];
                case "--loader" -> loader = args[++i];
                case "--out" -> out = args[++i];
                case "--report" -> report = args[++i];
                case "--cache" -> VersionMap.cache = Path.of(args[++i]).toAbsolutePath();
                default -> jars.add(Path.of(args[i]));
            }
        }
        if (version == null || out == null || jars.isEmpty()) {
            System.err.println("usage: ModNames --version V [--loader fabric|neoforge] --out DIR [--report R.json] IN.jar ...");
            System.exit(2);
        }
        ModNames names = new ModNames(loader.equals("neoforge") ? Exposure.Intermediary.neoform(version) : new Exposure.Intermediary(version));
        Path dir = Files.createDirectories(Path.of(out));
        // Every processor reads jars, biggest first, from the one name table: a jar's names do not depend on the jars
        // beside it, and one thread took 55 s of a 4-processor runner's port check for 150 mods.
        List<Path> order = new ArrayList<>(jars);
        order.sort(Comparator.comparingLong((Path j) -> j.toFile().length()).reversed());
        Map<Path, Map<String, Object>> done = new java.util.concurrent.ConcurrentHashMap<>();
        java.util.concurrent.atomic.AtomicInteger next = new java.util.concurrent.atomic.AtomicInteger();
        List<Thread> running = new ArrayList<>();
        for (int t = Math.min(order.size(), Integer.getInteger("modnames.threads", Runtime.getRuntime().availableProcessors())); t > 0; t--) {
            running.add(Thread.ofPlatform().start(() -> {
                for (int j; (j = next.getAndIncrement()) < order.size(); ) {
                    done.put(order.get(j), names.row(order.get(j), dir));
                }
            }));
        }
        for (Thread t : running) {
            t.join();
        }
        List<Object> rows = new ArrayList<>();
        for (Path jar : jars) {
            rows.add(done.get(jar));
        }
        long failed = rows.stream().filter(r -> ((Map<?, ?>) r).containsKey("error")).count();
        System.out.printf("%d of %d jars in Mojang names for %s in %s%n", jars.size() - failed, jars.size(), version, dir);
        if (report != null) {
            Files.writeString(Path.of(report), Json.write(Map.of("version", version, "mods", rows)), StandardCharsets.UTF_8);
        }
    }

    /** One jar written into dir in Mojang names, and its report row: what was renamed, or why it could not be read. */
    Map<String, Object> row(Path jar, Path dir) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("mod", jar.getFileName().toString());
        try {
            Counts n = new Counts();
            written(dir.resolve(jar.getFileName().toString()), jar(Files.readAllBytes(jar), n));
            row.put("classes", n.classes);
            row.put("mixinStrings", n.strings);
            row.put("widenerLines", n.widener);
            row.put("nested", n.nested);
        } catch (IOException | RuntimeException failed) {
            dir.resolve(jar.getFileName().toString()).toFile().delete();
            row.put("error", String.valueOf(failed));
        }
        return row;
    }

    static final class Counts {
        int classes, strings, widener, nested;
    }

    /**
     * Writes a file into a folder other runs share (~/.mmt/exposure), whole or not at all: under a name of its own, then
     * moved into place. A run beside this one that wrote it first wins; its copy came from the same tools and input.
     */
    static void written(Path target, byte[] data) throws IOException {
        Path part = Files.createTempFile(target.getParent(), target.getFileName().toString(), ".part");
        Files.write(part, data);
        try {
            Files.move(part, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (FileAlreadyExistsException another) {
            Files.delete(part);
        } catch (AtomicMoveNotSupportedException | AccessDeniedException another) {
            // Windows refuses a move over a file another run holds open: that run wrote it already.
            Files.deleteIfExists(part);
            if (!Files.isRegularFile(target)) {
                throw another;
            }
        }
    }

    /**
     * Remaps only matching classes (prefix, e.g. "net/fabricmc/") from a jar and its nested jars directly in parallel,
     * returning the remapped class bytes with zero re-zipping or re-unzipping (used by Exposure.fabric).
     */
    List<byte[]> remappedClasses(byte[] jarBytes, String prefix) throws IOException {
        List<byte[]> raw = new ArrayList<>();
        Map<String, Map<String, String>> refmap = new HashMap<>();
        collectForPrefix(jarBytes, prefix, raw, refmap);
        if (raw.size() >= 64) {
            return raw.parallelStream().map(b -> {
                try {
                    return cls(b, refmap, new Counts(), new String[1]);
                } catch (RuntimeException unreadable) {
                    return b;
                }
            }).toList();
        }
        List<byte[]> out = new ArrayList<>(raw.size());
        Counts c = new Counts();
        for (byte[] b : raw) {
            try {
                out.add(cls(b, refmap, c, new String[1]));
            } catch (RuntimeException unreadable) {
                out.add(b);
            }
        }
        return out;
    }

    private void collectForPrefix(byte[] jarBytes, String prefix, List<byte[]> out, Map<String, Map<String, String>> refmap) throws IOException {
        Map<String, byte[]> entries = JarEntries.entries(jarBytes, "", new HashMap<>());
        Map<String, Map<String, String>> mine = refmaps(entries);
        mine.forEach((k, v) -> refmap.computeIfAbsent(k, x -> new HashMap<>()).putAll(v));
        Set<String> nested = new TreeSet<>(JarEntries.nested(entries));
        for (var e : entries.entrySet()) {
            String name = e.getKey();
            if (name.endsWith(".class") && !name.startsWith("META-INF/") && !name.endsWith("module-info.class") && !name.endsWith("package-info.class")
                && (prefix == null || name.startsWith(prefix))) {
                out.add(e.getValue());
            } else if (nested.contains(name)) {
                collectForPrefix(e.getValue(), prefix, out, refmap);
            }
        }
    }

    /** One jar, nested jars included, in Mojang names. */
    byte[] jar(byte[] bytes, Counts n) throws IOException {
        return jar(bytes, n, null);
    }

    byte[] jar(byte[] bytes, Counts n, java.util.concurrent.ForkJoinPool pool) throws IOException {
        Map<String, Long> times = new HashMap<>();
        Map<String, byte[]> entries = JarEntries.entries(bytes, "", times);
        return jarEntries(entries, times, null, n, pool).zip(Deflater.DEFAULT_COMPRESSION, pool);
    }

    /** One unpacked jar, nested jars included, in Mojang names, keeping untouched passive entries lazy. */
    JarEntries.Unpacked jarUnpacked(JarEntries.Unpacked in, Counts n) throws IOException {
        return jarEntries(in.files(), in.times(), in.passive(), n, null);
    }

    JarEntries.Unpacked jarUnpacked(JarEntries.Unpacked in, Counts n, java.util.concurrent.ForkJoinPool pool) throws IOException {
        return jarEntries(in.files(), in.times(), in.passive(), n, pool);
    }

    private static String remapEntryClassName(String name, String newInternal) {
        if (name.startsWith("META-INF/versions/")) {
            int slash = name.indexOf('/', 18);
            if (slash > 18) {
                boolean digits = true;
                for (int i = 18; i < slash; i++) {
                    char ch = name.charAt(i);
                    if (ch < '0' || ch > '9') {
                        digits = false;
                        break;
                    }
                }
                if (digits) {
                    return name.substring(0, slash + 1) + newInternal + ".class";
                }
            }
        }
        return newInternal + ".class";
    }

    private JarEntries.Unpacked jarEntries(Map<String, byte[]> entries, Map<String, Long> times, JarEntries.Passive passive, Counts n,
                                           java.util.concurrent.ForkJoinPool pool) throws IOException {
        Map<String, Object> meta = Map.of();
        byte[] fmj = entries.get("fabric.mod.json");
        if (fmj != null) {
            try {
                meta = Json.object(Json.parse(new String(fmj, StandardCharsets.UTF_8)));
            } catch (RuntimeException unreadable) {
                // a loader rejects it too; the classes are still the mod's
            }
        }
        Map<String, Map<String, String>> refmap = refmaps(entries);
        // Every string a refmap resolves is written into its mixin below, so the refmap is emptied: left as it was, Mixin
        // would turn a string that equals one of its keys back into an intermediary name of the old release.
        Set<String> refmapFiles = refmapFiles(entries);
        Set<String> nested = new TreeSet<>(JarEntries.nested(entries));
        // A NeoForge mod's loader reads its access transformers, which name members as the mod's classes do (SRG ids before 1.20.5).
        Set<String> transformers = new HashSet<>();
        if (fmj == null) {
            transformers.addAll(AccessFiles.atFiles(entries));
        }
        String widener = meta.get("accessWidener") instanceof String w && entries.containsKey(w) ? w : null;
        List<Map.Entry<String, byte[]>> items = new ArrayList<>(entries.entrySet());
        int total = items.size();
        int classCount = 0;
        int nestedCount = 0;
        for (int i = 0; i < total; i++) {
            String nm = items.get(i).getKey();
            if (nm.endsWith(".class")) {
                classCount++;
            } else if (nested.contains(nm)) {
                nestedCount++;
            }
        }
        boolean par = pool != null && (classCount >= 64 || nestedCount >= 2);
        String[] outNames = par ? new String[total] : null;
        byte[][] outBytes = par ? new byte[total][] : null;
        int[] outStrings = par ? new int[total] : null;
        int[] outClasses = par ? new int[total] : null;
        int[] outNested = par ? new int[total] : null;
        if (par) {
            List<Integer> clsIdx = new ArrayList<>(classCount);
            List<Integer> jarIdx = new ArrayList<>(nestedCount);
            for (int i = 0; i < total; i++) {
                String nm = items.get(i).getKey();
                if (nm.matches("META-INF/[^/]+\\.(SF|RSA|DSA|EC)") || fmj != null && nm.equals("META-INF/accesstransformer.cfg")) {
                    continue;
                }
                if (nm.endsWith(".class")) {
                    clsIdx.add(i);
                } else if (nested.contains(nm)) {
                    jarIdx.add(i);
                }
            }
            if (!clsIdx.isEmpty()) {
                JarEntries.runChunks(pool, clsIdx.size(), 32, (lo, hi) -> {
                    String[] renamed = new String[1];
                    Counts local = new Counts();
                    for (int k = lo; k < hi; k++) {
                        int idx = clsIdx.get(k);
                        String nm = items.get(idx).getKey();
                        byte[] data = items.get(idx).getValue();
                        local.strings = 0;
                        try {
                            byte[] mapped = cls(data, refmap, local, renamed);
                            outNames[idx] = remapEntryClassName(nm, renamed[0]);
                            outBytes[idx] = mapped;
                            outClasses[idx] = 1;
                            outStrings[idx] = local.strings;
                        } catch (RuntimeException unreadable) {
                            outNames[idx] = nm;
                            outBytes[idx] = data;
                        }
                    }
                });
            }
            if (!jarIdx.isEmpty()) {
                JarEntries.runTasks(pool, jarIdx.size(), k -> {
                    int idx = jarIdx.get(k);
                    outNames[idx] = items.get(idx).getKey();
                    outBytes[idx] = jar(items.get(idx).getValue(), new Counts(), pool);
                    outNested[idx] = 1;
                });
            }
        }
        Map<String, byte[]> out = new LinkedHashMap<>();
        for (int i = 0; i < total; i++) {
            String name = items.get(i).getKey();
            byte[] data = items.get(i).getValue();
            if (name.matches("META-INF/[^/]+\\.(SF|RSA|DSA|EC)") || fmj != null && name.equals("META-INF/accesstransformer.cfg")) {
                continue; // a jar for several loaders: Fabric never reads NeoForge's access transformer
            }
            if (par && outBytes[i] != null) {
                n.classes += outClasses[i];
                n.strings += outStrings[i];
                n.nested += outNested[i];
                out.put(outNames[i], outBytes[i]);
                continue;
            }
            if (name.endsWith(".class")) {
                String[] renamed = new String[1];
                try {
                    data = cls(data, refmap, n, renamed);
                    name = remapEntryClassName(name, renamed[0]);
                    n.classes++;
                } catch (RuntimeException unreadable) {
                    // the port skips a class it cannot parse as well
                }
            } else if (nested.contains(name)) {
                data = jar(data, new Counts(), pool);
                n.nested++;
            } else if (refmapFiles.contains(name)) {
                data = EMPTY_REFMAP;
            } else if (transformers.contains(name)) {
                data = rename(new String(data, StandardCharsets.UTF_8)).getBytes(StandardCharsets.UTF_8);
            } else if (name.equals(widener)) {
                String text = new String(data, StandardCharsets.UTF_8);
                data = widener(text, n).getBytes(StandardCharsets.UTF_8);
                out.put("META-INF/accesstransformer.cfg", Exposure.transformer(new String(data, StandardCharsets.UTF_8)).getBytes(StandardCharsets.UTF_8));
            }
            out.put(name, data);
        }
        Set<String> listed = new TreeSet<>(JarEntries.listed(entries));
        if (!listed.isEmpty() && !out.containsKey("META-INF/jarjar/metadata.json")) {
            // The port reads nested jars where NeoForge lists them; a Fabric mod lists them in fabric.mod.json. A jar the
            // mod's own code loads stays unlisted: listed, the port would take it for one a loader reads in the release's names.
            List<Object> list = new ArrayList<>();
            for (String file : listed) {
                list.add(Map.of("path", file));
            }
            out.put("META-INF/jarjar/metadata.json", Json.write(Map.of("jars", list)).getBytes(StandardCharsets.UTF_8));
        }
        return JarEntries.Unpacked.written(out, times, passive);
    }

    /**
     * What each mixin's annotation strings resolve to, by mixin class: the refmaps the jar's mixin configs name ("refmap"),
     * in the default ("mappings") table, which is the one written for intermediary.
     */
    static Map<String, Map<String, String>> refmaps(Map<String, byte[]> entries) {
        Map<String, Map<String, String>> out = new HashMap<>();
        for (String f : refmapFiles(entries)) {
            byte[] data = entries.get(f);
            if (data == null) {
                continue;
            }
            try {
                Object mappings = Json.object(Json.parse(new String(data, StandardCharsets.UTF_8))).get("mappings");
                for (var c : (mappings instanceof Map<?, ?> m ? m : Map.of()).entrySet()) {
                    Map<String, String> into = out.computeIfAbsent(String.valueOf(c.getKey()), k -> new HashMap<>());
                    for (var s : ((Map<?, ?>) c.getValue()).entrySet()) {
                        into.putIfAbsent(String.valueOf(s.getKey()), String.valueOf(s.getValue()));
                    }
                }
            } catch (RuntimeException unreadable) {
                // Mixin would fail on it too: the strings stay as written
            }
        }
        return out;
    }

    /** The refmaps a jar's mixin configs (top-level .json files with "refmap") name. */
    static Set<String> refmapFiles(Map<String, byte[]> entries) {
        Set<String> files = new LinkedHashSet<>();
        for (var e : entries.entrySet()) {
            if (!e.getKey().endsWith(".json") || e.getKey().contains("/")) {
                continue;
            }
            try {
                Map<String, Object> config = Json.object(Json.parse(new String(e.getValue(), StandardCharsets.UTF_8)));
                if (config.get("refmap") instanceof String r) {
                    files.add(r);
                }
            } catch (RuntimeException notJson) {
                // not a mixin config
            }
        }
        return files;
    }

    /** What a refmap becomes once its strings are written into the mixins themselves: nothing left to look up. */
    static final byte[] EMPTY_REFMAP = "{\n  \"mappings\": {},\n  \"data\": {}\n}\n".getBytes(StandardCharsets.UTF_8);

    final Remapper remapper = new Remapper(Opcodes.ASM9) {
        @Override
        public String map(String internalName) {
            return classes.getOrDefault(internalName, internalName);
        }

        @Override
        public String mapType(String internalName) {
            if (internalName == null) {
                return null;
            }
            if (!internalName.isEmpty() && internalName.charAt(0) == '[') {
                return super.mapType(internalName);
            }
            return map(internalName);
        }

        @Override
        public String mapMethodName(String owner, String name, String descriptor) {
            if (!name.startsWith("method_") && !name.startsWith("comp_") && !name.startsWith("m_")) {
                return members.getOrDefault(name, name);
            }
            String hit = names.shared.isEmpty() ? null : names.shared.get(name + descriptor);
            return hit != null ? hit : members.getOrDefault(name, name);
        }

        @Override
        public String mapInvokeDynamicMethodName(String name, String descriptor, Handle bootstrap, Object... arguments) {
            // A lambda implementing a game interface names its method_N; the descriptor here is the factory's, so the
            // interface method's own (the first bootstrap argument) tells a shared id apart.
            if (!names.shared.isEmpty() && (name.startsWith("method_") || name.startsWith("comp_")) && arguments.length > 0 && arguments[0] instanceof Type t) {
                String hit = names.shared.get(name + t.getDescriptor());
                if (hit != null) {
                    return hit;
                }
            }
            return members.getOrDefault(name, name);
        }

        @Override
        public String mapFieldName(String owner, String name, String descriptor) {
            return members.getOrDefault(name, name);
        }

        @Override
        public String mapRecordComponentName(String owner, String name, String descriptor) {
            return members.getOrDefault(name, name);
        }
    };

    private static final JarEntries.Needle METHOD_PREFIX = new JarEntries.Needle("method_");
    private static final JarEntries.Needle M_PREFIX = new JarEntries.Needle("m_");

    /** One class in Mojang names; its new internal name goes in renamed[0]. */
    byte[] cls(byte[] bytes, Map<String, Map<String, String>> refmap, Counts n, String[] renamed) {
        ClassReader reader = new ClassReader(bytes);
        Set<String> delegates = METHOD_PREFIX.indexIn(bytes) >= 0 || (hasM && M_PREFIX.indexIn(bytes) >= 0) ? delegates(reader) : Set.of();
        ClassWriter writer = new ClassWriter(0);
        ClassVisitor remap = new ClassRemapper(writer, remapper) {
            @Override
            public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
                renamed[0] = remapper.map(name);
                super.visit(version, access, name, signature, superName, interfaces);
            }

            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
                return delegates.contains(name + desc) ? null : super.visitMethod(access, name, desc, signature, exceptions);
            }
        };
        reader.accept(new Strings(remap, refmap.getOrDefault(reader.getClassName(), Map.of()), n), 0);
        return writer.toByteArray();
    }

    /**
     * A class's game overrides that, in Mojang's names, are the very method they call: a mod written in another set of
     * names overrides the game's method under that set's name and passes the call on to its own method, which Mojang
     * names alike (GeckoLib's method_3931, Yarn's getTexture, returning its own getTextureLocation, Mojang's name for
     * method_3931). Renamed, the two are one method declared twice, which the JVM refuses; the class as its authors would
     * have written it in Mojang's names has only the own method, which then overrides the game's. Each as name+desc.
     */
    Set<String> delegates(ClassReader reader) {
        String self = reader.getClassName();
        Map<String, String> kept = new HashMap<>(); // mapped name+desc of a method that keeps its name -> its name+desc
        Map<String, String[]> calls = new HashMap<>(); // renamed method's name+desc -> the one own call it makes, or null
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
                String to = name.startsWith("<") ? name : remapper.mapMethodName(self, name, desc);
                String mapped = to + remapper.mapMethodDesc(desc);
                if (to.equals(name)) {
                    kept.putIfAbsent(mapped, name + desc);
                    return null;
                }
                String key = name + desc;
                calls.put(key, null);
                return new MethodVisitor(Opcodes.ASM9) {
                    int others;

                    @Override
                    public void visitMethodInsn(int opcode, String owner, String called, String d, boolean itf) {
                        if (others == 0 && owner.equals(self) && d.equals(desc) && calls.get(key) == null) {
                            calls.put(key, new String[] { called, mapped });
                        } else {
                            others++;
                            calls.put(key, new String[] { "", "" });
                        }
                    }

                    @Override
                    public void visitFieldInsn(int opcode, String owner, String field, String d) {
                        others++;
                        calls.put(key, new String[] { "", "" });
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        Set<String> out = new HashSet<>();
        calls.forEach((method, call) -> {
            if (call != null && !call[0].isEmpty() && (call[0] + method.substring(method.indexOf('('))).equals(kept.get(call[1]))) {
                out.add(method);
            }
        });
        return out;
    }

    /**
     * A mixin's annotation strings in Mojang names, before the class itself is renamed: each string the refmap lists is
     * replaced by the member it resolves to, and intermediary names written by hand are renamed in place. An @Accessor or
     * @Invoker gets the target's bare name, inferred from the method's name as Mixin does when the annotation has none.
     */
    final class Strings extends ClassVisitor {
        final Map<String, String> refs;
        final Counts n;

        Strings(ClassVisitor next, Map<String, String> refs, Counts n) {
            super(Opcodes.ASM9, next);
            this.refs = refs;
            this.n = n;
        }

        @Override
        public AnnotationVisitor visitAnnotation(String desc, boolean visible) {
            return new Values(super.visitAnnotation(desc, visible), false, null);
        }

        @Override
        public FieldVisitor visitField(int access, String name, String desc, String signature, Object value) {
            FieldVisitor fv = super.visitField(access, name, desc, signature, value);
            return fv == null ? null : new FieldVisitor(Opcodes.ASM9, fv) {
                @Override
                public AnnotationVisitor visitAnnotation(String d, boolean visible) {
                    return new Values(super.visitAnnotation(d, visible), false, null);
                }
            };
        }

        @Override
        public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
            MethodVisitor mv = super.visitMethod(access, name, desc, signature, exceptions);
            return mv == null ? null : new MethodVisitor(Opcodes.ASM9, mv) {
                @Override
                public AnnotationVisitor visitAnnotation(String d, boolean visible) {
                    boolean bare = d.equals(ACCESSOR) || d.equals(INVOKER);
                    return new Values(super.visitAnnotation(d, visible), bare, bare ? inferred(d, name) : null);
                }
            };
        }

        /** Rewrites string values; bare: only the member's name is kept; infer: the name to give when no value is written. */
        final class Values extends AnnotationVisitor {
            final boolean bare;
            final String infer;
            boolean valued;

            Values(AnnotationVisitor av, boolean bare, String infer) {
                super(Opcodes.ASM9, av);
                this.bare = bare;
                this.infer = infer;
            }

            @Override
            public void visit(String name, Object value) {
                valued |= "value".equals(name);
                super.visit(name, value instanceof String s ? string(s, bare) : value);
            }

            @Override
            public AnnotationVisitor visitArray(String name) {
                return new Values(super.visitArray(name), bare, null);
            }

            @Override
            public AnnotationVisitor visitAnnotation(String name, String desc) {
                return new Values(super.visitAnnotation(name, desc), false, null);
            }

            @Override
            public void visitEnd() {
                if (!valued && infer != null && refs.containsKey(infer)) {
                    super.visit("value", string(infer, true));
                }
                super.visitEnd();
            }
        }

        String string(String s, boolean bare) {
            if (REGEX.matcher(s.trim()).matches()) {
                // A selector written as a pattern ("/^(connectToServer|method_10753)$/") is kept as written: no name in it
                // can be told from text, and handed back it must still match the names the game runs.
                return s;
            }
            String resolved = refs.get(s);
            String out = rename(resolved != null ? resolved : s);
            if (bare && resolved != null) {
                // "Lowner;name(desc)" or "name:desc" -> name
                out = out.replaceFirst("^L[^;]+;", "").replaceFirst("[(:].*$", "");
            }
            if (!out.equals(s)) {
                n.strings++;
            }
            return out;
        }
    }

    /** The target name Mixin infers for an accessor (getFoo, setFoo, isFoo) or invoker (callFoo, invokeFoo) with no value. */
    static String inferred(String annotation, String method) {
        List<String> prefixes = annotation.equals(ACCESSOR) ? List.of("get", "set", "is") : List.of("call", "invoke", "new", "create");
        for (String p : prefixes) {
            if (method.startsWith(p) && method.length() > p.length() && Character.isUpperCase(method.charAt(p.length()))) {
                String rest = method.substring(p.length());
                return rest.equals(rest.toUpperCase(Locale.ROOT)) ? rest : Character.toLowerCase(rest.charAt(0)) + rest.substring(1);
            }
        }
        return method;
    }

    String rename(String s) {
        return names.rename(s);
    }

    /**
     * The other way: a jar in Mojang's names handed back in the names Fabric runs before 26.1, one release's intermediary.
     * A reference names its member through a class (the owner) that may only inherit it, and intermediary names a member
     * where it is declared, so each one is looked up through the release's hierarchy. A mod's own method that overrides a
     * game method takes the game method's name, and so does every mod class above it that declares it; a mixin's members
     * that are its targets' (shadows, overwrites) take theirs. Mixin annotation strings are written out in full in
     * intermediary, accessors get an explicit target, refmaps are emptied (the strings no longer need them), the access
     * widener is written for the "intermediary" namespace, the access transformer the port reads is dropped (Fabric never
     * reads one), and nested jars are handed back the same way.
     */
    static final class Back {
        final Map<String, String> classes = new HashMap<>(); // Mojang -> intermediary
        final Map<String, String> methods = new HashMap<>(); // Mojang owner.name+desc (declaring class) -> intermediary name
        final Map<String, String> fields = new HashMap<>(); // Mojang owner.name -> intermediary name
        final GameDiff.Snap game; // the release in Mojang's names

        Back(String version, GameDiff.Snap game) throws Exception {
            this.game = game;
            VersionMap.Table t = VersionMap.Table.mojmap(version);
            t.classes.forEach((inter, named) -> classes.put(named, inter));
            for (boolean method : new boolean[] { true, false }) {
                for (var e : (method ? t.methods : t.fields).entrySet()) {
                    VersionMap.Member m = e.getValue();
                    String name = e.getKey().substring(e.getKey().indexOf('.') + 1);
                    if (!name.startsWith("method_") && !name.startsWith("field_") && name.endsWith(m.interDesc())) {
                        name = name.substring(0, name.length() - m.interDesc().length());
                    }
                    if (method) {
                        methods.put(m.owner() + "." + m.name() + m.desc(), name);
                    } else {
                        fields.put(m.owner() + "." + m.name(), name);
                    }
                }
            }
        }

        volatile Map<String, List<String>> byName; // Mojang owner.name -> descriptors the release's names give it

        /** The descriptors the release's own names give a method of owner by that name (Mojang names). */
        List<String> declared(String owner, String name) {
            Map<String, List<String>> ready = byName;
            if (ready == null) {
                synchronized (this) {
                    ready = byName;
                    if (ready == null) {
                        Map<String, List<String>> built = new HashMap<>();
                        for (String key : methods.keySet()) {
                            int paren = key.indexOf('(');
                            built.computeIfAbsent(key.substring(0, paren), x -> new ArrayList<>()).add(key.substring(paren));
                        }
                        byName = ready = built;
                    }
                }
            }
            return ready.getOrDefault(owner + "." + name, List.of());
        }

        Back(Map<String, String> classes, Map<String, String> methods, Map<String, String> fields, GameDiff.Snap game) {
            this.classes.putAll(classes);
            this.methods.putAll(methods);
            this.fields.putAll(fields);
            this.game = game;
        }

        String cls(String mojang) {
            return classes.getOrDefault(mojang, mojang);
        }

        String desc(String mojang) {
            return mojang == null ? null : VersionMap.Tiny.remapDesc(mojang, classes);
        }

        /** A game member's intermediary name, found where the release declares it (owner or a supertype); null when none. */
        String game(char kind, String owner, String name, String desc) {
            Deque<String> queue = new ArrayDeque<>(List.of(owner));
            Set<String> seen = new HashSet<>();
            while (!queue.isEmpty()) {
                String c = queue.poll();
                if (!seen.add(c)) {
                    continue;
                }
                String hit = kind == 'f' ? fields.get(c + "." + name) : methods.get(c + "." + name + desc);
                if (hit != null) {
                    return hit;
                }
                GameDiff.Cls k = game.classes.get(c);
                if (k != null) {
                    if (k.sup != null) {
                        queue.add(k.sup);
                    }
                    queue.addAll(k.ifaces);
                } else if (GameDiff.anonymous(c)) {
                    queue.addAll(anonymousSupers(c));
                }
            }
            return null;
        }

        /**
         * What a game's anonymous class (SimpleReloadInstance$1) extends and implements, which the snapshot leaves out: read
         * from the release's own class file, so a mixin into one finds the intermediary name of a method it inherits
         * (PreparationBarrier.wait). Empty when the release's jar cannot be read.
         */
        List<String> anonymousSupers(String owner) {
            try {
                GameCode code = GameCode.of(game.version);
                GameDiff.RawCls raw = code.raw(code.toJar.getOrDefault(owner, owner));
                if (raw == null) {
                    return List.of();
                }
                List<String> out = new ArrayList<>();
                if (raw.sup != null) {
                    out.add(code.names.cls(raw.sup));
                }
                raw.ifaces.forEach(i -> out.add(code.names.cls(i)));
                return out;
            } catch (Exception unreadable) {
                return List.of();
            }
        }

        /** One mod class as the hand-back needs it. */
        static final class Own {
            String sup;
            List<String> ifaces = List.of();
            final Set<String> methods = new HashSet<>(); // name + desc
            final List<String> declaredMethods = new ArrayList<>(); // name + desc in visit order (preserves duplicates)
            boolean hasRawDuplicate;
            final Set<String> fields = new HashSet<>();
            final Set<String> accessors = new HashSet<>(); // @Accessor/@Invoker methods: their own names stay
            final Set<String> closed = new HashSet<>(); // private or static methods, which override nothing
            final List<String> targets = new ArrayList<>(); // a mixin's target classes
        }

        record ParsedOwn(String name, Own own) {}

        /** A jar's classes and what each mod method or field is renamed to. */
        final class Jar {
            final Map<String, Own> own = new HashMap<>();
            final Map<String, String> renamed = new HashMap<>(); // class.name+desc or class.name -> intermediary
            final Set<String> renamedOwners = new HashSet<>(); // classes with at least one entry in renamed

            final java.util.function.Supplier<Map<String, Set<String>>> originalsSupplier;
            volatile Map<String, Set<String>> originals; // class -> its method names in the jar as it came, in intermediary
            final Map<String, String> restored = new HashMap<>(); // unreadable class.name+desc -> the intermediary name an override of it took

            Map<String, Set<String>> originals() {
                Map<String, Set<String>> o = originals;
                if (o == null) {
                    synchronized (this) {
                        o = originals;
                        if (o == null) {
                            o = originalsSupplier.get();
                            originals = o;
                        }
                    }
                }
                return o;
            }

            Jar(Collection<byte[]> classFiles) {
                this(classFiles, () -> Map.of(), null, null);
            }

            Jar(Collection<byte[]> classFiles, Map<String, Set<String>> originals) {
                this(classFiles, () -> originals, null, null);
            }

            Jar(Collection<byte[]> classFiles, java.util.function.Supplier<Map<String, Set<String>>> originalsSupplier) {
                this(classFiles, originalsSupplier, null, null);
            }

            Jar(Collection<byte[]> classFiles, java.util.function.Supplier<Map<String, Set<String>>> originalsSupplier,
                java.util.concurrent.ForkJoinPool pool, ParsedOwn[] parsedOut) {
                this.originalsSupplier = originalsSupplier;
                List<byte[]> list = classFiles instanceof List<byte[]> l ? l : new ArrayList<>(classFiles);
                int n = list.size();
                ParsedOwn[] parsed = parsedOut != null && parsedOut.length == n ? parsedOut : new ParsedOwn[n];
                if (pool != null && n >= 256) {
                    JarEntries.runChunks(pool, n, 64, (lo, hi) -> {
                        for (int i = lo; i < hi; i++) {
                            parsed[i] = parseOwn(list.get(i));
                        }
                    });
                } else {
                    for (int i = 0; i < n; i++) {
                        parsed[i] = parseOwn(list.get(i));
                    }
                }
                for (int i = 0; i < n; i++) {
                    ParsedOwn p = parsed[i];
                    if (p != null) {
                        own.putIfAbsent(p.name(), p.own());
                    }
                }
                // Precompute which mod classes transitively reach any game class (or anonymous game class) so non-game classes skip inherited().
                Set<String> reachesGame = new HashSet<>();
                Map<String, List<String>> modSub = new HashMap<>();
                Deque<String> rq = new ArrayDeque<>();
                for (var e : own.entrySet()) {
                    String cname = e.getKey();
                    Own o = e.getValue();
                    boolean direct = false;
                    if (o.sup != null) {
                        if (own.containsKey(o.sup)) {
                            modSub.computeIfAbsent(o.sup, k -> new ArrayList<>()).add(cname);
                        } else if (isGameCandidate(o.sup)) {
                            direct = true;
                        }
                    }
                    for (String iface : o.ifaces) {
                        if (own.containsKey(iface)) {
                            modSub.computeIfAbsent(iface, k -> new ArrayList<>()).add(cname);
                        } else if (isGameCandidate(iface)) {
                            direct = true;
                        }
                    }
                    for (String t : o.targets) {
                        if (own.containsKey(t)) {
                            modSub.computeIfAbsent(t, k -> new ArrayList<>()).add(cname);
                        } else if (isGameCandidate(t)) {
                            direct = true;
                        }
                    }
                    if (direct && reachesGame.add(cname)) {
                        rq.add(cname);
                    }
                }
                while (!rq.isEmpty()) {
                    String cur = rq.poll();
                    for (String ch : modSub.getOrDefault(cur, List.of())) {
                        if (reachesGame.add(ch)) {
                            rq.add(ch);
                        }
                    }
                }
                Map<String, Set<String>> mojangMap = byMojang();
                // A mixin's members named as its targets' are theirs; a mod method overriding a game method takes its name.
                List<Map.Entry<String, Own>> entries = new ArrayList<>(own.entrySet());
                int m = entries.size();
                if (pool != null && m >= 256) {
                    int chunkSize = 64;
                    int chunks = (m + chunkSize - 1) / chunkSize;
                    @SuppressWarnings("unchecked") List<String[]>[] fieldHits = new List[chunks];
                    @SuppressWarnings("unchecked") List<String[]>[] methodHits = new List[chunks];
                    @SuppressWarnings("unchecked") List<String[]>[] restoredHits = new List[chunks];
                    @SuppressWarnings("unchecked") List<String[]>[] needOriginals = new List[chunks];
                    JarEntries.runChunks(pool, chunks, 1, (lo, hi) -> {
                        for (int c = lo; c < hi; c++) {
                            int start = c * chunkSize;
                            int end = Math.min(m, start + chunkSize);
                            List<String[]> fh = new ArrayList<>();
                            List<String[]> mh = new ArrayList<>();
                            List<String[]> rh = new ArrayList<>();
                            List<String[]> no = new ArrayList<>();
                            resolveOwnRange(entries, start, end, reachesGame, mojangMap, fh, mh, rh, no);
                            fieldHits[c] = fh;
                            methodHits[c] = mh;
                            restoredHits[c] = rh;
                            needOriginals[c] = no;
                        }
                    });
                    boolean anyOrig = false;
                    for (int c = 0; c < chunks; c++) {
                        if (!needOriginals[c].isEmpty()) {
                            anyOrig = true;
                            break;
                        }
                    }
                    if (anyOrig) {
                        Map<String, Set<String>> orig = originals();
                        if (!orig.isEmpty()) {
                            for (int c = 0; c < chunks; c++) {
                                for (String[] cand : needOriginals[c]) {
                                    String hit = originalLookupFrom(cand[0], cand[2], mojangMap, orig);
                                    if (hit != null) {
                                        for (String uc : unreadable(cand[0])) {
                                            restoredHits[c].add(new String[] { uc + "." + cand[2], hit });
                                        }
                                        methodHits[c].add(new String[] { cand[0], cand[1], cand[3].isEmpty() ? hit : "shadow$" + hit });
                                    }
                                }
                            }
                        }
                    }
                    for (int c = 0; c < chunks; c++) {
                        applyOwnHits(fieldHits[c], methodHits[c], restoredHits[c]);
                    }
                } else {
                    List<String[]> fh = new ArrayList<>();
                    List<String[]> mh = new ArrayList<>();
                    List<String[]> rh = new ArrayList<>();
                    resolveOwnRange(entries, 0, m, reachesGame, mojangMap, fh, mh, rh, null);
                    applyOwnHits(fh, mh, rh);
                }
            }

            private void resolveOwnRange(List<Map.Entry<String, Own>> entries, int start, int end,
                                         Set<String> reachesGame, Map<String, Set<String>> mojangMap,
                                         List<String[]> fh, List<String[]> mh, List<String[]> rh, List<String[]> deferOriginals) {
                for (int i = start; i < end; i++) {
                    var e = entries.get(i);
                    String cls = e.getKey();
                    Own o = e.getValue();
                    if (!o.targets.isEmpty()) {
                        for (String f : o.fields) {
                            String hit = null;
                            for (String t : o.targets) {
                                hit = game('f', t, f, null);
                                if (hit != null) {
                                    break;
                                }
                            }
                            if (hit != null) {
                                fh.add(new String[] { cls, f, hit });
                            }
                        }
                    }
                    boolean rg = reachesGame.contains(cls);
                    for (String meth : o.methods) {
                        if (o.accessors.contains(meth) || meth.startsWith("<")) {
                            continue;
                        }
                        int paren = meth.indexOf('(');
                        String name = meth.substring(0, paren);
                        String desc = meth.substring(paren);
                        boolean shadow = name.startsWith("shadow$");
                        String bare = shadow ? name.substring(7) : name;
                        String hit = null;
                        if (!o.targets.isEmpty()) {
                            for (String t : o.targets) {
                                hit = game('m', t, bare, desc);
                                if (hit != null) {
                                    break;
                                }
                            }
                        }
                        if (hit == null && rg) {
                            hit = inherited(cls, bare, desc);
                        }
                        if (hit == null) {
                            String bareDesc = shadow ? bare + desc : meth;
                            if (deferOriginals != null) {
                                if (mojangMap.containsKey(bareDesc)) {
                                    deferOriginals.add(new String[] { cls, meth, bareDesc, shadow ? "1" : "" });
                                }
                                continue;
                            }
                            hit = originalLookup(cls, bareDesc, mojangMap);
                            if (hit != null) {
                                for (String uc : unreadable(cls)) {
                                    rh.add(new String[] { uc + "." + bareDesc, hit });
                                }
                            }
                        }
                        if (hit != null) {
                            mh.add(new String[] { cls, meth, shadow ? "shadow$" + hit : hit });
                        }
                    }
                }
            }

            private void applyOwnHits(List<String[]> fh, List<String[]> mh, List<String[]> rh) {
                for (String[] h : fh) {
                    renamed.put(h[0] + "." + h[1], h[2]);
                    renamedOwners.add(h[0]);
                }
                for (String[] h : rh) {
                    restored.putIfAbsent(h[0], h[1]);
                }
                for (String[] h : mh) {
                    above(h[0], h[1], h[2], new HashSet<>());
                }
            }

            private boolean isGameCandidate(String s) {
                return game.classes.containsKey(s) || classes.containsKey(s) || GameDiff.anonymous(s);
            }

            private static ParsedOwn parseOwn(byte[] bytes) {
                ClassReader r = new ClassReader(bytes);
                String name = r.getClassName();
                Own o = new Own();
                o.sup = r.getSuperName();
                o.ifaces = List.of(r.getInterfaces());
                r.accept(new ClassVisitor(Opcodes.ASM9) {
                    @Override
                    public AnnotationVisitor visitAnnotation(String desc, boolean visible) {
                        if (!desc.equals("Lorg/spongepowered/asm/mixin/Mixin;")) {
                            return null;
                        }
                        return new AnnotationVisitor(Opcodes.ASM9) {
                            @Override
                            public AnnotationVisitor visitArray(String name) {
                                return new AnnotationVisitor(Opcodes.ASM9) {
                                    @Override
                                    public void visit(String n, Object v) {
                                        if (v instanceof Type t) {
                                            o.targets.add(t.getInternalName());
                                        } else if (v instanceof String s) {
                                            o.targets.add(s.replace('.', '/'));
                                        }
                                    }
                                };
                            }
                        };
                    }

                    @Override
                    public FieldVisitor visitField(int access, String fname, String desc, String signature, Object value) {
                        o.fields.add(fname);
                        return null;
                    }

                    @Override
                    public MethodVisitor visitMethod(int access, String mname, String desc, String signature, String[] exceptions) {
                        String key = mname + desc;
                        o.declaredMethods.add(key);
                        if (!o.methods.add(key)) {
                            o.hasRawDuplicate = true;
                        }
                        if ((access & (Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC)) != 0) {
                            o.closed.add(key);
                        }
                        return new MethodVisitor(Opcodes.ASM9) {
                            @Override
                            public AnnotationVisitor visitAnnotation(String d, boolean visible) {
                                if (d.equals(ACCESSOR) || d.equals(INVOKER)) {
                                    o.accessors.add(key);
                                }
                                return null;
                            }
                        };
                    }
                }, ClassReader.SKIP_CODE);
                return new ParsedOwn(name, o);
            }

            private String originalLookup(String cls, String nameDesc, Map<String, Set<String>> mojangMap) {
                Set<String> ids = mojangMap.get(nameDesc);
                if (ids == null) {
                    return null;
                }
                return originalLookupFrom(cls, nameDesc, mojangMap, originals());
            }

            private static String originalLookupFrom(String cls, String nameDesc, Map<String, Set<String>> mojangMap, Map<String, Set<String>> orig) {
                Set<String> ids = mojangMap.get(nameDesc);
                if (ids == null) {
                    return null;
                }
                Set<String> had = orig.get(cls);
                if (had == null) {
                    return null;
                }
                String match = null;
                for (String id : ids) {
                    if (had.contains(id)) {
                        if (match != null) {
                            return null;
                        }
                        match = id;
                    }
                }
                return match;
            }

            /**
             * The intermediary name the class itself gave a method in the jar as it came, where its supertypes cannot be
             * followed to the game (another mod's class between): of the game's methods named so in Mojang's names, the
             * one id the class already used. Intermediary ids hold across releases. Null when that is not one.
             */
            String original(String cls, String name, String desc) {
                Set<String> ids = byMojang().get(name + desc);
                if (ids == null) {
                    return null;
                }
                Set<String> had = originals().get(cls);
                if (had == null) {
                    return null;
                }
                List<String> both = ids.stream().filter(had::contains).toList();
                if (both.size() != 1) {
                    return null;
                }
                // The method of that name in the class it could not read is the one overridden: a call to it (super) takes the name too.
                for (String c : unreadable(cls)) {
                    restored.putIfAbsent(c + "." + name + desc, both.get(0));
                }
                return both.get(0);
            }

            /** The supertypes of a mod class that are neither the jar's nor the game's (another mod's classes). */
            List<String> unreadable(String cls) {
                List<String> out = new ArrayList<>();
                Deque<String> queue = new ArrayDeque<>(List.of(cls));
                Set<String> seen = new HashSet<>();
                while (!queue.isEmpty()) {
                    String c = queue.poll();
                    if (!seen.add(c)) {
                        continue;
                    }
                    Own o = own.get(c);
                    if (o == null) {
                        if (!game.classes.containsKey(c)) {
                            out.add(c);
                        }
                        continue;
                    }
                    if (o.sup != null) {
                        queue.add(o.sup);
                    }
                    queue.addAll(o.ifaces);
                }
                return out;
            }

            /** The intermediary name of a game method a mod class inherits through its own supertypes, or null. */
            String inherited(String cls, String name, String desc) {
                Deque<String> queue = new ArrayDeque<>();
                Own o = own.get(cls);
                if (o.sup != null) {
                    queue.add(o.sup);
                }
                queue.addAll(o.ifaces);
                Set<String> seen = new HashSet<>();
                while (!queue.isEmpty()) {
                    String c = queue.poll();
                    if (!seen.add(c)) {
                        continue;
                    }
                    Own up = own.get(c);
                    if (up == null) {
                        String hit = game('m', c, name, desc);
                        if (hit != null) {
                            return hit;
                        }
                        continue;
                    }
                    if (up.sup != null) {
                        queue.add(up.sup);
                    }
                    queue.addAll(up.ifaces);
                    queue.addAll(up.targets);
                }
                return null;
            }

            /** Every mod class above cls that declares the method takes the same name, so the override family stays one. */
            void above(String cls, String method, String to, Set<String> seen) {
                Own o = own.get(cls);
                if (o == null || !seen.add(cls)) {
                    return;
                }
                if (o.methods.contains(method)) {
                    renamed.putIfAbsent(cls + "." + method, to);
                    renamedOwners.add(cls);
                }
                if (o.sup != null) {
                    above(o.sup, method, to, seen);
                }
                for (String i : o.ifaces) {
                    above(i, method, to, seen);
                }
            }

            /** A member reached through owner: a mod class's own renaming, or the game's, looked up through the supertypes. */
            String member(char kind, String owner, String name, String desc) {
                Deque<String> queue = new ArrayDeque<>(List.of(owner));
                Set<String> seen = new HashSet<>();
                while (!queue.isEmpty()) {
                    String c = queue.poll();
                    if (!seen.add(c)) {
                        continue;
                    }
                    Own o = own.get(c);
                    if (o == null) {
                        String hit = game(kind, c, name, desc);
                        if (hit == null && kind == 'm') {
                            hit = restored.get(c + "." + name + desc);
                        }
                        if (hit != null) {
                            return hit;
                        }
                        continue;
                    }
                    String key = c + "." + name + (kind == 'f' ? "" : desc);
                    if (kind == 'f' ? o.fields.contains(name) : o.methods.contains(name + desc)) {
                        return renamed.getOrDefault(key, name);
                    }
                    if (o.sup != null) {
                        queue.add(o.sup);
                    }
                    queue.addAll(o.ifaces);
                }
                String called = kind == 'm' && own.containsKey(owner) ? original(owner, name, desc) : null;
                return called != null ? called : name;
            }
        }

        /** One jar, nested jars included, in the names Fabric runs. */
        byte[] jar(byte[] bytes) throws IOException {
            return jar(bytes, Map.of());
        }

        byte[] jar(byte[] bytes, Map<String, Set<String>> originals) throws IOException {
            return jar(bytes, new Jar(classesIn(bytes, game.version), originals));
        }

        volatile Set<String> gameNames; // name + desc (Mojang) of every game method whose intermediary name is another
        volatile Map<String, Set<String>> byMojang; // name + desc (Mojang) -> the intermediary names game methods so named have
        volatile JarEntries.ByteNameSet interestingOrigNames; // every method name originals() lookups (gaps + originalLookup) can ever query

        JarEntries.ByteNameSet interestingOrigNames() {
            JarEntries.ByteNameSet ready = interestingOrigNames;
            if (ready == null) {
                Set<String> names = new HashSet<>(methods.size());
                names.addAll(methods.values());
                for (String nd : gameNames()) {
                    int paren = nd.indexOf('(');
                    if (paren > 0) {
                        names.add(nd.substring(0, paren));
                    }
                }
                ready = new JarEntries.ByteNameSet(names);
                interestingOrigNames = ready;
            }
            return ready;
        }

        Map<String, Set<String>> byMojang() {
            Map<String, Set<String>> map = byMojang;
            if (map == null) {
                Map<String, Set<String>> built = new HashMap<>();
                methods.forEach((key, inter) -> built.computeIfAbsent(key.substring(key.lastIndexOf('.', key.indexOf('(')) + 1), k -> new HashSet<>()).add(inter));
                byMojang = built;
                map = built;
            }
            return map;
        }

        Set<String> gameNames() {
            Set<String> set = gameNames;
            if (set == null) {
                Set<String> built = new HashSet<>();
                methods.forEach((key, inter) -> {
                    String nameDesc = key.substring(key.lastIndexOf('.', key.indexOf('(')) + 1);
                    if (!nameDesc.startsWith(inter + "(")) {
                        built.add(nameDesc);
                    }
                });
                gameNames = built;
                set = built;
            }
            return set;
        }

        /**
         * Each class's method names in a jar (its nested jars' included), as it came: in intermediary for a Fabric jar. The
         * names the jar's code calls on a class count as that class's too: a call to a game method a mod class inherits
         * through another mod's class (Waystones' WarpPlateBlockEntity.getBlockState(), through Balm's BalmBlockEntity)
         * goes back to the id the jar called it by.
         */
        static Map<String, Set<String>> methodNames(byte[] jar) throws IOException {
            return methodNames(jar, null);
        }

        static Map<String, Set<String>> methodNames(byte[] jar, JarEntries.ByteNameSet filter) throws IOException {
            return methodNamesFromClasses(classesIn(jar), filter);
        }

        /** Reads only .class and nested .jar entries via ZipFile central directory, skipping all passive assets. */
        static Map<String, Set<String>> methodNames(Path jarFile) throws IOException {
            return methodNames(jarFile, null);
        }

        static Map<String, Set<String>> methodNames(Path jarFile, JarEntries.ByteNameSet filter) throws IOException {
            List<byte[]> classes = new ArrayList<>();
            Map<String, byte[]> jars = new LinkedHashMap<>();
            try (ZipFile zf = new ZipFile(jarFile.toFile())) {
                Enumeration<? extends ZipEntry> en = zf.entries();
                while (en.hasMoreElements()) {
                    ZipEntry e = en.nextElement();
                    if (e.isDirectory()) {
                        continue;
                    }
                    String n = e.getName();
                    if (n.endsWith(".class") && !n.startsWith("META-INF/versions/")) {
                        classes.add(JarEntries.readSizedEntry(zf, e));
                    } else if (n.endsWith(".jar") || n.equals("fabric.mod.json") || n.equals("META-INF/jarjar/metadata.json")) {
                        jars.put(n, JarEntries.readSizedEntry(zf, e));
                    }
                }
            }
            for (String n : new TreeSet<>(JarEntries.nested(jars))) {
                classes.addAll(classesIn(jars.get(n), null));
            }
            return methodNamesFromClasses(classes, filter);
        }

        static Map<String, Set<String>> methodNames(Map<String, byte[]> entries) throws IOException {
            return methodNames(entries, null);
        }

        static Map<String, Set<String>> methodNames(Map<String, byte[]> entries, JarEntries.ByteNameSet filter) throws IOException {
            return methodNamesFromClasses(classesIn(entries, null), filter);
        }

        private static void scanMethodNames(byte[] b, Map<String, Set<String>> out, java.util.function.Supplier<Set<String>> makeSet, JarEntries.ByteNameSet filter) {
            if (!scanMethodNamesFast(b, out, makeSet, filter)) {
                scanMethodNamesAsm(b, out, makeSet);
            }
        }

        private static boolean isNonModOwner(byte[] b, int off, int len) {
            if (len < 5) {
                return false;
            }
            byte c0 = b[off];
            if (c0 == 'j') {
                return (b[off + 1] == 'a' && b[off + 2] == 'v' && b[off + 3] == 'a' && (b[off + 4] == '/' || (len >= 6 && b[off + 4] == 'x' && b[off + 5] == '/')))
                    || (b[off + 1] == 'd' && b[off + 2] == 'k' && b[off + 3] == '/');
            }
            if (c0 == 'k') {
                return len >= 7 && b[off + 1] == 'o' && b[off + 2] == 't' && b[off + 3] == 'l' && b[off + 4] == 'i' && b[off + 5] == 'n'
                    && (b[off + 6] == '/' || (len >= 8 && b[off + 6] == 'x' && b[off + 7] == '/'));
            }
            if (c0 == 'n') {
                return len >= 14 && b[off + 1] == 'e' && b[off + 2] == 't' && b[off + 3] == '/' && b[off + 4] == 'm' && b[off + 5] == 'i' && b[off + 6] == 'n'
                    && b[off + 7] == 'e' && b[off + 8] == 'c' && b[off + 9] == 'r' && b[off + 10] == 'a' && b[off + 11] == 'f' && b[off + 12] == 't' && b[off + 13] == '/';
            }
            return c0 == '[';
        }

        /** Direct constant-pool + method-table scan: avoids ASM bytecode decoding while recording all declared & referenced method names. */
        private static boolean scanMethodNamesFast(byte[] b, Map<String, Set<String>> out, java.util.function.Supplier<Set<String>> makeSet, JarEntries.ByteNameSet filter) {
            if (b == null || b.length < 16 || b[0] != (byte) 0xCA || b[1] != (byte) 0xFE || b[2] != (byte) 0xBA || b[3] != (byte) 0xBE) {
                return false;
            }
            int end = b.length;
            int cpCount = ((b[8] & 0xFF) << 8) | (b[9] & 0xFF);
            int[] utfOff = new int[cpCount];
            int[] utfLen = new int[cpCount];
            int[] clsUtf = new int[cpCount];
            int[] natUtf = new int[cpCount];
            int[] mrefCls = null;
            int[] mrefNat = null;
            int mrefCount = 0;
            int pos = 10;
            for (int i = 1; i < cpCount; i++) {
                if (pos >= end) {
                    return false;
                }
                int tag = b[pos++] & 0xFF;
                switch (tag) {
                    case 1 -> { // Utf8
                        if (pos + 2 > end) {
                            return false;
                        }
                        int len = ((b[pos] & 0xFF) << 8) | (b[pos + 1] & 0xFF);
                        pos += 2;
                        if (pos + len > end) {
                            return false;
                        }
                        utfOff[i] = pos;
                        utfLen[i] = len;
                        pos += len;
                    }
                    case 7 -> { // Class
                        if (pos + 2 > end) {
                            return false;
                        }
                        clsUtf[i] = ((b[pos] & 0xFF) << 8) | (b[pos + 1] & 0xFF);
                        pos += 2;
                    }
                    case 10, 11 -> { // Methodref, InterfaceMethodref
                        if (pos + 4 > end) {
                            return false;
                        }
                        int cIdx = ((b[pos] & 0xFF) << 8) | (b[pos + 1] & 0xFF);
                        int nIdx = ((b[pos + 2] & 0xFF) << 8) | (b[pos + 3] & 0xFF);
                        pos += 4;
                        if (mrefCls == null) {
                            int cap = Math.min(cpCount, 64);
                            mrefCls = new int[cap];
                            mrefNat = new int[cap];
                        } else if (mrefCount == mrefCls.length) {
                            mrefCls = Arrays.copyOf(mrefCls, mrefCls.length * 2);
                            mrefNat = Arrays.copyOf(mrefNat, mrefNat.length * 2);
                        }
                        mrefCls[mrefCount] = cIdx;
                        mrefNat[mrefCount] = nIdx;
                        mrefCount++;
                    }
                    case 12 -> { // NameAndType
                        if (pos + 4 > end) {
                            return false;
                        }
                        natUtf[i] = ((b[pos] & 0xFF) << 8) | (b[pos + 1] & 0xFF);
                        pos += 4;
                    }
                    case 3, 4, 9, 17, 18 -> pos += 4;
                    case 5, 6 -> {
                        pos += 8;
                        i++;
                    }
                    case 8, 16, 19, 20 -> pos += 2;
                    case 15 -> pos += 3;
                    default -> {
                        return false;
                    }
                }
            }
            if (pos + 8 > end) {
                return false;
            }
            int thisCls = ((b[pos + 2] & 0xFF) << 8) | (b[pos + 3] & 0xFF);
            int ifaceCount = ((b[pos + 6] & 0xFF) << 8) | (b[pos + 7] & 0xFF);
            pos += 8 + ifaceCount * 2;
            if (pos + 2 > end || thisCls <= 0 || thisCls >= cpCount) {
                return false;
            }
            int thisUtf = clsUtf[thisCls];
            if (thisUtf <= 0 || thisUtf >= cpCount || utfOff[thisUtf] == 0) {
                return false;
            }
            String[] utfCache = new String[cpCount];
            Set<String> selfNames = null;
            if (filter == null) {
                selfNames = out.computeIfAbsent(JarEntries.cachedUtf(b, utfOff, utfLen, utfCache, thisUtf), k -> makeSet.get());
            }
            // Skip fields table.
            int fieldsCount = ((b[pos] & 0xFF) << 8) | (b[pos + 1] & 0xFF);
            pos += 2;
            for (int f = 0; f < fieldsCount; f++) {
                if (pos + 8 > end) {
                    return false;
                }
                int attrs = ((b[pos + 6] & 0xFF) << 8) | (b[pos + 7] & 0xFF);
                pos = skipAttributes(b, pos + 8, end, attrs);
                if (pos < 0) {
                    return false;
                }
            }
            if (pos + 2 > end) {
                return false;
            }
            // Read declared method names and skip their attributes (including Code).
            int methodsCount = ((b[pos] & 0xFF) << 8) | (b[pos + 1] & 0xFF);
            pos += 2;
            for (int m = 0; m < methodsCount; m++) {
                if (pos + 8 > end) {
                    return false;
                }
                int nameIdx = ((b[pos + 2] & 0xFF) << 8) | (b[pos + 3] & 0xFF);
                if (nameIdx > 0 && nameIdx < cpCount && utfOff[nameIdx] != 0) {
                    if (filter == null || filter.contains(b, utfOff[nameIdx], utfLen[nameIdx])) {
                        if (selfNames == null) {
                            selfNames = out.computeIfAbsent(JarEntries.cachedUtf(b, utfOff, utfLen, utfCache, thisUtf), k -> makeSet.get());
                        }
                        selfNames.add(JarEntries.cachedUtf(b, utfOff, utfLen, utfCache, nameIdx));
                    }
                }
                int attrs = ((b[pos + 6] & 0xFF) << 8) | (b[pos + 7] & 0xFF);
                pos = skipAttributes(b, pos + 8, end, attrs);
                if (pos < 0) {
                    return false;
                }
            }
            for (int k = 0; k < mrefCount; k++) {
                int cIdx = mrefCls[k];
                int nIdx = mrefNat[k];
                if (cIdx <= 0 || cIdx >= cpCount || nIdx <= 0 || nIdx >= cpCount) {
                    continue;
                }
                int oUtf = clsUtf[cIdx];
                int mUtf = natUtf[nIdx];
                if (oUtf > 0 && oUtf < cpCount && utfOff[oUtf] != 0 && mUtf > 0 && mUtf < cpCount && utfOff[mUtf] != 0) {
                    if (filter != null && (isNonModOwner(b, utfOff[oUtf], utfLen[oUtf]) || !filter.contains(b, utfOff[mUtf], utfLen[mUtf]))) {
                        continue;
                    }
                    String owner = JarEntries.cachedUtf(b, utfOff, utfLen, utfCache, oUtf);
                    String called = JarEntries.cachedUtf(b, utfOff, utfLen, utfCache, mUtf);
                    out.computeIfAbsent(owner, x -> makeSet.get()).add(called);
                }
            }
            return true;
        }

        private static int skipAttributes(byte[] b, int pos, int end, int attrs) {
            for (int a = 0; a < attrs; a++) {
                if (pos + 6 > end) {
                    return -1;
                }
                int aLen = ((b[pos + 2] & 0xFF) << 24) | ((b[pos + 3] & 0xFF) << 16) | ((b[pos + 4] & 0xFF) << 8) | (b[pos + 5] & 0xFF);
                pos += 6 + aLen;
                if (pos < 0 || pos > end) {
                    return -1;
                }
            }
            return pos;
        }

        private static void scanMethodNamesAsm(byte[] bytes, Map<String, Set<String>> out, java.util.function.Supplier<Set<String>> makeSet) {
            ClassReader r = new ClassReader(bytes);
            Set<String> names = out.computeIfAbsent(r.getClassName(), k -> makeSet.get());
            r.accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
                    names.add(name);
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override
                        public void visitMethodInsn(int opcode, String owner, String called, String d, boolean itf) {
                            out.computeIfAbsent(owner, k -> makeSet.get()).add(called);
                        }
                    };
                }
            }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }

        private static Map<String, Set<String>> methodNamesFromClasses(List<byte[]> classes, JarEntries.ByteNameSet filter) {
            if (classes.size() >= 128) {
                return classes.parallelStream().collect(
                    HashMap::new,
                    (acc, bytes) -> scanMethodNames(bytes, acc, HashSet::new, filter),
                    (a, b) -> b.forEach((owner, names) -> a.computeIfAbsent(owner, k -> new HashSet<>()).addAll(names)));
            }
            Map<String, Set<String>> out = new HashMap<>();
            for (byte[] bytes : classes) {
                scanMethodNames(bytes, out, HashSet::new, filter);
            }
            return out;
        }

        /**
         * The methods (class.name+desc, Mojang names) the hand-back would leave in Mojang names though the game has a
         * method of that name and descriptor named otherwise in intermediary, in a class whose supertypes reach one the
         * hand-back cannot read (another mod's, not in this jar): if it overrides that game method, Fabric never calls it
         * (AbstractMethodError), and nothing here can tell which intermediary name it needs.
         */
        List<String> gaps(byte[] bytes, Map<String, Set<String>> originals) throws IOException {
            return gaps(new Jar(classesIn(bytes, game.version), originals), originals);
        }

        List<String> gaps(Jar jar, Map<String, Set<String>> originals) {
            return gaps(jar, () -> originals);
        }

        List<String> gaps(Jar jar, java.util.function.Supplier<Map<String, Set<String>>> originalsSupplier) {
            Set<String> gNames = gameNames();
            Map<String, Set<String>> orig = null;
            List<String> out = new ArrayList<>();
            for (var e : jar.own.entrySet()) {
                Own o = e.getValue();
                String unseen = o.targets.isEmpty() ? unseen(jar, e.getKey()) : null;
                if (unseen == null) {
                    continue;
                }
                Set<String> had = null;
                boolean hadLoaded = false;
                for (String m : o.methods) {
                    // Only a descriptor naming the game's own types tells an override apart from a name another library
                    // shares; and a name the class already had in the jar as it came was its own, not an intermediary one.
                    if (!m.startsWith("<") && !o.accessors.contains(m) && !o.closed.contains(m) && !jar.renamed.containsKey(e.getKey() + "." + m)
                        && gNames.contains(m) && GAME_TYPE.matcher(m.substring(m.indexOf('('))).find()) {
                        if (!hadLoaded) {
                            if (orig == null) {
                                orig = originalsSupplier.get();
                            }
                            had = orig.get(e.getKey());
                            hadLoaded = true;
                        }
                        if (had == null || !had.contains(m.substring(0, m.indexOf('(')))) {
                            out.add(e.getKey().replace('/', '.') + "." + m + " (through " + unseen.replace('/', '.') + ")");
                        }
                    }
                }
            }
            Collections.sort(out);
            return out;
        }

        /**
         * Runs both Fabric hand-back checks (gaps and declaredTwice) directly on unpacked entries in a single pass,
         * with zero zipping, zero unzipping, and zero ASM ClassRemapper bytecode emission. Returns the built Jar so a
         * --runtime-names caller can reuse it without rebuilding.
         */
        Jar checkUnpacked(Map<String, byte[]> entries, Map<String, Set<String>> originals, List<Object> unlinked) throws IOException {
            return checkUnpacked(entries, () -> originals, unlinked);
        }

        Jar checkUnpacked(Map<String, byte[]> entries, java.util.function.Supplier<Map<String, Set<String>>> originalsSupplier, List<Object> unlinked) throws IOException {
            return checkUnpacked(entries, originalsSupplier, unlinked, null);
        }

        Jar checkUnpacked(Map<String, byte[]> entries, java.util.function.Supplier<Map<String, Set<String>>> originalsSupplier, List<Object> unlinked,
                          java.util.concurrent.ForkJoinPool pool) throws IOException {
            List<byte[]> allClasses = new ArrayList<>();
            List<Boolean> skippedFlags = new ArrayList<>();
            collectForCheck(entries, game.version, false, allClasses, skippedFlags);
            ParsedOwn[] parsed = new ParsedOwn[allClasses.size()];
            Jar jar = new Jar(allClasses, originalsSupplier, pool, parsed);
            for (String gap : gaps(jar, jar::originals)) {
                unlinked.add("method name lost in the Fabric hand-back: " + gap);
            }
            for (int i = 0; i < parsed.length; i++) {
                ParsedOwn p = parsed[i];
                if (p == null) {
                    continue;
                }
                if (skippedFlags.get(i)) {
                    if (p.own().hasRawDuplicate) {
                        Set<String> seen = new HashSet<>();
                        String dotted = Exposure.dotted(p.name());
                        for (String md : p.own().declaredMethods) {
                            if (!seen.add(md)) {
                                unlinked.add("does not verify in Fabric's names: method declared twice: " + dotted + "." + md);
                            }
                        }
                    }
                    continue;
                }
                Own o = p.own();
                if (o.declaredMethods.size() <= 1) {
                    continue;
                }
                boolean primary = jar.own.get(p.name()) == o;
                if (primary && !o.hasRawDuplicate && !jar.renamedOwners.contains(p.name())) {
                    continue;
                }
                checkDeclaredTwiceParsed(jar, p.name(), o, primary, unlinked);
            }
            return jar;
        }

        private void collectForCheck(Map<String, byte[]> entries, String release, boolean skipRemap,
                List<byte[]> allClasses, List<Boolean> skippedFlags) throws IOException {
            for (var e : entries.entrySet()) {
                if (e.getKey().endsWith(".class") && !e.getKey().startsWith("META-INF/versions/")) {
                    allClasses.add(e.getValue());
                    skippedFlags.add(skipRemap);
                }
            }
            collectListedNested(entries, release, skipRemap, allClasses, skippedFlags);
        }

        private void collectListedNested(Map<String, byte[]> entries, String release, boolean skipRemap,
                List<byte[]> allClasses, List<Boolean> skippedFlags) throws IOException {
            Set<String> listed = JarEntries.listed(entries);
            Set<String> loadedByItself = JarEntries.selfLoaded(entries, listed);
            Set<String> nested = new TreeSet<>(listed);
            nested.addAll(loadedByItself);
            for (String n : nested) {
                byte[] inner = entries.get(n);
                if (inner != null && (release == null || BundledMods.fabricLoads(inner, release))) {
                    boolean innerSkip = skipRemap || (loadedByItself.contains(n) && JarEntries.notIn(inner, game.classes::containsKey) != null);
                    collectNestedForCheck(inner, release, innerSkip, allClasses, skippedFlags);
                }
            }
        }

        private void collectNestedForCheck(byte[] jarBytes, String release, boolean skipRemap,
                List<byte[]> allClasses, List<Boolean> skippedFlags) throws IOException {
            Map<String, byte[]> jars = new LinkedHashMap<>();
            ByteArrayOutputStream baos = new ByteArrayOutputStream(8192);
            byte[] buf = new byte[16384];
            try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(jarBytes))) {
                for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                    String n = e.getName();
                    if (n.endsWith(".class") && !n.startsWith("META-INF/versions/")) {
                        allClasses.add(JarEntries.readZipEntry(zip, baos, buf));
                        skippedFlags.add(skipRemap);
                    } else if (n.endsWith(".jar") || n.equals("fabric.mod.json") || n.equals("META-INF/jarjar/metadata.json")) {
                        jars.put(n, JarEntries.readZipEntry(zip, baos, buf));
                    }
                }
            }
            collectListedNested(jars, release, skipRemap, allClasses, skippedFlags);
        }

        private void checkDeclaredTwiceParsed(Jar jar, String owner, Own o, boolean primary, List<? super String> unlinked) {
            String dotted = Exposure.dotted(cls(owner));
            Set<String> seen = new HashSet<>();
            for (String md : o.declaredMethods) {
                int paren = md.indexOf('(');
                String name = md.substring(0, paren);
                String desc = md.substring(paren);
                String mappedName;
                if (owner.startsWith("[") || name.startsWith("<")) {
                    mappedName = name;
                } else if (primary) {
                    mappedName = jar.renamed.getOrDefault(owner + "." + md, name);
                } else {
                    mappedName = jar.member('m', owner, name, desc);
                }
                String mappedDesc = Back.this.desc(desc);
                if (!seen.add(mappedName + mappedDesc)) {
                    unlinked.add("does not verify in Fabric's names: method declared twice: " + dotted + "." + mappedName + mappedDesc);
                }
            }
        }

        static final java.util.regex.Pattern GAME_TYPE = java.util.regex.Pattern.compile("L(net/minecraft/|com/mojang/blaze3d/)");

        /** Packages of the JDK and of what the loader itself runs on, which never extend the game, and the game's own. */
        static final List<String> LIBRARIES = List.of("java/", "javax/", "jdk/", "sun/", "org/spongepowered/", "com/llamalad7/mixinextras/", "org/objectweb/asm/",
            "net/fabricmc/", "kotlin/", "kotlinx/", "scala/",
            "net/minecraft/", "com/mojang/"); // a game class the release does not have is reported as gone already

        /** The first supertype of a mod class the hand-back cannot read (not the jar's, not the game's or its platform's, not the JDK's), or null. */
        String unseen(Jar jar, String cls) {
            Deque<String> queue = new ArrayDeque<>(List.of(cls));
            Set<String> seen = new HashSet<>();
            while (!queue.isEmpty()) {
                String c = queue.poll();
                if (!seen.add(c)) {
                    continue;
                }
                Own o = jar.own.get(c);
                if (o != null) {
                    if (o.sup != null) {
                        queue.add(o.sup);
                    }
                    queue.addAll(o.ifaces);
                    continue;
                }
                if (game.classes.containsKey(c) || LIBRARIES.stream().anyMatch(c::startsWith)) {
                    continue;
                }
                return c;
            }
            return null;
        }

        /**
         * Every class a jar carries, its nested jars' included: a mod class may reach the game through a library nested
         * beside it (Enhanced Block Entities' pack implements PackResources through the ARRP it nests), so the hand-back
         * reads them all as one, and gives the outer jar and every nested one the same names.
         */
        static List<byte[]> classesIn(byte[] bytes) throws IOException {
            return classesIn(bytes, null);
        }

        /** The classes of a jar and of the nested jars Fabric loads on release (null: on any release). */
        static List<byte[]> classesIn(byte[] bytes, String release) throws IOException {
            List<byte[]> out = new ArrayList<>();
            Map<String, byte[]> jars = new LinkedHashMap<>();
            ByteArrayOutputStream baos = new ByteArrayOutputStream(8192);
            byte[] buf = new byte[16384];
            try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
                for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                    if (e.getName().endsWith(".class") && !e.getName().startsWith("META-INF/versions/")) {
                        out.add(JarEntries.readZipEntry(zip, baos, buf));
                    } else if (e.getName().endsWith(".jar") || e.getName().equals("fabric.mod.json") || e.getName().equals("META-INF/jarjar/metadata.json")) {
                        jars.put(e.getName(), JarEntries.readZipEntry(zip, baos, buf));
                    }
                }
            }
            // Only the nested jars that run (JarPort.nested) and that Fabric loads on release (JarPort.fabricLoads), after the
            // jar's own classes, which win a name both have.
            for (String n : new TreeSet<>(JarEntries.nested(jars))) {
                if (release == null || BundledMods.fabricLoads(jars.get(n), release)) {
                    out.addAll(classesIn(jars.get(n), release));
                }
            }
            return out;
        }

        static List<byte[]> classesIn(Map<String, byte[]> entries, String release) throws IOException {
            List<byte[]> out = new ArrayList<>();
            for (var e : entries.entrySet()) {
                if (e.getKey().endsWith(".class") && !e.getKey().startsWith("META-INF/versions/")) {
                    out.add(e.getValue());
                }
            }
            for (String n : new TreeSet<>(JarEntries.nested(entries))) {
                byte[] inner = entries.get(n);
                if (inner != null && (release == null || BundledMods.fabricLoads(inner, release))) {
                    out.addAll(classesIn(inner, release));
                }
            }
            return out;
        }

        JarEntries.Unpacked jarUnpacked(JarEntries.Unpacked ported, Map<String, Set<String>> originals) throws IOException {
            return jarUnpacked(ported, new Jar(classesIn(ported.files(), game.version), originals));
        }

        JarEntries.Unpacked jarUnpacked(JarEntries.Unpacked ported, Jar shared) throws IOException {
            Map<String, byte[]> entries = ported.files();
            Map<String, Object> meta = Map.of();
            if (entries.get("fabric.mod.json") != null) {
                try {
                    meta = Json.object(Json.parse(new String(entries.get("fabric.mod.json"), StandardCharsets.UTF_8)));
                } catch (RuntimeException unreadable) {
                    // the classes are still the mod's
                }
            }
            Set<String> nested = JarEntries.nested(entries);
            Set<String> loadedByItself = JarEntries.selfLoaded(entries, JarEntries.listed(entries));
            String widener = meta.get("accessWidener") instanceof String w ? w : null;
            Set<String> refmaps = refmapFiles(entries);
            Jar jar = shared;
            Map<String, byte[]> out = new LinkedHashMap<>(), handed = new HashMap<>();
            for (var e : entries.entrySet()) {
                String name = e.getKey();
                byte[] data = e.getValue();
                if (name.equals("META-INF/accesstransformer.cfg") && !meta.isEmpty()) {
                    continue;
                }
                if (name.endsWith(".class")) {
                    String[] renamed = new String[1];
                    try {
                        data = cls(jar, data, renamed);
                        name = name.replaceFirst("^(META-INF/versions/\\d+/)?.*", "$1") + renamed[0] + ".class";
                    } catch (RuntimeException unreadable) {
                        // left as it is
                    }
                } else if (nested.contains(name) && !(loadedByItself.contains(name) && JarEntries.notIn(data, game.classes::containsKey) != null)) {
                    data = jar(data, jar);
                    handed.put(name, data);
                } else if (name.equals(widener)) {
                    data = widener(new String(data, StandardCharsets.UTF_8), jar).getBytes(StandardCharsets.UTF_8);
                } else if (refmaps.contains(name)) {
                    data = EMPTY_REFMAP; // the strings are written out in full; ModNames emptied it already when it read the jar
                }
                out.put(name, data);
            }
            JarEntries.redigest(out, entries, handed);
            return JarEntries.Unpacked.written(out, ported.times(), ported.passive());
        }

        byte[] jar(byte[] bytes, Jar shared) throws IOException {
            Map<String, Long> times = new HashMap<>();
            Map<String, byte[]> entries = JarEntries.entries(bytes, "", times);
            return jarUnpacked(new JarEntries.Unpacked(entries, times), shared).zip(Deflater.DEFAULT_COMPRESSION);
        }

        byte[] cls(Jar jar, byte[] bytes, String[] renamed) {
            ClassReader reader = new ClassReader(bytes);
            Own self = jar.own.get(reader.getClassName());
            List<String> targets = self == null ? List.of() : self.targets;
            Remapper remapper = new Remapper(Opcodes.ASM9) {
                @Override
                public String map(String internalName) {
                    return Back.this.cls(internalName);
                }

                @Override
                public String mapMethodName(String owner, String name, String descriptor) {
                    return owner.startsWith("[") || name.startsWith("<") ? name : jar.member('m', owner, name, descriptor);
                }

                @Override
                public String mapFieldName(String owner, String name, String descriptor) {
                    return jar.member('f', owner, name, descriptor);
                }

                @Override
                public String mapInvokeDynamicMethodName(String name, String descriptor, Handle bootstrap, Object... arguments) {
                    // A lambda implements its interface's method under the name a call to it uses, through the mod's own
                    // interfaces too (a mod interface extending a game one).
                    Type made = Type.getReturnType(descriptor);
                    if (bootstrap.getOwner().equals("java/lang/invoke/LambdaMetafactory") && made.getSort() == Type.OBJECT
                        && arguments.length > 0 && arguments[0] instanceof Type sam) {
                        return jar.member('m', made.getInternalName(), name, sam.getDescriptor());
                    }
                    return name;
                }
            };
            ClassWriter writer = new ClassWriter(0);
            ClassVisitor remap = new ClassRemapper(writer, remapper) {
                @Override
                public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
                    renamed[0] = remapper.map(name);
                    super.visit(version, access, name, signature, superName, interfaces);
                }
            };
            reader.accept(new Annotations(remap, targets), 0);
            return writer.toByteArray();
        }

        /** A mixin's annotation strings, written out in intermediary before the class itself is renamed. */
        final class Annotations extends ClassVisitor {
            final List<String> targets;

            Annotations(ClassVisitor next, List<String> targets) {
                super(Opcodes.ASM9, next);
                this.targets = targets;
            }

            @Override
            public AnnotationVisitor visitAnnotation(String desc, boolean visible) {
                AnnotationVisitor av = super.visitAnnotation(desc, visible);
                if (!desc.equals("Lorg/spongepowered/asm/mixin/Mixin;") || av == null) {
                    return strings(av);
                }
                return new AnnotationVisitor(Opcodes.ASM9, av) {
                    @Override
                    public AnnotationVisitor visitArray(String name) {
                        AnnotationVisitor inner = super.visitArray(name);
                        return !"targets".equals(name) || inner == null ? inner : new AnnotationVisitor(Opcodes.ASM9, inner) {
                            @Override
                            public void visit(String n, Object v) {
                                super.visit(n, v instanceof String s ? className(s) : v);
                            }
                        };
                    }
                };
            }

            @Override
            public FieldVisitor visitField(int access, String name, String desc, String signature, Object value) {
                FieldVisitor fv = super.visitField(access, name, desc, signature, value);
                return fv == null ? null : new FieldVisitor(Opcodes.ASM9, fv) {
                    @Override
                    public AnnotationVisitor visitAnnotation(String d, boolean visible) {
                        return strings(super.visitAnnotation(d, visible));
                    }
                };
            }

            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
                MethodVisitor mv = super.visitMethod(access, name, desc, signature, exceptions);
                return mv == null ? null : new MethodVisitor(Opcodes.ASM9, mv) {
                    @Override
                    public AnnotationVisitor visitAnnotation(String d, boolean visible) {
                        AnnotationVisitor av = super.visitAnnotation(d, visible);
                        if (av != null && (d.equals(ACCESSOR) || d.equals(INVOKER))) {
                            return accessor(av, d.equals(INVOKER), name, desc);
                        }
                        return strings(av);
                    }
                };
            }

            String className(String s) {
                boolean dotted = s.indexOf('/') < 0;
                String c = cls(s.replace('.', '/'));
                return dotted ? c.replace('/', '.') : c;
            }

            /** An @Accessor or @Invoker always names its target in intermediary: Mixin cannot infer it from the method's name. */
            AnnotationVisitor accessor(AnnotationVisitor av, boolean invoker, String method, String desc) {
                return new AnnotationVisitor(Opcodes.ASM9, av) {
                    String value;

                    @Override
                    public void visit(String n, Object v) {
                        if ("value".equals(n) && v instanceof String s) {
                            value = s;
                            return;
                        }
                        super.visit(n, v);
                    }

                    @Override
                    public void visitEnd() {
                        String target = value != null ? value : inferred(invoker ? INVOKER : ACCESSOR, method);
                        String hit = null;
                        if (!target.equals("<init>") && !(invoker && value == null && method.matches("^(new|create).*"))) {
                            for (String t : targets) {
                                if (!invoker) {
                                    hit = game('f', t, target, null);
                                    if (hit == null && value == null) {
                                        hit = game('f', t, target.replaceAll("([a-z])([A-Z])", "$1_$2").toUpperCase(Locale.ROOT), null);
                                    }
                                } else {
                                    hit = game('m', t, target, desc);
                                }
                                if (hit != null) {
                                    break;
                                }
                            }
                        }
                        if (hit != null) {
                            super.visit("value", hit);
                        } else if (value != null) {
                            super.visit("value", value);
                        }
                        super.visitEnd();
                    }
                };
            }

            /** Member strings ("method", "target", a desc'd "value") in intermediary; a name for several overloads becomes one string each. */
            AnnotationVisitor strings(AnnotationVisitor av) {
                if (av == null || targets.isEmpty()) {
                    return av;
                }
                return new AnnotationVisitor(Opcodes.ASM9, av) {
                    @Override
                    public void visit(String name, Object value) {
                        if (value instanceof String s && name != null && MEMBER_KEYS.contains(name)) {
                            List<String> out = member(name, s);
                            super.visit(name, out.get(0));
                            return;
                        }
                        super.visit(name, value);
                    }

                    @Override
                    public AnnotationVisitor visitArray(String name) {
                        AnnotationVisitor inner = super.visitArray(name);
                        if (inner != null && "args".equals(name)) {
                            // @At args naming a class ("class=a/b/C" for NEW, "classValue=..." for CONSTANT) are matched by the game's names too.
                            return new AnnotationVisitor(Opcodes.ASM9, inner) {
                                @Override
                                public void visit(String n, Object value) {
                                    super.visit(n, value instanceof String s ? arg(s) : value);
                                }
                            };
                        }
                        if (inner == null || name == null || !MEMBER_KEYS.contains(name)) {
                            return strings(inner);
                        }
                        return new AnnotationVisitor(Opcodes.ASM9, inner) {
                            @Override
                            public void visit(String n, Object value) {
                                if (value instanceof String s) {
                                    for (String one : member(name, s)) {
                                        super.visit(n, one);
                                    }
                                    return;
                                }
                                super.visit(n, value);
                            }

                            @Override
                            public AnnotationVisitor visitAnnotation(String n, String d) {
                                return strings(super.visitAnnotation(n, d));
                            }
                        };
                    }

                    @Override
                    public AnnotationVisitor visitAnnotation(String name, String desc) {
                        return strings(super.visitAnnotation(name, desc));
                    }
                };
            }

            String arg(String text) {
                int eq = text.indexOf('=');
                String key = eq < 0 ? "" : text.substring(0, eq).trim(), value = eq < 0 ? "" : text.substring(eq + 1).trim();
                if (!key.equals("class") && !key.equals("classValue") || value.isEmpty()) {
                    return text;
                }
                if (value.startsWith("L") && value.endsWith(";")) {
                    return key + "=" + desc(value);
                }
                return key + "=" + (value.contains(".") ? cls(value.replace('.', '/')).replace('/', '.') : cls(value));
            }

            List<String> member(String key, String text) {
                if (text.contains("*") || text.contains(" ") || text.isEmpty() || key.equals("value") && !text.contains("(") && !text.contains(";")) {
                    return List.of(text);
                }
                // @At("NEW") names a class ("a/b/C", "La/b/C;") or a constructor's descriptor ("(I)La/b/C;").
                if (key.equals("target") && (text.startsWith("(") || text.matches("L[^;()]+;") || text.matches("[\\w$]+(/[\\w$]+)+"))) {
                    return List.of(text.startsWith("(") || text.startsWith("L") && text.endsWith(";") ? desc(text) : cls(text));
                }
                Matcher m = STRING.matcher(text);
                if (!m.matches()) {
                    return List.of(text);
                }
                String owner = m.group(1), name = m.group(2), mdesc = m.group(3), fdesc = m.group(4);
                String prefix = owner == null ? "" : "L" + cls(owner) + ";";
                if (name.equals("<init>") || name.equals("<clinit>")) {
                    return List.of(prefix + name + (mdesc == null ? "" : desc(mdesc)));
                }
                List<String> owners = owner != null ? List.of(owner) : targets;
                for (String o : owners) {
                    if (fdesc != null || key.equals("field") || mdesc == null && owner != null && game('f', o, name, null) != null) {
                        String hit = game('f', o, name, null);
                        if (hit != null) {
                            return List.of(prefix + hit + (fdesc == null ? "" : ":" + desc(fdesc)));
                        }
                        continue;
                    }
                    if (mdesc != null) {
                        String hit = game('m', o, name, mdesc);
                        if (hit == null) {
                            hit = methods.get(o + "." + name + mdesc); // a synthetic method the snapshot leaves out (a lambda)
                        }
                        if (hit != null) {
                            return List.of(prefix + hit + desc(mdesc));
                        }
                        continue;
                    }
                    // A bare name: every overload the target declares by that name.
                    GameDiff.Cls k = game.classes.get(o);
                    List<String> descs = k == null ? List.of() : k.methods.values().stream().filter(x -> x.name.equals(name)).map(x -> x.desc).toList();
                    if (descs.isEmpty()) {
                        // A synthetic method the snapshot leaves out (lambda$charTyped$7) is in the release's own names.
                        List<String> synthetic = declared(o, name);
                        if (!synthetic.isEmpty()) {
                            Set<String> hits = new LinkedHashSet<>();
                            synthetic.forEach(d -> hits.add(methods.get(o + "." + name + d)));
                            return hits.size() == 1 ? List.of(prefix + hits.iterator().next())
                                : synthetic.stream().map(d -> prefix + methods.get(o + "." + name + d) + desc(d)).toList();
                        }
                    }
                    Set<String> names = new LinkedHashSet<>();
                    for (String d : descs) {
                        String hit = game('m', o, name, d);
                        names.add(hit == null ? name : hit);
                    }
                    if (names.size() == 1) {
                        return List.of(prefix + names.iterator().next());
                    }
                    if (!names.isEmpty()) {
                        return descs.stream().map(d -> {
                            String hit = game('m', o, name, d);
                            return prefix + (hit == null ? name : hit) + desc(d);
                        }).toList();
                    }
                }
                // Not the game's member (a library method on a game class, like Netty's initChannel): its owner and types still are.
                return List.of(prefix + name + (mdesc != null ? desc(mdesc) : fdesc != null ? ":" + desc(fdesc) : ""));
            }
        }

        /** The access widener for the "intermediary" namespace. */
        String widener(String text, Jar jar) {
            StringBuilder out = new StringBuilder();
            for (String line : text.split("\r?\n", -1)) {
                String body = line.replaceAll("#.*", "").trim();
                String[] p = body.split("\\s+");
                if (p.length >= 3 && (p[0].equals("accessWidener") || p[0].equals("classTweaker"))) {
                    out.append(p[0]).append(' ').append(p[1]).append(" intermediary\n");
                    continue;
                }
                if (body.isEmpty() || p.length < 3) {
                    out.append(line).append('\n');
                    continue;
                }
                String owner = p[2];
                StringBuilder l = new StringBuilder(p[0]).append(' ').append(p[1]).append(' ').append(cls(owner));
                if (p[1].equals("method") && p.length >= 5) {
                    l.append(' ').append(jar.member('m', owner, p[3], p[4])).append(' ').append(desc(p[4]));
                } else if (p[1].equals("field") && p.length >= 5) {
                    l.append(' ').append(jar.member('f', owner, p[3], p[4])).append(' ').append(desc(p[4]));
                }
                out.append(l).append('\n');
            }
            String s = out.toString();
            return s.endsWith("\n\n") ? s.substring(0, s.length() - 1) : s;
        }
    }

    static final Set<String> MEMBER_KEYS = Set.of("method", "target", "value", "field");
    /** A Mixin selector written as a regular expression: "/pattern/", or "name=/pattern/ desc=/pattern/". */
    static final Pattern REGEX = Pattern.compile("^(?:name=)?/.+/(?:\\s+desc=/.+/)?$");

    static final Pattern STRING = Pattern.compile("(?:L([^;]+);)?([\\w$<>]+)(?:(\\(.*)|:(.+))?");

    /** An access widener in Mojang names, under the "named" namespace. */
    String widener(String text, Counts n) {
        StringBuilder out = new StringBuilder();
        for (String line : text.split("\r?\n", -1)) {
            String body = line.replaceAll("#.*", "").trim();
            String[] p = body.split("\\s+");
            if (p.length >= 3 && (p[0].equals("accessWidener") || p[0].equals("classTweaker"))) {
                out.append(p[0]).append(' ').append(p[1]).append(" named\n");
                continue;
            }
            if (p.length >= 3) {
                n.widener++;
            }
            out.append(rename(line)).append('\n');
        }
        return out.toString();
    }
}
