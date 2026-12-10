import java.util.*;
import org.objectweb.asm.*;

/**
 * A mixin into a class the older game lacks and a stand-in answers (1.20's GuiGraphics on 1.19.4), moved to the game
 * method where the older game does the same work. Code injected into the stand-in would run only where mods call it,
 * never where the game draws (Patchouli's hook on 1.20's GuiGraphics.renderTooltip: 1.19.4 draws an item's tooltip in
 * Screen.renderTooltip(PoseStack, ItemStack, int, int)). That method is the one the stand-in's own answer calls with the
 * value it holds (its PoseStack) in front of the same arguments, less those the method's object holds itself (the
 * screen's Font). The handler takes the game method's parameters; what it took is worked out from them, and where its
 * body used its own object as the stood-in class, it gets the stand-in made from that value (from(T)).
 */
final class StoodInMixins {
    final JarPort port;

    StoodInMixins(JarPort port) {
        this.port = port;
    }

    static final String MODIFY_VARIABLE = "Lorg/spongepowered/asm/mixin/injection/ModifyVariable;";
    static final Set<String> ENDS = Set.of("HEAD", "RETURN", "TAIL");

    /** The game method a stand-in's answer for an old method does its work in, with where each old parameter comes from. */
    record Work(GameDiff.Meth game, int[] from, String[][] via) {}

    /**
     * Moves a mixin whose one target is the stood-in class t to the game class where the older game does the work of
     * every method it injects into; false (nothing changed) where any injector, member or use of its object cannot move.
     */
    boolean move(JarPort.Mod mod, GameDiff.RawCls rc, String t) {
        String held = held(t);
        if (held == null) {
            return why(rc.name, "no from(T)");
        }
        for (String[] f : rc.fields.values()) {
            if ((Integer.parseInt(f[1]) & Opcodes.ACC_STATIC) == 0) {
                return why(rc.name, "a field of its own object");
            }
        }
        String owner = null;
        Map<String, String> retargets = new HashMap<>();
        Map<String, MixinRetargets.Adapter> adapters = new HashMap<>();
        for (GameDiff.RawMeth m : rc.methods.values()) {
            String key = rc.name + "." + m.name + m.desc;
            MixinRetargets.Injector inj = mod.injectors.get(key);
            if (inj == null) {
                if ((m.flags & Opcodes.ACC_STATIC) == 0 && !m.name.equals("<init>")) {
                    return why(key, "an instance method that is no handler (a shadow or helper)");
                }
                continue;
            }
            if ((m.flags & Opcodes.ACC_STATIC) != 0 || !usesSelfAs(mod, rc.name, m, t)) {
                return why(key, "its object used as something else than " + t);
            }
            boolean inject = inj.kind().equals(MixinRetargets.INJECT);
            if (!inject && !inj.kind().equals(MODIFY_VARIABLE)) {
                return why(key, "injector " + inj.kind());
            }
            for (String[] at : inj.ats()) {
                if (!ENDS.contains(at[0]) || !inject && !at[0].equals("HEAD")) {
                    return why(key, "point " + at[0]);
                }
            }
            for (String text : inj.methods()) {
                GameDiff.Meth before = port.mixinMembers.oldMethod(List.of(t), text);
                Work w = before == null ? null : work(t, before, held);
                if (w == null) {
                    return why(key, "no game method does the work of " + text);
                }
                if (owner != null && !owner.equals(w.game().owner.name)) {
                    return why(key, "work in two classes");
                }
                owner = w.game().owner.name;
                retargets.put(key + " " + text, "L" + owner + ";" + w.game().name + w.game().desc);
                Type[] params = Type.getArgumentTypes(m.desc);
                int captured = Type.getArgumentTypes(before.desc).length;
                if (inject) {
                    if (inj.methods().size() != 1 || params.length < captured + 1 || !MixinRetargets.CALLBACKS.contains(params[captured].getInternalName())) {
                        return why(key, "not the target's arguments then its CallbackInfo");
                    }
                    Type[] now = Type.getArgumentTypes(w.game().desc);
                    Type[] desc = Arrays.copyOf(now, now.length + params.length - captured);
                    for (int i = captured; i < params.length; i++) {
                        desc[now.length + i - captured] = Type.getType(port.desc(params[i].getDescriptor()));
                    }
                    String[] self = { held(t, now[0].getDescriptor()) };
                    if (self[0] == null) {
                        return why(key, "no from(T) for " + now[0]);
                    }
                    adapters.put(key, new MixinRetargets.Adapter(Type.getMethodDescriptor(Type.VOID_TYPE, desc), w.from(), captured, w.via(), 0, self, "L" + t + ";"));
                } else if (inj.ordinal()[1] >= 0 || inj.ordinal()[2] >= 0) {
                    return why(key, "a variable named by its slot or name, which the dropped parameters move");
                } else if (!sameOrder(Type.getReturnType(m.desc), Type.getArgumentTypes(port.desc(before.desc)), w) || params.length != 1 || !usesSelfAs(mod, rc.name, m, null)) {
                    return why(key, "a variable whose place among its type's changes");
                }
            }
        }
        if (owner == null) {
            return why(rc.name, "nothing injected");
        }
        mod.retargets.putAll(retargets);
        mod.adapters.putAll(adapters);
        mod.movedMixins.put(rc.name, owner);
        mod.mixinTargets.put(rc.name, List.of(port.inverse.getOrDefault(owner, owner)));
        mod.change("mixin into a class only a stand-in has moved to where the older game does its work");
        return true;
    }

