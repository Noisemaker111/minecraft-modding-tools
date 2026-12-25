import java.lang.classfile.ClassFile;
import java.lang.classfile.MethodModel;
import java.util.*;
import org.objectweb.asm.*;

/** A mod's override of a game method the update renamed, retyped or replaced: moved to the new method, with a bridge where callers still use the old one. */
final class Overrides {

    final JarPort port;

    Overrides(JarPort port) {
        this.port = port;
    }

    /**
     * A method added to a mod class with a game method's new name and signature (new names), calling the mod's own
     * (target). Each old argument i is the new parameter from[i], or a default when from[i] is -1. When via is not null
     * the game method's parameters changed type, and the mod's method is replaced: its body moves to the new signature,
     * with each old parameter worked out first from new parameter from[i] through the steps via[i] (null: as it is), so
     * calls in the body that need what the game passes now get it (see Retype).
     */
    record Bridge(String name, String desc, String target, String targetDesc, int[] from, int access, String[][] via) {}

    /**
     * A static method of the class making a lambda, written for a method reference whose method cannot move to its
     * interface method's new parameters (an abstract method of the mod's own interface: overlay::render for 1.20's
     * HudRenderCallback). It takes what the lambda captures, then the interface method's new parameters, works out each
     * old one from them (via, as for a moved body) and calls the referenced method. desc in new names, its first caps
     * parameters what the lambda captures; iface and sam the interface method as the jar names it.
     */
    /** A method reference's adapter: now is the interface method it is made for, back the steps that turn the method's result into that one's. */
    record Reference(Handle impl, String iface, String sam, String now, String name, String desc, int caps, int[] from, String[][] via, String[] back) {}

    /**
     * The game method a mod method overrides, found through the mod's own parents up to the game (ModChild.foo over
     * ModBase.foo over GameBase.foo is GameBase.foo), so every member of an override family follows a rename.
     */
    JarPort.Decl gameRoot(JarPort.Mod mod, List<String> parents, String name, String desc) {
        Deque<String> queue = new ArrayDeque<>(parents);
        Set<String> seen = new HashSet<>();
        while (!queue.isEmpty()) {
            String c = queue.poll();
            if (!seen.add(c)) {
                continue;
            }
            GameDiff.RawCls own = mod.classes.get(c);
            if (own != null) {
                if (own.sup != null) {
                    queue.add(own.sup);
                }
                queue.addAll(own.ifaces);
                continue;
            }
            GameDiff.Cls game = Exposure.declaring(port.a, c, 'm', name, desc);
            if (game != null) {
                return new JarPort.Decl(game.name, true);
            }
        }
        return null;
    }

    /** The game classes (new names) a mod class extends or implements, directly or through the mod's own classes. */
    List<String> gameParents(JarPort.Mod mod, GameDiff.RawCls rc) {
        List<String> out = new ArrayList<>();
        Deque<String> queue = new ArrayDeque<>();
        if (rc.sup != null) {
            queue.add(rc.sup);
        }
        queue.addAll(rc.ifaces);
        Set<String> seen = new HashSet<>();
        while (!queue.isEmpty()) {
            String c = queue.poll();
            if (!seen.add(c)) {
                continue;
            }
            GameDiff.RawCls own = mod.classes.get(c);
            if (own == null) {
                out.add(port.cls(c));
                continue;
            }
            if (own.sup != null) {
                queue.add(own.sup);
            }
            queue.addAll(own.ifaces);
        }
        return out;
    }

    void override(JarPort.Mod mod, GameDiff.RawCls rc, GameDiff.RawMeth m) {
        List<String> parents = new ArrayList<>(rc.ifaces);
        if (rc.sup != null) {
            parents.add(0, rc.sup);
        }
        JarPort.Decl decl = gameRoot(mod, parents, m.name, m.desc);
        if (decl == null) {
            return;
        }
        GameDiff.Meth over = port.a.method(decl.owner(), m.name, m.desc);
        if (over == null || (over.flags & (Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL)) != 0) {
            return;
        }
        String[] moved = port.route.method(decl.owner(), m.name, m.desc);
        String mapped = port.desc(m.desc);
        // Looked up from the game classes the mod actually extends: a game subclass may keep the old name while its
        // ancestor renames it, and then the mod's method still overrides as written.
        List<String> supers = gameParents(mod, rc);
        String[] took = moved[1].equals(m.name) && moved[2].equals(mapped) ? tookOver(mod, rc, m, supers) : null;
        if (took != null) {
            moved = took;
        } else if (port.finalOverrides.finalHook(mod, rc, m, supers) instanceof String[] hook && port.finalOverrides.moveToHook(mod, rc, m, hook, supers)) {
            return;
        } else if (supers.stream().anyMatch(s -> Exposure.declaring(port.b, s, 'm', m.name, mapped) != null)) {
            return; // still overrides as written
        }
        String[] hook = took == null ? port.finalOverrides.routedHook(mod, rc, m, decl.owner(), supers) : null;
        if (hook != null && hooked(mod, rc, m, decl.owner(), hook, mapped, supers)) {
            return;
        }
        String[] to = moved;
        if (moved[2].equals(mapped) && supers.stream().anyMatch(s -> Exposure.declaring(port.b, s, 'm', to[1], to[2]) != null)) {
            mod.renamedDecl.put(rc.name + "." + m.name + m.desc, new String[] { moved[1], moved[2] });
            mod.change(took != null ? "override moved where the game's own overrides moved" : "override renamed");
            return;
        }
        if (bridge(mod, rc, m, decl.owner(), moved, mapped, supers)) {
            boolean body = mod.bridges.get(rc.name).get(mod.bridges.get(rc.name).size() - 1).via() != null;
            mod.change(body ? "override moved to the game method's new parameter types" : "override bridged to the game method's new signature");
            return;
        }
        // The game no longer calls it: the class still loads, the hook is silent.
        mod.silent.add("override no longer called: " + Exposure.dotted(decl.owner()) + "." + m.name + m.desc + " (in " + Exposure.dotted(rc.name) + ")");
    }

    /**
     * Lambdas and method references of a class that implement a game or loader interface method whose parameters changed
     * type (a Fabric API callback: HudRenderCallback.onHudRender(PoseStack, float) -> (GuiGraphics, float)). The body, a
     * method of the class nothing else can call or override, moves to the new types as an override's does, each old
     * parameter worked out from a new one as the game's own code does (graphics.pose()), and the lambda is made for the
     * new method (Sites.capturing writes it). One that cannot move is reported: the interface's method would go unwritten.
     */
    private static final JarEntries.Needle LAMBDA_NEEDLE = new JarEntries.Needle("java/lang/invoke/LambdaMetafactory");

