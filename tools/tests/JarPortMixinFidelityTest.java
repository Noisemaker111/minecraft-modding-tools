import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.objectweb.asm.*;

/**
 * Fabric Mixin fidelity & unflagged mismatch regressions:
 * 1. MixinExtras @Definition(field=...) strings are visited, rewritten on renames, and flagged when gone.
 * 2. Overloaded method selectors disambiguated by @ModifyReturnValue / @Inject handler args emit an explicit
 *    descriptor (so Fabric hand-back emits ONLY method_23793, never sibling overload method_23794), while a 0-arg
 *    @Inject intentionally matching all overloads keeps its bare name.
 * 3. Anonymous class constructor signature changes (ServerStatusPinger$1.<init> gaining trailing Addr, omitted from
 *    GameDiff.Snap) are adapted when safe (same anonymous superclass/interfaces, compatible @Inject) and flagged
 *    honestly when unadaptable instead of false-linking.
 * 4. Kept-signature LocalCapture mismatches (GameRenderer.render(FJZ)V local PoseStack -> Matrix4fStack):
 *    - When the changed local is UNREAD by the handler, adapts the handler signature to Matrix4fStack via Adapter/Split.
 *    - When the changed local IS READ by the handler, flags "mixin captured locals changed" instead of false-linking.
 */
final class JarPortMixinFidelityTest {

    static final String CI = "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;";
    static final String INJECT = "Lorg/spongepowered/asm/mixin/injection/Inject;";
    static final String MODIFY_RETURN = "Lcom/llamalad7/mixinextras/injector/ModifyReturnValue;";
    static final String DEFINITIONS = "Lcom/llamalad7/mixinextras/expression/Definitions;";
    static final String DEFINITION = "Lcom/llamalad7/mixinextras/expression/Definition;";

    public static void main(String[] args) throws Exception {
        Path scratch = Files.createDirectories(Path.of(args.length > 0 ? args[0] : ".runs/mixin-fidelity-test").resolve("fid"));
        checkDefinitionField(scratch);
        checkOverloadDisambiguation(scratch);
        checkAnonymousConstructor(scratch);
        checkConstructorInvoker(scratch);
        checkKeptLocalCapture(scratch);
        JarPortTest.finish("JarPortMixinFidelityTest");
    }

