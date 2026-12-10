import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.objectweb.asm.*;

/**
 * Cross-owner Mixin retargeting (26.1.2 -> 26.2 Minecraft.setScreen / setOverlay -> Gui.setScreen / setOverlay):
 * 1. Pure mixin targeting delegated methods on Client moves cleanly to delegate owner Gui (including verified @Shadow
 *    fields that also moved to Gui and verified @At injection points).
 * 2. Mixin with a @Shadow field that stayed on Client (receiver state diverges) is NOT moved and stays honestly flagged.
 * 3. Mixin that casts `this` to Client is NOT moved and stays honestly flagged.
 * 4. Mixed mixin targeting both a kept method on Client and a moved method on Gui is NOT moved and stays flagged.
 * 5. Cross-owner @At(INVOKE, LClient;setOverlay(LOverlay;)V) inside another class's kept method retargets cleanly for
 *    @Inject, @ModifyArg, @ModifyArgs, @ModifyExpressionValue, and @WrapWithCondition (unread receiver), while
 *    @WrapWithCondition reading the old receiver with no public back-link stays honestly flagged.
 */
final class JarPortCrossOwnerMixinTest {

    static final String CI = "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;";
    static final String INJECT = "Lorg/spongepowered/asm/mixin/injection/Inject;";
    static final String MODIFY_ARG = "Lorg/spongepowered/asm/mixin/injection/ModifyArg;";
    static final String MODIFY_ARGS = "Lorg/spongepowered/asm/mixin/injection/ModifyArgs;";
    static final String MODIFY_EXPR = "Lcom/llamalad7/mixinextras/injector/ModifyExpressionValue;";
    static final String WRAP_COND = "Lcom/llamalad7/mixinextras/injector/v2/WrapWithCondition;";
    static final String ARGS = "Lorg/spongepowered/asm/mixin/injection/invoke/arg/Args;";

    static final String SCREEN = """
        package net.minecraft.c9;
        public class Screen {
            public void removed() {}
        }
        """;

    static final String OVERLAY = """
        package net.minecraft.c9;
        public class Overlay {}
        """;

    static final String PLAYER = """
        package net.minecraft.c9;
        public class Player {}
        """;

    static final String OLD_CLIENT = """
        package net.minecraft.c9;
        public class Client {
            public Screen screen;
            public Overlay overlay;
            public Player player;
            public void updateTitle() {}
            public void setScreen(Screen s) {
                if (this.screen != null) {
                    this.screen.removed();
                }
                this.screen = s;
                this.updateTitle();
            }
            public void setOverlay(Overlay o) {
                this.overlay = o;
            }
            public Overlay getOverlay() {
                return this.overlay;
            }
            public void pauseGame(boolean p) {
                this.setScreen(new Screen());
            }
        }
        """;

    static final String OLD_LOADER = """
        package net.minecraft.c9;
        public class LoadingOverlay {
            public Client client;
            public void render() {
                this.client.setOverlay(null);
                Overlay o = this.client.getOverlay();
                if (o != null) {
                    this.client.setScreen(new Screen());
                }
            }
        }
        """;

    static final String NEW_HUD = """
        package net.minecraft.c9;
        public class Hud {
            private final Client client;
            public Screen screen;
            public Overlay overlay;
            public Hud(Client client) {
                this.client = client;
            }
            public void setScreen(Screen s) {
                if (this.screen != null) {
                    this.screen.removed();
                }
                this.screen = s;
                this.client.updateTitle();
            }
            public void setOverlay(Overlay o) {
                this.overlay = o;
            }
            public Overlay overlay() {
                return this.overlay;
            }
        }
        """;

    static final String NEW_CLIENT = """
        package net.minecraft.c9;
        public class Client {
            public final Hud hud = new Hud(this);
            public Player player;
            public void updateTitle() {}
            public void pauseGame(boolean p) {
                this.hud.setScreen(new Screen());
            }
        }
        """;