    /** Pure bytecode scan of a class's LambdaMetafactory invokedynamics (safe to run in parallel). */
    static List<Object[]> scanLambdas(byte[] bytes) {
        return scanLambdas(bytes, (JarEntries.ByteNameSet) null);
    }

    static List<Object[]> scanLambdas(byte[] bytes, Set<String> changedInterfaces) {
        return scanLambdas(bytes, changedInterfaces == null ? null : new JarEntries.ByteNameSet(changedInterfaces));
    }

    static List<Object[]> scanLambdas(byte[] bytes, JarEntries.ByteNameSet changedInterfaces) {
        if (bytes == null || bytes.length < 8 || (((bytes[6] & 0xFF) << 8) | (bytes[7] & 0xFF)) < Opcodes.V1_8 || LAMBDA_NEEDLE.indexIn(bytes) < 0) {
            return List.of();
        }
        if (changedInterfaces != null && (changedInterfaces.empty || !JarEntries.invokeDynamicReturnsAny(bytes, changedInterfaces))) {
            return List.of();
        }
        List<Object[]> made = new ArrayList<>(); // {interface, method, sam descriptor, impl handle, captured descriptor, made2 descriptor}
        new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitInvokeDynamicInsn(String n, String d, Handle bsm, Object... args) {
                        if (bsm.getOwner().equals("java/lang/invoke/LambdaMetafactory") && args.length >= 3 && args[0] instanceof Type sam
                            && args[1] instanceof Handle impl && args[2] instanceof Type made2) {
                            made.add(new Object[] { Type.getReturnType(d).getInternalName(), n, sam.getDescriptor(), impl, d, made2.getDescriptor() });
                        }
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return made;
    }

    void lambdas(JarPort.Mod mod, GameDiff.RawCls rc) {
        applyLambdas(mod, rc, scanLambdas(mod.bytes.get(rc.name), port.routesDropped == 0 ? port.changedInterfaces() : null));
    }

    void applyLambdas(JarPort.Mod mod, GameDiff.RawCls rc, List<Object[]> made) {
        if (made.isEmpty()) {
            return;
        }
        for (Object[] l : made) {
            String iface = (String) l[0], name = (String) l[1], sam = (String) l[2], captured = (String) l[4];
            Handle impl = (Handle) l[3];
            if (!port.a.classes.containsKey(iface) || port.a.method(iface, name, sam) == null || Exposure.declaring(port.b, port.cls(iface), 'm', name, port.desc(sam)) != null) {
                continue;
            }
            if (port.links.splitOutSignature(iface, name, sam) != null) {
                continue; // the call site takes the new interface type over the same method (LambdaSites.splitOut)
            }
            String[] moved = port.route.method(iface, name, sam);
            GameDiff.Cls holder = Exposure.declaring(port.b, port.cls(iface), 'm', moved[1], moved[2]);
            String[] back = null;
            Type gave = Type.getReturnType(port.desc(sam)), gives = Type.getReturnType(moved[2]);
            if (holder != null && moved[1].equals(name) && !gave.equals(gives) && !port.links.usable(gave, gives)) {
                String step = returnStep(gave, gives);
                if (step == null) {
                    mod.unlinked.add("lambda for a changed method: " + Exposure.dotted(iface) + "." + name + sam + " (in " + Exposure.dotted(rc.name) + ")");
                    continue;
                }
                back = new String[] { step };
            }
            String where = Exposure.dotted(iface) + "." + name + sam + " (in " + Exposure.dotted(rc.name) + ")";
            Bridge body = holder == null || back != null || !moved[1].equals(name) || !sam.equals(l[5]) ? null : lambdaBody(mod, rc, impl, captured, iface, name, sam, moved);
            if (body == null) {
                Reference ref = holder == null || !moved[1].equals(name) || !sam.equals(l[5]) ? null : reference(mod, rc, impl, captured, iface, name, sam, moved, back);
                if (ref == null) {
                    mod.unlinked.add("lambda for a changed method: " + where);
                } else {
                    mod.change("method reference made through an adapter for its interface method's new parameter types");
                }
                continue;
            }
            mod.bridges.computeIfAbsent(impl.getOwner(), k -> new ArrayList<>()).add(body);
            mod.change("lambda moved to its interface method's new parameter types");
        }
    }

    /**
     * The moved body of a lambda for iface.name(sam), now moved[2], or null when its method cannot move: the lambda's own
     * private method, or a static method of any of the mod's classes (Hud::render), which no class can override.
     */
    Bridge lambdaBody(JarPort.Mod mod, GameDiff.RawCls rc, Handle impl, String captured, String iface, String name, String sam, String[] moved) {
        GameDiff.RawCls holder = mod.classes.get(impl.getOwner());
        GameDiff.RawMeth m = holder == null ? null : holder.methods.get(impl.getName() + impl.getDesc());
        if (m == null || (m.flags & Opcodes.ACC_STATIC) == 0 && ((m.flags & Opcodes.ACC_PRIVATE) == 0 || holder != rc) || (m.flags & Opcodes.ACC_ABSTRACT) != 0
            || mod.bytes.get(holder.name) == null || (new ClassReader(mod.bytes.get(holder.name)).readShort(6) & 0xFFFF) < Opcodes.V1_6
            || mod.bridges.getOrDefault(holder.name, List.of()).stream().anyMatch(br -> br.target().equals(m.name) && br.targetDesc().equals(m.desc))) {
            return null;
        }
        Type[] caps = Type.getArgumentTypes(captured), was = Type.getArgumentTypes(port.desc(sam)), now = Type.getArgumentTypes(moved[2]);
        int skip = (m.flags & Opcodes.ACC_STATIC) != 0 ? 0 : 1; // an instance body captures its this first
        Type[] own = Type.getArgumentTypes(m.desc);
        if (own.length != caps.length - skip + was.length || !Type.getReturnType(port.desc(sam)).equals(Type.getReturnType(moved[2]))) {
            return null;
        }
        int[] paired = pair(now, was);
        String[][] via = Retype.withoutThis(port.retype.conversions(iface, name, sam, moved, paired));
        boolean[] unread = unread(mod, holder.name, m.name, m.desc, (m.flags & Opcodes.ACC_STATIC) != 0, own.length);
        int k = caps.length - skip;
        Type[] params = new Type[k + now.length];
        int[] from = new int[own.length];
        String[][] steps = new String[own.length][];
        for (int i = 0; i < k; i++) {
            params[i] = Type.getType(port.desc(own[i].getDescriptor()));
            from[i] = i;
        }
        for (int i = 0; i < now.length; i++) {
            params[k + i] = now[i];
        }
        // An old parameter the body never reads ((mc, parent) -> new Screen(parent)) gets a default.
        if (!sources(paired, via, k, from, steps, i -> unread != null && unread[k + i], i -> supplier(was[i]) != null)) {
            return null;
        }
        String newDesc = Type.getMethodDescriptor(Type.getType(port.desc(Type.getReturnType(m.desc).getDescriptor())), params);
        if (Arrays.stream(steps).allMatch(Objects::isNull)) {
            // Nothing to work out: an added method with the new parameters calls the body with the ones it had.
            return new Bridge(m.name, newDesc, m.name, m.desc, from, m.flags | Opcodes.ACC_SYNTHETIC, null);
        }
        return new Bridge(m.name, newDesc, m.name, m.desc, from, m.flags, steps);
    }

    /**
     * The adapter a method reference is made through when its method cannot move (lambdaBody refuses it), or null. Only a
     * reference to a method of the mod's own classes, called as the reference calls it; the receiver of a bound reference
     * is captured, of an unbound one the first parameter. Each old parameter is a new one of the same type or one the game's
     * code works out from a new one (Retype); there is no body to say a parameter goes unread.
     */
    /**
     * The step that turns a value of the type an interface method gave into the type it now gives, where the old type has
     * one public no-argument method that gives the new one (DataFixerUpper 7's MapCodec, which 1.20.5's
     * StructureProcessorType.codec() gives, to the Codec 1.20.4's gives: MapCodec.codec(), which a dispatch reads in place,
     * as 1.20.5's dispatch reads the map codec); or null.
     */
    String returnStep(Type was, Type wanted) {
        if (was.getSort() != Type.OBJECT || wanted.getSort() != Type.OBJECT) {
            return null;
        }
        String step = null;
        Deque<String> todo = new ArrayDeque<>(List.of(was.getInternalName()));
        Set<String> seen = new HashSet<>();
        while (!todo.isEmpty()) {
            GameDiff.Cls c = port.b.classes.get(todo.poll());
            if (c == null || !seen.add(c.name)) {
                continue;
            }
            for (GameDiff.Meth m : c.methods.values()) {
                if (m.desc.equals("()" + wanted.getDescriptor()) && (m.flags & (Opcodes.ACC_STATIC | Opcodes.ACC_PUBLIC)) == Opcodes.ACC_PUBLIC) {
                    if (step != null && !step.endsWith("." + m.name + m.desc)) {
                        return null;
                    }
                    step = step != null ? step : "m:" + c.name + "." + m.name + m.desc;
                }
            }
            if (c.sup != null) {
                todo.add(c.sup);
            }
            todo.addAll(c.ifaces);
        }
        return step;
    }

    Reference reference(JarPort.Mod mod, GameDiff.RawCls rc, Handle impl, String captured, String iface, String name, String sam, String[] moved, String[] back) {
        int tag = impl.getTag();
        if (tag != Opcodes.H_INVOKEINTERFACE && tag != Opcodes.H_INVOKEVIRTUAL && tag != Opcodes.H_INVOKESTATIC || !mod.classes.containsKey(impl.getOwner())
            || mod.bytes.get(rc.name) == null || (new ClassReader(mod.bytes.get(rc.name)).readShort(6) & 0xFFFF) < Opcodes.V1_8) {
            return null;
        }
        for (Reference r : mod.references.getOrDefault(rc.name, List.of())) {
            if (r.impl().equals(impl) && r.iface().equals(iface) && r.sam().equals(sam)) {
                return r;
            }
        }
        Type[] caps = Type.getArgumentTypes(captured), was = Type.getArgumentTypes(port.desc(sam)), now = Type.getArgumentTypes(moved[2]);
        int receiver = tag == Opcodes.H_INVOKESTATIC ? 0 : 1;
        if (Type.getArgumentTypes(impl.getDesc()).length + receiver != caps.length + was.length
            || back == null && !Type.getReturnType(port.desc(sam)).equals(Type.getReturnType(moved[2]))) {
            return null;
        }
        int[] paired = pair(now, was);
        String[][] via = Retype.withoutThis(port.retype.conversions(iface, name, sam, moved, paired));
        int[] from = new int[was.length];
        String[][] steps = new String[was.length][];
        if (!sources(paired, via, 0, from, steps, i -> false, i -> false)) {
            return null;
        }
        Type[] params = new Type[caps.length + now.length];
        for (int i = 0; i < caps.length; i++) {
            params[i] = Type.getType(port.desc(caps[i].getDescriptor()));
        }
        System.arraycopy(now, 0, params, caps.length, now.length);
        List<Reference> own = mod.references.computeIfAbsent(rc.name, k -> new ArrayList<>());
        // The adapter gives what the method gives, and the lambda factory adapts it to the interface's result as it did
        // for the reference (a value a void callback drops). It calls the method as it was, so a body that moves for
        // another reference (lambdaBody) stays too.
        // With back, the adapter gives the interface method's new type, made from the method's result.
        Type result = back != null ? Type.getReturnType(moved[2]) : Type.getType(port.desc(Type.getReturnType(impl.getDesc()).getDescriptor()));
        Reference ref = new Reference(impl, iface, sam, moved[2], "mmt$ref$" + impl.getName() + "$" + own.size(), Type.getMethodDescriptor(result, params), caps.length, from, steps, back);
        own.add(ref);
        mod.kept.add(impl.getName() + impl.getDesc());
        return ref;
    }

    /** The code of a method reference's adapter (Reference), written in the old release's names. */
    void referenceCode(MethodVisitor mv, Reference ref) {
        Type[] params = Type.getArgumentTypes(port.oldDesc(ref.desc()));
        int[] slots = Conversions.slots(params, 0);
        mv.visitCode();
        int stack = 0;
        for (int i = 0; i < ref.caps(); i++) {
            mv.visitVarInsn(params[i].getOpcode(Opcodes.ILOAD), slots[i]);
            stack += params[i].getSize();
        }
        for (int i = 0; i < ref.from().length; i++) {
            int at = ref.caps() + ref.from()[i];
            mv.visitVarInsn(params[at].getOpcode(Opcodes.ILOAD), slots[at]);
            port.conversions.steps(mv, ref.via()[i]);
            stack += 2;
        }
        Handle h = ref.impl();
        int op = h.getTag() == Opcodes.H_INVOKESTATIC ? Opcodes.INVOKESTATIC : h.getTag() == Opcodes.H_INVOKEINTERFACE ? Opcodes.INVOKEINTERFACE : Opcodes.INVOKEVIRTUAL;
        mv.visitMethodInsn(op, h.getOwner(), h.getName(), h.getDesc(), h.isInterface());
        if (ref.back() != null) {
            if (Type.getReturnType(h.getDesc()).getSort() == Type.OBJECT) {
                mv.visitTypeInsn(Opcodes.CHECKCAST, port.inverse.getOrDefault(Retype.step(ref.back()[0])[1], Retype.step(ref.back()[0])[1]));
            }
            port.conversions.steps(mv, ref.back());
        }
        Type ret = Type.getReturnType(port.oldDesc(ref.desc()));
        mv.visitInsn(ret.getOpcode(Opcodes.IRETURN));
        int locals = params.length == 0 ? 0 : slots[params.length - 1] + params[params.length - 1].getSize();
        mv.visitMaxs(Math.max(stack + 2, ret.getSize()), locals);
        mv.visitEnd();
    }

    /**
     * {owner, name, desc} (new names) of an abstract method the new release adds to a mod class's game supertypes that the
     * game's own subclasses moved their override of the mod method's game method into (AbstractButton.renderWidget ->
     * renderContents in 1.21.11, AbstractSelectionList.Entry.render -> renderContent in 1.21.9), when the class does not
     * write it and the game no longer lets the old one be overridden (gone, or final; then the mod's method must not call
     * the game's, which calls the new one). Null otherwise.
     */
    String[] tookOver(JarPort.Mod mod, GameDiff.RawCls rc, GameDiff.RawMeth m, List<String> supers) {
        String mapped = port.desc(m.desc);
        for (String s : supers) {
            GameDiff.Cls still = Exposure.declaring(port.b, s, 'm', m.name, mapped);
            if (still != null && (still.methods.get(m.name + mapped).flags & Opcodes.ACC_FINAL) == 0) {
                return null;
            }
        }
        Deque<String> todo = new ArrayDeque<>(supers);
        Set<String> seen = new HashSet<>();
        while (!todo.isEmpty()) {
            GameDiff.Cls k = port.b.classes.get(todo.poll());
            if (k == null || !seen.add(k.name)) {
                continue;
            }
            for (GameDiff.Meth n : k.methods.values()) {
                String[] was = (n.flags & Opcodes.ACC_ABSTRACT) == 0 ? null : takeover(k.name, n);
                if (was != null && was[0].equals(m.name) && was[1].equals(m.desc)) {
                    JarPort.why(rc.name + "." + m.name + m.desc, "T took " + n.name + " written=" + rc.methods.containsKey(n.name + port.oldDesc(n.desc)) + " super=" + callsSuper(mod, rc.name, m));
                }
                if (was != null && was[0].equals(m.name) && was[1].equals(m.desc) && !rc.methods.containsKey(n.name + port.oldDesc(n.desc))
                    && !callsSuper(mod, rc.name, m)) {
                    return new String[] { k.name, n.name, n.desc };
                }
            }
            if (k.sup != null) {
                todo.add(k.sup);
            }
            todo.addAll(k.ifaces);
        }
        return null;
    }

    final Map<String, Optional<String[]>> takeovers = new java.util.concurrent.ConcurrentHashMap<>();
    final Map<String, Optional<String[]>> movedStatics = new java.util.concurrent.ConcurrentHashMap<>(); // Sites.movedStatic: the same for every mod of the port

    /**
     * {name, desc} (old names) of the method the game's own subclasses of k overrode in the old release and no longer do
     * in the new one, where they write k's new abstract method n instead: at least two, and most of those the old release
     * had, agreeing. Null when they do not show one.
     */
    String[] takeover(String k, GameDiff.Meth n) {
        return takeovers.computeIfAbsent(k + "." + n.name + n.desc, key -> {
            Map<String, Integer> dropped = new HashMap<>();
            Map<String, List<String>> by = new HashMap<>(); // dropped method -> the subclasses that dropped it
            int had = 0;
            for (GameDiff.Cls sub : port.links.declaring(port.b, n.name + n.desc, k)) {
                GameDiff.Meth own = sub.methods.get(n.name + n.desc);
                GameDiff.Cls old = port.a.classes.get(port.inverse.getOrDefault(sub.name, sub.name));
                if (own == null || (own.flags & Opcodes.ACC_ABSTRACT) != 0 || sub.name.equals(k) || old == null || !Linking.subtype(port.b, sub.name, k)
                    || old.methods.containsKey(n.name + port.oldDesc(n.desc))) {
                    continue;
                }
                had++;
                for (GameDiff.Meth om : old.methods.values()) {
                    if (om.name.startsWith("<") || om.isStatic() || (om.flags & Opcodes.ACC_PRIVATE) != 0) {
                        continue;
                    }
                    boolean overrides = old.sup != null && Exposure.declaring(port.a, old.sup, 'm', om.name, om.desc) != null
                        || old.ifaces.stream().anyMatch(i -> Exposure.declaring(port.a, i, 'm', om.name, om.desc) != null);
                    // No longer written under its own name (the route map may follow it to the new method: renderWidget ->
                    // renderContents in each game button, while AbstractButton's final renderWidget stays).
                    if (overrides && !sub.methods.containsKey(om.name + port.desc(om.desc))) {
                        dropped.merge(om.name + om.desc, 1, Integer::sum);
                        by.computeIfAbsent(om.name + om.desc, x -> new ArrayList<>()).add(sub.name);
                    }
                }
            }
            int total = had;
            List<Map.Entry<String, Integer>> best = dropped.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(2).toList();
            if (best.isEmpty() || best.get(0).getValue() < 2 || best.get(0).getValue() * 10 < total * 8
                || best.size() > 1 && best.get(1).getValue().equals(best.get(0).getValue())) {
                return Optional.empty();
            }
            String sig = best.get(0).getKey();
            String[] was = { sig.substring(0, sig.indexOf('(')), sig.substring(sig.indexOf('(')) };
            // Methods that went at the same time are not one moved to the other (1.19.4 dropped changeFocus as it added
            // visitWidgets): the subclasses' new bodies must be mostly their old ones.
            return moved(by.get(sig), was, n) ? Optional.of(was) : Optional.empty();
        }).orElse(null);
    }

    /**
     * Whether most of the game subclasses' new bodies of n are their old bodies of was: at least half of each body's
     * instructions in common, for most of them. False when the game's code cannot be read.
     */
    boolean moved(List<String> subs, String[] was, GameDiff.Meth n) {
        GameCode oldCode = port.code(port.a), newCode = port.code(port.b);
        if (oldCode == null || newCode == null) {
            return false;
        }
        int alike = 0;
        for (String sub : subs) {
            Map<String, String> before = oldCode.bodies(port.inverse.getOrDefault(sub, sub), port::cls), now = newCode.bodies(sub, x -> x);
            String x = before == null ? null : before.get(was[0] + port.desc(was[1])), y = now == null ? null : now.get(n.name + n.desc);
            if (x != null && y != null && alike(x, y)) {
                alike++;
            }
        }
        return alike * 10 >= subs.size() * 8;
    }

    /** At least half of two bodies' instructions (as GameCode.bodies writes them) in common, counted as multisets. */
    static boolean alike(String x, String y) {
        return GameCode.instructions(x).length + GameCode.instructions(y).length == 0 || MixinMovedCode.likeness(x, y) * 2 >= 1;
    }

    /**
     * Whether a mod method reaches the game method of its own name and descriptor (super.name(...), or this.name(...) in
     * a helper of the mod's it calls, a lambda included): moved to the game's new method, which the game's final old one
     * calls, it would call itself back. A call that reaches another mod class's method of that name moves with it.
     */
    boolean callsSuper(JarPort.Mod mod, String owner, GameDiff.RawMeth m) {
        Deque<String[]> todo = new ArrayDeque<>(List.<String[]>of(new String[] { owner, m.name, m.desc }));
        Set<String> seen = new HashSet<>();
        boolean[] reaches = { false };
        while (!todo.isEmpty() && !reaches[0]) {
            String[] at = todo.poll();
            byte[] bytes = mod.bytes.get(at[0]);
            if (bytes == null || !seen.add(at[0] + "." + at[1] + at[2])) {
                continue;
            }
            new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
                    return !name.equals(at[1]) || !desc.equals(at[2]) ? null : new MethodVisitor(Opcodes.ASM9) {
                        void call(String o, String n, String d) {
                            JarPort.Decl decl = o.startsWith("[") ? null : port.links.declaringOld(mod, o, 'm', n, d);
                            if (n.equals(m.name) && d.equals(m.desc) && (decl == null || decl.game())) {
                                reaches[0] = true;
                            } else if (decl != null && !decl.game()) {
                                todo.add(new String[] { decl.owner(), n, d });
                            }
                        }

                        @Override
                        public void visitMethodInsn(int opcode, String o, String n, String d, boolean itf) {
                            call(o, n, d);
                        }

                        @Override
                        public void visitInvokeDynamicInsn(String n, String d, Handle bsm, Object... args) {
                            for (Object arg : args) {
                                if (arg instanceof Handle h) {
                                    call(h.getOwner(), h.getName(), h.getDesc());
                                }
                            }
                        }
                    };
                }
            }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        return reaches[0];
    }

