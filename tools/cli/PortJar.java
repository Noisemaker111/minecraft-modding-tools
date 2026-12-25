import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

/**
 * mmt port --jar: a compiled mod moved to another release with tools/port/jar/JarPort.java, for everyone who has only the .jar.
 * No source and no build: the mod's classes are relinked against the new release (GameDiff's route map from the game's
 * own jars), its metadata asks for the new release, and what does not link is named rather than guessed.
 */
final class PortJar {

    private PortJar() {}

    static Map<String, Object> run(Path home, Mmt.Options options, Mmt.Report report) throws Exception {
        Path jar = Path.of(options.get("jar", "")).toAbsolutePath().normalize();
        if (!Files.isRegularFile(jar) || !jar.toString().toLowerCase(Locale.ROOT).endsWith(".jar")) {
            throw new IllegalArgumentException("--jar needs a mod's .jar file; " + jar + " is not one.");
        }
        String to = options.get("to", "");
        if (to.isBlank()) {
            throw new IllegalArgumentException("mmt port --jar needs --to VERSION, the Minecraft release to move the mod to.");
        }
        String toml = metadata(jar);
        String fabric = toml == null ? entry(jar, "fabric.mod.json") : null;
        if (toml == null && fabric == null) {
            throw new IllegalArgumentException(
                jar.getFileName() + " has no META-INF/neoforge.mods.toml or fabric.mod.json. mmt port --jar moves NeoForge mods " +
                "from 1.20.5 on and Fabric mods from 1.14.4 on; for older Forge mods, port their source with --root."
            );
        }
        String loader = fabric != null ? "fabric" : "neoforge";
        String from = options.get("from", "");
        if (from.isBlank()) {
            from = builtOn(entry(jar, "META-INF/MANIFEST.MF"));
        }
        if (from == null || from.isBlank()) {
            from = fabric != null ? fabricBuiltFor(fabric) : builtFor(toml, Route.releases(home));
        }
        if (from == null) {
            throw new IllegalArgumentException(
                jar.getFileName() + " does not say which one Minecraft release it was built for: its manifest records none and its "
                + "metadata allows several. Add --from VERSION."
            );
        }
        String first = fabric != null ? "1.14.4" : "1.20.5";
        if (Versions.compare(from, first) < 0 || Versions.compare(to, first) < 0) {
            throw new IllegalArgumentException(fabric != null
                ? "mmt port --jar moves Fabric mods between 1.14.4 and newer releases (Fabric's intermediary names, or Mojang's from 26.1)."
                : "mmt port --jar moves NeoForge mods between 1.20.5 and newer releases (Mojang's names at run time).");
        }
        var blocked = Route.blocked(home, from, to);
        if (blocked != null) {
            throw new IllegalArgumentException(String.valueOf(blocked.getOrDefault("details", blocked.get("reason"))));
        }
        Path out = options.values.containsKey("out")
            ? Path.of(options.get("out", "")).toAbsolutePath().normalize()
            : jar.resolveSibling(outName(jar.getFileName().toString(), from, to));
        if (out.equals(jar)) {
            throw new IllegalArgumentException("--out is the jar being ported; give another file.");
        }

        Runtimes.Jdk jdk = Runtimes.ensureAtLeast(home, 25);
        Path classes = compile(home, jdk, report);
        String cp = classes + File.pathSeparator + home.resolve("tools/perf/lib/asm-9.9.jar") + File.pathSeparator + home.resolve("tools/perf/lib/asm-commons-9.9.jar");
        Path cache = Path.of(System.getProperty("user.home"), ".mmt", "jar-port");
        Route route = Route.plan(home, from, to);
        if (route == null) {
            throw new IllegalArgumentException("mmt's change index does not cover Minecraft " + from + " to " + to
                + ": it covers releases up to " + Route.newest(home) + ". Update mmt for a newer release; snapshots and pre-releases are not ported. Nothing was changed.");
        }
        List<String> chain = route.versions;
        Path fixes = home.resolve("knowledge/fixes.json");
        // Where the port stops on the way: each update with stand-ins is crossed on its own (JarPort.hops).
        var planned = Run.command(List.of(jdk.java().toString(), "-cp", cp, "JarPort", "--hops", "--chain", String.join(",", chain), "--fixes", fixes.toString(), "--loader", loader),
            report.root, Map.of(), report.log("jar-port-hops"), 60);
        List<String> stops = Files.readAllLines(planned.log()).stream().map(String::strip).filter(l -> l.matches("[\\w.,-]+")).reduce((x, y) -> y)
            .map(l -> List.of(l.split(","))).orElse(List.of());
        if (planned.exit() != 0 || stops.size() < 2 || !stops.get(0).equals(from) || !stops.get(stops.size() - 1).equals(to)) {
            throw new IOException("The steps of the port from " + from + " to " + to + " could not be planned. " + Run.tail(planned.log()));
        }
        // The map reads the loader's own classes too (Exposure, ModNames) and carries learned expressions (FixExpr).
        String differ = Fingerprints.files(JavaTools.portSources(home, "learn", "names"));
        List<String> command = new ArrayList<>(List.of(jdk.java().toString(), "-Xmx6g", "-cp", cp, "JarPort", "--from", from, "--to", to, "--loader", loader, "--runtime-names"));
        if (stops.size() > 2) {
            command.addAll(List.of("--via", String.join(",", stops.subList(1, stops.size() - 1))));
        }
        for (int i = 0; i + 1 < stops.size(); i++) {
            List<String> step = chain.subList(chain.indexOf(stops.get(i)), chain.indexOf(stops.get(i + 1)) + 1);
            Path map = cache.resolve("maps").resolve(loader + "-" + String.join("_", step) + "-" + differ + ".json");
            if (!Files.isRegularFile(map)) {
                Files.createDirectories(map.getParent());
                List<String> differCommand = new ArrayList<>(List.of(jdk.java().toString(), "-Xmx6g", "-cp", cp, "GameDiff", "--chain", String.join(",", step), "--out", map.toString()));
                // Fabric's map is learned with Fabric API's own code as NeoForge's is with NeoForge's, as the scoreboard builds it.
                differCommand.addAll(List.of("--loader", loader));
                var diff = Run.command(differCommand, report.root, Map.of(), report.log("route-map"), 900);
                report.stage("route-map", diff, Map.of("chain", step));
                if (diff.exit() != 0) {
                    throw new IOException("The game's change map from " + step.get(0) + " to " + step.get(step.size() - 1) + " could not be made. " + Run.tail(diff.log()));
                }
            }
            command.addAll(List.of("--map", map.toString()));
        }
        Path receipt = report.directory.resolve("jar-port.json");
        Files.createDirectories(receipt.getParent());
        command.addAll(List.of("--fixes", fixes.toString(), "--out", out.toString(), "--report", receipt.toString(), jar.toString()));
        var ported = Run.command(command, report.root, Map.of(), report.log("jar-port"), 900);
        report.stage("jar-port", ported, Map.of("steps", stops));
        if (ported.exit() != 0 || !Files.isRegularFile(receipt)) {
            throw new IOException("The jar could not be ported. " + Run.tail(ported.log()));
        }
        var row = Json.object(Json.array(Json.read(receipt).get("mods")).get(0));
        if (row.containsKey("error")) {
            throw new IOException(jar.getFileName() + " could not be read: " + row.get("error"));
        }
        List<Object> unlinked = Json.array(row.get("unlinked"));
        List<Object> silent = Json.array(row.get("silent"));
        List<Object> skipped = row.get("skipped") == null ? List.of() : Json.array(row.get("skipped"));
        Map<String, Object> changed = Json.object(row.get("changed"));
        int renamed = changed.values().stream().mapToInt(v -> ((Number) v).intValue()).sum();
        StringBuilder details = new StringBuilder();
        details.append(jar.getFileName()).append(" (Minecraft ").append(from).append(") -> ").append(out).append(" (Minecraft ").append(to).append(")\n");
        details.append(renamed == 0 ? "Nothing in its code needed a new name" : renamed + " references moved to the new release's names " + changed).append(".\n");
        if (unlinked.isEmpty()) {
            details.append("Every reference to the game links against ").append(to).append(".");
        } else {
            details.append(unlinked.size()).append(" references do not link against ").append(to)
                .append(" and were left as they were; the game fails where it reaches them:\n");
            unlinked.stream().limit(15).forEach(u -> details.append("  ").append(u).append('\n'));
            if (unlinked.size() > 15) {
                details.append("  ... ").append(unlinked.size() - 15).append(" more in ").append(receipt).append('\n');
            }
        }
        if (!silent.isEmpty()) {
            details.append("\n").append(silent.size()).append(" methods override game methods ").append(to).append(" no longer has; they load and are never called.");
        }
        if (!skipped.isEmpty()) {
            details.append("\n").append(skipped.size()).append(" nested jars are not loaded on ").append(to).append(" and were left as they were:\n");
            skipped.forEach(s -> details.append("  ").append(s).append('\n'));
        }
        details.append("\nCheck it in the game: mmt pack-check --pack FOLDER_WITH_mods --minecraft ").append(to).append(" --loader ").append(loader);
        return Json.map(
            "ok", unlinked.isEmpty(),
            "jar", jar.toString(),
            "out", out.toString(),
            "from", from,
            "to", to,
            "changed", changed,
            "unlinked", unlinked,
            "silent", silent,
            "skipped", skipped,
            "details", details.toString().strip()
        );
    }

