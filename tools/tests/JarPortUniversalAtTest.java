import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.objectweb.asm.*;

/**
 * Regression test for universal/dual-loader jars (carrying both META-INF/neoforge.mods.toml and fabric.mod.json):
 * when porting for NeoForge, generated access grants must go into the jar's access transformer (never an access widener);
 * when porting for Fabric, the same universal jar must write grants into its access widener (never an access transformer).
 */
final class JarPortUniversalAtTest {

    public static void main(String[] args) throws Exception {
        Path scratch = Files.createDirectories(Path.of(args[0]));
        check(scratch);
        JarPortTest.finish("JarPortUniversalAtTest");
    }

    static void check(Path scratch) throws Exception {
        GameDiff.Snap a = new GameDiff.Snap("1.21.1");
        GameDiff.Snap bNf = new GameDiff.Snap("1.21.2");
        bNf.loaderVersion = "21.2.1";
        GameDiff.Snap bFab = new GameDiff.Snap("1.21.2");
        for (GameDiff.Snap s : List.of(a, bNf, bFab)) {
            JarPortTest.snap(s, "gu/Box", 0, null);
        }
        a.classes.get("gu/Box").fields.put("secret", new GameDiff.Fld(a.classes.get("gu/Box"), "secret", "I", Opcodes.ACC_PUBLIC));
        for (GameDiff.Snap s : List.of(bNf, bFab)) {
            s.classes.get("gu/Box").fields.put("secret", new GameDiff.Fld(s.classes.get("gu/Box"), "secret", "I", Opcodes.ACC_PRIVATE));
        }
        Path map = scratch.resolve("route-universal-at.json");
        Files.writeString(map, "{}");
        byte[] caller = readerClass();
        byte[] fmjPlain = "{\"schemaVersion\": 1, \"id\": \"dual\", \"version\": \"1.0\"}".getBytes(StandardCharsets.UTF_8);
        byte[] tomlPlain = "modLoader=\"javafml\"\nloaderVersion=\"[4,)\"\n[[mods]]\nmodId=\"dual\"\nversion=\"1.0\"\n".getBytes(StandardCharsets.UTF_8);

        // 1. Universal jar ported for NeoForge: grants land in META-INF/accesstransformer.cfg, no mmt-port.accesswidener.
        JarPort nfPort = new JarPort(a, bNf, map);
        nfPort.loader = "neoforge";
        List<Map<String, Object>> nfRuns = new ArrayList<>();
        Map<String, byte[]> nfOut = JarPortTest.entries(nfPort.port(JarPortTest.jar(Map.of(
            "m/Use.class", caller,
            "fabric.mod.json", fmjPlain,
            "META-INF/neoforge.mods.toml", tomlPlain
        )), "dual.jar", nfRuns));
        String nfAt = new String(nfOut.getOrDefault("META-INF/accesstransformer.cfg", new byte[0]), StandardCharsets.UTF_8);
        String nfFmj = new String(nfOut.get("fabric.mod.json"), StandardCharsets.UTF_8);
        Map<String, Object> nfChanged = Json.object(nfRuns.get(0).get("changed"));
        JarPortTest.expect(Json.array(nfRuns.get(0).get("unlinked")).isEmpty()
            && nfAt.contains("public gu.Box secret")
            && !nfOut.containsKey("mmt-port.accesswidener")
            && !nfFmj.contains("mmt-port.accesswidener")
            && nfChanged.containsKey("members opened through the mod's access transformer"),
            "NeoForge universal jar must write grants to META-INF/accesstransformer.cfg, not access widener: at=" + nfAt + " keys=" + nfOut.keySet() + " changed=" + nfChanged);

        // 2. Universal jar with existing access widener + custom [[accessTransformers]] file on NeoForge:
        // grants land in the declared AT file, never appended to the existing .accesswidener.
        byte[] fmjWithAw = "{\"schemaVersion\": 1, \"id\": \"dual\", \"version\": \"1.0\", \"accessWidener\": \"dual.accesswidener\"}".getBytes(StandardCharsets.UTF_8);
        byte[] existingAw = "accessWidener v2 named\n".getBytes(StandardCharsets.UTF_8);
        byte[] tomlWithAt = (new String(tomlPlain, StandardCharsets.UTF_8) + "[[accessTransformers]]\nfile=\"META-INF/custom_at.cfg\"\n").getBytes(StandardCharsets.UTF_8);
        List<Map<String, Object>> nfRuns2 = new ArrayList<>();
        Map<String, byte[]> nfOut2 = JarPortTest.entries(nfPort.port(JarPortTest.jar(Map.of(
            "m/Use.class", caller,
            "fabric.mod.json", fmjWithAw,
            "dual.accesswidener", existingAw,
            "META-INF/neoforge.mods.toml", tomlWithAt
        )), "dual-custom.jar", nfRuns2));
        String customAt = new String(nfOut2.getOrDefault("META-INF/custom_at.cfg", new byte[0]), StandardCharsets.UTF_8);
        String untouchedAw = new String(nfOut2.getOrDefault("dual.accesswidener", new byte[0]), StandardCharsets.UTF_8);
        JarPortTest.expect(Json.array(nfRuns2.get(0).get("unlinked")).isEmpty()
            && customAt.contains("public gu.Box secret")
            && !untouchedAw.contains("gu/Box"),
            "NeoForge universal jar with declared AT + existing widener must write grants to declared AT only: at=" + customAt + " aw=" + untouchedAw);

        // 3. Same universal jar ported for Fabric: grants land in mmt-port.accesswidener, not accesstransformer.cfg.
        JarPort fabPort = new JarPort(a, bFab, map);
        fabPort.loader = "fabric";
        List<Map<String, Object>> fabRuns = new ArrayList<>();
        Map<String, byte[]> fabOut = JarPortTest.entries(fabPort.port(JarPortTest.jar(Map.of(
            "m/Use.class", caller,
            "fabric.mod.json", fmjPlain,
            "META-INF/neoforge.mods.toml", tomlPlain
        )), "dual-fab.jar", fabRuns));
        String fabAw = new String(fabOut.getOrDefault("mmt-port.accesswidener", new byte[0]), StandardCharsets.UTF_8);
        Map<String, Object> fabChanged = Json.object(fabRuns.get(0).get("changed"));
        JarPortTest.expect(Json.array(fabRuns.get(0).get("unlinked")).isEmpty()
            && fabAw.contains("accessible field gu/Box secret I")
            && !fabOut.containsKey("META-INF/accesstransformer.cfg")
            && fabChanged.containsKey("members opened through the mod's access widener"),
            "Fabric universal jar must write grants to access widener, not AT: aw=" + fabAw + " keys=" + fabOut.keySet() + " changed=" + fabChanged);
    }

    static byte[] readerClass() {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "m/Use", null, "java/lang/Object", null);
        MethodVisitor m = cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "read", "(Lgu/Box;)I", null, null);
        m.visitCode();
        m.visitVarInsn(Opcodes.ALOAD, 0);
        m.visitFieldInsn(Opcodes.GETFIELD, "gu/Box", "secret", "I");
        m.visitInsn(Opcodes.IRETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }
}
