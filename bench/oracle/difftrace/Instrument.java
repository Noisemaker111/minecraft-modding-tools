import java.io.IOException;
import java.io.PrintWriter;
import java.lang.classfile.*;
import java.lang.classfile.attribute.CodeAttribute;
import java.lang.classfile.instruction.*;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.net.URI;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Makes classes report what they observe to java/lang/MmtTrace: method entry and return, every call's result, and
 * every caught exception. The same rewritten classes run on HotSpot and on Blood, so equal runs write equal lines.
 *
 * Usage: java Instrument.java --jdk HOME [--resolve jar]..., then one request per stdin line:
 *   [--jar IN=OUT]... [--only owner]... [--first ID] --sites sites.tsv [--jdk-out DIR]
 *   --jar rewrites every class of IN (those matching --only, when given) into OUT; other entries are copied.
 *   --only takes a class, a package ending in /, or a method owner.name(desc): every class that may run that call.
 *   --jdk-out DIR with --only java/… rewrites those platform classes into DIR/module/… for --patch-module.
 */
public final class Instrument {
    static final ClassDesc TRACE = ClassDesc.of("java.lang.MmtTrace");
    /** The sink and what it stands on: rewriting these would recurse into the trace itself. */
    static final Set<String> NEVER = Set.of("java/lang/Object", "java/lang/String", "java/lang/Thread", "java/lang/Class",
            "java/lang/System", "java/lang/MmtTrace", "MmtMain", "java/lang/StringLatin1", "java/lang/StringUTF16");

    static final PrintWriter[] sites = new PrintWriter[1];
    static int next = 1;
    static final Map<String, byte[]> classpath = new HashMap<>();
    static final Map<String, Path> platform = new HashMap<>();
    static final List<String> only = new ArrayList<>();

    static boolean wanted(String name) {
        if (NEVER.contains(name)) return false;
        if (only.isEmpty()) return true;
        for (String o : only) if (o.endsWith("/") ? name.startsWith(o) : name.equals(o) || name.startsWith(o + "$")) return true;
        return false;
    }

    static int site(char kind, String where, String what, int line) {
        sites[0].println(next + "\t" + kind + "\t" + where + "\t" + what + "\t" + line);
        return next++;
    }

    static final class Tracer implements CodeTransform {
        final String where;
        final int method;
        final Set<Label> handlers = new HashSet<>();
        final boolean detail;
        int line;

        Tracer(String where, CodeAttribute code) {
            this.where = where;
            method = site('m', where, "", 0);
            // Very large methods (game registries) would pass the 64 KB limit with every call reported.
            detail = code.codeLength() < 20_000;
            for (var handler : code.exceptionHandlers()) handlers.add(handler.handler());
        }

        static void call(CodeBuilder cob, String name, String desc) {
            cob.invokestatic(TRACE, name, MethodTypeDesc.ofDescriptor(desc));
        }

        @Override
        public void atStart(CodeBuilder cob) {
            cob.loadConstant(method);
            call(cob, "e", "(I)V");
        }

        /** The stack holds a result: copy it and hand the copy to the sink. */
        void report(CodeBuilder cob, MethodTypeDesc type, String what) {
            if (!detail) return;
            ClassDesc result = type.returnType();
            int id = site('r', where, what, line);
            if (result.equals(ConstantDescs.CD_void)) {
                cob.loadConstant(id);
                call(cob, "v", "(I)V");
                return;
            }
            char t = result.descriptorString().charAt(0);
            if (t == 'J' || t == 'D') cob.dup2();
            else cob.dup();
            cob.loadConstant(id);
            switch (t) {
                case 'J' -> call(cob, "j", "(JI)V");
                case 'D' -> call(cob, "d", "(DI)V");
                case 'F' -> call(cob, "f", "(FI)V");
                case 'L', '[' -> call(cob, "a", "(Ljava/lang/Object;I)V");
                default -> call(cob, "i", "(II)V");
            }
        }

        @Override
        public void accept(CodeBuilder cob, CodeElement element) {
            switch (element) {
                case java.lang.classfile.instruction.LineNumber n -> {
                    line = n.line();
                    cob.with(element);
                }
                case LabelTarget target -> {
                    cob.with(element);
                    if (handlers.contains(target.label())) {
                        cob.dup();
                        cob.loadConstant(site('c', where, "", line));
                        call(cob, "c", "(Ljava/lang/Object;I)V");
                    }
                }
                case ReturnInstruction r -> {
                    cob.loadConstant(method);
                    call(cob, "x", "(I)V");
                    cob.with(element);
                }
                case InvokeInstruction i -> {
                    cob.with(element);
                    report(cob, i.typeSymbol(), i.owner().asInternalName() + "." + i.name().stringValue() + i.type().stringValue());
                }
                case InvokeDynamicInstruction d -> {
                    cob.with(element);
                    report(cob, d.typeSymbol(), "indy." + d.name().stringValue() + d.type().stringValue());
                }
                default -> cob.with(element);
            }
        }
    }

