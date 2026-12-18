import java.io.*;
import java.lang.classfile.*;
import java.lang.classfile.instruction.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Complete declarations and direct bytecode references, including private and synthetic members.
 * Run with JDK 25. Supply an unpacked game jar (or a loader/mod jar) and "-" for unmapped inputs.
 * Each row is kind, owner, JVM name, descriptor, flags, runtime owner, name, descriptor.
 * Edges are caller, bytecode operation, target. Dynamic dispatch is not inferred.
 */
public final class GameSurface {
    final VersionMap.Proguard names;
    final Set<String> seen = new HashSet<>();
    final Map<String, String> parents = new HashMap<>();
    final Map<String, Set<String>> declared = new HashMap<>();

    GameSurface(String mapping) throws IOException {
        names = mapping.equals("-") ? new VersionMap.Proguard() : VersionMap.Proguard.read(Path.of(mapping));
    }

    String owner(String raw) {
        return names.classes.getOrDefault(raw, raw);
    }

    String member(String type, String name, String desc) {
        String key = type + "." + name;
        return desc.startsWith("(") ? names.methods.getOrDefault(key + desc, name)
                : names.fields.getOrDefault(key, name);
    }

    String signature(String type, String name, String desc) {
        return owner(type) + "." + member(type, name, desc) + ":" + VersionMap.Tiny.remapDesc(desc, names.classes);
    }

    void index(ClassModel c) {
        String type = c.thisClass().asInternalName();
        c.superclass().ifPresent(parent -> parents.put(type, parent.asInternalName()));
        Set<String> keys = new HashSet<>();
        for (var f : c.fields()) keys.add(f.fieldName().stringValue() + ":" + f.fieldType().stringValue());
        for (var m : c.methods()) keys.add(m.methodName().stringValue() + ":" + m.methodType().stringValue());
        declared.put(type, keys);
    }

    // A constant pool reference can name the subclass rather than the declaring
    // class. Only resolve an exact descriptor along the concrete superclass chain.
    String target(String type, String name, String desc) {
        String key = name + ":" + desc;
        String candidate = type;
        for (int depth = 0; candidate != null && depth <= parents.size(); depth++) {
            Set<String> keys = declared.get(candidate);
            if (keys == null) break;
            if (keys.contains(key)) return signature(candidate, name, desc);
            if (name.equals("<init>")) break;
            candidate = parents.get(candidate);
        }
        return signature(type, name, desc);
    }

    void declaration(Writer out, String kind, String type, String name, String desc, int flags) throws IOException {
        String id = signature(type, name, desc);
        if (!seen.add(id)) throw new IOException("Duplicate declaration " + id);
        out.write(String.join("\t", kind, owner(type), member(type, name, desc),
                VersionMap.Tiny.remapDesc(desc, names.classes), Integer.toString(flags), type, name, desc) + "\n");
    }

    void scan(ClassModel c, Writer declarations, Writer edges) throws IOException {
        String type = c.thisClass().asInternalName();
        declaration(declarations, "class", type, "", "", c.flags().flagsMask());
        if (c.superclass().isPresent()) {
            edges.write(owner(type) + "\textends\t" + owner(c.superclass().get().asInternalName()) + "\n");
        }
        for (var parent : c.interfaces()) {
            edges.write(owner(type) + "\timplements\t" + owner(parent.asInternalName()) + "\n");
        }
        for (var f : c.fields()) {
            declaration(declarations, "field", type, f.fieldName().stringValue(), f.fieldType().stringValue(), f.flags().flagsMask());
        }
        for (var m : c.methods()) {
            String name = m.methodName().stringValue();
            String desc = m.methodType().stringValue();
            declaration(declarations, "method", type, name, desc, m.flags().flagsMask());
            if (m.code().isEmpty()) continue;
            String caller = signature(type, name, desc);
            for (var op : m.code().get()) {
                if (op instanceof InvokeInstruction i) {
                    edges.write(caller + "\t" + i.opcode() + "\t" + target(i.owner().asInternalName(), i.name().stringValue(), i.type().stringValue()) + "\n");
                } else if (op instanceof FieldInstruction f) {
                    edges.write(caller + "\t" + f.opcode() + "\t" + target(f.owner().asInternalName(), f.name().stringValue(), f.type().stringValue()) + "\n");
                } else if (op instanceof InvokeDynamicInstruction d) {
                    edges.write(caller + "\tINVOKEDYNAMIC\t" + d.name().stringValue() + ":" + VersionMap.Tiny.remapDesc(d.type().stringValue(), names.classes) + "\n");
                }
            }
        }
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 3) throw new IllegalArgumentException("GameSurface.java jar mappings|- output-directory");
        var surface = new GameSurface(args[1]);
        Path dir = Files.createDirectories(Path.of(args[2]));
        var parser = ClassFile.of();
        try (var jar = new ZipFile(args[0]);
             var declarations = Files.newBufferedWriter(dir.resolve("declarations.tsv"));
             var edges = Files.newBufferedWriter(dir.resolve("references.tsv"))) {
            var entries = jar.stream().filter(e -> e.getName().endsWith(".class") && !e.getName().startsWith("META-INF/versions/"))
                    .sorted(Comparator.comparing(ZipEntry::getName)).toList();
            if (entries.isEmpty()) throw new IOException("No classes in " + args[0]);
            for (var entry : entries) {
                try (var stream = jar.getInputStream(entry)) {
                    surface.index(parser.parse(stream.readAllBytes()));
                }
            }
            for (var entry : entries) {
                try (var stream = jar.getInputStream(entry)) {
                    surface.scan(parser.parse(stream.readAllBytes()), declarations, edges);
                }
            }
        }
    }
}