    /**
     * The game method a mod method overrides took other parameters (moved: its new owner, name and descriptor). The mod
     * class gets a method with the new signature that calls the mod's own with the arguments it had: each found among the
     * new ones by type (same types in another order, some added, one now narrower), or a default where the mod's body
     * never reads it. The result must serve as the new one. Anything else stays an override the game no longer calls.
     */
    /**
     * A mod method overriding a game method the update made final under another descriptor, which now hands its call to
     * a hook taking more (routedHook: 1.21.2's final void hurt calls hurtServer(ServerLevel, DamageSource, float)): the
     * method moves under the hook, what the hook takes more at hand for the calls in it. Its super call to the old
     * method goes to the hook above, given those values (a super call to the old method would reach the final one, and
     * through it this body again); where the hook above is abstract, to the code the game's own subclasses that relied
     * on the old method write for it (FinalOverrides.defaultBody). False when it cannot move so.
     */
    boolean hooked(JarPort.Mod mod, GameDiff.RawCls rc, GameDiff.RawMeth m, String gameOwner, String[] hook, String mapped, List<String> supers) {
        boolean calls = port.finalOverrides.callsSuperDirectly(mod, rc.name, m);
        String[] superTo = null;
        FinalOverrides.Copy copy = null;
        if (calls) {
            GameDiff.Cls impl = null;
            for (String s : supers) {
                impl = Exposure.declaring(port.b, s, 'm', hook[1], hook[2]);
                if (impl != null) {
                    break;
                }
            }
            if (impl == null) {
                return false;
            }
            if ((impl.methods.get(hook[1] + hook[2]).flags & Opcodes.ACC_ABSTRACT) != 0) {
                copy = port.finalOverrides.defaultBody(supers.get(0), m.name, m.desc, hook[1], hook[2], rc.name, true);
                if (copy == null) {
                    JarPort.why(rc.name + "." + m.name + m.desc, "H no code above for the super call to the hook " + hook[1]);
                    return false;
                }
                superTo = new String[] { rc.name, copy.as(), hook[2], "mod" };
            } else {
                superTo = new String[] { impl.name, hook[1], hook[2], "" };
            }
        }
        if (!bridge(mod, rc, m, gameOwner, hook, mapped, supers, true)) {
            return false;
        }
        List<Bridge> own = mod.bridges.get(rc.name);
        if (calls && own.get(own.size() - 1).via() == null) {
            own.remove(own.size() - 1); // only a moved body has what the hook takes for the super call
            return false;
        }
        if (copy != null) {
            mod.copies.computeIfAbsent(rc.name, x -> new ArrayList<>()).add(copy);
        }
        if (superTo != null) {
            mod.superHook.put(rc.name + "." + m.name + m.desc, "given:" + String.join(" ", superTo));
        }
        mod.change("override of a method the update made final moved to the hook it calls, given what the hook takes more");
        return true;
    }