    // ------------------------------------------------------------------ 1. @Definition(field=...)
    static void checkDefinitionField(Path scratch) throws Exception {
        GameDiff.Snap a = new GameDiff.Snap("1.21.5"), b = new GameDiff.Snap("1.21.6");
        GameDiff.Cls clickA = JarPortTest.snap(a, "net/minecraft/f3/ClickType", 0, null, "<init>()V");
        clickA.fields.put("CLONE", new GameDiff.Fld(clickA, "CLONE", "Lnet/minecraft/f3/ClickType;", Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC));
        clickA.fields.put("GONE", new GameDiff.Fld(clickA, "GONE", "Lnet/minecraft/f3/ClickType;", Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC));
        GameDiff.Cls clickB = JarPortTest.snap(b, "net/minecraft/f3/ClickType", 0, null, "<init>()V");
        clickB.fields.put("CLONE_NEW", new GameDiff.Fld(clickB, "CLONE_NEW", "Lnet/minecraft/f3/ClickType;", Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC));
        JarPortTest.snap(a, "net/minecraft/f3/Screen", 0, null, "slotClicked()V");
        JarPortTest.snap(b, "net/minecraft/f3/Screen", 0, null, "slotClicked()V");
        Path map = scratch.resolve("def-route.json");
        Files.writeString(map, "{\"fields\": [{\"owner\": \"net.minecraft.f3.ClickType\", \"from\": \"CLONE\", \"to\": \"CLONE_NEW\"}]}");

        // Renamed field in @Definition(field=...) must be rewritten.
        ClassWriter w = mixinHeader("m3/DefRenamed", "net/minecraft/f3/Screen");
        MethodVisitor m = w.visitMethod(Opcodes.ACC_PRIVATE, "onClone", "(Z)Z", null, null);
        AnnotationVisitor defs = m.visitAnnotation(DEFINITIONS, false);
        AnnotationVisitor arr = defs.visitArray("value");
        AnnotationVisitor def = arr.visitAnnotation(null, DEFINITION);
        def.visit("id", "CLONE");
        AnnotationVisitor flds = def.visitArray("field");
        flds.visit(null, "Lnet/minecraft/f3/ClickType;CLONE:Lnet/minecraft/f3/ClickType;");
        flds.visitEnd();
        def.visitEnd();
        arr.visitEnd();
        defs.visitEnd();
        m.visitCode();
        m.visitVarInsn(Opcodes.ILOAD, 1);
        m.visitInsn(Opcodes.IRETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        w.visitEnd();

        JarPort port = new JarPort(a, b, map);
        List<Map<String, Object>> runs = new ArrayList<>();
        Map<String, byte[]> ported = JarPortTest.entries(port.port(JarPortTest.jar(Map.of(
            "m3/DefRenamed.class", w.toByteArray(),
            "fabric.mod.json", "{\"schemaVersion\":1,\"id\":\"m3\",\"version\":\"1\"}".getBytes(StandardCharsets.UTF_8))), "def.jar", runs));
        List<String> unlinked = Json.array(runs.get(0).get("unlinked")).stream().map(String::valueOf).toList();
        JarPortTest.expect(unlinked.isEmpty(), "@Definition(field=...) renamed links cleanly: " + unlinked);
        String summary = JarPortCrossOwnerMixinTest.mixinAnnotationSummary(ported.get("m3/DefRenamed.class"));
        JarPortTest.expect(summary.contains("Lnet/minecraft/f3/ClickType;CLONE_NEW:Lnet/minecraft/f3/ClickType;"),
            "@Definition(field=...) rewritten to CLONE_NEW: " + summary);

        // Removed field in @Definition(field=...) must be flagged.
        ClassWriter wg = mixinHeader("m3/DefGone", "net/minecraft/f3/Screen");
        MethodVisitor mg = wg.visitMethod(Opcodes.ACC_PRIVATE, "onGone", "(Z)Z", null, null);
        AnnotationVisitor defsg = mg.visitAnnotation(DEFINITIONS, false);
        AnnotationVisitor arrg = defsg.visitArray("value");
        AnnotationVisitor defg = arrg.visitAnnotation(null, DEFINITION);
        defg.visit("id", "GONE");
        AnnotationVisitor fldsg = defg.visitArray("field");
        fldsg.visit(null, "Lnet/minecraft/f3/ClickType;GONE:Lnet/minecraft/f3/ClickType;");
        fldsg.visitEnd();
        defg.visitEnd();
        arrg.visitEnd();
        defsg.visitEnd();
        mg.visitCode();
        mg.visitVarInsn(Opcodes.ILOAD, 1);
        mg.visitInsn(Opcodes.IRETURN);
        mg.visitMaxs(0, 0);
        mg.visitEnd();
        wg.visitEnd();

        List<Map<String, Object>> runsGone = new ArrayList<>();
        port.port(JarPortTest.jar(Map.of(
            "m3/DefGone.class", wg.toByteArray(),
            "fabric.mod.json", "{\"schemaVersion\":1,\"id\":\"m3\",\"version\":\"1\"}".getBytes(StandardCharsets.UTF_8))), "def-gone.jar", runsGone);
        List<String> unlinkedGone = Json.array(runsGone.get(0).get("unlinked")).stream().map(String::valueOf).toList();
        JarPortTest.expect(unlinkedGone.stream().anyMatch(u -> u.contains("net.minecraft.f3.ClickType.GONE")),
            "@Definition(field=...) for a removed field is flagged: " + unlinkedGone);
    }

    // ------------------------------------------------------------------ 2. Exact overload disambiguation + Fabric hand-back
    static void checkOverloadDisambiguation(Path scratch) throws Exception {
        GameDiff.Snap a = new GameDiff.Snap("1.21.1"), b = new GameDiff.Snap("1.21.2");
        for (GameDiff.Snap s : List.of(a, b)) {
            JarPortTest.snap(s, "net/minecraft/f3/World", 0, null, "<init>()V");
            JarPortTest.snap(s, "net/minecraft/f3/State", 0, null, "<init>()V");
            JarPortTest.snap(s, "net/minecraft/f3/Pos", 0, null, "<init>()V");
            GameDiff.Cls r = JarPortTest.snap(s, "net/minecraft/f3/Renderer", 0, null);
            r.methods.put("getLightColor(Lnet/minecraft/f3/World;Lnet/minecraft/f3/State;Lnet/minecraft/f3/Pos;)I",
                new GameDiff.Meth(r, "getLightColor", "(Lnet/minecraft/f3/World;Lnet/minecraft/f3/State;Lnet/minecraft/f3/Pos;)I", Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC));
            r.methods.put("getLightColor(Lnet/minecraft/f3/World;Lnet/minecraft/f3/Pos;)I",
                new GameDiff.Meth(r, "getLightColor", "(Lnet/minecraft/f3/World;Lnet/minecraft/f3/Pos;)I", Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC));
        }
        Path map = scratch.resolve("ov-route.json");
        Files.writeString(map, "{}");

        // Handler 1: @ModifyReturnValue(method="getLightColor") taking (int, World, State, Pos)I -> must emit explicit 3-arg descriptor!
        // Handler 2: @Inject(method="getLightColor") taking (CallbackInfo) -> matches both, must stay bare "getLightColor"!
        ClassWriter w = mixinHeader("m3/LightMixin", "net/minecraft/f3/Renderer");
        MethodVisitor m1 = w.visitMethod(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, "onLight", "(ILnet/minecraft/f3/World;Lnet/minecraft/f3/State;Lnet/minecraft/f3/Pos;)I", null, null);
        AnnotationVisitor av1 = m1.visitAnnotation(MODIFY_RETURN, false);
        AnnotationVisitor ms1 = av1.visitArray("method");
        ms1.visit(null, "getLightColor");
        ms1.visitEnd();
        AnnotationVisitor ats1 = av1.visitArray("at");
        AnnotationVisitor pt1 = ats1.visitAnnotation(null, MixinRetargets.AT);
        pt1.visit("value", "RETURN");
        pt1.visitEnd();
        ats1.visitEnd();
        av1.visitEnd();
        m1.visitCode();
        m1.visitVarInsn(Opcodes.ILOAD, 0);
        m1.visitInsn(Opcodes.IRETURN);
        m1.visitMaxs(0, 0);
        m1.visitEnd();

        JarPortFixesTest.injector(w, INJECT, "onAnyLight", "(" + CI + ")V", new String[] { "getLightColor" }, "RETURN", null, false, null);
        w.visitEnd();

        JarPort port = new JarPort(a, b, map);
        List<Map<String, Object>> runs = new ArrayList<>();
        byte[] portedJar = port.port(JarPortTest.jar(Map.of(
            "m3/LightMixin.class", w.toByteArray(),
            "fabric.mod.json", "{\"schemaVersion\":1,\"id\":\"m3\",\"version\":\"1\"}".getBytes(StandardCharsets.UTF_8))), "light.jar", runs);
        List<String> unlinked = Json.array(runs.get(0).get("unlinked")).stream().map(String::valueOf).toList();
        JarPortTest.expect(unlinked.isEmpty(), "overload mixin links cleanly: " + unlinked);

        Map<String, List<String>> selectors = methodSelectors(JarPortTest.entries(portedJar).get("m3/LightMixin.class"));
        JarPortTest.expect(selectors.get("onLight").equals(List.of("getLightColor(Lnet/minecraft/f3/World;Lnet/minecraft/f3/State;Lnet/minecraft/f3/Pos;)I")),
            "@ModifyReturnValue preserves exact 3-arg descriptor: " + selectors);
        JarPortTest.expect(selectors.get("onAnyLight").equals(List.of("getLightColor")),
            "0-arg @Inject keeps bare name matching all overloads: " + selectors);

        // Verify Fabric hand-back (ModNames.Back) emits ONLY method_23793 for onLight, NEVER method_23794!
        ModNames.Back back = new ModNames.Back(
            Map.of("net/minecraft/f3/Renderer", "net/minecraft/class_761", "net/minecraft/f3/World", "net/minecraft/class_1920",
                "net/minecraft/f3/State", "net/minecraft/class_2680", "net/minecraft/f3/Pos", "net/minecraft/class_2338"),
            Map.of("net/minecraft/f3/Renderer.getLightColor(Lnet/minecraft/f3/World;Lnet/minecraft/f3/State;Lnet/minecraft/f3/Pos;)I", "method_23793",
                "net/minecraft/f3/Renderer.getLightColor(Lnet/minecraft/f3/World;Lnet/minecraft/f3/Pos;)I", "method_23794"),
            Map.of(), b);
        byte[] handed = back.jar(portedJar);
        Map<String, List<String>> backSelectors = methodSelectors(JarPortTest.entries(handed).get("m3/LightMixin.class"));
        JarPortTest.expect(backSelectors.get("onLight").equals(List.of("method_23793(Lnet/minecraft/class_1920;Lnet/minecraft/class_2680;Lnet/minecraft/class_2338;)I")),
            "Fabric hand-back emits ONLY method_23793 for onLight (never method_23794): " + backSelectors);
    }

    // ------------------------------------------------------------------ 3. Anonymous class constructor (Pinger$1.<init>)
    static void checkAnonymousConstructor(Path scratch) throws Exception {
        String addr = "package net.minecraft.f3; public class Addr {}";
        String data = "package net.minecraft.f3; public class Data {}";
        String oldPinger = """
            package net.minecraft.f3;
            public class Pinger {
                public Object make(final Data d) {
                    return new Runnable() {
                        @Override public void run() { d.hashCode(); }
                    };
                }
            }
            """;
        String newPinger = """
            package net.minecraft.f3;
            public class Pinger {
                public Object make(final Data d, final Addr a) {
                    return new Runnable() {
                        @Override public void run() { d.hashCode(); a.hashCode(); }
                    };
                }
            }
            """;
        String shiftedPinger = """
            package net.minecraft.f3;
            public class Pinger {
                public Object make(final Data d, final Addr a) {
                    return new Object() {
                        @Override public String toString() { return "" + d + a; }
                    };
                }
            }
            """;
        Map<String, byte[]> older = JarPortBackTest.compile(scratch.resolve("anon-old"), Map.of(
            "net/minecraft/f3/Addr.java", addr, "net/minecraft/f3/Data.java", data, "net/minecraft/f3/Pinger.java", oldPinger), null);
        Map<String, byte[]> newer = JarPortBackTest.compile(scratch.resolve("anon-new"), Map.of(
            "net/minecraft/f3/Addr.java", addr, "net/minecraft/f3/Data.java", data, "net/minecraft/f3/Pinger.java", newPinger), null);
        Map<String, byte[]> shifted = JarPortBackTest.compile(scratch.resolve("anon-shift"), Map.of(
            "net/minecraft/f3/Addr.java", addr, "net/minecraft/f3/Data.java", data, "net/minecraft/f3/Pinger.java", shiftedPinger), null);

        // Deliberately omit anonymous net/minecraft/f3/Pinger$1 from GameDiff.Snap (exact real-world Snap behavior!).
        GameDiff.Snap a = GameDiff.read("1.20.1", older.entrySet().stream().filter(e -> !e.getKey().contains("$1")).map(Map.Entry::getValue).toList(), null, null);
        GameDiff.Snap b = GameDiff.read("1.20.2", newer.entrySet().stream().filter(e -> !e.getKey().contains("$1")).map(Map.Entry::getValue).toList(), null, null);
        GameDiff.Snap bShift = GameDiff.read("1.20.2", shifted.entrySet().stream().filter(e -> !e.getKey().contains("$1")).map(Map.Entry::getValue).toList(), null, null);
        Path map = scratch.resolve("anon-route.json");
        Files.writeString(map, "{}");

        // Mixin targeting anonymous net/minecraft/f3/Pinger$1.<init> taking (Pinger, Data, CallbackInfo).
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        w.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, "m3/PingerMixin", null, "java/lang/Object", null);
        AnnotationVisitor av = w.visitAnnotation("Lorg/spongepowered/asm/mixin/Mixin;", false);
        AnnotationVisitor ts = av.visitArray("targets");
        ts.visit(null, "net/minecraft/f3/Pinger$1");
        ts.visitEnd();
        av.visitEnd();
        JarPortFixesTest.injector(w, INJECT, "onInit", "(Lnet/minecraft/f3/Pinger;Lnet/minecraft/f3/Data;" + CI + ")V", new String[] { "<init>" }, "TAIL", null, false, null);
        w.visitEnd();

        // Case A: Same anonymous class (still implements Runnable), gained trailing Addr -> adapts cleanly!
        JarPort portOk = new JarPort(a, b, map);
        portOk.oldCode = new GameCode(older::get, null, older);
        portOk.newCode = new GameCode(newer::get, null, newer);
        List<Map<String, Object>> runsOk = new ArrayList<>();
        Map<String, byte[]> portedOk = JarPortTest.entries(portOk.port(JarPortTest.jar(Map.of(
            "m3/PingerMixin.class", w.toByteArray(),
            "fabric.mod.json", "{\"schemaVersion\":1,\"id\":\"m3\",\"version\":\"1\"}".getBytes(StandardCharsets.UTF_8))), "pinger-ok.jar", runsOk));
        List<String> unlinkedOk = Json.array(runsOk.get(0).get("unlinked")).stream().map(String::valueOf).toList();
        JarPortTest.expect(unlinkedOk.isEmpty(), "compatible anonymous Pinger$1.<init> gaining trailing Addr adapts cleanly: " + unlinkedOk);
        Map<String, List<String>> okSel = methodSelectors(portedOk.get("m3/PingerMixin.class"));
        JarPortTest.expect(okSel.get("onInit").equals(List.of("<init>(Lnet/minecraft/f3/Pinger;Lnet/minecraft/f3/Data;Lnet/minecraft/f3/Addr;)V")),
            "adapted selector names new 3-arg anonymous constructor: " + okSel);

        // Case B: Anonymous class $1 shifted to a different type (no longer Runnable) -> MUST NOT adapt, MUST flag!
        JarPort portShift = new JarPort(a, bShift, map);
        portShift.oldCode = new GameCode(older::get, null, older);
        portShift.newCode = new GameCode(shifted::get, null, shifted);
        List<Map<String, Object>> runsShift = new ArrayList<>();
        portShift.port(JarPortTest.jar(Map.of(
            "m3/PingerMixin.class", w.toByteArray(),
            "fabric.mod.json", "{\"schemaVersion\":1,\"id\":\"m3\",\"version\":\"1\"}".getBytes(StandardCharsets.UTF_8))), "pinger-shift.jar", runsShift);
        List<String> unlinkedShift = Json.array(runsShift.get(0).get("unlinked")).stream().map(String::valueOf).toList();
        JarPortTest.expect(unlinkedShift.stream().anyMatch(u -> u.contains("mixin target changed signature: net.minecraft.f3.Pinger$1.<init>")),
            "shifted anonymous Pinger$1.<init> is flagged instead of false-linking: " + unlinkedShift);
    }