    static final String NEW_LOADER = """
        package net.minecraft.c9;
        public class LoadingOverlay {
            public Client client;
            public void render() {
                this.client.hud.setOverlay(null);
                Overlay o = this.client.hud.overlay();
                if (o != null) {
                    this.client.hud.setScreen(new Screen());
                }
            }
        }
        """;

    static final String CLIENT_STANDIN = """
        package mmt.standin.c9;
        import c9.Client;
        import c9.Overlay;
        import c9.Screen;
        public final class ClientStandin {
        }
        """;

    static final String REAL_STANDIN = """
        package mmt.standin.net.minecraft.c9;
        import net.minecraft.c9.Overlay;
        import net.minecraft.c9.Screen;
        public final class Client {
            private Client() {}
            public static Screen screen(net.minecraft.c9.Client self) {
                return self.hud.screen;
            }
            public static void screen(net.minecraft.c9.Client self, Screen s) {
                self.hud.screen = s;
            }
            public static void setScreen(net.minecraft.c9.Client self, Screen s) {
                self.hud.setScreen(s);
            }
            public static void setOverlay(net.minecraft.c9.Client self, Overlay o) {
                self.hud.setOverlay(o);
            }
            public static Overlay getOverlay(net.minecraft.c9.Client self) {
                return self.hud.overlay();
            }
        }
        """;

