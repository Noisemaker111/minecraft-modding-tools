import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

/**
 * What each jar in a pack declares, read the way its loader reads it: Forge's and NeoForge's mods.toml and
 * neoforge.mods.toml, Fabric's fabric.mod.json and Quilt's quilt.mod.json, with the mods bundled inside (Forge's
 * jarjar, Fabric's and Quilt's jars). Only the metadata the pack's loader reads counts; a jar that has only another
 * loader's metadata is recorded as foreign. Also an index from class package and mixin config to jar, so a crash can be
 * traced back to the mod whose code it ran.
 */
final class PackMods {

    private PackMods() {}

    record Provider(String jar, String version, boolean bundled, String format) {}

    /** kind: "required" (the loader refuses to start without it), "breaks" (refuses to start with it). */
    record Dependency(String owner, String id, List<String> ranges, String format, String kind) {}

    static final class Scan {

        /** Mod id to the jars that provide it (bundled copies included). */
        final Map<String, List<Provider>> providers = new TreeMap<>();
        final List<Dependency> dependencies = new ArrayList<>();
        /** What a mod requires on the client only (a mods.toml dependency with side CLIENT): no server asks for it. */
        final List<Dependency> clientDependencies = new ArrayList<>();
        /** Jar to the metadata files of other loaders it carries, when it has none of the pack's loader. */
        final Map<String, List<String>> foreign = new TreeMap<>();
        /** Jars with no loader metadata at all. */
        final List<String> notMods = new ArrayList<>();
        /** Jars that plug into the loader itself (language providers, mod locators such as Connector), with no mod metadata of their own. */
        final List<String> plugins = new ArrayList<>();
        final List<String> unreadable = new ArrayList<>();
        /** Jar to side, when its own metadata says it is client- or server-only (Fabric's "environment"). */
        final Map<String, String> sides = new TreeMap<>();
        /** Class package to the jar its classes are in. */
        final Map<String, String> packages = new HashMap<>();
        /** Mixin config file name to its jar. */
        final Map<String, String> mixins = new TreeMap<>();
        /** Look and drop files (blockstates, models, textures, loot tables) to the jars that ship them. */
        final Map<String, List<String>> blockFiles = new TreeMap<>();
        /** English block name to the block ids that carry it. */
        final Map<String, Set<String>> blockNames = new TreeMap<>();
        /** Jar to the Java release its newest class needs (class file version 52 is Java 8). */
        final Map<String, Integer> java = new TreeMap<>();

        /** The top-level jar's main mod ids. */
        List<String> idsOf(String jar) {
            List<String> ids = new ArrayList<>();
            for (var entry : providers.entrySet()) for (Provider p : entry.getValue()) if (
                p.jar().equals(jar) && !p.bundled()
            ) ids.add(entry.getKey());
            return ids;
        }

        /** The version the loader will use for an id: the highest one found anywhere, bundled or not. */
        Provider used(String id) {
            List<Provider> found = providers.get(id);
            if (found == null || found.isEmpty()) return null;
            return found.stream().max((a, b) -> Versions.compare(a.version(), b.version())).get();
        }
    }

    static final List<String> FORMATS = List.of(
        "META-INF/neoforge.mods.toml",
        "META-INF/mods.toml",
        "quilt.mod.json",
        "fabric.mod.json"
    );
    static final Pattern LOOK = Pattern.compile(
        "assets/[^/]+/(blockstates/.+\\.json|models/(block|item)/.+\\.json|textures/(block|item)/.+\\.png)|data/[^/]+/loot_tables?/blocks/.+\\.json"
    );
    static final Pattern BLOCK_KEY = Pattern.compile("block\\.([a-z0-9_\\-]+)\\.([a-z0-9_/]+)");
    static final Pattern KEY = Pattern.compile("^\\s*([A-Za-z]+)\\s*=\\s*[\"']?([^\"'#]*)[\"']?");