    // ------------------------------------------------------------------ 3b. @Invoker("<init>") signature change
    static void checkConstructorInvoker(Path scratch) throws Exception {
        GameDiff.Snap a = new GameDiff.Snap("1.20.1"), b = new GameDiff.Snap("1.20.2");
        JarPortTest.snap(a, "net/minecraft/f3/Icon", Opcodes.ACC_PUBLIC | Opcodes.ACC_ENUM, "java/lang/Enum",
            "<init>(Ljava/lang/String;IIIII)V");
        JarPortTest.snap(b, "net/minecraft/f3/Icon", Opcodes.ACC_PUBLIC | Opcodes.ACC_ENUM, "java/lang/Enum",
            "<init>(Ljava/lang/String;ILjava/lang/Object;II)V");
        JarPortTest.snap(a, "net/minecraft/f3/Kept", Opcodes.ACC_PUBLIC, null, "<init>(II)V");
        JarPortTest.snap(b, "net/minecraft/f3/Kept", Opcodes.ACC_PUBLIC, null, "<init>(II)V");
        Path map = scratch.resolve("inv-route.json");
        Files.writeString(map, "{}");
        JarPort port = new JarPort(a, b, map);
        byte[] meta = "{\"schemaVersion\":1,\"id\":\"m3\",\"version\":\"1\"}".getBytes(StandardCharsets.UTF_8);

        ClassWriter wBad = mixinHeader("mod/IconInvoker", "net/minecraft/f3/Icon");
        MethodVisitor mBad = wBad.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_ABSTRACT,
            "create", "(Ljava/lang/String;IIIII)Lnet/minecraft/f3/Icon;", null, null);
        AnnotationVisitor invBad = mBad.visitAnnotation("Lorg/spongepowered/asm/mixin/gen/Invoker;", false);
        invBad.visit("value", "<init>");
        invBad.visitEnd();
        mBad.visitEnd();
        wBad.visitEnd();
        List<Map<String, Object>> badRuns = new ArrayList<>();
        port.port(JarPortTest.jar(Map.of("mod/IconInvoker.class", wBad.toByteArray(), "fabric.mod.json", meta)), "inv-bad.jar", badRuns);
        List<String> badUnlinked = Json.array(badRuns.get(0).get("unlinked")).stream().map(String::valueOf).toList();
        JarPortTest.expect(badUnlinked.stream().anyMatch(u -> u.contains("mixin invoker target gone") && u.contains("Icon.<init>(Ljava/lang/String;IIIII)V")),
            "changed @Invoker(\"<init>\") must flag mixin invoker target gone: " + badUnlinked);