    boolean why(String key, String reason) {
        JarPort.why(key, "T " + reason);
        return false;
    }

    /**
     * Moves a mixin whose single target t still exists in port.b, when EVERY injector in the mixin targets a method
     * that moved via a pure stand-in delegation to the same delegate owner (e.g. Minecraft.setScreen -> Gui.setScreen
     * on 26.1.2 -> 26.2). Only moves when 100% sound for receiver/shadow/point state:
     * - no interfaces or non-Object superclass, no @Accessor/@Invoker, no non-shadow instance fields;
     * - every @Shadow field moved to newOwner (verified via stand-in + port.b) and every @Shadow method delegated there;
     * - every @At injection point (and LocalCapture/@Local if present) holds in newOwner's target method;
     * - every instance method's bytecode only uses `this` (aload_0) to access verified shadow fields or verified
     *   shadow/private helper methods on itself (never cast, passed, stored, or escaped as the old owner).
     */
    boolean moveDelegated(JarPort.Mod mod, GameDiff.RawCls rc, String t) {
        if (rc == null || port.standIn.standins.isEmpty() || !port.a.classes.containsKey(t)) {
            return false;
        }
        String nowT = port.cls(t);
        if (!port.b.classes.containsKey(nowT) || nowT.startsWith(StandinClasses.STANDIN)) {
            return false;
        }
        if (rc.sup != null && !rc.sup.equals("java/lang/Object") || !rc.ifaces.isEmpty()) {
            return false;
        }
        String newOwner = null;
        boolean hasInjector = false;
        List<GameDiff.RawMeth> shadowMethods = new ArrayList<>();
        Set<String> allowedMethods = new HashSet<>();
        Map<String, String> retargets = new HashMap<>();
        Map<String, String[]> renamedDecl = new HashMap<>();
        List<Object[]> checkedInjectors = new ArrayList<>(); // {key, RawMeth, Injector, List<GameDiff.Meth[]>}
        for (GameDiff.RawMeth m : rc.methods.values()) {
            String key = rc.name + "." + m.name + m.desc;
            if (mod.accessors.containsKey(key)) {
                return false;
            }
            MixinRetargets.Injector inj = mod.injectors.get(key);
            if (inj == null) {
                if ((m.flags & Opcodes.ACC_STATIC) != 0 || m.name.equals("<init>") || m.name.equals("<clinit>")) {
                    continue;
                }
                if (mod.shadowMethods.contains(key) || (m.flags & Opcodes.ACC_ABSTRACT) != 0) {
                    shadowMethods.add(m);
                    allowedMethods.add(m.name + m.desc);
                } else if ((m.flags & Opcodes.ACC_PRIVATE) != 0) {
                    allowedMethods.add(m.name + m.desc);
                } else {
                    return false;
                }
                continue;
            }
            hasInjector = true;
            if (inj.methods().isEmpty()) {
                return false;
            }
            List<GameDiff.Meth[]> pairs = new ArrayList<>();
            for (String text : inj.methods()) {
                GameDiff.Meth before = port.mixinMembers.oldMethod(List.of(t), text);
                if (before == null) {
                    return false;
                }
                StandinClasses.Delegation d = port.standIn.delegation(before.owner.name, before.name, before.desc);
                if (d == null) {
                    return false;
                }
                if (newOwner != null && !newOwner.equals(d.owner())) {
                    return false;
                }
                newOwner = d.owner();
                GameDiff.Meth after = port.b.method(d.owner(), d.name(), d.desc());
                if (after == null || before.isStatic() != after.isStatic()) {
                    return false;
                }
                pairs.add(new GameDiff.Meth[] { after, before });
                retargets.put(key + " " + text, "L" + d.owner() + ";" + d.name() + d.desc());
            }
            checkedInjectors.add(new Object[] { key, m, inj, pairs });
        }
        if (!hasInjector || newOwner == null) {
            return false;
        }
        // Verify every instance field: only @Shadow fields that moved cleanly to newOwner are allowed.
        Set<String> allowedFields = new HashSet<>();
        for (var e : rc.fields.entrySet()) {
            String fname = e.getKey();
            String fdesc = e.getValue()[0];
            int fflags = Integer.parseInt(e.getValue()[1]);
            if ((fflags & Opcodes.ACC_STATIC) != 0) {
                continue;
            }
            if (!mod.shadowFields.contains(rc.name + "." + fname) || !port.standIn.fieldMovedTo(t, fname, fdesc, newOwner)) {
                return why(rc.name, "field " + fname + " does not move cleanly to " + newOwner);
            }
            allowedFields.add(fname);
        }
        // Verify every @Shadow method delegated cleanly to newOwner.
        for (GameDiff.RawMeth sm : shadowMethods) {
            String bare = sm.name.startsWith("shadow$") ? sm.name.substring(7) : sm.name;
            StandinClasses.Delegation d = port.standIn.delegation(t, bare, sm.desc);
            if (d == null || !d.owner().equals(newOwner)) {
                return why(rc.name, "shadow method " + sm.name + " does not move cleanly to " + newOwner);
            }
            if (!d.name().equals(bare)) {
                String prefix = sm.name.substring(0, sm.name.length() - bare.length());
                renamedDecl.put(rc.name + "." + sm.name + sm.desc, new String[] { prefix + d.name(), d.desc() });
            }
        }
        // Verify bytecode receiver soundness: `this` (local 0) is only ever used for verified shadow fields/methods
        // or private helpers on this mixin class, never cast/escaped as the old target.
        byte[] bytes = mod.bytes.get(rc.name);
        if (bytes == null || !usesSelfOnlyFor(bytes, rc.name, allowedFields, allowedMethods)) {
            return why(rc.name, "uses this in a way that depends on " + t);
        }
        // Verify every @At injection point (and locals/sugar if captured) holds in newOwner's target methods.
        for (Object[] row : checkedInjectors) {
            String key = (String) row[0];
            GameDiff.RawMeth handler = (GameDiff.RawMeth) row[1];
            MixinRetargets.Injector inj = (MixinRetargets.Injector) row[2];
            @SuppressWarnings("unchecked")
            List<GameDiff.Meth[]> pairs = (List<GameDiff.Meth[]>) row[3];
            List<MixinMembers.Found> resolvedAts = new ArrayList<>();
            for (String[] point : inj.ats()) {
                String value = point[0];
                if (Set.of("HEAD", "RETURN", "TAIL").contains(value)) {
                    resolvedAts.add(null);
                    continue;
                }
                if (Set.of("STORE", "LOAD").contains(value)) {
                    boolean load = value.equals("LOAD");
                    if (!pairs.stream().allMatch(pair -> port.mixinPoints.sameLocals(pair, load))) {
                        return why(key, "moved method locals differ for " + value);
                    }
                    resolvedAts.add(null);
                    continue;
                }
                if (!Set.of("INVOKE", "INVOKE_ASSIGN", "FIELD").contains(value) || point[1] == null) {
                    return why(key, "unsupported @At " + value);
                }
                MixinMembers.Found at = port.mixinMembers.find(List.of(t), "target", point[1]);
                if (at.kind() == 0) {
                    at = port.mixinRetargets.replacedAt(point, at);
                }
                if (at.kind() == 0 && value.equals("FIELD")) {
                    java.util.regex.Matcher fm = MixinMembers.MEMBER.matcher(MixinMembers.normalizeSelector(point[1]));
                    if (fm.matches() && fm.group(1) != null && fm.group(4) != null && fm.group(1).equals(t)
                        && port.standIn.fieldMovedTo(t, fm.group(2), fm.group(4), newOwner)) {
                        String nd = port.desc(fm.group(4));
                        at = new MixinMembers.Found(point[1], null, null, 'f', newOwner, fm.group(2), nd, "L" + newOwner + ";" + fm.group(2) + ":" + nd);
                    }
                }
                if (at == null || at.kind() == 0 || at.desc() == null) {
                    return why(key, "unresolved @At " + point[1]);
                }
                MixinMembers.Found checked = at;
                if (!pairs.stream().allMatch(pair -> port.mixinPoints.pointKept(point, checked, pair))) {
                    return why(key, "@At not present in " + newOwner + ": " + point[1]);
                }
                if (at.changed() != null) {
                    retargets.put(key + " " + point[1], at.changed());
                }
                resolvedAts.add(at);
            }
            if (inj.kind().equals(MixinRetargets.INJECT)) {
                Type[] params = Type.getArgumentTypes(handler.desc);
                int ci = MixinRetargets.callbackAt(params);
                if (ci >= 0 && ci < params.length - 1) {
                    if (pairs.size() != 1) {
                        return why(key, "multi-target handler with post-callback parameters");
                    }
                    GameDiff.Meth after = pairs.get(0)[0];
                    MixinMembers.Found intoOne = new MixinMembers.Found(inj.methods().get(0), null, null, 'm', after.owner.name, after.name, after.desc, null);
                    boolean ok = port.mixinRetargets.sugarFollows(mod, key, handler, ci, intoOne, inj, resolvedAts)
                        || port.mixinRetargets.localsFollow(mod, key, handler, ci, intoOne, inj, resolvedAts);
                    if (!ok) {
                        return why(key, "post-callback locals/sugar do not match " + newOwner);
                    }
                }
            }
        }
        mod.retargets.putAll(retargets);
        mod.renamedDecl.putAll(renamedDecl);
        mod.movedMixins.put(rc.name, newOwner);
        mod.change("mixin moved to delegate owner where its target methods moved");
        return true;
    }

