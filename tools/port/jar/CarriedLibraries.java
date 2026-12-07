import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/**
 * Libraries the old release runs with that the new one has not got, nested in the ports that use them. 1.19.3 brought
 * JOML for the game's math; 1.19.2 and older run without it, so a 1.19.3+ mod ported back that names a JOML class (its
 * own math, or a stand-in written with JOML) would stop at its first use. The port links such a mod as if the library
 * were there (JarPort carries the old release's library classes into the new one's snapshot); this makes that true by
 * nesting the old release's own jar of the library in the outermost jar, as the loader's jar-in-jar does for any
 * library a mod ships. A class the new release's game, loader or libraries have is never carried, so a library the
 * loader brings itself (ASM, Mixin) is never nested.
 */
final class CarriedLibraries {

    final JarPort port;

    CarriedLibraries(JarPort port) {
        this.port = port;
    }

    /** Each class carried from a library the new release does not list, with that library. */
    final Map<String, GameDiff.Library> classes = new HashMap<>();

    /** The packages those classes are in, each with a slash at the end (org/joml/): where a class file's names are looked for. */
    final Set<String> packages = new TreeSet<>();

    /** The libraries the jars of the tree being ported name, by artifact, filled by every jar's port and read by the outermost. */
    final Map<String, GameDiff.Library> used = new TreeMap<>();

    /** Where a carried library goes in the outermost jar. */
    static final String HOME = "META-INF/jars/mmt-library-";

    void carried(String name, GameDiff.Library library) {
        if (library == null) {
            return;
        }
        classes.put(name, library);
        packages.add(name.substring(0, name.lastIndexOf('/') + 1));
    }

    /** Notes each carried library a class file names, in a reference or a descriptor (its strings hold class names as they are). */
    void scan(byte[] classFile) {
        if (packages.isEmpty() || classFile == null) {
            return;
        }
        String text = new String(classFile, StandardCharsets.ISO_8859_1);
        for (String pkg : packages) {
            for (int at = text.indexOf(pkg); at >= 0; at = text.indexOf(pkg, at + 1)) {
                int end = at + pkg.length();
                while (end < text.length() && nameChar(text.charAt(end))) {
                    end++;
                }
                GameDiff.Library library = classes.get(text.substring(at, end));
                if (library != null) {
                    used.put(library.artifact(), library);
                }
            }
        }
    }

    /** A character of a class name as a class file writes it (the bytes around a name are lengths and tags, not letters). */
    static boolean nameChar(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '_' || c == '$' || c == '/';
    }

    /** scan, over every class of a jar (a nested jar the tree carries already ported). */
    void scanJar(byte[] jar, String name) throws IOException {
        if (packages.isEmpty()) {
            return;
        }
        for (var e : JarEntries.Unpacked.of(jar, name).files().entrySet()) {
            if (e.getKey().endsWith(".class")) {
                scan(e.getValue());
            }
        }
    }

    /** The version a library's jar is of, from its file name (lib-joml-1.10.5.jar). */
    static String version(GameDiff.Library library) {
        String file = library.jar().getFileName().toString().replaceFirst("\\.jar$", "");
        String name = library.artifact().substring(library.artifact().lastIndexOf('/') + 1);
        int at = file.indexOf(name + "-");
        return at < 0 ? "0" : file.substring(at + name.length() + 1);
    }

    /** The loader's id for a library nested as a mod: its Maven group and name, as Fabric Loom writes it for an included jar (org_joml_joml). */
    static String id(GameDiff.Library library) {
        return library.artifact().replaceAll("[^A-Za-z0-9]", "_").toLowerCase(Locale.ROOT);
    }

    static String path(GameDiff.Library library) {
        String name = library.artifact().substring(library.artifact().lastIndexOf('/') + 1);
        return HOME + name + "-" + version(library) + ".jar";
    }