        ClassWriter wOk = mixinHeader("mod/KeptInvoker", "net/minecraft/f3/Kept");
        MethodVisitor mOk = wOk.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_ABSTRACT,
            "createKept", "(II)Lnet/minecraft/f3/Kept;", null, null);
        mOk.visitAnnotation("Lorg/spongepowered/asm/mixin/gen/Invoker;", false).visitEnd();
        mOk.visitEnd();
        wOk.visitEnd();
        List<Map<String, Object>> okRuns = new ArrayList<>();
        port.port(JarPortTest.jar(Map.of("mod/KeptInvoker.class", wOk.toByteArray(), "fabric.mod.json", meta)), "inv-ok.jar", okRuns);
        List<String> okUnlinked = Json.array(okRuns.get(0).get("unlinked")).stream().map(String::valueOf).toList();
        JarPortTest.expect(okUnlinked.isEmpty(),
            "unchanged @Invoker create* constructor must link cleanly: " + okUnlinked);
    }

    // ------------------------------------------------------------------ 4. Kept-signature LocalCapture mismatch (PoseStack -> Matrix4fStack)
    static void checkKeptLocalCapture(Path scratch) throws Exception {
        String pose = "package net.minecraft.f3; public class PoseStack {}";
        String mat = "package net.minecraft.f3; public class Matrix4fStack {}";
        String gfx = "package net.minecraft.f3; public class GuiGraphics { public String tag = \"ok\"; }";
        String scr = "package net.minecraft.f3; public class Screen { public void renderWithTooltip(GuiGraphics g, int x, int y, float p) {} }";
        String oldGR = """
            package net.minecraft.f3;
            public class GameRenderer {
                public Screen screen;
                public void render(float dt, long time, boolean tick) {
                    PoseStack stack = new PoseStack();
                    GuiGraphics gui = new GuiGraphics();
                    if (screen != null && stack != null) {
                        screen.renderWithTooltip(gui, 0, 0, dt);
                    }
                }
            }
            """;
        String newGR = """
            package net.minecraft.f3;
            public class GameRenderer {
                public Screen screen;
                public void render(float dt, long time, boolean tick) {
                    Matrix4fStack stack = new Matrix4fStack();
                    GuiGraphics gui = new GuiGraphics();
                    if (screen != null && stack != null) {
                        screen.renderWithTooltip(gui, 0, 0, dt);
                    }
                }
            }
            """;
        Map<String, byte[]> older = JarPortBackTest.compile(scratch.resolve("lc-old"), Map.of(
            "net/minecraft/f3/PoseStack.java", pose, "net/minecraft/f3/Matrix4fStack.java", mat, "net/minecraft/f3/GuiGraphics.java", gfx,
            "net/minecraft/f3/Screen.java", scr, "net/minecraft/f3/GameRenderer.java", oldGR), null);
        Map<String, byte[]> newer = JarPortBackTest.compile(scratch.resolve("lc-new"), Map.of(
            "net/minecraft/f3/PoseStack.java", pose, "net/minecraft/f3/Matrix4fStack.java", mat, "net/minecraft/f3/GuiGraphics.java", gfx,
            "net/minecraft/f3/Screen.java", scr, "net/minecraft/f3/GameRenderer.java", newGR), null);
        GameDiff.Snap a = GameDiff.read("1.20.4", new ArrayList<>(older.values()), null, null);
        GameDiff.Snap b = GameDiff.read("1.20.5", new ArrayList<>(newer.values()), null, null);
        Path map = scratch.resolve("lc-route.json");
        Files.writeString(map, "{}");

        // Case A: Handler ignores PoseStack (only reads GuiGraphics) -> adapts to take Matrix4fStack in that slot!
        JarPort port = new JarPort(a, b, map);
        port.oldCode = new GameCode(older::get, null, older);
        port.newCode = new GameCode(newer::get, null, newer);
        List<Map<String, Object>> runsUnread = new ArrayList<>();
        Map<String, byte[]> portedUnread = JarPortTest.entries(port.port(JarPortTest.jar(Map.of(
            "m3/UnreadLocalMixin.class", localCaptureMixin("m3/UnreadLocalMixin", false),
            "m3.mixins.json", "{\"package\": \"m3\", \"mixins\": [\"UnreadLocalMixin\"], \"injectors\": {\"defaultRequire\": 1}}".getBytes(StandardCharsets.UTF_8),
            "fabric.mod.json", "{\"schemaVersion\":1,\"id\":\"m3\",\"version\":\"1\"}".getBytes(StandardCharsets.UTF_8))), "lc-unread.jar", runsUnread));
        List<String> unlinkedUnread = Json.array(runsUnread.get(0).get("unlinked")).stream().map(String::valueOf).toList();
        JarPortTest.expect(unlinkedUnread.isEmpty(), "unread changed LocalCapture local adapts cleanly: " + unlinkedUnread);
        Map<String, String> members = JarPortTest.members(portedUnread.get("m3/UnreadLocalMixin.class"));
        JarPortTest.expect(members.containsKey("method preRender(FJZ" + CI + "Lnet/minecraft/f3/Matrix4fStack;Lnet/minecraft/f3/GuiGraphics;)V"),
            "handler re-declared with Matrix4fStack instead of PoseStack: " + members.keySet());

        // Case B: Handler READS PoseStack -> MUST NOT adapt, MUST flag "mixin captured locals changed"!
        List<Map<String, Object>> runsRead = new ArrayList<>();
        port.port(JarPortTest.jar(Map.of(
            "m3/ReadLocalMixin.class", localCaptureMixin("m3/ReadLocalMixin", true),
            "m3.mixins.json", "{\"package\": \"m3\", \"mixins\": [\"ReadLocalMixin\"], \"injectors\": {\"defaultRequire\": 1}}".getBytes(StandardCharsets.UTF_8),
            "fabric.mod.json", "{\"schemaVersion\":1,\"id\":\"m3\",\"version\":\"1\"}".getBytes(StandardCharsets.UTF_8))), "lc-read.jar", runsRead);
        List<String> unlinkedRead = Json.array(runsRead.get(0).get("unlinked")).stream().map(String::valueOf).toList();
        JarPortTest.expect(unlinkedRead.stream().anyMatch(u -> u.contains("mixin captured locals changed: net.minecraft.f3.GameRenderer.render(FJZ)V")),
            "read changed LocalCapture local is flagged instead of false-linking: " + unlinkedRead);
    }

    static byte[] localCaptureMixin(String name, boolean readsPose) {
        ClassWriter w = mixinHeader(name, "net/minecraft/f3/GameRenderer");
        MethodVisitor m = w.visitMethod(Opcodes.ACC_PUBLIC, "preRender", "(FJZ" + CI + "Lnet/minecraft/f3/PoseStack;Lnet/minecraft/f3/GuiGraphics;)V", null, null);
        AnnotationVisitor av = m.visitAnnotation(INJECT, false);
        AnnotationVisitor ms = av.visitArray("method");
        ms.visit(null, "render(FJZ)V");
        ms.visitEnd();
        AnnotationVisitor ats = av.visitArray("at");
        AnnotationVisitor pt = ats.visitAnnotation(null, MixinRetargets.AT);
        pt.visit("value", "INVOKE");
        pt.visit("target", "Lnet/minecraft/f3/Screen;renderWithTooltip(Lnet/minecraft/f3/GuiGraphics;IIF)V");
        pt.visitEnd();
        ats.visitEnd();
        av.visitEnum("locals", "Lorg/spongepowered/asm/mixin/injection/callback/LocalCapture;", "CAPTURE_FAILHARD");
        av.visitEnd();
        m.visitCode();
        // Slots: 0=this, 1=float, 2-3=long, 4=boolean, 5=CI, 6=PoseStack, 7=GuiGraphics
        if (readsPose) {
            m.visitVarInsn(Opcodes.ALOAD, 6);
            m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/Object", "hashCode", "()I", false);
            m.visitInsn(Opcodes.POP);
        }
        m.visitVarInsn(Opcodes.ALOAD, 7);
        m.visitFieldInsn(Opcodes.GETFIELD, "net/minecraft/f3/GuiGraphics", "tag", "Ljava/lang/String;");
        m.visitInsn(Opcodes.POP);
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        w.visitEnd();
        return w.toByteArray();
    }

    static ClassWriter mixinHeader(String name, String target) {
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        w.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, name, null, "java/lang/Object", null);
        AnnotationVisitor av = w.visitAnnotation("Lorg/spongepowered/asm/mixin/Mixin;", false);
        AnnotationVisitor val = av.visitArray("value");
        val.visit(null, Type.getObjectType(target));
        val.visitEnd();
        av.visitEnd();
        return w;
    }

    static Map<String, List<String>> methodSelectors(byte[] cls) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        new ClassReader(cls).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] ex) {
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public AnnotationVisitor visitAnnotation(String d, boolean visible) {
                        return new AnnotationVisitor(Opcodes.ASM9) {
                            @Override
                            public AnnotationVisitor visitArray(String an) {
                                if (!"method".equals(an)) {
                                    return null;
                                }
                                return new AnnotationVisitor(Opcodes.ASM9) {
                                    @Override
                                    public void visit(String n, Object v) {
                                        if (v instanceof String s) {
                                            out.computeIfAbsent(name, k -> new ArrayList<>()).add(s);
                                        }
                                    }
                                };
                            }
                        };
                    }
                };
            }
        }, ClassReader.SKIP_CODE);
        return out;
    }
}