    static byte[] bytesOf(String name) {
        try {
            byte[] found = classpath.get(name);
            if (found != null) return found;
            Path p = platform.get(name);
            return p == null ? null : Files.readAllBytes(p);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** Stack maps are recomputed, which needs each referenced class's parent. */
    static final Map<ClassDesc, ClassHierarchyResolver.ClassHierarchyInfo> PARENTS = new HashMap<>();
    static final ClassHierarchyResolver HIERARCHY = desc -> PARENTS.computeIfAbsent(desc, Instrument::parent);

    static ClassHierarchyResolver.ClassHierarchyInfo parent(ClassDesc desc) {
        String d = desc.descriptorString();
        byte[] bytes = bytesOf(d.substring(1, d.length() - 1));
        if (bytes == null) return ClassHierarchyResolver.ClassHierarchyInfo.ofClass(ConstantDescs.CD_Object);
        ClassModel model = ClassFile.of().parse(bytes);
        if ((model.flags().flagsMask() & ClassFile.ACC_INTERFACE) != 0) return ClassHierarchyResolver.ClassHierarchyInfo.ofInterface();
        return ClassHierarchyResolver.ClassHierarchyInfo.ofClass(model.superclass().map(c -> c.asSymbol()).orElse(null));
    }

    static byte[] rewrite(byte[] original) {
        ClassFile cf = ClassFile.of(ClassFile.ClassHierarchyResolverOption.of(HIERARCHY));
        ClassModel model = cf.parse(original);
        String owner = model.thisClass().asInternalName();
        try {
            return cf.transformClass(model, (clb, element) -> {
                if (element instanceof MethodModel m && m.code().isPresent()) {
                    String where = owner + "." + m.methodName().stringValue() + m.methodType().stringValue();
                    Tracer tracer = new Tracer(where, (CodeAttribute) m.code().get());
                    clb.transformMethod(m, MethodTransform.transformingCode(tracer));
                } else clb.with(element);
            });
        } catch (IllegalArgumentException e) {
            System.err.println("left as is (cannot rewrite): " + owner + ": " + e.getMessage());
            return original;
        }
    }

    /** A call can run any override below the class it names, or the method that class inherits from above. */
    static final Map<String, List<String>> below = new HashMap<>();
    static final Map<String, ClassModel> models = new HashMap<>();

    static Set<String> mayRun(List<String> calls) {
        Set<String> names = new HashSet<>(platform.keySet());
        names.addAll(classpath.keySet());
        for (String name : names) {
            if (models.containsKey(name) || name.endsWith("module-info") || name.endsWith("package-info")) continue;
            ClassModel m = ClassFile.of().parse(bytesOf(name));
            models.put(name, m);
            m.superclass().ifPresent(s -> below.computeIfAbsent(s.asInternalName(), k -> new ArrayList<>()).add(name));
            m.interfaces().forEach(s -> below.computeIfAbsent(s.asInternalName(), k -> new ArrayList<>()).add(name));
        }
        Set<String> out = new TreeSet<>();
        for (String call : calls) {
            int dot = call.indexOf('.');
            String owner = call.substring(0, dot), nd = call.substring(dot + 1);
            java.util.function.Predicate<String> declares = c -> models.containsKey(c) && models.get(c).methods().stream()
                    .anyMatch(m -> m.code().isPresent() && (m.methodName().stringValue() + m.methodType().stringValue()).equals(nd));
            for (String c = owner; c != null && models.containsKey(c); c = models.get(c).superclass().map(s -> s.asInternalName()).orElse(null)) {
                if (declares.test(c)) {
                    out.add(c);
                    break;
                }
            }
            // Constructors are not inherited downwards.
            if (nd.startsWith("<")) continue;
            ArrayDeque<String> queue = new ArrayDeque<>(List.of(owner));
            Set<String> seen = new HashSet<>();
            while (!queue.isEmpty()) {
                String c = queue.pop();
                if (!seen.add(c)) continue;
                if (declares.test(c)) out.add(c);
                queue.addAll(below.getOrDefault(c, List.of()));
            }
        }
        return out;
    }

    /** One rewrite request: the classes to rewrite, where the results and their sites go. */
    static void rewriteRequest(String[] args) throws IOException {
        Path jdkOut = null, sitesPath = null;
        List<String[]> jars = new ArrayList<>();
        only.clear();
        for (int i = 0; i < args.length; i += 2) {
            switch (args[i]) {
                case "--jar" -> jars.add(args[i + 1].split("=", 2));
                case "--only" -> only.add(args[i + 1]);
                case "--sites" -> sitesPath = Path.of(args[i + 1]);
                case "--jdk-out" -> jdkOut = Path.of(args[i + 1]);
                case "--first" -> next = Integer.parseInt(args[i + 1]);
                default -> throw new IllegalArgumentException("unknown option " + args[i]);
            }
        }
        for (String[] jar : jars) read(Path.of(jar[0]));
        List<String> calls = only.stream().filter(o -> o.indexOf('(') > 0).toList();
        if (!calls.isEmpty()) {
            only.removeAll(calls);
            only.addAll(mayRun(calls));
        }
        try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(sitesPath))) {
            sites[0] = out;
            for (String[] jar : jars) rewriteJar(jar[0], jar[1]);
            if (jdkOut != null) {
                for (var entry : platform.entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
                    String name = entry.getKey();
                    if (only.isEmpty() || !wanted(name) || classpath.containsKey(name)) continue;
                    String module = entry.getValue().getName(1).toString();
                    Path to = jdkOut.resolve(module).resolve(name + ".class");
                    Files.createDirectories(to.getParent());
                    Files.write(to, rewrite(Files.readAllBytes(entry.getValue())));
                }
            }
        }
    }

