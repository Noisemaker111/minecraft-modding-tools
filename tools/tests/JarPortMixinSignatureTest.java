import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.objectweb.asm.*;

/**
 * Unflagged client Mixin target signature redesigns (the FogRenderer.setupColor / setupFog / computeFogColor class):
 * 1. private @Shadow method whose target was removed or redesigned is flagged rather than skipped because it is private.
 * 2. Dot-separated Mixin selectors (owner.name(desc) and dotted.owner.name(desc)) and L...; @Mixin(targets) are resolved
 *    and flagged rather than silently kept.
 * 3. Loader-patched target descriptors whose vanilla overloads all changed signature in b are flagged rather than kept.
 * 4. Overloaded targets named without a descriptor pick the overload matching the handler's captured parameters instead
 *    of hiding behind a kept sibling overload.
 * 5. Non-@Inject handlers (@ModifyArgs, @Redirect) capturing the enclosing target's arguments are NOT silently retargeted
 *    when the target gains trailing parameters (e.g. FogRenderer.computeFogColor gaining boolean), while a @ModifyArg
 *    capturing no enclosing arguments still follows cleanly.
 */
final class JarPortMixinSignatureTest {

    static final String CI = "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;";
    static final String INJECT = "Lorg/spongepowered/asm/mixin/injection/Inject;";
    static final String MODIFY_ARGS = "Lorg/spongepowered/asm/mixin/injection/ModifyArgs;";
    static final String MODIFY_ARG = "Lorg/spongepowered/asm/mixin/injection/ModifyArg;";
    static final String ARGS = "Lorg/spongepowered/asm/mixin/injection/invoke/arg/Args;";

    static final String CAM = """
        package g8;
        public class Cam {}
        """;

    static final String VEC = """
        package g8;
        public class Vec {}
        """;

    static final String OLD_FOG = """
        package net.minecraft.client.renderer;
        import g8.Cam;
        import g8.Vec;
        public class FogRenderer {
            public static void helper(float r, float g) {}
            public static void setupColor(Cam cam, float partial, int dist) {
                helper(partial, (float) dist);
            }
            public static void setupFog(Cam cam, float start, float end) {
                helper(start, end);
            }
            public static Vec computeFogColor(Cam cam, float partial) {
                helper(partial, 0.0f);
                return new Vec();
            }
            public void render(int mode) {}
            public void render(Cam cam, float partial) {
                helper(partial, 1.0f);
            }
        }
        """;

    static final String NEW_FOG = """
        package net.minecraft.client.renderer;
        import g8.Cam;
        import g8.Vec;
        public class FogRenderer {
            public static void helper(float r, float g) {}
            public static Vec setupFog(Cam cam, Vec color, float start, float end) {
                helper(start, end);
                return color;
            }
            public static Vec computeFogColor(Cam cam, float partial, boolean thick) {
                helper(partial, thick ? 1.0f : 0.0f);
                return new Vec();
            }
            public void render(int mode) {}
            public void render(Cam cam, float partial, boolean thick) {
                helper(partial, thick ? 1.0f : 0.0f);
            }
        }
        """;