    /** Every jar in the pack, read with the metadata files the loader reads (most preferred first). */
    static Scan scan(List<PackCheck.Mod> mods, List<String> metadata) {
        Scan scan = new Scan();
        for (PackCheck.Mod mod : mods) {
            if (!mod.file().endsWith(".jar")) continue;
            try (var zip = new ZipFile(mod.jar().toFile())) {
                read(zip, mod.file(), false, metadata, scan);
                index(zip, mod.file(), scan);
            } catch (IOException unreadable) {
                scan.unreadable.add(mod.file() + ": " + unreadable.getMessage());
            }
        }
        return scan;
    }

    static void index(ZipFile zip, String jar, Scan scan) {
        var entries = zip.entries();
        while (entries.hasMoreElements()) {
            ZipEntry entry = entries.nextElement();
            String name = entry.getName();
            if (name.endsWith(".class") && !name.startsWith("META-INF/") && name.indexOf('/') > 0) {
                scan.packages.putIfAbsent(name.substring(0, name.lastIndexOf('/')).replace('/', '.'), jar);
                try (var in = zip.getInputStream(entry)) {
                    byte[] head = in.readNBytes(8);
                    if (head.length == 8 && (head[0] & 0xff) == 0xca && (head[1] & 0xff) == 0xfe) {
                        scan.java.merge(jar, ((head[6] & 0xff) << 8 | (head[7] & 0xff)) - 44, Math::max);
                    }
                } catch (IOException unreadable) {
                    // a class the JVM cannot read either: the start says so
                }
                continue;
            }
            if (LOOK.matcher(name).matches()) scan.blockFiles.computeIfAbsent(name, k -> new ArrayList<>()).add(jar);
            if (name.matches("assets/[^/]+/lang/en_us\\.json")) try (var in = zip.getInputStream(entry)) {
                if (Json.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8)) instanceof Map<?, ?> lang) {
                    for (var line : lang.entrySet()) {
                        Matcher block = BLOCK_KEY.matcher(String.valueOf(line.getKey()));
                        if (!block.matches() || !(line.getValue() instanceof String shown) || shown.isBlank()) continue;
                        scan.blockNames
                            .computeIfAbsent(shown.strip().toLowerCase(Locale.ROOT), k -> new TreeSet<>())
                            .add(block.group(1) + ":" + block.group(2));
                    }
                }
            } catch (IOException | RuntimeException unreadable) {
                /* a lang file that is not JSON: the game skips it too */
            }
        }
    }

    /** One jar (or a jar bundled in one): its mods, dependencies, mixin configs and the jars inside it. */
    static void read(ZipFile zip, String owner, boolean bundled, List<String> metadata, Scan scan) throws IOException {
        String format = null;
        for (String file : metadata) if (zip.getEntry(file) != null) {
            format = file;
            break;
        }
        String manifestVersion = "", modType = "null", embedded = "null";
        ZipEntry manifest = zip.getEntry("META-INF/MANIFEST.MF");
        if (manifest != null) try (var in = zip.getInputStream(manifest)) {
            var attributes = new java.util.jar.Manifest(in).getMainAttributes();
            manifestVersion = Objects.requireNonNullElse(attributes.getValue("Implementation-Version"), "");
            modType = String.valueOf(attributes.getValue("FMLModType"));
            embedded = String.valueOf(attributes.getValue("Embedded-Dependencies-Mod"));
            String configs = attributes.getValue("MixinConfigs");
            if (configs != null && !bundled) for (String c : configs.split(",")) if (!c.isBlank()) scan.mixins.put(c.strip(), owner);
        }
        if (format == null) {
            if (bundled) return;
            List<String> others = new ArrayList<>();
            for (String file : FORMATS) if (zip.getEntry(file) != null) others.add(file);
            boolean plugin = !modType.equals("null") || zip.stream().anyMatch(PackMods::loaderService);
            if (plugin) {
                // A loader plugin or library: its own mod, if it carries one, is a jar inside it (Connector's
                // Embedded-Dependencies-Mod, or Kotlin for Forge's kffmod in its jarjar list), and Forge loads it from there.
                scan.plugins.add(owner);
                List<String> inside = new ArrayList<>(jarjar(zip));
                if (!embedded.equals("null")) inside.add(embedded);
                nestedRead(zip, owner, inside, metadata, scan);
            } else if (others.isEmpty()) scan.notMods.add(owner);
            else scan.foreign.put(owner, others);
            return;
        }
        String text = new String(zip.getInputStream(zip.getEntry(format)).readAllBytes(), StandardCharsets.UTF_8);
        List<String> nested = new ArrayList<>();
        if (format.endsWith(".toml")) toml(text, owner, bundled, format, manifestVersion, scan);
        else if (format.equals("fabric.mod.json")) fabric(text, owner, bundled, scan, nested);
        else quilt(text, owner, bundled, scan, nested);
        nested.addAll(jarjar(zip));
        nestedRead(zip, owner, nested, metadata, scan);
    }

    /** The jars Forge's and NeoForge's jar-in-jar list (META-INF/jarjar/metadata.json) names. */
    static List<String> jarjar(ZipFile zip) throws IOException {
        List<String> paths = new ArrayList<>();
        ZipEntry list = zip.getEntry("META-INF/jarjar/metadata.json");
        if (list == null) return paths;
        try (var in = zip.getInputStream(list)) {
            if (!(lenient(new String(in.readAllBytes(), StandardCharsets.UTF_8)) instanceof Map<?, ?> meta) || !(meta.get("jars") instanceof List<?> jars)) return paths;
            for (Object j : jars) if (j instanceof Map<?, ?> entry && entry.get("path") != null) paths.add(String.valueOf(entry.get("path")));
        }
        return paths;
    }

    static void nestedRead(ZipFile zip, String owner, List<String> nested, List<String> metadata, Scan scan) throws IOException {
        for (String path : nested) {
            ZipEntry inner = zip.getEntry(path);
            if (inner == null) {
                continue;
            }
            byte[] bytes;
            try (var in = zip.getInputStream(inner)) {
                bytes = in.readAllBytes();
            }
            readNested(bytes, owner + "!" + path.substring(path.lastIndexOf('/') + 1), metadata, scan);
        }
    }

    /** Reads a bundled jar directly in memory via ZipInputStream (zero temp files on disk). */
    static void readNested(byte[] jarBytes, String owner, List<String> metadata, Scan scan) throws IOException {
        String manifestVersion = "";
        Map<String, String> foundMeta = new HashMap<>();
        String jarjarText = null;
        Map<String, byte[]> innerJars = null;
        try (var zin = new ZipInputStream(new ByteArrayInputStream(jarBytes))) {
            for (ZipEntry entry; (entry = zin.getNextEntry()) != null; ) {
                if (entry.isDirectory()) {
                    continue;
                }
                String name = entry.getName();
                if (name.equals("META-INF/MANIFEST.MF")) {
                    var attributes = new java.util.jar.Manifest(zin).getMainAttributes();
                    manifestVersion = Objects.requireNonNullElse(attributes.getValue("Implementation-Version"), "");
                } else if (metadata.contains(name)) {
                    foundMeta.put(name, new String(zin.readAllBytes(), StandardCharsets.UTF_8));
                } else if (name.equals("META-INF/jarjar/metadata.json")) {
                    jarjarText = new String(zin.readAllBytes(), StandardCharsets.UTF_8);
                } else if (name.endsWith(".jar")) {
                    if (innerJars == null) {
                        innerJars = new HashMap<>();
                    }
                    innerJars.put(name, zin.readAllBytes());
                }
            }
        } catch (ZipException notJar) {
            return;
        }
        String format = null;
        for (String file : metadata) {
            if (foundMeta.containsKey(file)) {
                format = file;
                break;
            }
        }
        if (format == null) {
            return;
        }
        String text = foundMeta.get(format);
        List<String> nested = new ArrayList<>();
        if (format.endsWith(".toml")) {
            toml(text, owner, true, format, manifestVersion, scan);
        } else if (format.equals("fabric.mod.json")) {
            fabric(text, owner, true, scan, nested);
        } else {
            quilt(text, owner, true, scan, nested);
        }
        if (jarjarText != null) {
            if (lenient(jarjarText) instanceof Map<?, ?> meta && meta.get("jars") instanceof List<?> jars) {
                for (Object j : jars) {
                    if (j instanceof Map<?, ?> entry && entry.get("path") != null) {
                        nested.add(String.valueOf(entry.get("path")));
                    }
                }
            }
        }
        if (innerJars != null) {
            for (String path : nested) {
                byte[] child = innerJars.get(path);
                if (child != null) {
                    readNested(child, owner + "!" + path.substring(path.lastIndexOf('/') + 1), metadata, scan);
                }
            }
        }
    }

    /** Fast peek at a jar's own fabric.mod.json environment ("client" or "server"), or null if unspecified/not Fabric. */
    static String declaredEnvironment(Path jar) {
        try (var zip = new ZipFile(jar.toFile())) {
            ZipEntry fabric = zip.getEntry("fabric.mod.json");
            if (fabric == null) {
                return null;
            }
            String text;
            try (var in = zip.getInputStream(fabric)) {
                text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
            var meta = Json.object(lenient(text));
            String env = Json.text(meta, "environment", "*");
            return env.equals("client") || env.equals("server") ? env : null;
        } catch (IOException | RuntimeException ignored) {
            return null;
        }
    }

    /** A service file that plugs into Forge's or NeoForge's loader (a language provider, mod locator or transformer). */
    static boolean loaderService(ZipEntry entry) {
        String name = entry.getName();
        return name.startsWith("META-INF/services/cpw.mods") ||
            name.startsWith("META-INF/services/net.minecraftforge") ||
            name.startsWith("META-INF/services/net.neoforged");
    }

    static final Pattern INLINE_TABLES = Pattern.compile("(?m)^[ \\t]*([\\w.\\-]+)[ \\t]*=[ \\t]*(?=\\[\\s*\\{)");
    static final Pattern HEADER = Pattern.compile("(?m)^[ \\t]*\\[");

    /**
     * The text with each top-level array of inline tables (`mods = [ { modId = 'a', version = '1' } ]`, which is how
     * Modrinth writes the metadata of a data pack it wraps as a mod) written as the [[mods]] blocks the line reader
     * knows. The blocks go at the end, where no later key joins them. An array it cannot read to its end is left as it is.
     */
    static String blocks(String text) {
        Matcher header = HEADER.matcher(text);
        int top = header.find() ? header.start() : text.length();
        StringBuilder kept = new StringBuilder(), blocks = new StringBuilder();
        Matcher array = INLINE_TABLES.matcher(text);
        int from = 0;
        while (array.find(from) && array.start() < top) {
            StringBuilder written = new StringBuilder();
            int end = tables(text, array.end(), array.group(1), written);
            if (end < 0) break;
            blocks.append(written);
            kept.append(text, from, array.start());
            from = end;
        }
        return blocks.isEmpty() ? text : kept.append(text.substring(from)).append('\n').append(blocks).toString();
    }

    /** Writes the inline tables of the array that opens at open as [[name]] blocks, a key a line. Returns the index after the array's end, -1 when it has none. */
    static int tables(String text, int open, String name, StringBuilder blocks) {
        int depth = 0, item = -1;
        for (int i = open + 1; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '"' || c == '\'') {
                // A quoted value: its commas and brackets are text. Only a double-quoted one has escapes.
                for (i++; i < text.length() && text.charAt(i) != c; i++) if (c == '"' && text.charAt(i) == '\\') i++;
                continue;
            }
            if (c == '#' && depth == 0) {
                i = text.indexOf('\n', i) < 0 ? text.length() : text.indexOf('\n', i);
                continue;
            }
            boolean ends = depth == 1 && (c == ',' || c == '}');
            if (c == '{' && depth == 0) {
                blocks.append("[[").append(name).append("]]\n");
                item = i + 1;
            }
            if (ends && !text.substring(item, i).isBlank()) blocks.append(text.substring(item, i).strip()).append('\n');
            if (ends) item = i + 1;
            if (c == ']' && depth == 0) return i + 1;
            if (c == '{' || c == '[') depth++;
            if (c == '}' || c == ']') depth--;
        }
        return -1;
    }

    /** mods.toml and neoforge.mods.toml, line by line: [[mods]], [[dependencies.X]] and [[mixins]]. */
    static void toml(String text, String owner, boolean bundled, String format, String jarVersion, Scan scan) {
        String section = "", modId = null, dependency = null, range = "", type = "", side = "";
        boolean mandatory = false;
        List<String> lines = new ArrayList<>(blocks(text).lines().toList());
        lines.add("[[end]]");
        for (String raw : lines) {
            String line = raw.strip();
            if (line.startsWith("[")) {
                if (dependency != null) {
                    boolean server = !side.equalsIgnoreCase("CLIENT");
                    if (mandatory || type.equalsIgnoreCase("required")) (server ? scan.dependencies : scan.clientDependencies).add(
                        new Dependency(owner, dependency, List.of(range), format, "required")
                    );
                    if (server && type.equalsIgnoreCase("incompatible")) scan.dependencies.add(
                        new Dependency(owner, dependency, List.of(range.isEmpty() ? "*" : range), format, "breaks")
                    );
                }
                if (modId != null) {
                    // A [[mods]] block without a version line: the jar's own version.
                    scan.providers.computeIfAbsent(modId, k -> new ArrayList<>()).add(new Provider(owner, jarVersion, bundled, format));
                    modId = null;
                }
                // "[[mods]] #mandatory" is how Forge's template writes it: the comment is not part of the name.
                section = line.replaceFirst("\\s*#.*$", "");
                dependency = null;
                mandatory = false;
                range = "";
                type = "";
                side = "";
                continue;
            }
            Matcher match = KEY.matcher(line);
            if (!match.find()) continue;
            String key = match.group(1), value = match.group(2).strip();
            if (section.equals("[[mods]]") && key.equals("modId")) modId = value;
            if (section.equals("[[mods]]") && key.equals("version") && modId != null) {
                String version = value.equals("${file.jarVersion}") ? jarVersion : value;
                scan.providers.computeIfAbsent(modId, k -> new ArrayList<>()).add(new Provider(owner, version, bundled, format));
                modId = null;
            }
            if (section.equals("[[mixins]]") && key.equals("config") && !bundled) scan.mixins.put(value, owner);
            if (section.startsWith("[[dependencies")) {
                if (key.equals("modId")) dependency = value;
                if (key.equals("mandatory")) mandatory = value.equals("true");
                if (key.equals("type")) type = value;
                if (key.equals("versionRange")) range = value;
                if (key.equals("side")) side = value;
            }
        }
    }

    static void fabric(String text, String owner, boolean bundled, Scan scan, List<String> nested) {
        var meta = Json.object(lenient(text));
        String id = Json.text(meta, "id", ""), version = Json.text(meta, "version", "");
        if (id.isEmpty()) return;
        scan.providers.computeIfAbsent(id, k -> new ArrayList<>()).add(new Provider(owner, version, bundled, "fabric.mod.json"));
        for (Object alias : Json.array(meta.getOrDefault("provides", List.of()))) scan.providers
            .computeIfAbsent(String.valueOf(alias), k -> new ArrayList<>())
            .add(new Provider(owner, version, bundled, "fabric.mod.json"));
        if (!bundled) {
            String environment = Json.text(meta, "environment", "*");
            if (environment.equals("client") || environment.equals("server")) scan.sides.put(owner, environment);
            for (Object m : Json.array(meta.getOrDefault("mixins", List.of()))) {
                if (m instanceof String config) scan.mixins.put(config, owner);
                else if (m instanceof Map<?, ?> config) scan.mixins.put(String.valueOf(config.get("config")), owner);
            }
        }
        for (String kind : List.of("depends", "breaks")) for (var entry : Json.object(meta.getOrDefault(kind, Map.of())).entrySet()) {
            List<String> ranges = new ArrayList<>();
            if (entry.getValue() instanceof List<?> list) for (Object r : list) ranges.add(String.valueOf(r));
            else ranges.add(String.valueOf(entry.getValue()));
            scan.dependencies.add(
                new Dependency(owner, entry.getKey(), ranges, "fabric.mod.json", kind.equals("depends") ? "required" : "breaks")
            );
        }
        for (Object j : Json.array(meta.getOrDefault("jars", List.of()))) nested.add(Json.text(Json.object(j), "file", ""));
    }

    static void quilt(String text, String owner, boolean bundled, Scan scan, List<String> nested) {
        var meta = Json.object(Json.object(lenient(text)).get("quilt_loader"));
        String id = Json.text(meta, "id", ""), version = Json.text(meta, "version", "");
        if (id.isEmpty()) return;
        scan.providers.computeIfAbsent(id, k -> new ArrayList<>()).add(new Provider(owner, version, bundled, "quilt.mod.json"));
        for (Object p : Json.array(meta.getOrDefault("provides", List.of()))) {
            String alias = p instanceof Map<?, ?> m ? String.valueOf(m.get("id")) : String.valueOf(p);
            scan.providers.computeIfAbsent(alias, k -> new ArrayList<>()).add(new Provider(owner, version, bundled, "quilt.mod.json"));
        }
        Object mixin = Json.object(lenient(text)).get("mixin");
        if (!bundled) for (Object m : mixin instanceof List<?> list ? list : mixin == null ? List.of() : List.of(mixin)) scan.mixins.put(
            String.valueOf(m),
            owner
        );
        for (String kind : List.of("depends", "breaks")) for (Object d : Json.array(meta.getOrDefault(kind, List.of()))) {
            String dependency;
            List<String> ranges = new ArrayList<>();
            boolean optional = false;
            if (d instanceof Map<?, ?> m) {
                dependency = String.valueOf(m.get("id"));
                optional = Boolean.TRUE.equals(m.get("optional"));
                ranges.addAll(quiltRanges(m.get("versions")));
            } else dependency = String.valueOf(d);
            if (ranges.isEmpty()) ranges.add("*");
            if (dependency.contains(":")) dependency = dependency.substring(dependency.indexOf(':') + 1);
            if (!optional) scan.dependencies.add(
                new Dependency(owner, dependency, ranges, "quilt.mod.json", kind.equals("depends") ? "required" : "breaks")
            );
        }
        for (Object j : Json.array(meta.getOrDefault("jars", List.of()))) nested.add(String.valueOf(j));
    }

    /**
     * Why a jar cannot run on a server, read from its code: a Fabric or Quilt server entrypoint (fabric.mod.json "main" or
     * "server", quilt.mod.json "init" or "server_init") that, as it is loaded and initialised (its supertypes, constructor,
     * static initialiser and onInitialize methods), reaches a game class the server does not have. The loader then stops
     * at start-up with NoClassDefFoundError. Null when no entrypoint does. Forge's @Mod classes are not read: they name
     * client classes in handlers that a Dist check keeps a server from running.
     */
    static String clientCode(Path jar, java.util.function.Predicate<String> clientOnly) {
        try (var zip = new ZipFile(jar.toFile())) {
            Map<String, List<Object>> entrypoints = new LinkedHashMap<>();
            ZipEntry fabric = zip.getEntry("fabric.mod.json"), quilt = zip.getEntry("quilt.mod.json");
            if (fabric != null) {
                var meta = Json.object(lenient(new String(zip.getInputStream(fabric).readAllBytes(), StandardCharsets.UTF_8)));
                var points = Json.object(meta.getOrDefault("entrypoints", Map.of()));
                for (String stage : List.of("main", "server")) entrypoints.put(stage, Json.array(points.getOrDefault(stage, List.of())));
            } else if (quilt != null) {
                var meta = Json.object(Json.object(lenient(new String(zip.getInputStream(quilt).readAllBytes(), StandardCharsets.UTF_8))).get("quilt_loader"));
                var points = Json.object(meta.getOrDefault("entrypoints", Map.of()));
                for (String stage : List.of("init", "server_init")) {
                    Object value = points.get(stage);
                    entrypoints.put(stage, value instanceof List<?> list ? Json.array(list) : value == null ? List.of() : List.of(value));
                }
            }
            for (var stage : entrypoints.entrySet()) for (Object point : stage.getValue()) {
                String type = point instanceof Map<?, ?> m ? String.valueOf(m.get("value")) : String.valueOf(point);
                if (type.contains("::")) type = type.substring(0, type.indexOf("::"));
                ZipEntry entry = zip.getEntry(type.replace('.', '/') + ".class");
                if (entry == null) continue;
                ClassRefs refs = ClassRefs.read(zip.getInputStream(entry).readAllBytes());
                List<String> client = refs.touched(m -> m.equals("<init>") || m.equals("<clinit>") || m.startsWith("onInitialize"))
                    .stream()
                    .filter(clientOnly)
                    .sorted()
                    .toList();
                if (!client.isEmpty()) return "its " + stage.getKey() + " entrypoint " + type + " reaches client-only game classes: " +
                    String.join(", ", client.subList(0, Math.min(3, client.size())));
            }
        } catch (IOException | RuntimeException unreadable) {
            return null;
        }
        return null;
    }

    /** Mod metadata is often written by hand: a JSON reader that fails would hide the mod, so a broken file reads as empty. */
    static Object lenient(String text) {
        String plain = text.replaceFirst("^\uFEFF", "");
        try {
            return Json.parse(plain);
        } catch (RuntimeException unreadable) {
            // Fabric's reader takes a raw line break or tab inside a string (Astral Vinery 1.2.0's description has them).
            try {
                return Json.parse(escapeInStrings(plain));
            } catch (RuntimeException stillUnreadable) {
                return Map.of();
            }
        }
    }

    /** Raw line breaks and tabs inside JSON strings, escaped; everything outside strings is left as it is. */
    static String escapeInStrings(String text) {
        StringBuilder out = new StringBuilder(text.length());
        boolean inString = false, escaped = false;
        for (char c : text.toCharArray()) {
            if (inString && !escaped && (c == '\n' || c == '\r' || c == '\t')) {
                out.append(c == '\n' ? "\\n" : c == '\r' ? "\\r" : "\\t");
                continue;
            }
            if (inString && !escaped && c == '\\') escaped = true;
            else {
                if (c == '"' && !escaped) inString = !inString;
                escaped = false;
            }
            out.append(c);
        }
        return out.toString();
    }

    /**
     * A quilt.mod.json "versions" as the alternatives accepts() tries: a string; an array, any of whose entries may match;
     * {"any": [...]}, the same; or {"all": [...]}, whose constraints must all hold, as one space-separated range.
     */
    static List<String> quiltRanges(Object versions) {
        List<String> out = new ArrayList<>();
        if (versions == null) return out;
        if (versions instanceof List<?> list) for (Object r : list) out.addAll(quiltRanges(r));
        else if (versions instanceof Map<?, ?> m && m.get("any") instanceof List<?> any) for (Object r : any) out.addAll(quiltRanges(r));
        else if (versions instanceof Map<?, ?> m && m.get("all") instanceof List<?> all) {
            List<String> each = new ArrayList<>();
            for (Object r : all) each.add(String.valueOf(r));
            out.add(String.join(" ", each));
        } else out.add(String.valueOf(versions));
        return out;
    }

    /** Fabric and Quilt compare versions as SemVer, where build metadata (after "+") never counts: 0.5.11+mc1.21 is 0.5.11. */
    static String semantic(String version) {
        int plus = version.indexOf('+');
        return plus > 0 ? version.substring(0, plus) : version;
    }

    /** Does a version satisfy a dependency's ranges? Maven ranges ([1,2)) for .toml, Fabric/Quilt predicates otherwise; any range may match. */
    static boolean accepts(Dependency dependency, String version) {
        for (String range : dependency.ranges()) {
            String r = range.strip();
            if (r.isEmpty() || r.equals("*")) return true;
            if (dependency.format().endsWith(".toml")) {
                try {
                    if (MavenRange.own(r, version)) return true;
                } catch (RuntimeException unreadable) {
                    return true;
                }
            } else if (Versions.matches(r.replaceAll("\\+[^\\s]*", ""), semantic(version))) return true;
        }
        return false;
    }
}