    /**
     * Nests each used library the written jar does not hold yet (a port across several updates nested it on an earlier
     * step), listed in its metadata as carryTypes lists the stand-in types. A library of the tree's that the loader
     * cannot be told of (no Fabric metadata, no NeoForge jar list to add to) is reported.
     */
    void nest(JarPort.Mod mod, Map<String, byte[]> written, Map<String, Long> times, boolean fabric) throws IOException {
        for (GameDiff.Library library : used.values()) {
            String path = path(library);
            if (written.containsKey(path)) {
                continue;
            }
            String version = version(library);
            if (fabric) {
                byte[] meta = written.get("fabric.mod.json");
                Map<String, Object> fmj = Json.object(Json.parse(new String(meta, StandardCharsets.UTF_8)));
                List<Object> jars = new ArrayList<>(fmj.get("jars") instanceof List<?> l ? l : List.of());
                jars.add(new LinkedHashMap<>(Map.of("file", path)));
                fmj.put("jars", jars);
                written.put("fabric.mod.json", Json.write(fmj).getBytes(StandardCharsets.UTF_8));
            } else {
                byte[] list = written.get("META-INF/jarjar/metadata.json");
                Map<String, Object> meta = list == null ? new LinkedHashMap<>() : Json.object(Json.parse(new String(list, StandardCharsets.UTF_8)));
                List<Object> jars = new ArrayList<>(meta.get("jars") instanceof List<?> l ? l : List.of());
                Map<String, Object> jar = new LinkedHashMap<>();
                Map<String, Object> identifier = new LinkedHashMap<>();
                String artifact = library.artifact();
                identifier.put("group", artifact.substring(0, artifact.lastIndexOf('/')).replace('/', '.'));
                identifier.put("artifact", artifact.substring(artifact.lastIndexOf('/') + 1));
                Map<String, Object> range = new LinkedHashMap<>();
                range.put("range", "[" + version + ",)");
                range.put("artifactVersion", version);
                jar.put("identifier", identifier);
                jar.put("version", range);
                jar.put("path", path);
                jar.put("isObfuscated", false);
                jars.add(jar);
                meta.put("jars", jars);
                written.put("META-INF/jarjar/metadata.json", Json.write(meta).getBytes(StandardCharsets.UTF_8));
            }
            written.put(path, jar(library, version));
            times.put(path, 0L);
            mod.change("library carried: " + library.artifact() + " " + version + " (" + port.b.version + " runs without it)");
        }
    }

    /** The library's own jar with what the loader needs to load it as a library: Fabric's metadata, NeoForge's library manifest line. */
    static byte[] jar(GameDiff.Library library, String version) throws IOException {
        Map<String, byte[]> files = new LinkedHashMap<>();
        try (ZipInputStream in = new ZipInputStream(Files.newInputStream(library.jar()))) {
            for (ZipEntry e; (e = in.getNextEntry()) != null;) {
                if (!e.isDirectory() && !e.getName().matches("META-INF/[^/]+\\.(SF|RSA|DSA|EC)")) {
                    files.put(e.getName(), in.readAllBytes());
                }
            }
        }
        String manifest = files.containsKey("META-INF/MANIFEST.MF") ? new String(JarEntries.unsigned(files.get("META-INF/MANIFEST.MF")), StandardCharsets.UTF_8) : "Manifest-Version: 1.0\n";
        if (!manifest.contains("FMLModType:")) {
            manifest = manifest.stripTrailing() + "\nFMLModType: GAMELIBRARY\n";
        }
        files.put("META-INF/MANIFEST.MF", manifest.replace("\r\n", "\n").getBytes(StandardCharsets.UTF_8));
        files.put("fabric.mod.json", ("{\"schemaVersion\": 1, \"id\": \"" + id(library) + "\", \"version\": \"" + version + "\", \"name\": \""
            + library.artifact().substring(library.artifact().lastIndexOf('/') + 1) + "\"}").getBytes(StandardCharsets.UTF_8));
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(buffer)) {
            Set<String> folders = new HashSet<>();
            for (var e : files.entrySet()) {
                JarEntries.folders(out, folders, e.getKey(), Map.of());
                ZipEntry entry = new ZipEntry(e.getKey());
                entry.setTime(0L);
                out.putNextEntry(entry);
                out.write(e.getValue());
                out.closeEntry();
            }
        }
        return buffer.toByteArray();
    }
}