    /**
     * The jar's neoforge.mods.toml, or for a NeoForge jar-in-jar container with none of its own (Kotlin for Forge ships
     * its language loader and mods as META-INF/jarjar/*.jar under one FMLModType: LIBRARY jar) the first nested jar's:
     * JarPort ports the nested mods, so the container is a mod to port like any other.
     */
    static String metadata(Path jar) throws IOException {
        String own = entry(jar, "META-INF/neoforge.mods.toml");
        if (own != null) {
            return own;
        }
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            if (zip.getEntry("META-INF/jarjar/metadata.json") == null) {
                return null;
            }
            for (ZipEntry e : Collections.list(zip.entries())) {
                if (!e.getName().startsWith("META-INF/jarjar/") || !e.getName().endsWith(".jar")) {
                    continue;
                }
                try (ZipInputStream nested = new ZipInputStream(zip.getInputStream(e))) {
                    for (ZipEntry n; (n = nested.getNextEntry()) != null;) {
                        if (n.getName().equals("META-INF/neoforge.mods.toml")) {
                            return new String(nested.readAllBytes(), StandardCharsets.UTF_8);
                        }
                    }
                }
            }
        }
        return null;
    }

    static String entry(Path jar, String name) throws IOException {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            ZipEntry e = zip.getEntry(name);
            return e == null ? null : new String(zip.getInputStream(e).readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** The one release a fabric.mod.json's "minecraft" dependency names ("1.21.1", "~1.21.1", "=1.21.1"), or null when it allows several. */
    static String fabricBuiltFor(String json) {
        Object depends;
        try {
            depends = Json.object(Json.parse(json)).get("depends");
        } catch (RuntimeException unreadable) {
            return null;
        }
        Object range = depends instanceof Map<?, ?> m ? m.get("minecraft") : null;
        if (range instanceof List<?> list && list.size() == 1) {
            range = list.get(0);
        }
        Matcher exact = Pattern.compile("[=~]?\\s*(\\d+\\.\\d+(?:\\.\\d+)?)").matcher(range instanceof String s ? s.trim() : "");
        return exact.matches() ? exact.group(1) : null;
    }

    static final Pattern MINECRAFT = Pattern.compile("(?s)modId\\s*=\\s*\"minecraft\"[^\\[]*?versionRange\\s*=\\s*\"([^\"]*)\"|versionRange\\s*=\\s*\"([^\"]*)\"[^\\[]*?modId\\s*=\\s*\"minecraft\"");

    /** The release the jar's build recorded in its manifest (Fabric Loom's and NeoForge's build templates do), or null. */
    static String builtOn(String manifest) {
        if (manifest == null) return null;
        Matcher m = Pattern.compile("(?m)^(?:Fabric-Minecraft-Version|Built-On-Minecraft): *(\\d+(?:\\.\\d+)+) *\\r?$").matcher(manifest);
        return m.find() ? m.group(1) : null;
    }

    /** The one release the metadata's game range allows ("[1.21.1]", "[26.3, 26.4)") among those that exist, or null when it allows several. */
    static String builtFor(String toml, List<String> releases) {
        Matcher m = MINECRAFT.matcher(toml);
        if (!m.find()) {
            return null;
        }
        String range = (m.group(1) != null ? m.group(1) : m.group(2)).replace(" ", "");
        Matcher exact = Pattern.compile("\\[(\\d+(?:\\.\\d+)+)(?:\\]|,(\\d+(?:\\.\\d+)+)\\))").matcher(range);
        if (!exact.matches()) {
            return null;
        }
        String low = exact.group(1);
        String high = exact.group(2);
        if (high == null) {
            return low;
        }
        // [1.21.1,1.21.2) is one release, [1.21,1.21.2) two: count the releases that exist inside it.
        List<String> inside = releases.stream().filter(v -> Versions.compare(v, low) >= 0 && Versions.compare(v, high) < 0).toList();
        return inside.size() == 1 ? inside.get(0) : null;
    }

    static String outName(String name, String from, String to) {
        String base = name.replaceFirst("(?i)\\.jar$", "");
        return (base.contains(from) ? base.replace(from, to) : base + "-mc" + to) + ".jar";
    }

    /** JarPort and what it reads, compiled once per version of their sources. */
    static Path compile(Path home, Runtimes.Jdk jdk, Mmt.Report report) throws Exception {
        List<Path> sources = JavaTools.portSources(home);
        Path classes = Path.of(System.getProperty("user.home"), ".mmt", "jar-port", "classes", Fingerprints.files(sources));
        if (Files.isRegularFile(classes.resolve("ready"))) {
            return classes;
        }
        Files.createDirectories(classes);
        List<String> command = jdk.javac(
            "--release", "25", "-encoding", "UTF-8",
            "-cp", home.resolve("tools/perf/lib/asm-9.9.jar") + File.pathSeparator + home.resolve("tools/perf/lib/asm-commons-9.9.jar"),
            "-d", classes.toString()
        );
        sources.forEach(p -> command.add(p.toString()));
        var result = Run.command(command, report.root, Map.of(), report.log("tools-compile"), 180);
        report.stage("tools-compile", result, Map.of());
        if (result.exit() != 0) {
            throw new IOException("The jar porter could not compile. " + Run.tail(result.log()));
        }
        Files.writeString(classes.resolve("ready"), "ok");
        return classes;
    }
}