    static void read(Path jar) throws IOException {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            for (ZipEntry e : Collections.list(zip.entries())) {
                if (e.getName().endsWith(".class")) {
                    try (var in = zip.getInputStream(e)) {
                        classpath.putIfAbsent(e.getName().substring(0, e.getName().length() - 6), in.readAllBytes());
                    }
                }
            }
        }
    }

    static void rewriteJar(String from, String into) throws IOException {
        try (ZipFile zip = new ZipFile(from); ZipOutputStream to = new ZipOutputStream(Files.newOutputStream(Path.of(into)))) {
            for (ZipEntry e : Collections.list(zip.entries())) {
                String n = e.getName();
                // A rewritten jar no longer matches its signatures.
                if (n.matches("META-INF/[^/]+\\.(SF|RSA|DSA|EC)")) continue;
                byte[] bytes;
                try (var in = zip.getInputStream(e)) {
                    bytes = in.readAllBytes();
                }
                if (n.equals("META-INF/MANIFEST.MF"))
                    bytes = new String(bytes, java.nio.charset.StandardCharsets.UTF_8).replaceAll("(?s)\r?\n\r?\nName: .*", "\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8);
                if (n.endsWith(".class") && !n.startsWith("META-INF/") && wanted(n.substring(0, n.length() - 6))) bytes = rewrite(bytes);
                ZipEntry copy = new ZipEntry(n);
                copy.setTime(0);
                to.putNextEntry(copy);
                to.write(bytes);
                to.closeEntry();
            }
        }
    }

    /**
     * Indexes the platform and the classpath once, then rewrites on request: a request is one line of tab-separated
     * options on stdin, answered with "ok" or "error …". A drill step costs a second, not the indexing again.
     */
    public static void main(String[] args) throws IOException {
        Path jdk = null;
        for (int i = 0; i < args.length; i += 2) {
            switch (args[i]) {
                case "--jdk" -> jdk = Path.of(args[i + 1]);
                case "--resolve" -> read(Path.of(args[i + 1]));
                default -> throw new IllegalArgumentException("unknown option " + args[i]);
            }
        }
        FileSystem fs = FileSystems.newFileSystem(URI.create("jrt:/"), Map.of("java.home", jdk.toString()));
        try (var modules = Files.list(fs.getPath("modules"))) {
            for (Path module : modules.toList()) {
                try (var files = Files.walk(module)) {
                    files.filter(p -> p.toString().endsWith(".class"))
                            .forEach(p -> platform.put(module.relativize(p).toString().replaceAll("\\.class$", ""), p));
                }
            }
        }
        var requests = new java.io.BufferedReader(new java.io.InputStreamReader(System.in, java.nio.charset.StandardCharsets.UTF_8));
        for (String line = requests.readLine(); line != null; line = requests.readLine()) {
            try {
                rewriteRequest(line.split("\t"));
                System.out.println("ok");
            } catch (IOException | RuntimeException e) {
                System.out.println("error " + e.toString().replace('\n', ' '));
            }
            System.out.flush();
        }
    }
}
