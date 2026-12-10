import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.objectweb.asm.*;

/**
 * The porter's fixes that need nothing learned, each run on this JVM against real classes of the new release:
 * a mixin @Inject moved to its target's new signature (and its handler re-declared with the new parameters), a mod
 * override bridged to a game method that took other parameters, a member the new release closed opened through the
 * mod's access transformer, and access transformer lines for members that are gone commented out. Injectors that take
 * the changed call's own arguments, handlers that capture locals and injection points the new method no longer has
 * stay reported.
 */
final class JarPortFixesTest {

    public static void main(String[] args) throws Exception {
        Path scratch = Files.createDirectories(Path.of(args[0]));
        check(scratch);
        changedTargets(scratch);
        JarPortTest.finish("JarPortFixesTest");
    }

    static final String STR = "Ljava/lang/String;";
    static final String CI = "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;";
    static final String INJECT = "Lorg/spongepowered/asm/mixin/injection/Inject;";

    static void check(Path scratch) throws Exception {
        GameDiff.Snap a = new GameDiff.Snap("1.0"), b = new GameDiff.Snap("2.0");
        b.loaderVersion = "2.0.1";
        for (GameDiff.Snap s : List.of(a, b)) {
            JarPortTest.snap(s, "g3/Light", 0, null);
            JarPortTest.snap(s, "g3/Alloc", 0, null);
        }
        JarPortTest.snap(a, "g3/Win", 0, null, "go(Z)V", "run()V", "tick()V", "draw()V", "gone()V", "paint(Lg3/Light;" + STR + ")V", "shade(Lg3/Light;)V", "use()V", "calc(I)V");
        GameDiff.Cls newWin = JarPortTest.snap(b, "g3/Win", 0, null, "go(ZI)V", "run()V", "tick()V", "draw()V", "paint(Lg3/Alloc;" + STR + ")V", "shade(Lg3/Alloc;)V", "use()V", "calc(IZ)V");
        newWin.methods.get("calc(IZ)V").flags |= Opcodes.ACC_STATIC;
        JarPortTest.snap(a, "g3/Hook", Opcodes.ACC_ABSTRACT, null, "handle(" + STR + "I)" + STR, "fire()" + STR);
        GameDiff.Cls hook = JarPortTest.snap(b, "g3/Hook", Opcodes.ACC_ABSTRACT, null, "handle(I" + STR + "Lg3/Alloc;)" + STR, "fire()" + STR);
        hook.methods.get("handle(I" + STR + "Lg3/Alloc;)" + STR).flags |= Opcodes.ACC_ABSTRACT;
        GameDiff.Cls oldBox = JarPortTest.snap(a, "g3/Box", 0, null);
        oldBox.fields.put("size", new GameDiff.Fld(oldBox, "size", "I", Opcodes.ACC_PUBLIC));
        oldBox.fields.put("removed", new GameDiff.Fld(oldBox, "removed", "I", Opcodes.ACC_PUBLIC));
        GameDiff.Cls box = JarPortTest.snap(b, "g3/Box", 0, null);
        box.fields.put("size", new GameDiff.Fld(box, "size", "I", Opcodes.ACC_PRIVATE));
        JarPortTest.snap(a, "g3/Gone", 0, null);
        Path map = scratch.resolve("route-fixes.json");
        Files.writeString(map, """
            {"signatures": [{"owner": "g3.Win", "from": "go", "desc": "(Z)V", "to": "go", "newDesc": "(ZI)V"},
                            {"owner": "g3.Win", "from": "paint", "desc": "(Lg3/Light;Ljava/lang/String;)V", "to": "paint", "newDesc": "(Lg3/Alloc;Ljava/lang/String;)V"},
                            {"owner": "g3.Hook", "from": "handle", "desc": "(Ljava/lang/String;I)Ljava/lang/String;", "to": "handle", "newDesc": "(ILjava/lang/String;Lg3/Alloc;)Ljava/lang/String;"}]}
            """);

        Map<String, byte[]> files = new LinkedHashMap<>();
        // A transformer the metadata names with a single-quoted TOML string: the loader reads that file, not the default one.
        files.put("META-INF/neoforge.mods.toml", "modLoader=\"javafml\"\n[[accessTransformers]]\nfile='META-INF/custom.cfg'\n".getBytes(StandardCharsets.UTF_8));
        files.put("META-INF/custom.cfg", "public g3.Gone\npublic g3.Box removed\n".getBytes(StandardCharsets.UTF_8));
        files.put("m3/WinMixin.class", winMixin());
        files.put("m3/MyHook.class", myHook());
        files.put("m3/Reader.class", reader());
        List<Map<String, Object>> results = new ArrayList<>();
        JarPort port = new JarPort(a, b, map);
        port.newCode = new GameCode(Map.of("g3/Win", win(false))::get, null);
        port.oldCode = new GameCode(Map.of("g3/Win", win(true))::get, null);
        Map<String, byte[]> ported = JarPortTest.entries(port.port(JarPortTest.jar(files), "fixes.jar", results));
        List<String> unlinked = Json.array(results.get(0).get("unlinked")).stream().map(String::valueOf).toList();

        Map<String, String> mixin = strings(ported.get("m3/WinMixin.class"));
        JarPortTest.expect(mixin.get("onGo(" + CI + ")V").equals("go(ZI)V HEAD"),
            "an @Inject whose handler takes only its CallbackInfo moves to the target's new signature: " + mixin);
        JarPortTest.expect(mixin.get("onTick(" + CI + ")V").equals("go(ZI)V INVOKE Lg3/Win;tick()V"),
            "and so does one at a call the new method still makes: " + mixin);
        JarPortTest.expect(mixin.get("onRun(" + CI + ")V").equals("run()V INVOKE Lg3/Win;go(ZI)V"),
            "an @Inject at a call that took other parameters moves when the method still makes it: " + mixin);
        JarPortTest.expect(mixin.get("onGone(" + CI + ")V").startsWith("go(Z)V") && mixin.get("onLocals(Z" + CI + "I)V").startsWith("go(Z)V")
            && mixin.get("redirect(Lg3/Win;Lg3/Light;" + STR + ")V").startsWith("paint(Lg3/Light;")
            && mixin.get("onShade(Lg3/Light;" + CI + ")V").startsWith("shade(Lg3/Light;)V"),
            "a call the new method no longer makes, captured locals, a @Redirect and a handler reading an argument that is gone stay as written: " + mixin);
        JarPortTest.expect(mixin.get("onDraw(" + CI + ")V").startsWith("go(Z)V") && mixin.get("onSecondTick(" + CI + ")V").startsWith("go(Z)V"),
            "so do a call the new method makes only inside a lambda, and an @At ordinal whose occurrence is gone: " + mixin);
        JarPortTest.expect(unlinked.contains("mixin target changed signature: g3.Win.go(Z)V")
            && unlinked.contains("mixin target changed signature: g3.Win.paint(Lg3/Light;Ljava/lang/String;)V"),
            "and are reported: " + unlinked);
        // Injectors that take the changed call's arguments, in use(), which kept its signature: a @Redirect reading only the
        // String is re-declared with the new arguments; one reading the Light stays reported; a @ModifyArg of the String moves.
        JarPortTest.expect(mixin.get("onUsePaint(Lg3/Win;Lg3/Alloc;" + STR + ")V").equals("use()V INVOKE Lg3/Win;paint(Lg3/Alloc;" + STR + ")V")
            && mixin.containsKey("onUsePaint$mmt(Lg3/Win;Lg3/Light;" + STR + ")V")
            && mixin.get("onUseLight(Lg3/Win;Lg3/Light;" + STR + ")V").equals("use()V INVOKE Lg3/Win;paint(Lg3/Light;" + STR + ")V")
            && mixin.get("onUseText(" + STR + ")" + STR).equals("use()V INVOKE Lg3/Win;paint(Lg3/Alloc;" + STR + ")V"),
            "a @Redirect and a @ModifyArg follow a call that took other arguments where the handler can take the new ones: " + mixin);
        // calc(int), which 2.0 made static and gave a boolean: a handler that never reads its own object is made static too.
        JarPortTest.expect("calc(IZ)V HEAD".equals(mixin.get("onCalc(IZ" + CI + ")V")),
            "a handler into a target made static follows it: " + mixin);
        JarPortTest.expect(mixin.get("onPaint(Lg3/Alloc;" + STR + CI + ")V").equals("paint(Lg3/Alloc;" + STR + ")V HEAD")
            && mixin.containsKey("onPaint$mmt(Lg3/Light;" + STR + CI + ")V"),
            "a handler that takes the target's arguments is re-declared with the new ones: " + mixin.keySet());

        String at = new String(ported.get("META-INF/custom.cfg"), StandardCharsets.UTF_8);
        JarPortTest.expect(at.startsWith("# public g3.Gone  # mmt port: gone in 2.0\n# public g3.Box removed  # mmt port: gone in 2.0\n")
            && unlinked.stream().noneMatch(u -> u.startsWith("access transformer")),
            "access transformer lines for a class or member that is gone are commented out, not reported: " + at);
        JarPortTest.expect(at.contains("\npublic g3.Box size\n") && unlinked.stream().noneMatch(u -> u.contains("g3.Box.size")),
            "a field the new release made private is opened through the mod's access transformer: " + at);
        JarPortTest.expect(unlinked.stream().noneMatch(u -> u.contains("g3.Hook")), "an override bridged to the new signature is not reported: " + unlinked);

        Map<String, byte[]> classes = new HashMap<>(JarPortTest.newGame());
        classes.put("org/spongepowered/asm/mixin/injection/callback/CallbackInfo", JarPortTest.real(CI.substring(1, CI.length() - 1), "java/lang/Object", 0, new String[0], w -> { }));
        classes.put("g3/Light", JarPortTest.real("g3/Light", "java/lang/Object", 0, new String[0], w -> { }));
        classes.put("g3/Alloc", JarPortTest.real("g3/Alloc", "java/lang/Object", 0, new String[0], w -> { }));
        classes.put("g3/Win", JarPortTest.real("g3/Win", "java/lang/Object", 0, new String[0], w -> { }));
        classes.put("g3/Hook", newHook());
        classes.put("g3/Box", newBox(at));
        for (String c : List.of("m3/WinMixin", "m3/MyHook", "m3/Reader")) {
            classes.put(c, ported.get(c + ".class"));
        }
        ClassLoader loader = new ClassLoader(null) {
            @Override
            protected Class<?> findClass(String name) throws ClassNotFoundException {
                byte[] bytes = classes.get(name.replace('.', '/'));
                if (bytes == null) {
                    return Class.forName(name, false, ClassLoader.getPlatformClassLoader());
                }
                return defineClass(name, bytes, 0, bytes.length);
            }
        };
        String trace;
        try {
            Object m = loader.loadClass("m3.WinMixin").getConstructor().newInstance();
            Class<?> ci = loader.loadClass("org.spongepowered.asm.mixin.injection.callback.CallbackInfo");
            var onPaint = m.getClass().getDeclaredMethod("onPaint", loader.loadClass("g3.Alloc"), String.class, ci);
            onPaint.setAccessible(true);
            onPaint.invoke(m, null, "p", ci.getConstructor().newInstance());
            var onUsePaint = m.getClass().getDeclaredMethod("onUsePaint", loader.loadClass("g3.Win"), loader.loadClass("g3.Alloc"), String.class);
            onUsePaint.setAccessible(true);
            onUsePaint.invoke(m, null, null, "u");
            var onCalc = m.getClass().getDeclaredMethod("onCalc", int.class, boolean.class, ci);
            onCalc.setAccessible(true);
            if (!java.lang.reflect.Modifier.isStatic(onCalc.getModifiers())) {
                throw new LinkageError("onCalc is not static");
            }
            onCalc.invoke(null, 4, true, ci.getConstructor().newInstance());
            Object myHook = loader.loadClass("m3.MyHook").getConstructor().newInstance();
            Object fired = myHook.getClass().getMethod("fire").invoke(myHook);
            Class<?> boxType = loader.loadClass("g3.Box");
            Object size = loader.loadClass("m3.Reader").getMethod("read", boxType).invoke(null, boxType.getConstructor().newInstance());
            trace = loader.loadClass("g2.Log").getField("out").get(null) + String.valueOf(fired) + ";size:" + size;
        } catch (ReflectiveOperationException | LinkageError failed) {
            trace = "failed: " + (failed.getCause() == null ? failed : failed.getCause());
        }
        JarPortTest.expect(trace.equals("paint:p;use:u;calc:4;a7;size:5"),
            "the re-declared handler calls the original with the arguments it had, the game calls the bridged override, "
                + "and the opened field links with the access transformer applied: " + trace);
    }