    public static void main(String[] args) throws Exception {
        Path scratch = Files.createDirectories(Path.of(args.length > 0 ? args[0] : ".runs/cross-owner-test").resolve("cross"));
        Map<String, byte[]> older = JarPortBackTest.compile(scratch.resolve("older"), Map.of(
            "net/minecraft/c9/Screen.java", SCREEN, "net/minecraft/c9/Overlay.java", OVERLAY, "net/minecraft/c9/Player.java", PLAYER,
            "net/minecraft/c9/Client.java", OLD_CLIENT, "net/minecraft/c9/LoadingOverlay.java", OLD_LOADER), null);
        Map<String, byte[]> newer = JarPortBackTest.compile(scratch.resolve("newer"), Map.of(
            "net/minecraft/c9/Screen.java", SCREEN, "net/minecraft/c9/Overlay.java", OVERLAY, "net/minecraft/c9/Player.java", PLAYER,
            "net/minecraft/c9/Hud.java", NEW_HUD, "net/minecraft/c9/Client.java", NEW_CLIENT, "net/minecraft/c9/LoadingOverlay.java", NEW_LOADER), null);

        GameDiff.Snap a = GameDiff.read("26.1.2", new ArrayList<>(older.values()), null, null);
        GameDiff.Snap b = GameDiff.read("26.2", new ArrayList<>(newer.values()), null, null);
        Path kb = Files.createDirectories(scratch.resolve("kb"));
        Path fixes = kb.resolve("fixes.json");
        Files.writeString(fixes, "{\"rules\": []}");
        Path standinFile = kb.resolve("standins/26.1.2-26.2/net/minecraft/c9/Client.java");
        Files.createDirectories(standinFile.getParent());
        Files.writeString(standinFile, REAL_STANDIN);
        Path map = scratch.resolve("route.json");
        Files.writeString(map, "{}");

        // 1. Whole-mixin move with moved @Shadow screen + @At(INVOKE, Screen.removed) -> moves to c9.Hud and links!
        Result moved = portOne(a, b, older, newer, fixes, map, "m9/SoundMixin", soundStyleMixin());
        JarPortTest.expect(moved.unlinked.isEmpty(), "pure delegated mixin with moved @Shadow screen links cleanly: " + moved.unlinked);
        String movedAnno = mixinAnnotationSummary(moved.ported.get("m9/SoundMixin.class"));
        JarPortTest.expect(movedAnno.contains("Lnet/minecraft/c9/Hud;") && movedAnno.contains("Lnet/minecraft/c9/Hud;setScreen(Lnet/minecraft/c9/Screen;)V"),
            "mixin target rewritten to c9.Hud and selector to Hud.setScreen: " + movedAnno);

        // 2. Receiver state divergence: @Shadow Player player stayed on Client -> MUST NOT move, stays flagged!
        Result divergedShadow = portOne(a, b, older, newer, fixes, map, "m9/DivergedShadow", divergedShadowMixin());
        JarPortTest.expect(divergedShadow.unlinked.stream().anyMatch(u -> u.contains("net.minecraft.c9.Client.setScreen")),
            "mixin with @Shadow field that stayed on Client must stay flagged: " + divergedShadow.unlinked);

        // 3. Receiver cast: ((Client) (Object) this) -> MUST NOT move, stays flagged!
        Result castThis = portOne(a, b, older, newer, fixes, map, "m9/CastThis", castThisMixin());
        JarPortTest.expect(castThis.unlinked.stream().anyMatch(u -> u.contains("net.minecraft.c9.Client.setScreen")),
            "mixin casting this to Client must stay flagged: " + castThis.unlinked);

        // 4. Mixed mixin: injects into both pauseGame (stayed on Client) and setOverlay (moved to Hud) -> stays flagged!
        Result mixed = portOne(a, b, older, newer, fixes, map, "m9/MixedMixin", mixedMixin());
        JarPortTest.expect(mixed.unlinked.stream().anyMatch(u -> u.contains("net.minecraft.c9.Client.setOverlay")),
            "mixed mixin targeting both kept and moved methods must stay flagged: " + mixed.unlinked);

        // 5. Cross-owner @At(INVOKE) inside LoadingOverlay.render (kept on LoadingOverlay):
        //    @Inject, @ModifyArg, @ModifyArgs, @ModifyExpressionValue, and @WrapWithCondition (unread receiver) ALL link!
        Result atRetarget = portOne(a, b, older, newer, fixes, map, "m9/AtRetarget", atRetargetMixin());
        JarPortTest.expect(atRetarget.unlinked.isEmpty(), "cross-owner @At injectors link cleanly: " + atRetarget.unlinked);
        String atAnno = mixinAnnotationSummary(atRetarget.ported.get("m9/AtRetarget.class"));
        JarPortTest.expect(atAnno.contains("Lnet/minecraft/c9/Hud;setOverlay(Lnet/minecraft/c9/Overlay;)V") && atAnno.contains("Lnet/minecraft/c9/Hud;overlay()Lnet/minecraft/c9/Overlay;")
                && atAnno.contains("Lnet/minecraft/c9/Hud;setScreen(Lnet/minecraft/c9/Screen;)V"),
            "all @At targets retargeted to c9.Hud: " + atAnno);

        // 6. @WrapWithCondition that READS the old Client receiver (and Hud.client is private) -> stays flagged!
        Result atReadsRecv = portOne(a, b, older, newer, fixes, map, "m9/AtReadsRecv", wrapCondReadsReceiverMixin());
        JarPortTest.expect(atReadsRecv.unlinked.stream().anyMatch(u -> u.contains("net.minecraft.c9.Client.setOverlay")),
            "@WrapWithCondition reading old receiver with no public back-link must stay flagged: " + atReadsRecv.unlinked);

        JarPortTest.finish("JarPortCrossOwnerMixinTest");
    }

    record Result(List<String> unlinked, Map<String, byte[]> ported) {}

    static Result portOne(GameDiff.Snap a, GameDiff.Snap b, Map<String, byte[]> older, Map<String, byte[]> newer, Path fixes, Path map, String name, byte[] cls) throws Exception {
        JarPort port = new JarPort(a, b, map);
        port.fixes(fixes);
        port.oldCode = new GameCode(older::get, null, older);
        port.newCode = new GameCode(newer::get, null, newer);
        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put(name + ".class", cls);
        files.put("m9.mixins.json", ("{\"package\": \"m9\", \"mixins\": [\"" + name.substring(3) + "\"], \"injectors\": {\"defaultRequire\": 1}}").getBytes(StandardCharsets.UTF_8));
        files.put("fabric.mod.json", "{\"schemaVersion\":1,\"id\":\"m9\",\"version\":\"1\"}".getBytes(StandardCharsets.UTF_8));
        List<Map<String, Object>> runs = new ArrayList<>();
        byte[] out = port.port(JarPortTest.jar(files), name.replace('/', '-') + ".jar", runs);
        List<String> unlinked = Json.array(runs.get(0).get("unlinked")).stream().map(String::valueOf).toList();
        return new Result(unlinked, JarPortTest.entries(out));
    }