    /**
     * Whether every instance method of mixin (except constructors) uses `this` (local 0) ONLY as the receiver of
     * GETFIELD/PUTFIELD on allowedFields or INVOKEVIRTUAL/INVOKESPECIAL on allowedMethods of mixin itself.
     * Uses ASM AnalyzerAdapter to track `this` through the operand stack soundly.
     */
    static boolean usesSelfOnlyFor(byte[] bytes, String mixin, Set<String> allowedFields, Set<String> allowedMethods) {
        Object SELF = new Object();
        boolean[] ok = { true };
        ClassReader cr = new ClassReader(bytes);
        boolean hasFrames = (cr.readShort(6) & 0xFFFF) >= Opcodes.V1_6;
        cr.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] ex) {
                if ((access & Opcodes.ACC_STATIC) != 0 || name.equals("<init>") || name.equals("<clinit>")) {
                    return null;
                }
                if (!hasFrames) {
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override
                        public void visitVarInsn(int opcode, int var) {
                            if (var == 0) {
                                ok[0] = false;
                            }
                        }
                    };
                }
                return new org.objectweb.asm.commons.AnalyzerAdapter(Opcodes.ASM9, mixin, access, name, desc, null) {
                    boolean isSelfAt(int fromTop) {
                        return stack != null && stack.size() > fromTop && stack.get(stack.size() - 1 - fromTop) == SELF;
                    }

                    @Override
                    public void visitVarInsn(int opcode, int var) {
                        if (var == 0 && opcode != Opcodes.ALOAD) {
                            ok[0] = false;
                        }
                        if (opcode == Opcodes.ASTORE && isSelfAt(0)) {
                            ok[0] = false;
                        }
                        super.visitVarInsn(opcode, var);
                        if (opcode == Opcodes.ALOAD && var == 0 && stack != null && !stack.isEmpty()) {
                            stack.set(stack.size() - 1, SELF);
                        }
                    }

                    @Override
                    public void visitFieldInsn(int opcode, String owner, String fn, String fd) {
                        if (opcode == Opcodes.GETFIELD) {
                            if (isSelfAt(0) && (!owner.equals(mixin) || !allowedFields.contains(fn))) {
                                ok[0] = false;
                            }
                        } else if (opcode == Opcodes.PUTFIELD) {
                            int valSize = Type.getType(fd).getSize();
                            if (isSelfAt(0)) {
                                ok[0] = false;
                            }
                            if (isSelfAt(valSize) && (!owner.equals(mixin) || !allowedFields.contains(fn))) {
                                ok[0] = false;
                            }
                        } else if (opcode == Opcodes.PUTSTATIC && isSelfAt(0)) {
                            ok[0] = false;
                        }
                        super.visitFieldInsn(opcode, owner, fn, fd);
                    }

                    int checkArgsNoSelf(String md) {
                        int argSlots = 0;
                        for (Type a : Type.getArgumentTypes(md)) {
                            argSlots += a.getSize();
                        }
                        for (int k = 0; k < argSlots; k++) {
                            if (isSelfAt(k)) {
                                ok[0] = false;
                            }
                        }
                        return argSlots;
                    }

                    @Override
                    public void visitMethodInsn(int opcode, String owner, String mn, String md, boolean itf) {
                        int argSlots = checkArgsNoSelf(md);
                        if (opcode != Opcodes.INVOKESTATIC && isSelfAt(argSlots)) {
                            if (!owner.equals(mixin) || !allowedMethods.contains(mn + md)) {
                                ok[0] = false;
                            }
                        }
                        super.visitMethodInsn(opcode, owner, mn, md, itf);
                    }

                    @Override
                    public void visitInvokeDynamicInsn(String mn, String md, Handle bsm, Object... bsmArgs) {
                        checkArgsNoSelf(md);
                        super.visitInvokeDynamicInsn(mn, md, bsm, bsmArgs);
                    }

                    @Override
                    public void visitTypeInsn(int opcode, String type) {
                        if ((opcode == Opcodes.CHECKCAST || opcode == Opcodes.INSTANCEOF) && isSelfAt(0)) {
                            ok[0] = false;
                        }
                        super.visitTypeInsn(opcode, type);
                    }

                    @Override
                    public void visitInsn(int opcode) {
                        if (opcode == Opcodes.ARETURN || opcode == Opcodes.ATHROW
                            || opcode == Opcodes.MONITORENTER || opcode == Opcodes.MONITOREXIT
                            || opcode == Opcodes.DUP) {
                            if (isSelfAt(0)) {
                                ok[0] = false;
                            }
                        } else if (opcode == Opcodes.AASTORE) {
                            if (isSelfAt(0) || isSelfAt(2)) {
                                ok[0] = false;
                            }
                        } else if (opcode == Opcodes.DUP_X1 || opcode == Opcodes.SWAP || opcode == Opcodes.DUP2) {
                            if (isSelfAt(0) || isSelfAt(1)) {
                                ok[0] = false;
                            }
                        } else if (opcode == Opcodes.DUP_X2 || opcode == Opcodes.DUP2_X1) {
                            if (isSelfAt(0) || isSelfAt(1) || isSelfAt(2)) {
                                ok[0] = false;
                            }
                        } else if (opcode == Opcodes.DUP2_X2) {
                            if (isSelfAt(0) || isSelfAt(1) || isSelfAt(2) || isSelfAt(3)) {
                                ok[0] = false;
                            }
                        }
                        super.visitInsn(opcode);
                    }

                    @Override
                    public void visitJumpInsn(int opcode, Label label) {
                        if ((opcode == Opcodes.IFNULL || opcode == Opcodes.IFNONNULL) && isSelfAt(0)
                            || (opcode == Opcodes.IF_ACMPEQ || opcode == Opcodes.IF_ACMPNE) && (isSelfAt(0) || isSelfAt(1))) {
                            ok[0] = false;
                        }
                        super.visitJumpInsn(opcode, label);
                    }

                    @Override
                    public void visitFrame(int type, int numLocal, Object[] local, int numStack, Object[] frameStack) {
                        if (stack != null && stack.contains(SELF)) {
                            ok[0] = false;
                        }
                        super.visitFrame(type, numLocal, local, numStack, frameStack);
                    }
                };
            }
        }, ClassReader.EXPAND_FRAMES);
        return ok[0];
    }

    /** The type (new names) whose value the stood-in class's from(T) wraps; null when it has none. */
    String held(String t) {
        byte[] bytes = port.standIn.standins.get(StandinClasses.STANDIN + t);
        if (bytes == null) {
            return null;
        }
        String[] out = { null };
        new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
                if ((access & (Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC)) == (Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC) && StandinClasses.conversion(StandinClasses.STANDIN + t, desc, name)) {
                    out[0] = Type.getArgumentTypes(desc)[0].getInternalName();
                }
                return null;
            }
        }, ClassReader.SKIP_CODE);
        return out[0];
    }

    String held(String t, String got) {
        return port.standIn.from(t, got);
    }

    /**
     * The one game method the stand-in's answer for before (an old method of t) reaches that takes the held value first,
     * then before's parameters in their order less those its own object holds in a field of their type (the only such
     * field of its class and those above it); its result is before's.
     */
    Work work(String t, GameDiff.Meth before, String held) {
        Type[] was = Type.getArgumentTypes(port.desc(before.desc));
        Type result = Type.getReturnType(port.desc(before.desc));
        Work found = null;
        for (String call : port.standIn.reaches(t, before.name, before.desc)) {
            int dot = call.indexOf('.'), paren = call.indexOf('(');
            GameDiff.Meth game = port.b.method(call.substring(0, dot), call.substring(dot + 1, paren), call.substring(paren));
            if (game == null || game.isStatic() || !Type.getReturnType(game.desc).equals(result)) {
                continue;
            }
            Type[] now = Type.getArgumentTypes(game.desc);
            if (now.length == 0 || !now[0].getInternalName().equals(held)) {
                continue;
            }
            int[] from = new int[was.length];
            String[][] via = new String[was.length][];
            int j = 1;
            boolean fits = true;
            for (int i = 0; i < was.length && fits; i++) {
                if (j < now.length && now[j].equals(was[i])) {
                    from[i] = j++;
                    continue;
                }
                String field = was[i].getSort() == Type.OBJECT ? field(game.owner.name, was[i].getDescriptor()) : null;
                fits = field != null;
                from[i] = MixinRetargets.THIS;
                via[i] = new String[] { field };
            }
            if (!fits || j != now.length) {
                continue;
            }
            if (found != null) {
                return null;
            }
            found = new Work(game, from, via);
        }
        return found;
    }

    /** The one instance field of type desc of a game class or a class above it, as a conversion step; null if none or several. */
    String field(String cls, String desc) {
        String out = null;
        for (String c = cls; c != null && port.b.classes.containsKey(c); c = port.b.classes.get(c).sup) {
            for (GameDiff.Fld f : port.b.classes.get(c).fields.values()) {
                if ((f.flags & Opcodes.ACC_STATIC) == 0 && f.desc.equals(desc)) {
                    if (out != null) {
                        return null;
                    }
                    out = "f:" + c + "." + f.name + ":" + desc;
                }
            }
        }
        return out;
    }

    /** Whether the old parameters of a type keep their order among the game method's of that type, none added or dropped. */
    static boolean sameOrder(Type type, Type[] was, Work w) {
        Type[] now = Type.getArgumentTypes(w.game().desc);
        List<Integer> places = new ArrayList<>();
        for (int i = 0; i < was.length; i++) {
            if (was[i].equals(type)) {
                if (w.from()[i] < 0) {
                    return false;
                }
                places.add(w.from()[i]);
            }
        }
        List<Integer> ofType = new ArrayList<>();
        for (int i = 0; i < now.length; i++) {
            if (now[i].equals(type)) {
                ofType.add(i);
            }
        }
        return places.equals(ofType);
    }

    /** Whether a handler loads its own object only to cast it to the stood-in class t (null: never), so it can be handed one. */
    boolean usesSelfAs(JarPort.Mod mod, String mixin, GameDiff.RawMeth m, String t) {
        byte[] bytes = mod.bytes.get(mixin);
        if (bytes == null) {
            return false;
        }
        boolean[] ok = { true };
        new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
                if (!name.equals(m.name) || !desc.equals(m.desc)) {
                    return null;
                }
                return new MethodVisitor(Opcodes.ASM9) {
                    boolean self;

                    void other() {
                        ok[0] &= !self;
                        self = false;
                    }

                    @Override
                    public void visitVarInsn(int opcode, int var) {
                        other();
                        self = opcode == Opcodes.ALOAD && var == 0;
                        ok[0] &= var != 0 || opcode == Opcodes.ALOAD;
                    }

                    @Override
                    public void visitTypeInsn(int opcode, String type) {
                        ok[0] &= !self || opcode == Opcodes.CHECKCAST && type.equals(t) && t != null;
                        self = false;
                    }

                    @Override
                    public void visitInsn(int opcode) {
                        other();
                    }

                    @Override
                    public void visitIntInsn(int opcode, int operand) {
                        other();
                    }

                    @Override
                    public void visitFieldInsn(int opcode, String owner, String name, String descriptor) {
                        other();
                    }

                    @Override
                    public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean isInterface) {
                        other();
                    }

                    @Override
                    public void visitInvokeDynamicInsn(String name, String descriptor, Handle bsm, Object... bsmArgs) {
                        other();
                    }

                    @Override
                    public void visitJumpInsn(int opcode, Label label) {
                        other();
                    }

                    @Override
                    public void visitLdcInsn(Object value) {
                        other();
                    }

                    @Override
                    public void visitIincInsn(int var, int increment) {
                        other();
                    }

                    @Override
                    public void visitTableSwitchInsn(int min, int max, Label dflt, Label... labels) {
                        other();
                    }

                    @Override
                    public void visitLookupSwitchInsn(Label dflt, int[] keys, Label[] labels) {
                        other();
                    }

                    @Override
                    public void visitMultiANewArrayInsn(String descriptor, int numDimensions) {
                        other();
                    }

                    @Override
                    public void visitEnd() {
                        other();
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return ok[0];
    }
}
