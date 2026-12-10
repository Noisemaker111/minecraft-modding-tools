import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * NightConfig types in NeoForge porter snapshots (Exposure.neoforgeLibraries + Snap libraries):
 * 1. Exposure.neoforgeLibraries extracts com.electronwill.night-config core and toml from NeoForge's pom.
 * 2. With NightConfig loaded into Snap.classes.libraries, NeoForge config API widening (CommentedConfig ->
 *    UnmodifiableCommentedConfig), inherited UnmodifiableConfigWrapper methods (ModConfigSpec.isEmpty), and stand-ins
 *    compiled against CommentedConfig all resolve and link cleanly, whereas without NightConfig they fail to link.
 */
final class JarPortNightConfigTest {

    static final String POM = """
        <project>
          <dependencies>
            <dependency>
              <groupId>net.neoforged.fancymodloader</groupId>
              <artifactId>loader</artifactId>
              <version>4.0.23</version>
            </dependency>
            <dependency>
              <groupId>com.electronwill.night-config</groupId>
              <artifactId>core</artifactId>
              <version>3.8.0</version>
            </dependency>
            <dependency>
              <groupId>com.electronwill.night-config</groupId>
              <artifactId>toml</artifactId>
              <version>3.8.0</version>
            </dependency>
            <dependency>
              <groupId>org.ow2.asm</groupId>
              <artifactId>asm</artifactId>
              <version>9.8</version>
            </dependency>
          </dependencies>
        </project>
        """;

    static final String UNMOD_CONFIG = """
        package com.electronwill.nightconfig.core;
        public interface UnmodifiableConfig {
            boolean isEmpty();
        }
        """;

    static final String UNMOD_COMMENTED = """
        package com.electronwill.nightconfig.core;
        public interface UnmodifiableCommentedConfig extends UnmodifiableConfig {}
        """;

    static final String COMMENTED = """
        package com.electronwill.nightconfig.core;
        public interface CommentedConfig extends UnmodifiableCommentedConfig {}
        """;

    static final String WRAPPER = """
        package com.electronwill.nightconfig.core.utils;
        import com.electronwill.nightconfig.core.UnmodifiableConfig;
        public abstract class UnmodifiableConfigWrapper implements UnmodifiableConfig {
            public boolean isEmpty() {
                return false;
            }
        }
        """;

    static final String OLD_SPEC = """
        package net.neoforged.fml.config;
        import com.electronwill.nightconfig.core.CommentedConfig;
        import com.electronwill.nightconfig.core.UnmodifiableConfig;
        public interface IConfigSpec extends UnmodifiableConfig {
            boolean isCorrect(CommentedConfig config);
        }
        """;

    static final String NEW_SPEC = """
        package net.neoforged.fml.config;
        import com.electronwill.nightconfig.core.UnmodifiableCommentedConfig;
        public interface IConfigSpec {
            boolean isEmpty();
            boolean isCorrect(UnmodifiableCommentedConfig config);
        }
        """;

    static final String OLD_MOD_SPEC = """
        package net.neoforged.neoforge.common;
        import com.electronwill.nightconfig.core.CommentedConfig;
        import com.electronwill.nightconfig.core.utils.UnmodifiableConfigWrapper;
        import net.neoforged.fml.config.IConfigSpec;
        public class ModConfigSpec extends UnmodifiableConfigWrapper implements IConfigSpec {
            public boolean isCorrect(CommentedConfig config) {
                return true;
            }
        }
        """;

    static final String NEW_MOD_SPEC = """
        package net.neoforged.neoforge.common;
        import com.electronwill.nightconfig.core.UnmodifiableCommentedConfig;
        import net.neoforged.fml.config.IConfigSpec;
        public class ModConfigSpec implements IConfigSpec {
            public boolean isEmpty() {
                return false;
            }
            public boolean isCorrect(UnmodifiableCommentedConfig config) {
                return true;
            }
        }
        """;