    /** m3.WinMixin, a @Mixin(g3.Win) with one handler for each case. */
    static byte[] winMixin() {
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        w.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, "m3/WinMixin", null, "java/lang/Object", null);
        AnnotationVisitor target = w.visitAnnotation("Lorg/spongepowered/asm/mixin/Mixin;", false);
        AnnotationVisitor value = target.visitArray("value");
        value.visit(null, Type.getObjectType("g3/Win"));
        value.visitEnd();
        target.visitEnd();
        MethodVisitor init = w.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        init.visitCode();
        init.visitVarInsn(Opcodes.ALOAD, 0);
        init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        init.visitInsn(Opcodes.RETURN);
        init.visitMaxs(0, 0);
        init.visitEnd();
        handler(w, INJECT, "onGo", "(" + CI + ")V", "go(Z)V", "HEAD", null, null);
        handler(w, INJECT, "onTick", "(" + CI + ")V", "go(Z)V", "INVOKE", "Lg3/Win;tick()V", null);
        handler(w, INJECT, "onRun", "(" + CI + ")V", "run()V", "INVOKE", "Lg3/Win;go(Z)V", null);
        handler(w, INJECT, "onGone", "(" + CI + ")V", "go(Z)V", "INVOKE", "Lg3/Win;gone()V", null);
        handler(w, INJECT, "onDraw", "(" + CI + ")V", "go(Z)V", "INVOKE", "Lg3/Win;draw()V", null);
        handler(w, INJECT, "onSecondTick", "(" + CI + ")V", "go(Z)V", "INVOKE", "Lg3/Win;tick()V", null);
        handler(w, INJECT, "onLocals", "(Z" + CI + "I)V", "go(Z)V", "HEAD", null, null);
        handler(w, "Lorg/spongepowered/asm/mixin/injection/Redirect;", "redirect", "(Lg3/Win;Lg3/Light;" + STR + ")V", "paint(Lg3/Light;" + STR + ")V", "HEAD", null, null);
        // At use()'s call of paint(light, text): a @Redirect reading only the text, one reading the light, a @ModifyArg of the text.
        String redirect = "Lorg/spongepowered/asm/mixin/injection/Redirect;";
        handler(w, redirect, "onUsePaint", "(Lg3/Win;Lg3/Light;" + STR + ")V", "use()V", "INVOKE", "Lg3/Win;paint(Lg3/Light;" + STR + ")V", m -> {
            JarPortTest.append(m, "use:");
            m.visitFieldInsn(Opcodes.GETSTATIC, "g2/Log", "out", "Ljava/lang/StringBuilder;");
            m.visitVarInsn(Opcodes.ALOAD, 3);
            m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/StringBuilder", "append", "(" + STR + ")Ljava/lang/StringBuilder;", false);
            m.visitInsn(Opcodes.POP);
            JarPortTest.append(m, ";");
        });
        handler(w, redirect, "onUseLight", "(Lg3/Win;Lg3/Light;" + STR + ")V", "use()V", "INVOKE", "Lg3/Win;paint(Lg3/Light;" + STR + ")V", m -> {
            m.visitVarInsn(Opcodes.ALOAD, 2);
            m.visitInsn(Opcodes.POP);
        });
        MethodVisitor text = w.visitMethod(Opcodes.ACC_PRIVATE, "onUseText", "(" + STR + ")" + STR, null, null);
        AnnotationVisitor arg = text.visitAnnotation("Lorg/spongepowered/asm/mixin/injection/ModifyArg;", false);
        AnnotationVisitor argMethods = arg.visitArray("method");
        argMethods.visit(null, "use()V");
        argMethods.visitEnd();
        AnnotationVisitor argAt = arg.visitAnnotation("at", "Lorg/spongepowered/asm/mixin/injection/At;");
        argAt.visit("value", "INVOKE");
        argAt.visit("target", "Lg3/Win;paint(Lg3/Light;" + STR + ")V");
        argAt.visitEnd();
        arg.visit("index", 1);
        arg.visitEnd();
        text.visitCode();
        text.visitVarInsn(Opcodes.ALOAD, 1);
        text.visitInsn(Opcodes.ARETURN);
        text.visitMaxs(0, 0);
        text.visitEnd();
        // calc(int) at HEAD, reading only its int.
        handler(w, INJECT, "onCalc", "(I" + CI + ")V", "calc(I)V", "HEAD", null, m -> {
            JarPortTest.append(m, "calc:");
            m.visitFieldInsn(Opcodes.GETSTATIC, "g2/Log", "out", "Ljava/lang/StringBuilder;");
            m.visitVarInsn(Opcodes.ILOAD, 1);
            m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/StringBuilder", "append", "(I)Ljava/lang/StringBuilder;", false);
            m.visitInsn(Opcodes.POP);
            JarPortTest.append(m, ";");
        });
        // Reads the Light the new target no longer passes: nothing can stand in for it.
        handler(w, INJECT, "onShade", "(Lg3/Light;" + CI + ")V", "shade(Lg3/Light;)V", "HEAD", null, m -> {
            m.visitVarInsn(Opcodes.ALOAD, 1);
            m.visitInsn(Opcodes.POP);
        });
        // Reads only its String: the Light the new target no longer passes is never read.
        handler(w, INJECT, "onPaint", "(Lg3/Light;" + STR + CI + ")V", "paint(Lg3/Light;" + STR + ")V", "HEAD", null, m -> {
            JarPortTest.append(m, "paint:");
            m.visitFieldInsn(Opcodes.GETSTATIC, "g2/Log", "out", "Ljava/lang/StringBuilder;");
            m.visitVarInsn(Opcodes.ALOAD, 2);
            m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/StringBuilder", "append", "(" + STR + ")Ljava/lang/StringBuilder;", false);
            m.visitInsn(Opcodes.POP);
            JarPortTest.append(m, ";");
        });
        w.visitEnd();
        return w.toByteArray();
    }

    static void handler(ClassWriter w, String kind, String name, String desc, String method, String at, String atTarget, java.util.function.Consumer<MethodVisitor> body) {
        MethodVisitor m = w.visitMethod(Opcodes.ACC_PRIVATE, name, desc, null, null);
        AnnotationVisitor av = m.visitAnnotation(kind, false);
        AnnotationVisitor methods = av.visitArray("method");
        methods.visit(null, method);
        methods.visitEnd();
        AnnotationVisitor ats = av.visitArray("at");
        AnnotationVisitor point = ats.visitAnnotation(null, "Lorg/spongepowered/asm/mixin/injection/At;");
        point.visit("value", at);
        if (atTarget != null) {
            point.visit("target", atTarget);
        }
        if (name.equals("onSecondTick")) {
            point.visit("ordinal", 1);
        }
        point.visitEnd();
        ats.visitEnd();
        av.visitEnd();
        m.visitCode();
        if (body != null) {
            body.accept(m);
        }
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
    }

    /**
     * g3.Win's code in one release. The old go(boolean) calls tick() twice and draw(); the new go(boolean, int) calls
     * tick() once and draw() only inside a lambda. run() calls go either way.
     */
    static byte[] win(boolean old) {
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        w.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, "g3/Win", null, "java/lang/Object", null);
        String go = old ? "(Z)V" : "(ZI)V";
        MethodVisitor m = w.visitMethod(Opcodes.ACC_PUBLIC, "go", go, null, null);
        m.visitCode();
        for (int i = 0; i < (old ? 2 : 1); i++) {
            m.visitVarInsn(Opcodes.ALOAD, 0);
            m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "g3/Win", "tick", "()V", false);
        }
        m.visitVarInsn(Opcodes.ALOAD, 0);
        if (old) {
            m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "g3/Win", "draw", "()V", false);
        } else {
            Handle factory = new Handle(Opcodes.H_INVOKESTATIC, "java/lang/invoke/LambdaMetafactory", "metafactory",
                "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodType;"
                    + "Ljava/lang/invoke/MethodHandle;Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/CallSite;", false);
            m.visitInvokeDynamicInsn("run", "(Lg3/Win;)Ljava/lang/Runnable;", factory,
                Type.getType("()V"), new Handle(Opcodes.H_INVOKESPECIAL, "g3/Win", "lambda$go$0", "()V", false), Type.getType("()V"));
            m.visitInsn(Opcodes.POP);
            MethodVisitor lambda = w.visitMethod(Opcodes.ACC_PRIVATE | Opcodes.ACC_SYNTHETIC, "lambda$go$0", "()V", null, null);
            lambda.visitCode();
            lambda.visitVarInsn(Opcodes.ALOAD, 0);
            lambda.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "g3/Win", "draw", "()V", false);
            lambda.visitInsn(Opcodes.RETURN);
            lambda.visitMaxs(0, 0);
            lambda.visitEnd();
        }
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        MethodVisitor run = w.visitMethod(Opcodes.ACC_PUBLIC, "run", "()V", null, null);
        run.visitCode();
        run.visitVarInsn(Opcodes.ALOAD, 0);
        run.visitInsn(Opcodes.ICONST_0);
        if (!old) {
            run.visitInsn(Opcodes.ICONST_0);
        }
        run.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "g3/Win", "go", go, false);
        run.visitInsn(Opcodes.RETURN);
        run.visitMaxs(0, 0);
        run.visitEnd();
        String light = old ? "Lg3/Light;" : "Lg3/Alloc;";
        MethodVisitor use = w.visitMethod(Opcodes.ACC_PUBLIC, "use", "()V", null, null);
        use.visitCode();
        use.visitVarInsn(Opcodes.ALOAD, 0);
        use.visitInsn(Opcodes.ACONST_NULL);
        use.visitLdcInsn("u");
        use.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "g3/Win", "paint", "(" + light + STR + ")V", false);
        use.visitInsn(Opcodes.RETURN);
        use.visitMaxs(0, 0);
        use.visitEnd();
        MethodVisitor calc = w.visitMethod(Opcodes.ACC_PUBLIC | (old ? 0 : Opcodes.ACC_STATIC), "calc", old ? "(I)V" : "(IZ)V", null, null);
        calc.visitCode();
        calc.visitInsn(Opcodes.RETURN);
        calc.visitMaxs(0, 0);
        calc.visitEnd();
        for (var e : Map.of("paint", "(" + light + STR + ")V", "shade", "(" + light + ")V").entrySet()) {
            MethodVisitor p = w.visitMethod(Opcodes.ACC_PUBLIC, e.getKey(), e.getValue(), null, null);
            p.visitCode();
            p.visitInsn(Opcodes.RETURN);
            p.visitMaxs(0, 0);
            p.visitEnd();
        }
        w.visitEnd();
        return w.toByteArray();
    }

    /** m3.MyHook overrides the old g3.Hook.handle(String, int) with s + i. */
    static byte[] myHook() {
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        w.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, "m3/MyHook", null, "g3/Hook", null);
        MethodVisitor init = w.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        init.visitCode();
        init.visitVarInsn(Opcodes.ALOAD, 0);
        init.visitMethodInsn(Opcodes.INVOKESPECIAL, "g3/Hook", "<init>", "()V", false);
        init.visitInsn(Opcodes.RETURN);
        init.visitMaxs(0, 0);
        init.visitEnd();
        MethodVisitor m = w.visitMethod(Opcodes.ACC_PUBLIC, "handle", "(" + STR + "I)" + STR, null, null);
        m.visitCode();
        m.visitVarInsn(Opcodes.ALOAD, 1);
        m.visitVarInsn(Opcodes.ILOAD, 2);
        m.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/String", "valueOf", "(I)" + STR, false);
        m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/String", "concat", "(" + STR + ")" + STR, false);
        m.visitInsn(Opcodes.ARETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        w.visitEnd();
        return w.toByteArray();
    }

    /** The new g3.Hook: an abstract handle(int, String, Alloc), which fire() calls with 7 and "a". */
    static byte[] newHook() {
        return JarPortTest.real("g3/Hook", "java/lang/Object", Opcodes.ACC_ABSTRACT, new String[0], w -> {
            w.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "handle", "(I" + STR + "Lg3/Alloc;)" + STR, null, null).visitEnd();
            MethodVisitor m = w.visitMethod(Opcodes.ACC_PUBLIC, "fire", "()" + STR, null, null);
            m.visitCode();
            m.visitVarInsn(Opcodes.ALOAD, 0);
            m.visitIntInsn(Opcodes.BIPUSH, 7);
            m.visitLdcInsn("a");
            m.visitInsn(Opcodes.ACONST_NULL);
            m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "g3/Hook", "handle", "(I" + STR + "Lg3/Alloc;)" + STR, false);
            m.visitInsn(Opcodes.ARETURN);
            m.visitMaxs(0, 0);
            m.visitEnd();
        });
    }

    /** m3.Reader.read(Box) returns box.size. */
    static byte[] reader() {
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        w.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, "m3/Reader", null, "java/lang/Object", null);
        MethodVisitor m = w.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "read", "(Lg3/Box;)I", null, null);
        m.visitCode();
        m.visitVarInsn(Opcodes.ALOAD, 0);
        m.visitFieldInsn(Opcodes.GETFIELD, "g3/Box", "size", "I");
        m.visitInsn(Opcodes.IRETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        w.visitEnd();
        return w.toByteArray();
    }

    /** The new g3.Box: size is 5 and private, unless the access transformer opens it, as the loader would. */
    static byte[] newBox(String at) {
        int access = at.lines().anyMatch(l -> l.trim().equals("public g3.Box size")) ? Opcodes.ACC_PUBLIC : Opcodes.ACC_PRIVATE;
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        w.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, "g3/Box", null, "java/lang/Object", null);
        w.visitField(access, "size", "I", null, null).visitEnd();
        MethodVisitor m = w.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        m.visitCode();
        m.visitVarInsn(Opcodes.ALOAD, 0);
        m.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        m.visitVarInsn(Opcodes.ALOAD, 0);
        m.visitInsn(Opcodes.ICONST_5);
        m.visitFieldInsn(Opcodes.PUTFIELD, "g3/Box", "size", "I");
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        w.visitEnd();
        return w.toByteArray();
    }

    static final String CIR = "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;";

    /**
     * Mixin targets whose signature changed in ways an @Inject or @Redirect handler can follow, in release 2.0 of g4:
     * Win.go(boolean) took an int as well; size() returned an int and now nothing; count() returned nothing and now an
     * int; the constructor Win(Light) took an int as well. Each handler follows only where it means what it meant:
     * one also naming a method no release has (written for another one), or one of the game's lambdas, which the
     * snapshot leaves out; one into size() that set its value (a cancel, now with nothing to return), not one that read
     * it; one into count() that cannot cancel, which would make count() return a value the mod never chose; one into the
     * constructor named by name alone, taking its arguments; a @Redirect into size(), which takes the call's arguments,
     * not size()'s result. The handlers are run on this JVM with Mixin's two callback classes.
     */
    static void changedTargets(Path scratch) throws Exception {
        GameDiff.Snap a = new GameDiff.Snap("1.0"), b = new GameDiff.Snap("2.0");
        b.loaderVersion = "2.0.1";
        for (GameDiff.Snap s : List.of(a, b)) {
            JarPortTest.snap(s, "g4/Light", 0, null);
        }
        JarPortTest.snap(a, "g4/Win", 0, null, "go(Z)V", "size()I", "count()V", "tick()V", "<init>(Lg4/Light;)V");
        JarPortTest.snap(b, "g4/Win", 0, null, "go(ZI)V", "size()V", "count()I", "tick()V", "<init>(Lg4/Light;I)V");
        Path map = scratch.resolve("route-changed.json");
        Files.writeString(map, """
            {"signatures": [{"owner": "g4.Win", "from": "go", "desc": "(Z)V", "to": "go", "newDesc": "(ZI)V"},
                            {"owner": "g4.Win", "from": "size", "desc": "()I", "to": "size", "newDesc": "()V"},
                            {"owner": "g4.Win", "from": "count", "desc": "()V", "to": "count", "newDesc": "()I"}]}
            """);
        JarPort port = new JarPort(a, b, map);
        port.oldCode = new GameCode(Map.of("g4/Win", win4(true))::get, null);
        port.newCode = new GameCode(Map.of("g4/Win", win4(false))::get, null);
        List<Map<String, Object>> results = new ArrayList<>();
        Map<String, byte[]> ported = JarPortTest.entries(port.port(JarPortTest.jar(Map.of("m4/WinMixin.class", winMixin4())), "changed.jar", results));
        List<String> unlinked = Json.array(results.get(0).get("unlinked")).stream().map(String::valueOf).toList();
        Map<String, String> mixin = strings(ported.get("m4/WinMixin.class"));
        JarPortTest.expect("go(ZI)V goLater INVOKE Lg4/Win;tick()V".equals(mixin.get("onStale(" + CI + ")V")),
            "a selector naming a method the old release lacks (written for another release) found nothing, so the handler follows the one that did: " + mixin);
        JarPortTest.expect("go(ZI)V lambda$go$0()V INVOKE Lg4/Win;tick()V".equals(mixin.get("onLambda(" + CI + ")V")),
            "a selector naming one of the game's lambdas, which both releases have, is read from their code: " + mixin);
        JarPortTest.expect("size()V HEAD".equals(mixin.get("onSize(" + CI + ")V")) && mixin.containsKey("onSize$mmt(" + CIR + ")V"),
            "a handler setting the value of a target that now returns nothing takes a CallbackInfo, its body a CallbackInfoReturnable: " + mixin);
        JarPortTest.expect(mixin.get("onSizeRead(" + CIR + ")V").startsWith("size()I"),
            "one that reads the value stays as written: " + mixin);
        JarPortTest.expect("count()I HEAD".equals(mixin.get("onCount(" + CIR + ")V")) && mixin.get("onCountCancel(" + CI + ")V").startsWith("count()V"),
            "a handler into a target that now returns a value takes a CallbackInfoReturnable, unless it may cancel: " + mixin);
        JarPortTest.expect("<init>(Lg4/Light;I)V TAIL".equals(mixin.get("onInit(Lg4/Light;I" + CI + ")V")) && mixin.containsKey("onInit$mmt(Lg4/Light;" + CI + ")V"),
            "a constructor named by name alone, whose arguments the handler takes, follows the new constructor: " + mixin);
        JarPortTest.expect("size()V INVOKE Lg4/Win;tick()V".equals(mixin.get("redirectTick(Lg4/Win;)V")),
            "a @Redirect into a method whose result changed follows it: it takes the call's arguments, not the result: " + mixin);
        JarPortTest.expect(unlinked.equals(List.of("mixin target changed signature: g4.Win.count()V", "mixin target changed signature: g4.Win.size()I")),
            "and only the two that cannot follow are reported: " + unlinked);

        Map<String, byte[]> classes = new HashMap<>(callbacks());
        classes.put("g4/Light", JarPortTest.real("g4/Light", "java/lang/Object", 0, new String[0], w -> { }));
        classes.put("g4/Win", JarPortTest.real("g4/Win", "java/lang/Object", 0, new String[0], w -> { }));
        classes.put("m4/WinMixin", ported.get("m4/WinMixin.class"));
        ClassLoader loader = new ClassLoader(null) {
            @Override
            protected Class<?> findClass(String name) throws ClassNotFoundException {
                byte[] bytes = classes.get(name.replace('.', '/'));
                return bytes == null ? Class.forName(name, false, ClassLoader.getPlatformClassLoader()) : defineClass(name, bytes, 0, bytes.length);
            }
        };
        String trace;
        try {
            Class<?> info = loader.loadClass("org.spongepowered.asm.mixin.injection.callback.CallbackInfo");
            Class<?> returnable = loader.loadClass("org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable");
            Object m = loader.loadClass("m4.WinMixin").getConstructor().newInstance();
            Object ci = info.getConstructor(String.class, boolean.class).newInstance("size", true);
            var onSize = m.getClass().getDeclaredMethod("onSize", info);
            onSize.setAccessible(true);
            onSize.invoke(m, ci);
            Object light = loader.loadClass("g4.Light").getConstructor().newInstance();
            var onInit = m.getClass().getDeclaredMethod("onInit", light.getClass(), int.class, info);
            onInit.setAccessible(true);
            onInit.invoke(m, light, 3, info.getConstructor(String.class, boolean.class).newInstance("<init>", false));
            var onCount = m.getClass().getDeclaredMethod("onCount", returnable);
            onCount.setAccessible(true);
            onCount.invoke(m, returnable.getConstructor(String.class, boolean.class).newInstance("count", false));
            trace = "cancelled:" + info.getMethod("isCancelled").invoke(ci) + ";light:" + (m.getClass().getField("seen").get(null) == light);
        } catch (ReflectiveOperationException | LinkageError failed) {
            trace = "failed: " + (failed.getCause() == null ? failed : failed.getCause());
        }
        JarPortTest.expect(trace.equals("cancelled:true;light:true"),
            "the body's setReturnValue cancels the new target, and the constructor's handler gets the Light it took: " + trace);
    }

    /** g4.Win's code in one release: go, size and count each call tick(), go once more in a lambda. */
    static byte[] win4(boolean old) {
        return JarPortTest.real("g4/Win", "java/lang/Object", 0, new String[0], w -> {
            for (String[] m : old ? new String[][] { { "go", "(Z)V" }, { "size", "()I" }, { "count", "()V" } }
                : new String[][] { { "go", "(ZI)V" }, { "size", "()V" }, { "count", "()I" } }) {
                MethodVisitor v = w.visitMethod(Opcodes.ACC_PUBLIC, m[0], m[1], null, null);
                v.visitCode();
                v.visitVarInsn(Opcodes.ALOAD, 0);
                v.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "g4/Win", "tick", "()V", false);
                if (m[0].equals("go")) {
                    Handle factory = new Handle(Opcodes.H_INVOKESTATIC, "java/lang/invoke/LambdaMetafactory", "metafactory",
                        "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodType;"
                            + "Ljava/lang/invoke/MethodHandle;Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/CallSite;", false);
                    v.visitVarInsn(Opcodes.ALOAD, 0);
                    v.visitInvokeDynamicInsn("run", "(Lg4/Win;)Ljava/lang/Runnable;", factory,
                        Type.getType("()V"), new Handle(Opcodes.H_INVOKESPECIAL, "g4/Win", "lambda$go$0", "()V", false), Type.getType("()V"));
                    v.visitInsn(Opcodes.POP);
                }
                if (Type.getReturnType(m[1]) == Type.INT_TYPE) {
                    v.visitInsn(Opcodes.ICONST_1);
                }
                v.visitInsn(Type.getReturnType(m[1]).getOpcode(Opcodes.IRETURN));
                v.visitMaxs(0, 0);
                v.visitEnd();
            }
            MethodVisitor lambda = w.visitMethod(Opcodes.ACC_PRIVATE | Opcodes.ACC_SYNTHETIC, "lambda$go$0", "()V", null, null);
            lambda.visitCode();
            lambda.visitVarInsn(Opcodes.ALOAD, 0);
            lambda.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "g4/Win", "tick", "()V", false);
            lambda.visitInsn(Opcodes.RETURN);
            lambda.visitMaxs(0, 0);
            lambda.visitEnd();
            MethodVisitor tick = w.visitMethod(Opcodes.ACC_PUBLIC, "tick", "()V", null, null);
            tick.visitCode();
            tick.visitInsn(Opcodes.RETURN);
            tick.visitMaxs(0, 0);
            tick.visitEnd();
        });
    }

    /** m4.WinMixin, a @Mixin(g4.Win); seen holds what onInit's body was handed. */
    static byte[] winMixin4() {
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        w.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, "m4/WinMixin", null, "java/lang/Object", null);
        AnnotationVisitor target = w.visitAnnotation("Lorg/spongepowered/asm/mixin/Mixin;", false);
        AnnotationVisitor value = target.visitArray("value");
        value.visit(null, Type.getObjectType("g4/Win"));
        value.visitEnd();
        target.visitEnd();
        w.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "seen", "Ljava/lang/Object;", null, null).visitEnd();
        MethodVisitor init = w.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        init.visitCode();
        init.visitVarInsn(Opcodes.ALOAD, 0);
        init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        init.visitInsn(Opcodes.RETURN);
        init.visitMaxs(0, 0);
        init.visitEnd();
        injector(w, INJECT, "onStale", "(" + CI + ")V", new String[] { "go(Z)V", "goLater" }, "INVOKE", "Lg4/Win;tick()V", false, null);
        injector(w, INJECT, "onLambda", "(" + CI + ")V", new String[] { "go(Z)V", "lambda$go$0()V" }, "INVOKE", "Lg4/Win;tick()V", false, null);
        String returnable = CIR.substring(1, CIR.length() - 1);
        injector(w, INJECT, "onSize", "(" + CIR + ")V", new String[] { "size()I" }, "HEAD", null, true, m -> {
            m.visitVarInsn(Opcodes.ALOAD, 1);
            m.visitInsn(Opcodes.ICONST_5);
            m.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Integer", "valueOf", "(I)Ljava/lang/Integer;", false);
            m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, returnable, "setReturnValue", "(Ljava/lang/Object;)V", false);
        });
        injector(w, INJECT, "onSizeRead", "(" + CIR + ")V", new String[] { "size()I" }, "HEAD", null, false, m -> {
            m.visitVarInsn(Opcodes.ALOAD, 1);
            m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, returnable, "getReturnValue", "()Ljava/lang/Object;", false);
            m.visitInsn(Opcodes.POP);
        });
        injector(w, INJECT, "onCount", "(" + CI + ")V", new String[] { "count()V" }, "HEAD", null, false, null);
        injector(w, INJECT, "onCountCancel", "(" + CI + ")V", new String[] { "count()V" }, "HEAD", null, true, null);
        injector(w, INJECT, "onInit", "(Lg4/Light;" + CI + ")V", new String[] { "<init>" }, "TAIL", null, false, m -> {
            m.visitVarInsn(Opcodes.ALOAD, 1);
            m.visitFieldInsn(Opcodes.PUTSTATIC, "m4/WinMixin", "seen", "Ljava/lang/Object;");
        });
        injector(w, "Lorg/spongepowered/asm/mixin/injection/Redirect;", "redirectTick", "(Lg4/Win;)V", new String[] { "size()I" }, "INVOKE", "Lg4/Win;tick()V", false, null);
        w.visitEnd();
        return w.toByteArray();
    }

    static void injector(ClassWriter w, String kind, String name, String desc, String[] methods, String at, String atTarget, boolean cancellable,
        java.util.function.Consumer<MethodVisitor> body) {
        MethodVisitor m = w.visitMethod(Opcodes.ACC_PRIVATE, name, desc, null, null);
        AnnotationVisitor av = m.visitAnnotation(kind, false);
        AnnotationVisitor selectors = av.visitArray("method");
        for (String s : methods) {
            selectors.visit(null, s);
        }
        selectors.visitEnd();
        AnnotationVisitor ats = av.visitArray("at");
        AnnotationVisitor point = ats.visitAnnotation(null, "Lorg/spongepowered/asm/mixin/injection/At;");
        point.visit("value", at);
        if (atTarget != null) {
            point.visit("target", atTarget);
        }
        point.visitEnd();
        ats.visitEnd();
        if (cancellable) {
            av.visit("cancellable", true);
        }
        av.visitEnd();
        m.visitCode();
        if (body != null) {
            body.accept(m);
        }
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
    }

    /** Mixin's CallbackInfo and CallbackInfoReturnable as far as handlers use them: a name, cancel, and a value. */
    static Map<String, byte[]> callbacks() {
        String info = CI.substring(1, CI.length() - 1), returnable = CIR.substring(1, CIR.length() - 1);
        Map<String, byte[]> out = new HashMap<>();
        for (String name : List.of(info, returnable)) {
            ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES);
            boolean base = name.equals(info);
            w.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, name, null, base ? "java/lang/Object" : info, null);
            if (base) {
                w.visitField(Opcodes.ACC_PUBLIC, "id", "Ljava/lang/String;", null, null).visitEnd();
                w.visitField(Opcodes.ACC_PUBLIC, "cancellable", "Z", null, null).visitEnd();
                w.visitField(Opcodes.ACC_PUBLIC, "cancelled", "Z", null, null).visitEnd();
            } else {
                w.visitField(Opcodes.ACC_PUBLIC, "value", "Ljava/lang/Object;", null, null).visitEnd();
            }
            MethodVisitor init = w.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "(Ljava/lang/String;Z)V", null, null);
            init.visitCode();
            init.visitVarInsn(Opcodes.ALOAD, 0);
            if (base) {
                init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
                init.visitVarInsn(Opcodes.ALOAD, 0);
                init.visitVarInsn(Opcodes.ALOAD, 1);
                init.visitFieldInsn(Opcodes.PUTFIELD, info, "id", "Ljava/lang/String;");
                init.visitVarInsn(Opcodes.ALOAD, 0);
                init.visitVarInsn(Opcodes.ILOAD, 2);
                init.visitFieldInsn(Opcodes.PUTFIELD, info, "cancellable", "Z");
            } else {
                init.visitVarInsn(Opcodes.ALOAD, 1);
                init.visitVarInsn(Opcodes.ILOAD, 2);
                init.visitMethodInsn(Opcodes.INVOKESPECIAL, info, "<init>", "(Ljava/lang/String;Z)V", false);
            }
            init.visitInsn(Opcodes.RETURN);
            init.visitMaxs(0, 0);
            init.visitEnd();
            if (base) {
                getter(w, info, "getId", "id", "Ljava/lang/String;");
                getter(w, info, "isCancellable", "cancellable", "Z");
                getter(w, info, "isCancelled", "cancelled", "Z");
                // cancel() throws where the callback may not cancel, as Mixin's does.
                MethodVisitor cancel = w.visitMethod(Opcodes.ACC_PUBLIC, "cancel", "()V", null, null);
                cancel.visitCode();
                Label ok = new Label();
                cancel.visitVarInsn(Opcodes.ALOAD, 0);
                cancel.visitFieldInsn(Opcodes.GETFIELD, info, "cancellable", "Z");
                cancel.visitJumpInsn(Opcodes.IFNE, ok);
                cancel.visitTypeInsn(Opcodes.NEW, "java/lang/IllegalStateException");
                cancel.visitInsn(Opcodes.DUP);
                cancel.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/IllegalStateException", "<init>", "()V", false);
                cancel.visitInsn(Opcodes.ATHROW);
                cancel.visitLabel(ok);
                cancel.visitVarInsn(Opcodes.ALOAD, 0);
                cancel.visitInsn(Opcodes.ICONST_1);
                cancel.visitFieldInsn(Opcodes.PUTFIELD, info, "cancelled", "Z");
                cancel.visitInsn(Opcodes.RETURN);
                cancel.visitMaxs(0, 0);
                cancel.visitEnd();
            } else {
                getter(w, returnable, "getReturnValue", "value", "Ljava/lang/Object;");
                MethodVisitor set = w.visitMethod(Opcodes.ACC_PUBLIC, "setReturnValue", "(Ljava/lang/Object;)V", null, null);
                set.visitCode();
                set.visitVarInsn(Opcodes.ALOAD, 0);
                set.visitMethodInsn(Opcodes.INVOKEVIRTUAL, info, "cancel", "()V", false);
                set.visitVarInsn(Opcodes.ALOAD, 0);
                set.visitVarInsn(Opcodes.ALOAD, 1);
                set.visitFieldInsn(Opcodes.PUTFIELD, returnable, "value", "Ljava/lang/Object;");
                set.visitInsn(Opcodes.RETURN);
                set.visitMaxs(0, 0);
                set.visitEnd();
            }
            w.visitEnd();
            out.put(name, w.toByteArray());
        }
        return out;
    }

    static void getter(ClassWriter w, String owner, String name, String field, String desc) {
        MethodVisitor m = w.visitMethod(Opcodes.ACC_PUBLIC, name, "()" + desc, null, null);
        m.visitCode();
        m.visitVarInsn(Opcodes.ALOAD, 0);
        m.visitFieldInsn(Opcodes.GETFIELD, owner, field, desc);
        m.visitInsn(Type.getType(desc).getOpcode(Opcodes.IRETURN));
        m.visitMaxs(0, 0);
        m.visitEnd();
    }

    /** Each method (name+desc) of a class with its annotations' string values, space-separated. */
    static Map<String, String> strings(byte[] bytes) {
        Map<String, String> out = new TreeMap<>();
        new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
                List<String> found = new ArrayList<>();
                out.put(name + desc, "");
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public AnnotationVisitor visitAnnotation(String d, boolean visible) {
                        return collect(found);
                    }

                    @Override
                    public void visitEnd() {
                        out.put(name + desc, String.join(" ", found));
                    }
                };
            }
        }, 0);
        return out;
    }

    static AnnotationVisitor collect(List<String> found) {
        return new AnnotationVisitor(Opcodes.ASM9) {
            @Override
            public void visit(String n, Object v) {
                if (v instanceof String s) {
                    found.add(s);
                }
            }

            @Override
            public AnnotationVisitor visitArray(String n) {
                return collect(found);
            }

            @Override
            public AnnotationVisitor visitAnnotation(String n, String d) {
                return collect(found);
            }
        };
    }
}