    public static void main(String[] args) throws Exception {
        Path scratch = Files.createDirectories(Path.of(args.length > 0 ? args[0] : ".runs/mixin-sig-test").resolve("sig"));
        Map<String, byte[]> older = JarPortBackTest.compile(scratch.resolve("older"),
            Map.of("g8/Cam.java", CAM, "g8/Vec.java", VEC, "net/minecraft/client/renderer/FogRenderer.java", OLD_FOG), null);
        Map<String, byte[]> newer = JarPortBackTest.compile(scratch.resolve("newer"),
            Map.of("g8/Cam.java", CAM, "g8/Vec.java", VEC, "net/minecraft/client/renderer/FogRenderer.java", NEW_FOG), null);

        GameDiff.Snap a = GameDiff.read("1.21.1", new ArrayList<>(older.values()), null, null);
        GameDiff.Snap b = GameDiff.read("1.21.2", new ArrayList<>(newer.values()), null, null);
        Path map = scratch.resolve("route.json");
        Files.writeString(map, "{}");

        // Case 1: private @Shadow method setupColor -> must be flagged as mixin method gone.
        List<String> shadowUnlinked = portOne(a, b, older, newer, map, "m8/ShadowMixin", privateShadowMixin());
        JarPortTest.expect(shadowUnlinked.stream().anyMatch(u -> u.contains("mixin method gone: net.minecraft.client.renderer.FogRenderer.setupColor")),
            "private @Shadow setupColor is flagged when removed: " + shadowUnlinked);

        // Case 2: dot-separated selector (owner.name(desc) and dotted.owner.name(desc)) + L...; @Mixin(targets).
        List<String> dotUnlinked = portOne(a, b, older, newer, map, "m8/DotMixin", dotSelectorMixin());
        JarPortTest.expect(dotUnlinked.stream().anyMatch(u -> u.contains("mixin target gone: net.minecraft.client.renderer.FogRenderer.setupColor")),
            "dot-separated FogRenderer.setupColor selector with L...; target is flagged: " + dotUnlinked);

        // Case 3: loader-patched descriptor on setupFog when vanilla setupFog changed signature in b.
        List<String> patchedUnlinked = portOne(a, b, older, newer, map, "m8/PatchedMixin", patchedDescriptorMixin());
        JarPortTest.expect(patchedUnlinked.stream().anyMatch(u -> u.contains("mixin target changed signature: net.minecraft.client.renderer.FogRenderer.setupFog(Lg8/Cam;FFI)V")),
            "loader-patched descriptor on redesigned setupFog is flagged: " + patchedUnlinked);

        // Case 4: overloaded method named without descriptor ("render") where handler captures (Cam, float, CI) and that overload changed.
        List<String> overloadUnlinked = portOne(a, b, older, newer, map, "m8/OverloadMixin", overloadMixin());
        JarPortTest.expect(overloadUnlinked.stream().anyMatch(u -> u.contains("mixin target changed signature: net.minecraft.client.renderer.FogRenderer.render(Lg8/Cam;F)V")),
            "overloaded target named without descriptor flags the overload matching the handler's captured args: " + overloadUnlinked);

        // Case 5: @ModifyArgs capturing enclosing target params on computeFogColor(Cam, float) -> computeFogColor(Cam, float, boolean).
        List<String> modifyArgsUnlinked = portOne(a, b, older, newer, map, "m8/ModifyArgsMixin", modifyArgsMixin());
        JarPortTest.expect(modifyArgsUnlinked.stream().anyMatch(u -> u.contains("mixin target changed signature: net.minecraft.client.renderer.FogRenderer.computeFogColor(Lg8/Cam;F)Lg8/Vec;")),
            "@ModifyArgs capturing enclosing params is flagged when target gains trailing boolean: " + modifyArgsUnlinked);

        // Control: @ModifyArg capturing NO enclosing params on computeFogColor(Cam, float) -> computeFogColor(Cam, float, boolean) still retargets.
        List<String> modifyArgControl = portOne(a, b, older, newer, map, "m8/ModifyArgControl", modifyArgControlMixin());
        JarPortTest.expect(modifyArgControl.isEmpty(),
            "@ModifyArg capturing no enclosing params still follows computeFogColor gaining a trailing boolean: " + modifyArgControl);

        JarPortTest.finish("JarPortMixinSignatureTest");
    }

    static List<String> portOne(GameDiff.Snap a, GameDiff.Snap b, Map<String, byte[]> older, Map<String, byte[]> newer, Path map, String name, byte[] cls) throws Exception {
        JarPort port = new JarPort(a, b, map);
        port.oldCode = new GameCode(older::get, null, older);
        port.newCode = new GameCode(newer::get, null, newer);
        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put(name + ".class", cls);
        files.put("fabric.mod.json", "{\"schemaVersion\":1,\"id\":\"m8\",\"version\":\"1\"}".getBytes(StandardCharsets.UTF_8));
        List<Map<String, Object>> runs = new ArrayList<>();
        port.port(JarPortTest.jar(files), name.replace('/', '-') + ".jar", runs);
        return Json.array(runs.get(0).get("unlinked")).stream().map(String::valueOf).toList();
    }