    static final String MOD = """
        package n9;
        import com.electronwill.nightconfig.core.CommentedConfig;
        import net.neoforged.neoforge.common.ModConfigSpec;
        public class ConfigUser {
            public static boolean check(ModConfigSpec spec, CommentedConfig cfg) {
                return !spec.isEmpty() && spec.isCorrect(cfg);
            }
        }
        """;

    static final String STANDIN_SPEC = """
        package mmt.standin.net.neoforged.neoforge.common;
        import com.electronwill.nightconfig.core.CommentedConfig;
        import net.neoforged.neoforge.common.ModConfigSpec;
        public final class ModConfigSpec$Ext {
            private ModConfigSpec$Ext() {}
            public static boolean isCorrect(ModConfigSpec self, CommentedConfig cfg) {
                return self.isCorrect(cfg);
            }
        }
        """;

    public static void main(String[] args) throws Exception {
        List<String[]> deps = Exposure.neoforgeLibraries(POM);
        JarPortTest.expect(deps.size() == 2
                && deps.get(0)[0].equals("com/electronwill/night-config/core")
                && deps.get(0)[1].equals("com/electronwill/night-config/core/3.8.0/core-3.8.0.jar")
                && deps.get(0)[2].equals("com.electronwill.night-config-core-3.8.0.jar")
                && deps.get(1)[0].equals("com/electronwill/night-config/toml")
                && deps.get(1)[1].equals("com/electronwill/night-config/toml/3.8.0/toml-3.8.0.jar"),
            "Exposure.neoforgeLibraries extracts NightConfig core and toml coordinates from NeoForge pom: "
                + deps.stream().map(Arrays::toString).toList());

        Path scratch = Files.createDirectories(Path.of(args.length > 0 ? args[0] : ".runs/nightconfig-test").resolve("nc"));
        Map<String, byte[]> ncClasses = JarPortBackTest.compile(scratch.resolve("nc"), Map.of(
            "com/electronwill/nightconfig/core/UnmodifiableConfig.java", UNMOD_CONFIG,
            "com/electronwill/nightconfig/core/UnmodifiableCommentedConfig.java", UNMOD_COMMENTED,
            "com/electronwill/nightconfig/core/CommentedConfig.java", COMMENTED,
            "com/electronwill/nightconfig/core/utils/UnmodifiableConfigWrapper.java", WRAPPER
        ), null);
        Path ncDir = scratch.resolve("nc/classes");
        Map<String, byte[]> ncJarEntries = new LinkedHashMap<>();
        ncClasses.forEach((n, b) -> ncJarEntries.put(n + ".class", b));
        Path ncJar = scratch.resolve("nightconfig-core.jar");
        Files.write(ncJar, JarPortTest.jar(ncJarEntries));
        GameDiff.Library ncLib = new GameDiff.Library("com/electronwill/night-config/core", ncJar);

        Map<String, byte[]> oldLoader = JarPortBackTest.compile(scratch.resolve("old-loader"), Map.of(
            "net/neoforged/fml/config/IConfigSpec.java", OLD_SPEC,
            "net/neoforged/neoforge/common/ModConfigSpec.java", OLD_MOD_SPEC
        ), ncDir);
        Map<String, byte[]> newLoader = JarPortBackTest.compile(scratch.resolve("new-loader"), Map.of(
            "net/neoforged/fml/config/IConfigSpec.java", NEW_SPEC,
            "net/neoforged/neoforge/common/ModConfigSpec.java", NEW_MOD_SPEC
        ), ncDir);
        Map<String, byte[]> modCpEntries = new LinkedHashMap<>(ncJarEntries);
        oldLoader.forEach((n, b) -> modCpEntries.put(n + ".class", b));
        Path modCpJar = scratch.resolve("mod-cp.jar");
        Files.write(modCpJar, JarPortTest.jar(modCpEntries));
        Map<String, byte[]> modClasses = JarPortBackTest.compile(scratch.resolve("mod"), Map.of("n9/ConfigUser.java", MOD), modCpJar);

        Path map = scratch.resolve("route.json");
        Files.writeString(map, "{\"methods\":[{\"owner\":\"net.neoforged.neoforge.common.ModConfigSpec\",\"from\":\"isCorrect\","
            + "\"desc\":\"(Lcom/electronwill/nightconfig/core/CommentedConfig;)Z\","
            + "\"toOwner\":\"net.neoforged.neoforge.common.ModConfigSpec\",\"to\":\"isCorrect\","
            + "\"newDesc\":\"(Lcom/electronwill/nightconfig/core/UnmodifiableCommentedConfig;)Z\"}]}");

        Map<String, byte[]> modFiles = new LinkedHashMap<>();
        modClasses.forEach((n, b) -> modFiles.put(n + ".class", b));
        modFiles.put("META-INF/neoforge.mods.toml", "modLoader=\"javafml\"\nloaderVersion=\"[4,)\"\n[[mods]]\nmodId=\"n9\"\nversion=\"1\"\n".getBytes(StandardCharsets.UTF_8));
        byte[] modJar = JarPortTest.jar(modFiles);

        // Without NightConfig in the snapshots, widening CommentedConfig -> UnmodifiableCommentedConfig cannot link.
        GameDiff.Snap aWithout = GameDiff.read("1.20.6", List.of(), null, new ArrayList<>(oldLoader.values()), true);
        GameDiff.Snap bWithout = GameDiff.read("1.21", List.of(), null, new ArrayList<>(newLoader.values()), true);
        JarPort portWithout = new JarPort(aWithout, bWithout, map);
        portWithout.loader = "neoforge";
        List<Map<String, Object>> runsWithout = new ArrayList<>();
        portWithout.port(modJar, "n9.jar", runsWithout, null);
        List<String> unlinkedWithout = runsWithout.stream().flatMap(r -> Json.array(r.get("unlinked")).stream()).map(String::valueOf).toList();
        JarPortTest.expect(!unlinkedWithout.isEmpty(),
            "without NightConfig in snapshots, CommentedConfig -> UnmodifiableCommentedConfig widening fails to link: " + unlinkedWithout);

        // With NightConfig attached as a loader library, the same mod links cleanly and stand-ins compile against NightConfig stubs.
        GameDiff.Snap aWith = GameDiff.read("1.20.6", List.of(), null, new ArrayList<>(oldLoader.values()), true);
        GameDiff.Snap bWith = GameDiff.read("1.21", List.of(), null, new ArrayList<>(newLoader.values()), true);
        aWith.classes.libraries(List.of(ncLib));
        bWith.classes.libraries(List.of(ncLib));
        JarPort portWith = new JarPort(aWith, bWith, map);
        portWith.loader = "neoforge";
        List<Map<String, Object>> runsWith = new ArrayList<>();
        portWith.port(modJar, "n9.jar", runsWith, null);
        List<String> unlinkedWith = runsWith.stream().flatMap(r -> Json.array(r.get("unlinked")).stream()).map(String::valueOf).toList();
        JarPortTest.expect(unlinkedWith.isEmpty(),
            "with NightConfig in snapshots, ModConfigSpec.isEmpty and widened isCorrect(CommentedConfig) link cleanly: " + unlinkedWith);

        Path standinDir = scratch.resolve("standins");
        Files.createDirectories(standinDir.resolve("net/neoforged/neoforge/common"));
        Files.writeString(standinDir.resolve("net/neoforged/neoforge/common/ModConfigSpec$Ext.java"), STANDIN_SPEC);
        portWith.standIn.standins(List.of(standinDir));
        JarPortTest.expect(portWith.standIn.standins.containsKey("mmt/standin/net/neoforged/neoforge/common/ModConfigSpec$Ext"),
            "stand-in referencing NightConfig types compiles against snapshot stubs");

        JarPortTest.finish("JarPortNightConfigTest");
    }
}