    static ClassWriter mixinHeader(String name, String target) {
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        w.visit(Opcodes.V21, Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, name, null, "java/lang/Object", null);
        AnnotationVisitor av = w.visitAnnotation("Lorg/spongepowered/asm/mixin/Mixin;", false);
        AnnotationVisitor val = av.visitArray("value");
        val.visit(null, Type.getObjectType(target));
        val.visitEnd();
        av.visitEnd();
        return w;
    }

    static byte[] soundStyleMixin() {
        ClassWriter w = mixinHeader("m9/SoundMixin", "net/minecraft/c9/Client");
        FieldVisitor f = w.visitField(Opcodes.ACC_PUBLIC, "screen", "Lnet/minecraft/c9/Screen;", null, null);
        f.visitAnnotation("Lorg/spongepowered/asm/mixin/Shadow;", false).visitEnd();
        f.visitEnd();
        MethodVisitor m = w.visitMethod(Opcodes.ACC_PRIVATE, "onSetScreen", "(Lnet/minecraft/c9/Screen;" + CI + ")V", null, null);
        AnnotationVisitor av = m.visitAnnotation(INJECT, false);
        AnnotationVisitor methods = av.visitArray("method");
        methods.visit(null, "setScreen");
        methods.visitEnd();
        AnnotationVisitor ats = av.visitArray("at");
        AnnotationVisitor pt = ats.visitAnnotation(null, MixinRetargets.AT);
        pt.visit("value", "INVOKE");
        pt.visit("target", "Lnet/minecraft/c9/Screen;removed()V");
        pt.visitEnd();
        ats.visitEnd();
        av.visitEnd();
        m.visitCode();
        m.visitVarInsn(Opcodes.ALOAD, 0);
        m.visitFieldInsn(Opcodes.GETFIELD, "m9/SoundMixin", "screen", "Lnet/minecraft/c9/Screen;");
        m.visitInsn(Opcodes.POP);
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        w.visitEnd();
        return w.toByteArray();
    }

    static byte[] divergedShadowMixin() {
        ClassWriter w = mixinHeader("m9/DivergedShadow", "net/minecraft/c9/Client");
        FieldVisitor f = w.visitField(Opcodes.ACC_PUBLIC, "player", "Lnet/minecraft/c9/Player;", null, null);
        f.visitAnnotation("Lorg/spongepowered/asm/mixin/Shadow;", false).visitEnd();
        f.visitEnd();
        MethodVisitor m = w.visitMethod(Opcodes.ACC_PRIVATE, "onSetScreen", "(Lnet/minecraft/c9/Screen;" + CI + ")V", null, null);
        AnnotationVisitor av = m.visitAnnotation(INJECT, false);
        AnnotationVisitor methods = av.visitArray("method");
        methods.visit(null, "setScreen");
        methods.visitEnd();
        AnnotationVisitor ats = av.visitArray("at");
        AnnotationVisitor pt = ats.visitAnnotation(null, MixinRetargets.AT);
        pt.visit("value", "HEAD");
        pt.visitEnd();
        ats.visitEnd();
        av.visitEnd();
        m.visitCode();
        m.visitVarInsn(Opcodes.ALOAD, 0);
        m.visitFieldInsn(Opcodes.GETFIELD, "m9/DivergedShadow", "player", "Lnet/minecraft/c9/Player;");
        m.visitInsn(Opcodes.POP);
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        w.visitEnd();
        return w.toByteArray();
    }