    static ClassWriter mixinHeader(String name, boolean descriptorTarget) {
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        w.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, name, null, "java/lang/Object", null);
        AnnotationVisitor av = w.visitAnnotation("Lorg/spongepowered/asm/mixin/Mixin;", false);
        if (descriptorTarget) {
            AnnotationVisitor targets = av.visitArray("targets");
            targets.visit(null, "Lnet/minecraft/client/renderer/FogRenderer;");
            targets.visitEnd();
        } else {
            AnnotationVisitor value = av.visitArray("value");
            value.visit(null, Type.getObjectType("net/minecraft/client/renderer/FogRenderer"));
            value.visitEnd();
        }
        av.visitEnd();
        return w;
    }

    static byte[] privateShadowMixin() {
        ClassWriter w = mixinHeader("m8/ShadowMixin", false);
        MethodVisitor m = w.visitMethod(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, "setupColor", "(Lg8/Cam;FI)V", null, null);
        m.visitAnnotation("Lorg/spongepowered/asm/mixin/Shadow;", false).visitEnd();
        m.visitCode();
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        w.visitEnd();
        return w.toByteArray();
    }

    static byte[] dotSelectorMixin() {
        ClassWriter w = mixinHeader("m8/DotMixin", true);
        JarPortFixesTest.injector(w, INJECT, "onDot", "(Lg8/Cam;FI" + CI + ")V",
            new String[] { "net.minecraft.client.renderer.FogRenderer.setupColor(Lg8/Cam;FI)V" }, "HEAD", null, true, null);
        w.visitEnd();
        return w.toByteArray();
    }

    static byte[] patchedDescriptorMixin() {
        ClassWriter w = mixinHeader("m8/PatchedMixin", false);
        JarPortFixesTest.injector(w, INJECT, "onPatched", "(" + CI + ")V",
            new String[] { "setupFog(Lg8/Cam;FFI)V" }, "HEAD", null, false, null);
        w.visitEnd();
        return w.toByteArray();
    }

    static byte[] overloadMixin() {
        ClassWriter w = mixinHeader("m8/OverloadMixin", false);
        JarPortFixesTest.injector(w, INJECT, "onRender", "(Lg8/Cam;F" + CI + ")V",
            new String[] { "render" }, "HEAD", null, true, null);
        w.visitEnd();
        return w.toByteArray();
    }

    static byte[] modifyArgsMixin() {
        ClassWriter w = mixinHeader("m8/ModifyArgsMixin", false);
        JarPortFixesTest.injector(w, MODIFY_ARGS, "onCompute", "(" + ARGS + "Lg8/Cam;F)V",
            new String[] { "computeFogColor(Lg8/Cam;F)Lg8/Vec;" }, "INVOKE", "Lnet/minecraft/client/renderer/FogRenderer;helper(FF)V", false, null);
        w.visitEnd();
        return w.toByteArray();
    }

    static byte[] modifyArgControlMixin() {
        ClassWriter w = mixinHeader("m8/ModifyArgControl", false);
        MethodVisitor m = w.visitMethod(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, "onArg", "(F)F", null, null);
        AnnotationVisitor av = m.visitAnnotation(MODIFY_ARG, false);
        AnnotationVisitor selectors = av.visitArray("method");
        selectors.visit(null, "computeFogColor(Lg8/Cam;F)Lg8/Vec;");
        selectors.visitEnd();
        AnnotationVisitor ats = av.visitArray("at");
        AnnotationVisitor point = ats.visitAnnotation(null, "Lorg/spongepowered/asm/mixin/injection/At;");
        point.visit("value", "INVOKE");
        point.visit("target", "Lnet/minecraft/client/renderer/FogRenderer;helper(FF)V");
        point.visitEnd();
        ats.visitEnd();
        av.visit("index", 0);
        av.visitEnd();
        m.visitCode();
        m.visitVarInsn(Opcodes.FLOAD, 0);
        m.visitInsn(Opcodes.FRETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        w.visitEnd();
        return w.toByteArray();
    }
}