    /**
     * Whether a mod method's body calls a game method that now takes a value of a type added among the new parameters
     * (1.21.2's spawnAtLocation(ItemLike) override calling super.spawnAtLocation(item), now spawnAtLocation(ServerLevel,
     * ItemLike)): moved to the new signature, that call is given the new parameter (MovedBodies.given).
     */
    boolean needsGiven(JarPort.Mod mod, GameDiff.RawCls rc, GameDiff.RawMeth m, Type[] params, Type[] was) {
        List<Type> added = new ArrayList<>(Arrays.asList(params));
        for (Type t : was) {
            added.remove(t);
        }
        byte[] bytes = mod.bytes.get(rc.name);
        if (added.isEmpty() || bytes == null) {
            return false;
        }
        boolean[] needs = { false };
        new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
                return !name.equals(m.name) || !desc.equals(m.desc) ? null : new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitMethodInsn(int opcode, String o, String n, String d, boolean itf) {
                        JarPort.Decl decl = o.startsWith("[") || n.startsWith("<") ? null : port.links.declaringOld(mod, o, 'm', n, d);
                        if (decl == null || !decl.game()) {
                            return;
                        }
                        String[] r = port.route.method(decl.owner(), n, d);
                        List<Type> had = Arrays.asList(Type.getArgumentTypes(port.desc(d)));
                        for (Type t : Type.getArgumentTypes(r[2])) {
                            needs[0] |= added.contains(t) && !had.contains(t);
                        }
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return needs[0];
    }

    /** An old parameter no new one gives, given what the new release's own accessor for its type returns (supplier). */
    static final int SUPPLIED = -4;

    Map<String, Optional<String[]>> suppliers = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * {owner, name, desc} (new names) of the one public static method of the new release's game classes that takes
     * nothing and gives type t (new names) exactly, where the old release had none: the update made that value one code
     * asks for where it was passed (1.21.2's Profiler.get(), as PreparableReloadListener.reload stopped passing its two
     * ProfilerFillers and the game's own listeners call it instead). Null otherwise.
     */
    String[] supplier(Type t) {
        if (t.getSort() != Type.OBJECT) {
            return null;
        }
        return suppliers.computeIfAbsent(t.getDescriptor(), d -> {
            String[] found = port.uniqueSupplierB("()" + d);
            if (found == null) {
                return Optional.empty();
            }
            String old = "()" + port.oldDesc(d);
            Collection<GameDiff.Cls> aScan = port.a.classes.own(d.substring(1, d.length() - 1)) ? port.a.classes.own() : port.a.classes.values();
            for (GameDiff.Cls c : aScan) {
                for (GameDiff.Meth m : c.methods.values()) {
                    if ((m.flags & Opcodes.ACC_STATIC) != 0 && m.desc.equals(old)) {
                        return Optional.empty();
                    }
                }
            }
            return Optional.of(found);
        }).orElse(null);
    }

    /** The call that gives an old parameter of type was (old names) its supplier's value, written in the old release's names. */
    void supply(MethodVisitor mv, Type was) {
        String[] s = supplier(Type.getType(port.desc(was.getDescriptor())));
        GameDiff.Cls holder = port.b.classes.get(s[0]);
        mv.visitMethodInsn(Opcodes.INVOKESTATIC, port.inverse.getOrDefault(s[0], s[0]), s[1], port.oldDesc(s[2]), holder != null && (holder.flags & Opcodes.ACC_INTERFACE) != 0);
    }

    /** convert, with SUPPLIED for an old parameter that is read and that no new one gives where its type has a supplier. */
    int[] supplied(Type[] params, Type[] was, boolean[] unread) {
        boolean[] open = new boolean[was.length];
        for (int j = 0; j < was.length; j++) {
            open[j] = unread != null && unread[j] || supplier(was[j]) != null;
        }
        int[] out = convert(params, was, open);
        for (int j = 0; out != null && j < was.length; j++) {
            if (out[j] == -1 && !(unread != null && unread[j])) {
                out[j] = SUPPLIED;
            }
        }
        return out;
    }

    boolean bridge(JarPort.Mod mod, GameDiff.RawCls rc, GameDiff.RawMeth m, String gameOwner, String[] moved, String mapped, List<String> supers) {
        return bridge(mod, rc, m, gameOwner, moved, mapped, supers, false);
    }

    /** bridge; move: the body moves to the new signature wherever it can, never only bridged (hooked). */
    boolean bridge(JarPort.Mod mod, GameDiff.RawCls rc, GameDiff.RawMeth m, String gameOwner, String[] moved, String mapped, List<String> supers, boolean move) {
        GameDiff.Meth now = null;
        for (String s : supers) {
            GameDiff.Cls holder = Exposure.declaring(port.b, s, 'm', moved[1], moved[2]);
            if (holder != null) {
                now = holder.methods.get(moved[1] + moved[2]);
                break;
            }
        }
        if (now == null || moved[2].equals(mapped) || (now.flags & (Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL)) != 0) {
            return false;
        }
        String signature = moved[1] + moved[2];
        boolean taken = rc.methods.containsKey(moved[1] + port.oldDesc(moved[2]))
            || mod.bridges.getOrDefault(rc.name, List.of()).stream().anyMatch(br -> (br.name() + br.desc()).equals(signature))
            || mod.renamedDecl.entrySet().stream().anyMatch(e -> e.getKey().startsWith(rc.name + ".") && (e.getValue()[0] + e.getValue()[1]).equals(signature));
        if (taken) {
            return false; // the class already has a method with the new signature
        }
        Type result = Type.getReturnType(mapped), wanted = Type.getReturnType(moved[2]);
        // The result is made into the new type by its stand-in (bridgeCode), where the new type cannot take it as it is.
        boolean rewrapped = !result.equals(wanted) && returnFrom(result, wanted) != null;
        if (!result.equals(wanted) && !rewrapped && (wanted.getSort() == Type.VOID || !port.links.usable(result, wanted))) {
            return false;
        }
        Type[] was = Type.getArgumentTypes(mapped), params = Type.getArgumentTypes(moved[2]);
        boolean[] unread = unread(mod, rc.name, m.name, m.desc, (m.flags & Opcodes.ACC_STATIC) != 0, was.length);
        int[] converted = convert(params, was, unread);
        int[] from = converted != null ? converted : supplied(params, was, unread);
        int access = (rc.flags & Opcodes.ACC_INTERFACE) != 0 ? Opcodes.ACC_PUBLIC : m.flags & (Opcodes.ACC_PUBLIC | Opcodes.ACC_PROTECTED);
        // A moved body needs stack map frames to carry over.
        boolean movable = (rc.flags & Opcodes.ACC_INTERFACE) == 0 && (m.flags & Opcodes.ACC_ABSTRACT) == 0 && mod.bytes.get(rc.name) != null
            && (new ClassReader(mod.bytes.get(rc.name)).readShort(6) & 0xFFFF) >= Opcodes.V1_6;
        if (from != null && movable && !rewrapped && (move || needsGiven(mod, rc, m, params, was))) {
            // Each old parameter as it was bridged, the body moved so its calls get what the game passes now.
            mod.bridges.computeIfAbsent(rc.name, k -> new ArrayList<>()).add(new Bridge(moved[1], moved[2], m.name, m.desc, from, m.flags & ~Opcodes.ACC_ABSTRACT, new String[was.length][]));
            return true;
        }
        if (from != null) {
            mod.bridges.computeIfAbsent(rc.name, k -> new ArrayList<>()).add(new Bridge(moved[1], moved[2], m.name, m.desc, from, access | Opcodes.ACC_SYNTHETIC, null));
            return true;
        }
        // Parameters that changed type: each old one from a new one, through what the game's own overrides use for it.
        if (!movable || rewrapped) {
            return false;
        }
        int[] paired = pair(params, was);
        String[][] via = port.retype.conversions(gameOwner, m.name, m.desc, moved, paired);
        JarPort.why(rc.name + "." + m.name + m.desc, "B moved=" + Arrays.toString(moved) + " paired=" + Arrays.toString(paired) + " via=" + (via == null ? null : Arrays.deepToString(via))
            + " unread=" + Arrays.toString(unread));
        from = new int[was.length];
        String[][] steps = new String[was.length][];
        boolean[] unused = unread;
        if (!sources(paired, via, 0, from, steps, i -> unused != null && unused[i] || onlyPassed(mod, rc.name, m, Conversions.slots(was)[i]), i -> supplier(was[i]) != null)) {
            return false;
        }
        mod.bridges.computeIfAbsent(rc.name, k -> new ArrayList<>()).add(new Bridge(moved[1], moved[2], m.name, m.desc, from, m.flags & ~Opcodes.ACC_ABSTRACT, steps));
        return true;
    }

    /**
     * Whether a mod method only ever passes the parameter in slot to game methods whose parameters changed: then it needs
     * no value of its own in a moved body, because each such call is given what the game passes now instead (Sites.given;
     * keyPressed(key, scan, mods) only passing scan and mods on to super.keyPressed). Read as GameDiff reads bodies.
     */
    boolean onlyPassed(JarPort.Mod mod, String owner, GameDiff.RawMeth m, int slot) {
        byte[] bytes = mod.bytes.get(owner);
        GameDiff.Origin o = new GameDiff.Origin(bytes, Map.of(), null, new GameDiff.Names(null), new HashMap<>());
        for (MethodModel mm : ClassFile.of().parse(bytes).methods()) {
            if (mm.methodName().stringValue().equals(m.name) && mm.methodType().stringValue().equals(m.desc)) {
                GameDiff.Body body = new BodyDecoder(o, owner).run(mm);
                if (body == null) {
                    return false;
                }
                int[] seen = new int[1];
                for (GameDiff.Node s : body.statements) {
                    if (!passedOnly(mod, s, slot, seen)) {
                        return false;
                    }
                }
                return seen[0] > 0;
            }
        }
        return false;
    }

    boolean passedOnly(JarPort.Mod mod, GameDiff.Node n, int slot, int[] seen) {
        for (GameDiff.Node k : n.kids) {
            if (k.op == 'p' && Integer.valueOf(slot).equals(k.value)) {
                seen[0]++;
                if (!(n.op == 'v' || n.op == 's') || n.ref == null || n.ref.kind() != 'm') {
                    return false;
                }
                JarPort.Decl decl = n.ref.owner().startsWith("[") ? null : port.links.declaringOld(mod, n.ref.owner(), 'm', n.ref.name(), n.ref.desc());
                if (decl == null || !decl.game() || port.route.method(decl.owner(), n.ref.name(), n.ref.desc())[2].equals(port.desc(n.ref.desc()))) {
                    return false;
                }
            } else if (!passedOnly(mod, k, slot, seen)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Where each old parameter (paired: its place among the new ones, or -1) comes from, written into from and steps at
     * at + its index: the new parameter it pairs with, else the one the game's code works it out from (via), else none
     * (-1) where unused says nothing reads it, else what its type's supplier gives (SUPPLIED) where supplied says it has
     * one. False when one has no source.
     */
    static boolean sources(int[] paired, String[][] via, int at, int[] from, String[][] steps, java.util.function.IntPredicate unused, java.util.function.IntPredicate supplied) {
        for (int i = 0; i < paired.length; i++) {
            if (paired[i] >= 0) {
                from[at + i] = at + paired[i];
            } else if (via != null && via[i] != null) {
                from[at + i] = at + Integer.parseInt(via[i][0]);
                steps[at + i] = Arrays.copyOfRange(via[i], 1, via[i].length);
            } else if (unused.test(i)) {
                from[at + i] = -1;
            } else if (supplied.test(i)) {
                from[at + i] = SUPPLIED;
            } else {
                return false;
            }
        }
        return true;
    }

    /**
     * For each parameter of to, the parameter of from with the same type: a type found once on each side wherever it
     * stands, or in order when both sides have it equally often; -2 where there is none.
     */
    static int[] pair(Type[] from, Type[] to) {
        int[] out = new int[to.length];
        for (int j = 0; j < to.length; j++) {
            out[j] = -2;
            List<Integer> same = new ArrayList<>();
            for (int i = 0; i < from.length; i++) {
                if (from[i].equals(to[j])) {
                    same.add(i);
                }
            }
            long wanted = Arrays.stream(to).filter(to[j]::equals).count();
            if (!same.isEmpty() && same.size() == wanted) {
                int nth = (int) Arrays.stream(to, 0, j).filter(to[j]::equals).count();
                out[j] = same.get(nth);
            }
        }
        return out;
    }

    /**
     * For each parameter of to (new names), the parameter of from that supplies it, or -1 where unread says to's method
     * never reads it; null when one cannot be supplied. A type found once on each side is taken wherever it stands; a
     * type that appears several times pairs up in order only when both sides have it as often. A parameter with no
     * match takes the one parameter of from whose type now serves as it (a subtype).
     */
    int[] convert(Type[] from, Type[] to, boolean[] unread) {
        int[] out = pair(from, to);
        boolean[] taken = new boolean[from.length];
        for (int j = 0; j < to.length; j++) {
            if (out[j] >= 0) {
                taken[out[j]] = true;
            }
        }
        for (int j = 0; j < to.length; j++) {
            if (out[j] != -2) {
                continue;
            }
            List<Integer> fits = new ArrayList<>();
            for (int i = 0; i < from.length; i++) {
                if (!taken[i] && port.links.usable(from[i], to[j])) {
                    fits.add(i);
                }
            }
            if (fits.size() == 1) {
                out[j] = fits.get(0);
                taken[fits.get(0)] = true;
            } else if (unread != null && unread[j]) {
                out[j] = -1;
            } else {
                return null;
            }
        }
        return out;
    }

    /** Which of a mod method's first n parameters its body never reads; null when it has no body here. */
    boolean[] unread(JarPort.Mod mod, String owner, String name, String desc, boolean isStatic, int n) {
        byte[] bytes = mod.bytes.get(owner);
        if (bytes == null) {
            return null;
        }
        Type[] params = Type.getArgumentTypes(desc);
        Map<Integer, Integer> slots = new HashMap<>(); // slot -> parameter
        int slot = isStatic ? 0 : 1;
        for (int i = 0; i < n && i < params.length; i++) {
            slots.put(slot, i);
            slot += params[i].getSize();
        }
        boolean[] out = new boolean[n];
        boolean[] seen = new boolean[1];
        new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String mname, String mdesc, String signature, String[] exceptions) {
                if (!mname.equals(name) || !mdesc.equals(desc) || (access & Opcodes.ACC_ABSTRACT) != 0) {
                    return null;
                }
                seen[0] = true;
                Arrays.fill(out, true);
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitVarInsn(int opcode, int var) {
                        if (opcode >= Opcodes.ILOAD && opcode <= Opcodes.ALOAD || opcode == Opcodes.RET) {
                            read(var);
                        }
                    }

                    @Override
                    public void visitIincInsn(int var, int increment) {
                        read(var);
                    }

                    void read(int var) {
                        Integer p = slots.get(var);
                        if (p != null) {
                            out[p] = false;
                        }
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG);
        return seen[0] ? out : null;
    }

    /**
     * A mod method whose game method's parameters changed type, written with the new signature (br): its old parameters
     * are worked out from the new ones first, its body follows with every local moved past the new parameters, and calls
     * in it that need what the game passes now get it (Sites.given). Read with expanded frames, which are rewritten with
     * the new parameters in front.
     */
    void moved(JarPort.Mod mod, byte[] bytes, String owner, Bridge br, ClassVisitor out) {
        Set<Integer> stored = new HashSet<>();
        ClassReader reader = new ClassReader(bytes);
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
                return !name.equals(br.target()) || !desc.equals(br.targetDesc()) ? null : new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitVarInsn(int opcode, int var) {
                        if (opcode >= Opcodes.ISTORE && opcode <= Opcodes.ASTORE) {
                            stored.add(var);
                        }
                    }

                    @Override
                    public void visitIincInsn(int var, int increment) {
                        stored.add(var);
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
                if (!name.equals(br.target()) || !desc.equals(br.targetDesc())) {
                    return null;
                }
                String newDesc = port.oldDesc(br.desc());
                String key = owner + "." + name + desc;
                // A handler made static, as its target now is (staticizes): written as a static method under everything else.
                boolean staticized = mod.staticized.contains(key) && mod.retargets.keySet().stream().anyMatch(r -> r.startsWith(key + " "));
                MethodVisitor written = out.visitMethod(staticized ? access | Opcodes.ACC_STATIC : access, br.name(), newDesc, null, exceptions);
                Track track = new Track(owner, access, br.name(), newDesc, staticized ? new Staticize(written) : written);
                Shift shift = new Shift(port, track, br, desc, stored, (access & Opcodes.ACC_STATIC) != 0);
                // A mixin handler's code runs in its targets, and its annotations name them (as in rewrite).
                List<String> targets = mod.mixinTargets.getOrDefault(owner, List.of());
                List<String> callers = new ArrayList<>(targets.isEmpty() ? List.of(owner) : targets.stream().map(port::cls).toList());
                if (targets.stream().anyMatch(t -> !mod.classes.containsKey(t) && !port.a.classes.containsKey(t))) {
                    callers.add(owner);
                }
                Sites sites = new Sites(port, mod, shift, () -> mod.maxLocals(owner, key), targets, callers, key, Exposure.dotted(owner) + "." + name);
                sites.moved = shift;
                return sites;
            }
        }, ClassReader.EXPAND_FRAMES);
    }
    /** The step (a stand-in's from) that makes an override's result of type had into the wanted type (new names), or null. */
    String returnFrom(Type had, Type wanted) {
        return had.getSort() != Type.OBJECT || wanted.getSort() != Type.OBJECT ? null : port.standIn.from(wanted.getInternalName(), had.getDescriptor());
    }

    /** The bridge's code: the mod's own method called on this with the arguments it takes, its result returned. */
    void bridgeCode(MethodVisitor mv, String owner, boolean itf, Bridge br) {
        Type[] now = Type.getArgumentTypes(port.oldDesc(br.desc()));
        Type[] was = Type.getArgumentTypes(br.targetDesc());
        boolean isStatic = (br.access() & Opcodes.ACC_STATIC) != 0; // a static lambda body's (JarPort.lambdaBody)
        int[] slots = new int[now.length];
        int next = isStatic ? 0 : 1;
        for (int i = 0; i < now.length; i++) {
            slots[i] = next;
            next += now[i].getSize();
        }
        mv.visitCode();
        if (!isStatic) {
            mv.visitVarInsn(Opcodes.ALOAD, 0);
        }
        int stack = isStatic ? 0 : 1;
        for (int j = 0; j < was.length; j++) {
            int f = br.from()[j];
            if (f == SUPPLIED) {
                supply(mv, was[j]);
            } else if (f < 0) {
                Conversions.pushDefault(mv, was[j]);
            } else {
                mv.visitVarInsn(now[f].getOpcode(Opcodes.ILOAD), slots[f]);
            }
            stack += was[j].getSize();
        }
        mv.visitMethodInsn(isStatic ? Opcodes.INVOKESTATIC : itf ? Opcodes.INVOKEINTERFACE : Opcodes.INVOKEVIRTUAL, owner, br.target(), br.targetDesc(), itf);
        Type ret = Type.getReturnType(br.targetDesc()), wanted = Type.getReturnType(br.desc()), had = Type.getType(port.desc(ret.getDescriptor()));
        String step = had.equals(wanted) ? null : returnFrom(had, wanted);
        if (step != null) {
            port.conversions.steps(mv, new String[] { step });
        }
        mv.visitInsn(ret.getOpcode(Opcodes.IRETURN));
        mv.visitMaxs(Math.max(stack, ret.getSize()), next);
        mv.visitEnd();
    }

    /** entries with from renamed to to, in the same place, keeping its time. */
    static Map<String, byte[]> moved(Map<String, byte[]> entries, Map<String, Long> times, String from, String to) {
        Map<String, byte[]> moved = new LinkedHashMap<>();
        entries.forEach((k, v) -> moved.put(k.equals(from) ? to : k, v));
        times.put(to, times.getOrDefault(from, 0L));
        return moved;
    }
}