    static byte[] castThisMixin() {
        ClassWriter w = mixinHeader("m9/CastThis", "net/minecraft/c9/Client");
        MethodVisitor m = w.visitMethod(Opcodes.ACC_PRIVATE, "onSetScreen", "(Lnet/minecraft/c9/Screen;" + CI + ")V", null, null);
        AnnotationVisitor av = m.visitAnnotation(INJECT, false);
        AnnotationVisitor methods = av.visitArray("method");
        methods.visit(null, "setScreen");
        methods.visitEnd();
        AnnotationVisitor ats = av.visitArray("at");
        AnnotationVisitor pt = ats.visitAnnotation(null, MixinRetargets.AT);
        pt.visit("value", "HEAD");
        pt.visitEnd();
        ats.visitEnd();
        av.visitEnd();
        m.visitCode();
        m.visitVarInsn(Opcodes.ALOAD, 0);
        m.visitTypeInsn(Opcodes.CHECKCAST, "net/minecraft/c9/Client");
        m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "net/minecraft/c9/Client", "updateTitle", "()V", false);
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        w.visitEnd();
        return w.toByteArray();
    }

    static byte[] mixedMixin() {
        ClassWriter w = mixinHeader("m9/MixedMixin", "net/minecraft/c9/Client");
        JarPortFixesTest.injector(w, INJECT, "onPause", "(Z" + CI + ")V", new String[] { "pauseGame" }, "HEAD", null, false, null);
        JarPortFixesTest.injector(w, INJECT, "onOverlay", "(Lnet/minecraft/c9/Overlay;" + CI + ")V", new String[] { "setOverlay" }, "RETURN", null, false, null);
        w.visitEnd();
        return w.toByteArray();
    }

    static byte[] atRetargetMixin() {
        ClassWriter w = mixinHeader("m9/AtRetarget", "net/minecraft/c9/LoadingOverlay");
        // @Inject at INVOKE Client.setOverlay
        JarPortFixesTest.injector(w, INJECT, "onOverlay", "(" + CI + ")V", new String[] { "render" }, "INVOKE", "Lnet/minecraft/c9/Client;setOverlay(Lnet/minecraft/c9/Overlay;)V", false, null);
        // @ModifyExpressionValue at INVOKE Client.getOverlay -> Hud.overlay
        MethodVisitor mev = w.visitMethod(Opcodes.ACC_PRIVATE, "modOverlay", "(Lnet/minecraft/c9/Overlay;)Lnet/minecraft/c9/Overlay;", null, null);
        annotateAt(mev, MODIFY_EXPR, "render", "Lnet/minecraft/c9/Client;getOverlay()Lnet/minecraft/c9/Overlay;");
        mev.visitCode();
        mev.visitVarInsn(Opcodes.ALOAD, 1);
        mev.visitInsn(Opcodes.ARETURN);
        mev.visitMaxs(0, 0);
        mev.visitEnd();
        // @ModifyArg at INVOKE Client.setScreen -> Hud.setScreen
        MethodVisitor ma = w.visitMethod(Opcodes.ACC_PRIVATE, "modArg", "(Lnet/minecraft/c9/Screen;)Lnet/minecraft/c9/Screen;", null, null);
        annotateAt(ma, MODIFY_ARG, "render", "Lnet/minecraft/c9/Client;setScreen(Lnet/minecraft/c9/Screen;)V");
        ma.visitCode();
        ma.visitVarInsn(Opcodes.ALOAD, 1);
        ma.visitInsn(Opcodes.ARETURN);
        ma.visitMaxs(0, 0);
        ma.visitEnd();
        // @ModifyArgs at INVOKE Client.setScreen -> Hud.setScreen
        MethodVisitor mas = w.visitMethod(Opcodes.ACC_PRIVATE, "modArgs", "(" + ARGS + ")V", null, null);
        annotateAt(mas, MODIFY_ARGS, "render", "Lnet/minecraft/c9/Client;setScreen(Lnet/minecraft/c9/Screen;)V");
        mas.visitCode();
        mas.visitInsn(Opcodes.RETURN);
        mas.visitMaxs(0, 0);
        mas.visitEnd();
        // @WrapWithCondition (unread receiver param 0!) at INVOKE Client.setOverlay -> Hud.setOverlay
        MethodVisitor wc = w.visitMethod(Opcodes.ACC_PRIVATE, "wrapCond", "(Lnet/minecraft/c9/Client;Lnet/minecraft/c9/Overlay;)Z", null, null);
        annotateAt(wc, WRAP_COND, "render", "Lnet/minecraft/c9/Client;setOverlay(Lnet/minecraft/c9/Overlay;)V");
        wc.visitCode();
        wc.visitVarInsn(Opcodes.ALOAD, 2);
        Label notNull = new Label();
        wc.visitJumpInsn(Opcodes.IFNONNULL, notNull);
        wc.visitInsn(Opcodes.ICONST_0);
        wc.visitInsn(Opcodes.IRETURN);
        wc.visitLabel(notNull);
        wc.visitFrame(Opcodes.F_SAME, 0, null, 0, null);
        wc.visitInsn(Opcodes.ICONST_1);
        wc.visitInsn(Opcodes.IRETURN);
        wc.visitMaxs(0, 0);
        wc.visitEnd();
        w.visitEnd();
        return w.toByteArray();
    }

    static byte[] wrapCondReadsReceiverMixin() {
        ClassWriter w = mixinHeader("m9/AtReadsRecv", "net/minecraft/c9/LoadingOverlay");
        MethodVisitor wc = w.visitMethod(Opcodes.ACC_PRIVATE, "wrapCondReads", "(Lnet/minecraft/c9/Client;Lnet/minecraft/c9/Overlay;)Z", null, null);
        annotateAt(wc, WRAP_COND, "render", "Lnet/minecraft/c9/Client;setOverlay(Lnet/minecraft/c9/Overlay;)V");
        wc.visitCode();
        wc.visitVarInsn(Opcodes.ALOAD, 1);
        wc.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "net/minecraft/c9/Client", "updateTitle", "()V", false);
        wc.visitInsn(Opcodes.ICONST_1);
        wc.visitInsn(Opcodes.IRETURN);
        wc.visitMaxs(0, 0);
        wc.visitEnd();
        w.visitEnd();
        return w.toByteArray();
    }

    static void annotateAt(MethodVisitor mv, String kind, String method, String target) {
        AnnotationVisitor av = mv.visitAnnotation(kind, false);
        AnnotationVisitor ms = av.visitArray("method");
        ms.visit(null, method);
        ms.visitEnd();
        AnnotationVisitor ats = av.visitArray("at");
        AnnotationVisitor pt = ats.visitAnnotation(null, MixinRetargets.AT);
        pt.visit("value", "INVOKE");
        pt.visit("target", target);
        pt.visitEnd();
        ats.visitEnd();
        av.visitEnd();
    }

    static String mixinAnnotationSummary(byte[] cls) {
        StringBuilder sb = new StringBuilder();
        AnnotationVisitor collector = new AnnotationVisitor(Opcodes.ASM9) {
            @Override
            public void visit(String name, Object value) {
                sb.append(name).append('=').append(value).append(';');
            }

            @Override
            public AnnotationVisitor visitArray(String name) {
                return this;
            }

            @Override
            public AnnotationVisitor visitAnnotation(String name, String desc) {
                return this;
            }
        };
        new ClassReader(cls).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public AnnotationVisitor visitAnnotation(String d, boolean v) {
                return collector;
            }

            @Override
            public MethodVisitor visitMethod(int a, String n, String d, String s, String[] e) {
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public AnnotationVisitor visitAnnotation(String ad, boolean v) {
                        return collector;
                    }
                };
            }
        }, ClassReader.SKIP_CODE);
        return sb.toString();
    }
}
