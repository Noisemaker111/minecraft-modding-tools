import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.objectweb.asm.*;

/**
 * JarPort --affected, which picks the mods a stand-in edit can change for bench/exposure.py jars --affected (the other
 * mods' rows are taken from the last whole run, so a mod it misses keeps a stale row). A stand-in reaches a mod through
 * the old class it stands in for: an edit of Kept's stand-in reaches a mod naming Kept in its code (a nested jar's
 * included), in a mixin config as text, or through a subclass of Kept (Sub), and a mod naming another class whose
 * stand-in calls Kept's (Other); and a mod carrying an earlier port's stand-ins. A mod naming none of them is left out.
 * An edit of a stand-in for a class the update dropped (Gone) is an edit of the update's stand-in types, which every mod
 * carrying them holds.
 */
final class JarPortAffectedTest {

    public static void main(String[] args) throws Exception {
        Path scratch = Files.createDirectories(Path.of(args[0]));
        GameDiff.Snap a = new GameDiff.Snap("1.0"), b = new GameDiff.Snap("2.0");
        JarPortTest.snap(a, "s20/Kept", 0, null, "<init>()V", "old()I");
        JarPortTest.snap(b, "s20/Kept", 0, null, "<init>()V");
        JarPortTest.snap(a, "s20/Sub", 0, "s20/Kept", "<init>()V");
        JarPortTest.snap(b, "s20/Sub", 0, "s20/Kept", "<init>()V");
        JarPortTest.snap(a, "s20/Other", 0, null, "<init>()V", "gone()I");
        JarPortTest.snap(b, "s20/Other", 0, null, "<init>()V");
        JarPortTest.snap(a, "s20/Gone", 0, null, "<init>()V", "value()I");
        JarPortTest.snap(a, "s20/Unrelated", 0, null, "<init>()V");
        JarPortTest.snap(b, "s20/Unrelated", 0, null, "<init>()V");

        Path kb = Files.createDirectories(scratch.resolve("affected-kb"));
        Path book = kb.resolve("fixes.json");
        Files.writeString(book, "{\"rules\": []}");
        JarPortStandinTest.write(kb.resolve("standins/1.0-2.0/s20/Kept.java"), """
            package mmt.standin.s20;
            public final class Kept {
                private Kept() {}
                public static int old(s20.Kept self) {
                    return 1;
                }
            }
            """);
        JarPortStandinTest.write(kb.resolve("standins/1.0-2.0/s20/Other.java"), """
            package mmt.standin.s20;
            public final class Other {
                private Other() {}
                public static int gone(s20.Other self) {
                    return Kept.old(null) + 1;
                }
            }
            """);
        JarPortStandinTest.write(kb.resolve("standins/1.0-2.0/s20/Gone.java"), """
            package mmt.standin.s20;
            public class Gone {
                public Gone() {}
                public int value() {
                    return 3;
                }
            }
            """);
        Path map = scratch.resolve("route-affected.json");
        Files.writeString(map, "{\"classes\": []}");

        Map<String, Path> jars = new LinkedHashMap<>();
        jars.put("sub", jar(scratch, "sub", Map.of("m/MySub.class", JarPortTest.empty("m/MySub", Opcodes.ACC_PUBLIC, "s20/Sub"))));
        jars.put("other", jar(scratch, "other", Map.of("m/MyOther.class", JarPortTest.empty("m/MyOther", Opcodes.ACC_PUBLIC, "s20/Other"))));
        jars.put("mixin", jar(scratch, "mixin", Map.of("m.mixins.json", "{\"mixins\": [\"MyMixin\"], \"targets\": [\"s20.Kept\"]}".getBytes(StandardCharsets.UTF_8))));
        jars.put("nested", jar(scratch, "nested", Map.of("META-INF/jarjar/inner.jar",
            JarPortTest.jar(Map.of("i/Inner.class", JarPortTest.empty("i/Inner", Opcodes.ACC_PUBLIC, "s20/Kept"))))));
        jars.put("carried", jar(scratch, "carried", Map.of("m/Old.txt", "mmt/standin/m1234/s9/Gauge".getBytes(StandardCharsets.UTF_8))));
        jars.put("none", jar(scratch, "none", Map.of("m/MyOwn.class", JarPortTest.empty("m/MyOwn", Opcodes.ACC_PUBLIC, "s20/Unrelated"),
            "m/readme.txt", "s20/Kepts and s20.Keptless are other names".getBytes(StandardCharsets.UTF_8))));
        jars.put("gone", jar(scratch, "gone", Map.of("m/UsesGone.class", JarPortTest.empty("m/UsesGone", Opcodes.ACC_PUBLIC, "s20/Gone"))));

        Map<String, Object> kept = JarPort.affected(a, b, map.toString(), "neoforge", book.toString(), List.of("s20/Kept"), new ArrayList<>(jars.values()));
        JarPortTest.expect(kept.get("affected").equals(List.of("carried.jar", "mixin.jar", "nested.jar", "other.jar", "sub.jar")),
            "an edit of Kept's stand-in reaches the mods naming Kept, a subclass of it, or a class whose stand-in uses it, and a mod carrying stand-ins: " + kept);
        JarPortTest.expect(kept.get("closure").equals(List.of("s20/Kept", "s20/Other")), "Other's stand-in calls Kept's, so an edit of Kept's reaches it: " + kept);
        JarPortTest.expect(Boolean.FALSE.equals(kept.get("typesChanged")), "Kept is in the new release, so its stand-in is no stand-in type: " + kept);

        GameDiff.Snap a2 = new GameDiff.Snap("1.0"), b2 = new GameDiff.Snap("2.0");
        a.classes.forEach((k, v) -> JarPortTest.snap(a2, k, v.flags, v.sup, v.methods.keySet().toArray(String[]::new)));
        b.classes.forEach((k, v) -> {
            if (!k.startsWith(StandinClasses.STANDIN)) {
                JarPortTest.snap(b2, k, v.flags, v.sup, v.methods.keySet().toArray(String[]::new));
            }
        });
        Map<String, Object> gone = JarPort.affected(a2, b2, map.toString(), "neoforge", book.toString(), List.of("s20/Gone"), new ArrayList<>(jars.values()));
        JarPortTest.expect(gone.get("affected").equals(List.of("carried.jar", "gone.jar")) && Boolean.TRUE.equals(gone.get("typesChanged")),
            "an edit of a dropped class's stand-in reaches the mods naming it and changes the update's stand-in types: " + gone);
        JarPortTest.finish("JarPortAffectedTest");
    }

    static Path jar(Path scratch, String name, Map<String, byte[]> files) throws Exception {
        Path out = Files.createDirectories(scratch.resolve("affected-jars")).resolve(name + ".jar");
        Files.write(out, JarPortTest.jar(files));
        return out;
    }
}
