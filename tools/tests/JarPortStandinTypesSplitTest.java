import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Stand-in type jars split by connected component (StandinClasses.typeComponents): adding an unrelated stand-in type
 * (like 1.21.4->1.21.5's SavedData, whose SavedDataType.<init>(String,...) breaks in 26.1) never rides along inside a
 * mod that uses only another stand-in type (like ClickEvent), while two mods using the same stand-in type still carry
 * byte-identical component jars with one shared class name, and a mod using two components gets distinct module names
 * and disjoint packages.
 */
final class JarPortStandinTypesSplitTest {

    static final String OLD_ALPHA = """
        package net.minecraft.s9;
        public class Alpha {
            public String label() {
                return "alpha";
            }
        }
        """;

    static final String OLD_BETA = """
        package net.minecraft.s9;
        public class Beta {
            public Store store() {
                return new Store("b");
            }
        }
        """;

    static final String STORE_1_2 = """
        package net.minecraft.s9;
        public class Store {
            public final String id;
            public Store(String id) {
                this.id = id;
            }
        }
        """;

    static final String STORE_3 = """
        package net.minecraft.s9;
        public class Store {
            public final int id;
            public Store(int id) {
                this.id = id;
            }
        }
        """;

    static final String STANDIN_ALPHA = """
        package mmt.standin.net.minecraft.s9;
        public class Alpha {
            public String label() {
                return "alpha-stood-in";
            }
        }
        """;

    static final String STANDIN_BETA = """
        package mmt.standin.net.minecraft.s9;
        import net.minecraft.s9.Store;
        public class Beta {
            public Store store() {
                return new Store("beta");
            }
        }
        """;

    static final String MOD_ALPHA = """
        package m9;
        import net.minecraft.s9.Alpha;
        public class OnlyAlpha {
            public static String run() {
                return new Alpha().label();
            }
        }
        """;

    static final String MOD_ALPHA_2 = """
        package m9;
        import net.minecraft.s9.Alpha;
        public class AlsoAlpha {
            public static Alpha make() {
                return new Alpha();
            }
        }
        """;

    static final String MOD_BOTH = """
        package m9;
        import net.minecraft.s9.Alpha;
        import net.minecraft.s9.Beta;
        public class Both {
            public static String run() {
                return new Alpha().label() + ":" + new Beta().store().id;
            }
        }
        """;

    public static void main(String[] args) throws Exception {
        Path scratch = Files.createDirectories(Path.of(args.length > 0 ? args[0] : ".runs/standin-types-split-test").resolve("split"));
        Map<String, byte[]> v1 = JarPortBackTest.compile(scratch.resolve("v1"),
            Map.of("net/minecraft/s9/Alpha.java", OLD_ALPHA, "net/minecraft/s9/Beta.java", OLD_BETA, "net/minecraft/s9/Store.java", STORE_1_2), null);
        Map<String, byte[]> v2 = JarPortBackTest.compile(scratch.resolve("v2"),
            Map.of("net/minecraft/s9/Store.java", STORE_1_2), null);
        Map<String, byte[]> v3 = JarPortBackTest.compile(scratch.resolve("v3"),
            Map.of("net/minecraft/s9/Store.java", STORE_3), null);
        Path v1Classes = scratch.resolve("v1/classes");
        Map<String, byte[]> modA = JarPortBackTest.compile(scratch.resolve("modA"), Map.of("m9/OnlyAlpha.java", MOD_ALPHA), v1Classes);
        Map<String, byte[]> modA2 = JarPortBackTest.compile(scratch.resolve("modA2"), Map.of("m9/AlsoAlpha.java", MOD_ALPHA_2), v1Classes);
        Map<String, byte[]> modBoth = JarPortBackTest.compile(scratch.resolve("modBoth"), Map.of("m9/Both.java", MOD_BOTH), v1Classes);

        GameDiff.Snap s1 = GameDiff.read("1.0", new ArrayList<>(v1.values()), null, null);
        GameDiff.Snap s2 = GameDiff.read("2.0", new ArrayList<>(v2.values()), null, null);
        GameDiff.Snap s3 = GameDiff.read("3.0", new ArrayList<>(v3.values()), null, null);
        Path map = scratch.resolve("route.json");
        Files.writeString(map, "{}");

        Path standins12 = scratch.resolve("standins/1.0-2.0");
        Files.createDirectories(standins12.resolve("net/minecraft/s9"));
        Files.writeString(standins12.resolve("net/minecraft/s9/Alpha.java"), STANDIN_ALPHA);
        Files.writeString(standins12.resolve("net/minecraft/s9/Beta.java"), STANDIN_BETA);

        JarPort step1 = new JarPort(s1, s2, map);
        step1.loader = "neoforge";
        step1.standIn.standins(List.of(standins12));

        JarPort step2 = new JarPort(s2, s3, map);
        step2.loader = "neoforge";

        byte[] aJar1 = modJar(modA, "moda");
        byte[] a2Jar1 = modJar(modA2, "moda2");
        byte[] bothJar1 = modJar(modBoth, "modboth");

        List<Map<String, Object>> runsA1 = new ArrayList<>();
        byte[] aJar2 = step1.port(aJar1, "moda.jar", runsA1, null);
        List<Map<String, Object>> runsA21 = new ArrayList<>();
        byte[] a2Jar2 = step1.port(a2Jar1, "moda2.jar", runsA21, null);
        List<Map<String, Object>> runsBoth1 = new ArrayList<>();
        byte[] bothJar2 = step1.port(bothJar1, "modboth.jar", runsBoth1, null);

        Map<String, byte[]> aEntries2 = JarPortTest.entries(aJar2);
        Map<String, byte[]> a2Entries2 = JarPortTest.entries(a2Jar2);
        Map<String, byte[]> bothEntries2 = JarPortTest.entries(bothJar2);

        List<String> aTypes = typeJars(aEntries2);
        List<String> a2Types = typeJars(a2Entries2);
        List<String> bothTypes = typeJars(bothEntries2);

        JarPortTest.expect(aTypes.size() == 1, "mod using only Alpha carries exactly one type component jar: " + aTypes);
        JarPortTest.expect(aTypes.equals(a2Types), "two mods using Alpha carry the same component jar path: " + aTypes + " vs " + a2Types);
        JarPortTest.expect(Arrays.equals(aEntries2.get(aTypes.get(0)), a2Entries2.get(a2Types.get(0))),
            "two mods using Alpha carry byte-identical component jars");
        Map<String, byte[]> alphaJarFiles = JarPortTest.entries(aEntries2.get(aTypes.get(0)));
        JarPortTest.expect(alphaJarFiles.keySet().stream().noneMatch(k -> k.endsWith("/Beta.class")),
            "Alpha's component jar does not contain unrelated Beta: " + alphaJarFiles.keySet());

        JarPortTest.expect(bothTypes.size() == 2, "mod using both Alpha and Beta carries two separate component jars: " + bothTypes);
        Set<String> moduleNames = new HashSet<>();
        Set<String> packages = new HashSet<>();
        for (String path : bothTypes) {
            Map<String, byte[]> files = JarPortTest.entries(bothEntries2.get(path));
            String manifest = new String(files.getOrDefault("META-INF/MANIFEST.MF", new byte[0]), StandardCharsets.UTF_8);
            String modName = manifest.lines().filter(l -> l.startsWith("Automatic-Module-Name:")).findFirst().orElse("");
            JarPortTest.expect(modName.startsWith("Automatic-Module-Name: mmt.standin.types.u"),
                "component jar sets an explicit Automatic-Module-Name: " + manifest);
            JarPortTest.expect(moduleNames.add(modName), "distinct component jars have distinct Automatic-Module-Name: " + moduleNames);
            for (String k : files.keySet()) {
                if (k.endsWith(".class")) {
                    String pkg = k.substring(0, k.lastIndexOf('/'));
                    JarPortTest.expect(packages.add(pkg), "distinct component jars have disjoint packages: " + pkg);
                }
            }
        }

        // Hop 2 (2.0 -> 3.0): Store.<init>(String) breaks -> modA (Alpha only) links cleanly; modBoth flags Store.<init>.
        List<Map<String, Object>> runsA2 = new ArrayList<>();
        step2.port(aJar2, "moda.jar", runsA2, null);
        List<String> unlinkedA = runsA2.stream().flatMap(r -> Json.array(r.get("unlinked")).stream()).map(String::valueOf).toList();
        JarPortTest.expect(unlinkedA.isEmpty(),
            "mod using only Alpha links across 2.0->3.0 without being poisoned by Beta's broken Store.<init>: " + unlinkedA);

        List<Map<String, Object>> runsBoth2 = new ArrayList<>();
        step2.port(bothJar2, "modboth.jar", runsBoth2, null);
        List<String> unlinkedBoth = runsBoth2.stream().flatMap(r -> Json.array(r.get("unlinked")).stream()).map(String::valueOf).toList();
        JarPortTest.expect(unlinkedBoth.stream().anyMatch(u -> u.contains("net.minecraft.s9.Store.<init>(Ljava/lang/String;)V")),
            "mod using Beta still honestly flags Beta's broken Store.<init> across 2.0->3.0: " + unlinkedBoth);

        JarPortTest.finish("JarPortStandinTypesSplitTest");
    }

    static byte[] modJar(Map<String, byte[]> classes, String id) throws Exception {
        Map<String, byte[]> files = new LinkedHashMap<>();
        classes.forEach((n, b) -> files.put(n + ".class", b));
        files.put("META-INF/neoforge.mods.toml", ("modLoader=\"javafml\"\nloaderVersion=\"[4,)\"\n[[mods]]\nmodId=\"" + id + "\"\nversion=\"1\"\n").getBytes(StandardCharsets.UTF_8));
        return JarPortTest.jar(files);
    }

    static List<String> typeJars(Map<String, byte[]> entries) {
        return entries.keySet().stream().filter(n -> n.matches("META-INF/(jarjar|jars)/mmt-standin-types-[0-9a-f]+\\.jar")).sorted().toList();
    }
}
