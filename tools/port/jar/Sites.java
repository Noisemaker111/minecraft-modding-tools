import java.util.*;
import java.util.regex.*;
import org.objectweb.asm.*;

/** JarPort's rewrite of one method's code: each instruction that uses a changed game member, handed to the fix for its kind of change. */
final class Sites extends MethodVisitor {

    private RetypedValues retypedValues;
    private SuperCalls superCalls;
    private MovedCalls movedCalls;
    private ConvertedCalls convertedCalls;
    private VoidedCalls voidedCalls;
    private DefaultedArguments defaultedArguments;
    private ChainedCalls chainedCalls;
    private RuleAnswers ruleAnswers;
    private MovedBodies movedBodies;
    private LambdaSites lambdaSites;
    private RemovedFields removedFields;
    final JarPort port;

    final JarPort.Mod mod;
    final List<String> targets;
    final List<String> callers;
    final String key;
    final String where;
    final boolean[] touched;
    Dropped dropped;
    final java.util.function.IntSupplier localsSupplier;
    int nextLocal = -1;
    int extraStack; // what code written in place of an instruction may push beyond it
    int fieldsSeen = -1, callsSeen = -1; // the method's field and method instructions so far, as ReadUses numbers them

    Sites(JarPort port, JarPort.Mod mod, MethodVisitor mv, int locals, List<String> targets, List<String> callers, String key, String where) {
        this(port, mod, mv, () -> locals, targets, callers, key, where, null);
    }

    Sites(JarPort port, JarPort.Mod mod, MethodVisitor mv, java.util.function.IntSupplier localsSupplier, List<String> targets, List<String> callers, String key, String where) {
        this(port, mod, mv, localsSupplier, targets, callers, key, where, null);
    }

    Sites(JarPort port, JarPort.Mod mod, MethodVisitor mv, java.util.function.IntSupplier localsSupplier, List<String> targets, List<String> callers, String key, String where, boolean[] touched) {
        super(Opcodes.ASM9, mv);
        this.port = port;
        this.mod = mod;
        this.localsSupplier = localsSupplier;
        this.targets = targets;
        this.callers = callers;
        this.key = key;
        this.where = where;
        this.touched = touched;
    }

    void touch() {
        if (touched != null) {
            touched[0] = true;
        }
    }

    void offerDropped(int opcode, String owner, String name, String desc, boolean itf, int size, String unlinked) {
        touch();
        if (dropped == null) {
            dropped = new Dropped(mod, this.mv);
            this.mv = dropped;
        }
        dropped.offer(opcode, owner, name, desc, itf, size, unlinked);
    }

    RetypedValues retypedValues() {
        return retypedValues != null ? retypedValues : (retypedValues = new RetypedValues(this));
    }

    SuperCalls superCalls() {
        return superCalls != null ? superCalls : (superCalls = new SuperCalls(this));
    }

    MovedCalls movedCalls() {
        return movedCalls != null ? movedCalls : (movedCalls = new MovedCalls(this));
    }

    ConvertedCalls convertedCalls() {
        return convertedCalls != null ? convertedCalls : (convertedCalls = new ConvertedCalls(this));
    }

    VoidedCalls voidedCalls() {
        return voidedCalls != null ? voidedCalls : (voidedCalls = new VoidedCalls(this));
    }

    DefaultedArguments defaultedArguments() {
        return defaultedArguments != null ? defaultedArguments : (defaultedArguments = new DefaultedArguments(this));
    }

    ChainedCalls chainedCalls() {
        return chainedCalls != null ? chainedCalls : (chainedCalls = new ChainedCalls(this));
    }

    RuleAnswers ruleAnswers() {
        return ruleAnswers != null ? ruleAnswers : (ruleAnswers = new RuleAnswers(this));
    }

    MovedBodies movedBodies() {
        return movedBodies != null ? movedBodies : (movedBodies = new MovedBodies(this));
    }

    RemovedFields removedFields() {
        return removedFields != null ? removedFields : (removedFields = new RemovedFields(this));
    }

    LambdaSites lambdaSites() {
        return lambdaSites != null ? lambdaSites : (lambdaSites = new LambdaSites(this));
    }

    String[] peekNews() {
        return news == null || news.isEmpty() ? null : news.peek();
    }

    void popNews() {
        if (news != null) {
            news.pop();
        }
    }

    int nextLocal() {
        if (nextLocal < 0) {
            nextLocal = localsSupplier.getAsInt();
        }
        return nextLocal;
    }

    @Override
    public AnnotationVisitor visitAnnotation(String desc, boolean visible) {
        AnnotationVisitor av = super.visitAnnotation(desc, visible);
        String target = mod.accessorTargets.get(key);
        if (MixinMembers.ACCESSORS.containsKey(desc)) {
            // The accessor names its target in "value"; a renamed target is written there, so the method keeps its own name.
            return target == null || av == null ? av : new AnnotationVisitor(Opcodes.ASM9, av) {
                @Override
                public void visit(String n, Object v) {
                    if (!"value".equals(n)) {
                        super.visit(n, v);
                    }
                }

                @Override
                public void visitEnd() {
                    super.visit("value", target);
                    super.visitEnd();
                }
            };
        }
        MixinRetargets.Adapter adapter = desc.equals(MixinRetargets.WRAP_METHOD) ? mod.adapters.get(key) : null;
        if (adapter != null && adapter.consumed() != null) {
            // The wrap of a moved method is written as a wrap of the call its result goes into (wrapConsumer).
            AnnotationVisitor wrap = super.visitAnnotation("Lcom/llamalad7/mixinextras/injector/wrapoperation/WrapOperation;", true);
            AnnotationVisitor method = wrap.visitArray("method");
            method.visit(null, adapter.consumed().method());
            method.visitEnd();
            AnnotationVisitor ats = wrap.visitArray("at");
            AnnotationVisitor at = ats.visitAnnotation(null, MixinRetargets.AT);
            at.visit("value", "INVOKE");
            at.visit("target", adapter.consumed().target());
            at.visitEnd();
            ats.visitEnd();
            wrap.visitEnd();
            return null;
        }
        return port.mixinMembers.mixinStrings(mod, targets, av, key);
    }

    @Override
    public AnnotationVisitor visitParameterAnnotation(int parameter, String desc, boolean visible) {
        AnnotationVisitor av = super.visitParameterAnnotation(parameter, desc, visible);
        if (av == null || !mod.localNames.containsKey(key) || !desc.equals(MixinRetargets.SUGAR + "Local;")) {
            return av;
        }
        return new AnnotationVisitor(Opcodes.ASM9, av) {
            @Override
            public AnnotationVisitor visitArray(String n) {
                AnnotationVisitor inner = super.visitArray(n);
                return "name".equals(n) ? port.mixinMembers.localNames(mod, inner, key) : inner;
            }
        };
    }

    @Override
    public void visitMaxs(int maxStack, int maxLocals) {
        super.visitMaxs(maxStack + 4 + extraStack, nextLocal < 0 ? maxLocals : Math.max(maxLocals, nextLocal));
    }

    @Override
    public void visitFieldInsn(int opcode, String owner, String name, String desc) {
        fresh = false;
        fieldsSeen++;
        if (desc.indexOf('L') >= 0) {
            port.types(mod, desc, where);
        }
        if (!mod.shadowTargets.isEmpty()) {
            String mappedOwner = mod.shadowTargets.get(owner + "." + name);
            if (mappedOwner != null) {
                owner = mappedOwner;
                touch();
            }
        }
        String[] own = mod.renamedDecl.isEmpty() ? null : mod.renamedDecl.get(owner + "." + name);
        if (own != null) {
            touch();
            super.visitFieldInsn(opcode, owner, own[0], desc);
            return;
        }
        JarPort.Decl decl = owner.startsWith("[") ? null : port.links.declaringOld(mod, owner, 'f', name, desc);
        if (decl == null || !decl.game()) {
            super.visitFieldInsn(opcode, owner, name, desc);
            return;
        }
        boolean read = opcode == Opcodes.GETFIELD || opcode == Opcodes.GETSTATIC;
        String[] t = port.links.target(mod, callers, owner, read ? 'r' : 'f', name, desc, decl);
        if (t == null) {
            touch();
            if (read && chainedCalls().chain(decl.owner() + "." + name, Type.getType(desc), opcode == Opcodes.GETSTATIC, "")) {
                mod.change("field read through a chain");
                return;
            }
            if (read) {
                String[] added = ruleAnswers().fix(List.of(owner, decl.owner()), name, null, opcode == Opcodes.GETSTATIC ? "()" + desc : "(L" + owner + ";)" + desc, opcode == Opcodes.GETFIELD);
                if (added != null) {
                    invokeAdded(added);
                    mod.change("field read replaced by a port rule");
                    return;
                }
            } else {
                // A write through what replaces it ("name=": $0 the receiver unless static, then the value).
                String[] added = ruleAnswers().fix(List.of(owner, decl.owner()), name + "=", null, opcode == Opcodes.PUTSTATIC ? "(" + desc + ")V" : "(L" + owner + ";" + desc + ")V", opcode == Opcodes.PUTFIELD);
                if (added != null) {
                    invokeAdded(added);
                    mod.change("field write replaced by a port rule");
                    return;
                }
            }
            if (read && retypedValues().retyped(opcode, owner, name, desc, decl)) {
                return;
            }
            if (read && (opcode == Opcodes.GETSTATIC ? removedFields().registered(decl.owner(), name, desc) : removedFields().getter(owner, decl.owner(), name, desc))) {
                return;
            }
            // The JVM finds a field by name and type: a reference of another type than the old release's field did not
            // link before the update either (code for another version behind a check, a type of a later release), so
            // the update broke nothing there and it stays as written.
            GameDiff.Cls old = Exposure.declaring(port.a, decl.owner(), 'f', name, null);
            if (old != null && old.fields.get(name).desc.equals(desc)) {
                mod.unlinked.add("field: " + Exposure.dotted(decl.owner()) + "." + name);
            }
            super.visitFieldInsn(opcode, owner, name, desc);
            return;
        }
        if (!t[1].equals(name) || !t[0].equals(port.cls(owner))) {
            mod.change("field renamed");
            touch();
        }
        String newOwner = port.inverse.getOrDefault(t[0], t[0]);
        String newDesc = port.oldDesc(t[2]);
        if (!newOwner.equals(owner) || !t[1].equals(name) || !newDesc.equals(desc)) {
            touch();
        }
        super.visitFieldInsn(opcode, newOwner, t[1], newDesc);
    }

    boolean gameDeclared(String owner, String name, String desc) {
        return port.links.gameDeclared(mod, owner, name, desc);
    }

    @Override
    public void visitMethodInsn(int opcode, String owner, String name, String desc, boolean itf) {
        String[] invoked = (opcode == Opcodes.INVOKEINTERFACE || opcode == Opcodes.INVOKESTATIC) && !mod.invokers.isEmpty()
            ? mod.invokers.get(owner + "." + name + desc) : null;
        if (invoked != null) {
            touch();
            if (!invoked[2].startsWith("(")) {
                if (opcode == Opcodes.INVOKEINTERFACE) {
                    visitTypeInsn(Opcodes.CHECKCAST, invoked[0]);
                }
                visitFieldInsn(opcode == Opcodes.INVOKESTATIC ? Opcodes.GETSTATIC : Opcodes.GETFIELD, invoked[0], invoked[1], invoked[2]);
            } else if (opcode == Opcodes.INVOKESTATIC) {
                visitMethodInsn(opcode, invoked[0], invoked[1], invoked[2], false);
            } else {
                invoke(invoked);
            }
            return;
        }
        fresh = false;
        callsSeen++;
        String hookCall = opcode == Opcodes.INVOKESPECIAL && !mod.superHook.isEmpty() && mod.superHook.containsKey(mod.self + "." + name + desc) && gameDeclared(owner, name, desc)
            ? mod.superHook.get(mod.self + "." + name + desc) : null;
        if (hookCall != null) {
            touch();
            // A moved override's super call to the method the update made final: to the hook it calls instead.
            if (hookCall.startsWith("given:")) {
                // A hook taking more than the old method (FinalOverrides.routedHook): only a body moved under the hook
                // has those values; anywhere else the call stays, reported, as the final method would call back here.
                if (moved == null || !movedBodies().given(opcode, owner, desc, List.<String[]>of(hookCall.substring(6).split(" ", -1)))) {
                    mod.unlinked.add("call: " + Exposure.dotted(port.links.declaringOld(mod, owner, 'm', name, desc).owner()) + "." + name + desc);
                    super.visitMethodInsn(opcode, owner, name, desc, itf);
                }
                return;
            }
            if (hookCall.startsWith("copy:")) {
                super.visitMethodInsn(Opcodes.INVOKESPECIAL, mod.self, hookCall.substring(5), desc, false);
            } else if (hookCall.startsWith("own:")) {
                super.visitMethodInsn(mod.selfInterface ? Opcodes.INVOKEINTERFACE : Opcodes.INVOKEVIRTUAL, mod.self, hookCall.substring(4), desc, mod.selfInterface);
            } else {
                super.visitMethodInsn(Opcodes.INVOKESPECIAL, owner, hookCall, desc, itf);
            }
            return;
        }
        String[] onNew = retypedValues != null && !retypedValues.onNewType.isEmpty() ? retypedValues.onNewType.remove(callsSeen) : null;
        if (onNew != null) {
            touch();
            int op = Integer.parseInt(onNew[0]);
            GameDiff.Cls holder = port.b.classes.get(port.cls(onNew[1]));
            super.visitMethodInsn(op, onNew[1], onNew[2], onNew[3], op == Opcodes.INVOKEINTERFACE || holder != null && (holder.flags & Opcodes.ACC_INTERFACE) != 0);
            mod.change("call on a field's value made on its new type");
            return;
        }
        String[] closing = opcode == Opcodes.INVOKESPECIAL && name.equals("<init>") && news != null && !news.isEmpty() && news.peek()[0].equals(owner) ? news.peek() : null;
        String[] replaced = mod.supers.isEmpty() ? null : mod.supers.get(mod.self);
        if (closing == null && replaced != null && opcode == Opcodes.INVOKESPECIAL && name.equals("<init>") && owner.equals(replaced[0])) {
            touch();
            superCalls().superCall(replaced, desc, itf);
            return;
        }
        call(opcode, owner, name, desc, itf);
        if (closing != null && news != null && news.remove(closing) && "null".equals(closing[2])) {
            touch();
            // Nothing replaced it: the class cannot be made in the new release.
            mod.unlinked.add("new of a class the new release cannot make: " + Exposure.dotted(owner) + " (in " + where + ")");
        }
    }

    /**
     * A mixin's super(...) (desc, old names) written as one to class now (new names; owner in the old ones, as the
     * renamer runs after): the constructor moved names when now has it, else its one with the fewest parameters,
     * each passed its type's zero. False when now has no constructor a subclass may call.
     */
    boolean zeroSuper(String owner, String now, String desc, String[] moved) {
        GameDiff.Cls holder = port.b.classes.get(now);
        if (holder == null && !now.equals("java/lang/Object")) {
            return false;
        }
        String chosen = holder == null ? "()V" : moved != null && moved[0].equals(now) && holder.methods.containsKey("<init>" + moved[2]) ? moved[2] : null;
        if (chosen == null) {
            for (GameDiff.Meth m : holder.methods.values()) {
                if (m.name.equals("<init>") && (m.flags & Opcodes.ACC_PRIVATE) == 0
                    && (chosen == null || Type.getArgumentTypes(m.desc).length < Type.getArgumentTypes(chosen).length)) {
                    chosen = m.desc;
                }
            }
        }
        if (chosen == null) {
            return false;
        }
        drop(desc, new int[0]);
        for (Type t : Type.getArgumentTypes(chosen)) {
            Conversions.pushDefault(mv, t);
        }
        extraStack = Math.max(extraStack, 2 * Type.getArgumentTypes(chosen).length);
        super.visitMethodInsn(Opcodes.INVOKESPECIAL, owner, "<init>", port.oldDesc(chosen), false);
        return true;
    }

    /**
     * Whether the mod's moved method body works out each argument this moved body passes it from a new parameter the
     * way this body does (the same steps): one helper moved for a HUD handler's partial tick, read as (false), is not
     * what a world handler's (true) wants.
     */
    boolean sameReadings(Overrides.Bridge body, String desc) {
        Integer[] src = moved.track.sources(Type.getArgumentTypes(desc));
        for (int k = 0; src != null && k < src.length; k++) {
            String[] mine = src[k] == null ? null : moved.br.via()[src[k]];
            if (mine != null && (body.via() == null || k >= body.via().length || !Arrays.equals(mine, body.via()[k]))) {
                return false;
            }
        }
        return true;
    }

    void call(int opcode, String owner, String name, String desc, boolean itf) {
        if (!mod.renamedDecl.isEmpty()) {
            String[] own = mod.renamedDecl.get(owner + "." + name + desc);
            // An override moved under a final game method is still reached through it; only super calls go straight there.
            if (own != null && (opcode == Opcodes.INVOKESPECIAL || !mod.superHook.containsKey(owner + "." + name + desc))) {
                touch();
                super.visitMethodInsn(opcode, owner, own[0], port.oldDesc(own[1]), itf);
                return;
            }
        }
        String[] through = opcode == Opcodes.INVOKESPECIAL && !mod.supers.isEmpty() ? mod.supers.get(mod.self) : null;
        if (through != null && owner.equals(through[0]) && !name.startsWith("<") && through[1].startsWith(StandinClasses.STANDIN)) {
            // super.m() in a class extended through its stand-in: the stand-in is the superclass now, and writes the old
            // member the kept game class no longer has (1.21.1's EntityRenderer.shouldShowName(Entity)).
            GameDiff.Cls standin = port.b.classes.get(through[1]);
            GameDiff.Meth m = standin == null ? null : standin.methods.get(name + port.desc(desc));
            if (m != null && (m.flags & (Opcodes.ACC_STATIC | Opcodes.ACC_ABSTRACT)) == 0) {
                touch();
                super.visitMethodInsn(Opcodes.INVOKESPECIAL, port.inverse.getOrDefault(through[1], through[1]), name, desc, false);
                mod.change("super call to an old method its stand-in superclass writes");
                return;
            }
        }
        JarPort.Decl decl = owner.startsWith("[") ? null : port.links.declaringOld(mod, owner, 'm', name, desc);
        if (opcode != Opcodes.INVOKESTATIC && decl != null && decl.game() && mod.classes.containsKey(owner) && superCalls().inheritedGone(opcode, owner, name, desc, decl)) {
            touch();
            super.visitMethodInsn(opcode, owner, name, desc, itf);
            return;
        }
        if (decl == null || !decl.game()) {
            if (decl != null && !mod.bridges.isEmpty()) {
                List<Overrides.Bridge> bl = mod.bridges.get(decl.owner());
                if (bl != null) {
                    Overrides.Bridge body = null;
                    for (Overrides.Bridge br : bl) {
                        if (br.via() != null && br.target().equals(name) && br.targetDesc().equals(desc)) {
                            body = br;
                            break;
                        }
                    }
                    if (body != null) {
                        touch();
                        // The mod's own method moved to the game's new parameter types: a call made where they are at hand follows it.
                        // Only where it works out each old argument as this body does: two handlers may read one tracker two ways.
                        if (moved == null || !sameReadings(body, desc) || !movedBodies().given(opcode, owner, desc, List.<String[]>of(new String[] { decl.owner(), body.name(), body.desc(), "mod" }))) {
                            if (DEBUG) {
                                System.err.println("kept " + name + desc + " for a call in " + where + " moved=" + (moved != null) + " src=" + (moved == null ? "" : Arrays.toString(moved.track.sources(Type.getArgumentTypes(desc)))));
                            }
                            mod.kept.add(name + desc); // the old methods of that name stay for this call (see port)
                            super.visitMethodInsn(opcode, owner, name, desc, itf);
                        }
                        return;
                    }
                }
            }
            if (moved != null && decl != null) {
                touch();
                movedBodies().twin(decl.owner(), name, desc);
            }
            if (decl != null && !mod.renamedDecl.isEmpty()) {
                String[] inherited = mod.renamedDecl.get(decl.owner() + "." + name + desc);
                if (inherited != null && (opcode == Opcodes.INVOKESPECIAL || !mod.superHook.containsKey(decl.owner() + "." + name + desc))) {
                    touch();
                    super.visitMethodInsn(opcode, owner, inherited[0], port.oldDesc(inherited[1]), itf);
                    return;
                }
            }
            super.visitMethodInsn(opcode, owner, name, desc, itf);
            return;
        }
        String[] t = port.links.target(mod, callers, owner, 'm', name, desc, decl);
        String declNow = port.cls(decl.owner()), named = port.cls(owner);
        if (t != null && (opcode == Opcodes.INVOKEVIRTUAL || opcode == Opcodes.INVOKEINTERFACE) && !t[0].equals(named) && !isA(named, t[0])
            && !t[0].equals(declNow) && !isA(declNow, t[0])) {
            // A method the game moved to a class that neither the call's class nor the one declaring it is (26.2's
            // Gui.getChat() is Hud.getChat()) is not called on the old receiver, which the verifier refuses: a rule
            // says how to reach the new one (gui.hud.getChat()). Either class will do: a call on 1.18's TextComponent
            // (gone in 1.19) names MutableComponent's withStyle, which its ported value is.
            t = null;
        }
        boolean superCall = opcode == Opcodes.INVOKESPECIAL;
        if (t != null && !port.standIn.answers.isEmpty()) {
            if (!superCall && hasStandInAnswer(owner, decl.owner())) {
                // A stand-in written for the old member answers it even where the route links it to a new one: it was
                // written from both releases where the new member does not mean the old (1.21's addVertex ends the vertex
                // before it, 1.20.6's vertex does not).
                List<String> line = oldLine(owner, decl.owner());
                String opDesc = opcode == Opcodes.INVOKESTATIC ? desc : "(L" + owner + ";" + desc.substring(1);
                String[] added = ruleAnswers().fix(port.standIn.answers, line, name, desc, opDesc, opcode != Opcodes.INVOKESTATIC);
                if (added != null) {
                    touch();
                    invokeAdded(added);
                    mod.change("call answered by a stand-in");
                    return;
                }
            } else if (superCall && name.equals("<init>") && hasStandInAnswer(owner, decl.owner())
                && ruleAnswers().made(port.standIn.answers, owner, decl.owner(), desc)) {
                touch();
                // new X(...) a stand-in's init answers though the constructor links (1.21.1's new Item.Properties(), which
                // 1.21.2's items need given their registry key); a super(...) call has no new to answer.
                mod.change("constructor answered by a stand-in");
                return;
            }
        }
        if (t == null) {
            touch();
            String key = decl.owner() + "." + name + desc;
            if (moved != null) {
                List<String[]> now = new ArrayList<>();
                String[] m = port.route.method(decl.owner(), name, desc);
                String retyped = name.equals("<init>") ? port.constructors.retypedConstructor(decl.owner(), desc) : null;
                if (retyped != null) {
                    m = new String[] { port.cls(decl.owner()), name, retyped }; // a moved constructor's super(...)
                }
                now.add(new String[] { m[0], m[1], m[2], opcode == Opcodes.INVOKESTATIC ? "static" : "" });
                for (JarPort.Call c : port.rewrites.getOrDefault(key, List.of())) {
                    now.add(new String[] { c.owner(), c.name(), c.desc(), c.isStatic() ? "static" : "" });
                }
                if (movedBodies().given(opcode, owner, desc, now) || movedBodies().onOrigin(opcode, owner, decl.owner(), name, desc)) {
                    return;
                }
                if (moved.defaulted(Type.getArgumentTypes(desc))) {
                    // The body has no value to pass here: it is not moved after all (see port), and stays as it was.
                    mod.unmoved.add(Sites.this.key);
                    super.visitMethodInsn(opcode, owner, name, desc, itf);
                    return;
                }
            }
            if (!superCall && movedCalls().rewritten(key, owner, desc, opcode)) {
                return;
            }
            if (defaultedArguments().defaulted(key, owner, desc, opcode)) {
                return;
            }
            if (opcode == Opcodes.INVOKEVIRTUAL || opcode == Opcodes.INVOKEINTERFACE) {
                if (chainedCalls().chain(key, Type.getReturnType(desc), false, desc)) {
                    mod.change("call through a chain");
                    return;
                }
            }
            String[] moved = port.route.method(decl.owner(), name, desc);
            int[] keep = port.links.linksNew(mod, callers, moved[0], 'm', moved[1], moved[2]) ? MixinRetargets.kept(port.desc(desc), moved[2]) : null;
            if (keep != null) {
                drop(desc, keep);
                mod.change("call arguments dropped");
                super.visitMethodInsn(opcode, port.inverse.getOrDefault(moved[0], moved[0]), moved[1], port.oldDesc(moved[2]), itf);
                return;
            }
            if (port.removals.containsKey(key) && Type.getReturnType(desc) == Type.VOID_TYPE) {
                drop(desc, new int[0]);
                if (opcode != Opcodes.INVOKESTATIC) {
                    super.visitInsn(Opcodes.POP);
                } else if (Type.getArgumentTypes(desc).length == 0) {
                    // Nothing else is written in its place: a frame after it would fall on the frame before it.
                    super.visitInsn(Opcodes.NOP);
                }
                mod.change("call removed");
                return;
            }
            if (opcode == Opcodes.INVOKESPECIAL && name.equals("<init>") && superCalls().mixinSuper(owner, desc)) {
                mod.change("mixin's super call to its superclass's new constructor");
                return;
            }
            if (opcode == Opcodes.INVOKESPECIAL && name.equals("<init>") && constructed(owner, decl.owner(), desc)) {
                mod.change("constructor arguments from a port rule");
                return;
            }
            if (opcode == Opcodes.INVOKESPECIAL && name.equals("<init>") && ruleAnswers().made(owner, decl.owner(), desc)) {
                mod.change("constructor replaced by a factory");
                return;
            }
            String dropped = name.equals("<init>") && opcode == Opcodes.INVOKESPECIAL ? port.constructors.droppedConstructor(decl.owner(), desc) : null;
            if (dropped != null) {
                drop(desc, MixinRetargets.kept(port.desc(desc), dropped));
                mod.change("constructor arguments of classes " + port.to + " lacks left out");
                super.visitMethodInsn(opcode, owner, name, port.oldDesc(dropped), itf);
                return;
            }
            if (opcode != Opcodes.INVOKESPECIAL) {
                String opDesc = opcode == Opcodes.INVOKESTATIC ? desc : "(L" + owner + ";" + desc.substring(1);
                String[] added = ruleAnswers().fix(List.of(owner, decl.owner()), name, desc, opDesc, opcode != Opcodes.INVOKESTATIC);
                if (added != null) {
                    invokeAdded(added);
                    mod.change("call replaced by a port rule");
                    return;
                }
            }
            if (opcode == Opcodes.INVOKESPECIAL && !name.equals("<init>") && Sites.this.moved == null) {
                // Not in a body moved to a game method's new parameters: a stand-in that draws through the new method
                // (Renderable.render(pose) calls render(graphics)) would call that body back.
                String[] added = ruleAnswers().fix(port.superFixes, List.of(owner, decl.owner()), name, desc, "(L" + owner + ";" + desc.substring(1), true);
                if (added != null) {
                    invokeAdded(added);
                    mod.change("super call answered by a stand-in");
                    return;
                }
            }
            String unlinked = "call: " + Exposure.dotted(decl.owner()) + "." + name + desc + (WHERE ? " @ " + where + (Sites.this.moved != null ? " (moved)" : "") : "");
            if (convertedCalls().converted(opcode, owner, decl.owner(), name, desc)) {
                return;
            }
            if (retypedValues().resultConverted(opcode, owner, decl.owner(), name, desc)) {
                return;
            }
            if (movedCalls().relocated(decl.owner(), name, desc)) {
                mod.change("call to where the game or loader moved the method");
                return;
            }
            if (!voidedCalls().voided(opcode, owner, decl.owner(), key, name, desc, unlinked)) {
                mod.unlinked.add(unlinked);
            }
            super.visitMethodInsn(opcode, owner, name, desc, itf);
            return;
        }
        String mappedDesc = port.desc(desc);
        if (!t[1].equals(name) || !t[2].equals(mappedDesc) || !t[0].equals(named)) {
            mod.change("call renamed");
            touch();
        }
        int origOpcode = opcode;
        boolean nowInterface = itf;
        GameDiff.Cls holder = port.b.classes.get(t[0]);
        // The class may have become an interface under the same name (1.21.2's InteractionResult was an enum).
        if (holder != null) {
            nowInterface = (holder.flags & Opcodes.ACC_INTERFACE) != 0;
            if (opcode == Opcodes.INVOKEVIRTUAL && nowInterface) {
                opcode = Opcodes.INVOKEINTERFACE;
            } else if (opcode == Opcodes.INVOKEINTERFACE && !nowInterface) {
                opcode = Opcodes.INVOKEVIRTUAL;
            }
        }
        String newOwner = port.inverse.getOrDefault(t[0], t[0]);
        String newDesc = port.oldDesc(t[2]);
        if (opcode != origOpcode || nowInterface != itf || !newOwner.equals(owner) || !t[1].equals(name) || !newDesc.equals(desc)) {
            touch();
        }
        super.visitMethodInsn(opcode, newOwner, t[1], newDesc, nowInterface);
    }

    boolean hasStandInAnswer(String owner, String declarer) {
        var answers = port.standIn.answers;
        if (answers.containsKey(owner) || answers.containsKey(declarer)) {
            return true;
        }
        for (GameDiff.Cls c = port.a.classes.get(owner); c != null && c.sup != null && !c.name.equals(declarer); c = port.a.classes.get(c.sup)) {
            if (answers.containsKey(c.sup)) {
                return true;
            }
        }
        return false;
    }

    boolean isA(String c, String target) {
        return port.links.isA(mod, c, target);
    }

    /**
     * The classes (old names) a call names its member through: the class it names, the old release's superclasses of it
     * up to the one declaring the member, and that one. A stand-in written for one of them answers the call: NeoForge
     * 21.1's RenderPlayerEvent.Pre named getEntity() it inherited through RenderPlayerEvent from PlayerEvent, which 21.2's
     * RenderPlayerEvent no longer extends.
     */
    List<String> oldLine(String owner, String declarer) {
        List<String> line = new ArrayList<>();
        line.add(owner);
        for (GameDiff.Cls c = port.a.classes.get(owner); c != null && c.sup != null && !c.name.equals(declarer); c = port.a.classes.get(c.sup)) {
            line.add(c.sup);
        }
        line.add(declarer);
        return line;
    }

    /**
     * new X(old arguments), or super(...), where X's constructor changed: a rule's "new X(...)" gives the new
     * arguments from the old ones, which are set aside in fresh locals while the object being made stays on the
     * stack, and X's new constructor is called on it. The object cannot be passed to a method before its constructor
     * runs, so this is written in place rather than in an added method.
     */
    boolean constructed(String owner, String declOwner, String desc) {
        String now = port.cls(owner);
        if (!port.b.classes.containsKey(now)) {
            return false;
        }
        Type[] old = Type.getArgumentTypes(desc);
        Type[] params = new Type[old.length];
        for (int i = 0; i < old.length; i++) {
            params[i] = Type.getType(port.desc(old[i].getDescriptor()));
            if (!port.links.present(mod, params[i])) {
                return false;
            }
        }
        for (String o : new LinkedHashSet<>(List.of(owner, declOwner))) {
            for (JarPort.Fix f : port.fixes.getOrDefault(o, List.of())) {
                Matcher n = f.name().matcher("<init>");
                if (!n.matches() || f.args() != null && !desc.startsWith(f.args()) || !ruleAnswers().holds(f)) {
                    continue;
                }
                try {
                    FixExpr.Node node = port.ruleCode.parsed(FixExpr.fill(f.expr(), n));
                    if (!(node instanceof FixExpr.New made) || !made.type().replace('.', '/').equals(now) || RuleCode.dropsUnnamed(f, node, old.length)) {
                        continue;
                    }
                    Lowering low = new Lowering(port, mod, callers, params, false, nextLocal());
                    Linking.Member m = low.choose(low.methods(now, "<init>"), made.args(), now + ".<init>");
                    RuleCode.Code code = new RuleCode.Code();
                    low.arguments(m, made.args(), code);
                    for (int i = old.length - 1; i >= 0; i--) {
                        super.visitVarInsn(old[i].getOpcode(Opcodes.ISTORE), low.slots[i]);
                    }
                    nextLocal = low.locals;
                    extraStack = Math.max(extraStack, code.max);
                    code.steps.forEach(step -> step.accept(mv));
                    super.visitMethodInsn(Opcodes.INVOKESPECIAL, port.inverse.getOrDefault(now, now), "<init>", port.oldDesc(m.desc()), false);
                    return true;
                } catch (RuleCode.Refused | IllegalArgumentException notHere) {
                    // Another rule may still give one that links.
                }
            }
        }
        return false;
    }

    void invokeAdded(String[] added) {
        super.visitMethodInsn(Opcodes.INVOKESTATIC, mod.self, added[0], added[1], mod.selfInterface);
    }

    /** A call in the new release's names, written in the old ones (the class renamer runs after), as an interface call where it is one. */
    void invoke(boolean isStatic, JarPort.Call c) {
        GameDiff.Cls holder = port.b.classes.get(c.owner());
        boolean itf = holder != null && (holder.flags & Opcodes.ACC_INTERFACE) != 0;
        int op = isStatic ? Opcodes.INVOKESTATIC : itf ? Opcodes.INVOKEINTERFACE : Opcodes.INVOKEVIRTUAL;
        super.visitMethodInsn(op, port.inverse.getOrDefault(c.owner(), c.owner()), c.name(), port.oldDesc(c.desc()), itf);
    }

    /** Stores the arguments from index from on, which are on top of the stack, in fresh locals; returns each one's slot. */
    int[] spill(Type[] args, int from) {
        int[] slots = new int[args.length];
        int nl = nextLocal();
        for (int i = args.length - 1; i >= from; i--) {
            slots[i] = nl;
            nl += args[i].getSize();
            super.visitVarInsn(args[i].getOpcode(Opcodes.ISTORE), slots[i]);
        }
        nextLocal = nl;
        return slots;
    }

    Shift moved; // set when this body moved to a game method's new parameter types

    /** -Djarport.where=true: each unlinked call says which method makes it. */
    static final boolean WHERE = Boolean.getBoolean("jarport.where");

    static final boolean DEBUG = Boolean.getBoolean("jarport.debug");

    /** Takes the arguments not in keep off the stack: all are stored in fresh locals and the kept ones loaded back. */
    void drop(String desc, int[] keep) {
        Type[] args = Type.getArgumentTypes(desc);
        int[] slots = spill(args, 0);
        for (int k : keep) {
            super.visitVarInsn(args[k].getOpcode(Opcodes.ILOAD), slots[k]);
        }
    }

    @Override
    public void visitInvokeDynamicInsn(String name, String desc, Handle bsm, Object... args) {
        if (desc.indexOf('L') >= 0) {
            port.types(mod, desc, where);
        }
        if ((!mod.references.isEmpty() || !mod.bridges.isEmpty()) && lambdaSites().callback(name, desc, bsm, args)) {
            touch();
            return;
        }
        if (moved != null && lambdaSites().capturing(name, desc, bsm, args)) {
            touch();
            return;
        }
        if (!mod.bridges.isEmpty()) {
            for (Object o : args) {
                if (o instanceof Handle h) {
                    List<Overrides.Bridge> bl = mod.bridges.get(h.getOwner());
                    if (bl != null) {
                        for (Overrides.Bridge br : bl) {
                            if (br.via() != null && br.target().equals(h.getName()) && br.targetDesc().equals(h.getDesc())) {
                                mod.kept.add(h.getName() + h.getDesc()); // a lambda body that moved stays too for this lambda, made where it cannot follow
                                touch();
                                break;
                            }
                        }
                    }
                }
            }
        }
        Object[] mapped = lambdaSites().splitOut(name, desc, bsm, args);
        if (mapped != args) {
            touch();
        }
        for (int i = 0; i < args.length; i++) {
            Object o = args[i];
            if (o instanceof Handle h) {
                Handle nh = lambdaSites().handle(h);
                if (nh != h) {
                    if (mapped == args) {
                        mapped = args.clone();
                    }
                    mapped[i] = nh;
                    touch();
                }
            } else if (o instanceof Type t) {
                String td = t.getDescriptor();
                if (td.indexOf('L') >= 0) {
                    port.types(mod, td, where);
                }
            }
        }
        super.visitInvokeDynamicInsn(name, desc, bsm, mapped);
    }

    @Override
    public void visitLdcInsn(Object value) {
        fresh = false;
        if (value instanceof Type t) {
            String td = t.getDescriptor();
            if (td.indexOf('L') >= 0) {
                port.types(mod, td, where);
            }
            super.visitLdcInsn(value);
            return;
        }
        if (value instanceof Handle h) {
            Handle nh = lambdaSites().handle(h);
            if (nh != h) {
                touch();
            }
            super.visitLdcInsn(nh);
            return;
        }
        super.visitLdcInsn(value);
    }

    /**
     * A call of an @Invoker whose method a stand-in answers (MixinMembers.accessor), written as the call of that method
     * the old release had, {target, name, desc}: the receiver, under the arguments, is cast to the target.
     */
    private void invoke(String[] method) {
        Type[] args = Type.getArgumentTypes(method[2]);
        int[] slots = new int[args.length];
        nextLocal();
        for (int i = args.length - 1; i >= 0; i--) {
            slots[i] = nextLocal;
            nextLocal += args[i].getSize();
            super.visitVarInsn(args[i].getOpcode(Opcodes.ISTORE), slots[i]);
        }
        visitTypeInsn(Opcodes.CHECKCAST, method[0]);
        for (int i = 0; i < args.length; i++) {
            super.visitVarInsn(args[i].getOpcode(Opcodes.ILOAD), slots[i]);
        }
        visitMethodInsn(Opcodes.INVOKEVIRTUAL, method[0], method[1], method[2], false);
    }

    @Override
    public void visitTypeInsn(int opcode, String type) {
        if (opcode == Opcodes.INSTANCEOF && !type.startsWith("[") && port.fixes.containsKey(type) && !mod.classes.containsKey(type)) {
            String[] added = ruleAnswers().fix(List.of(type), "instanceof", null, "(Ljava/lang/Object;)Z", false);
            if (added != null) {
                touch();
                invokeAdded(added);
                mod.change("instanceof answered by a stand-in");
                lastLabel = null;
                fresh = false;
                return;
            }
        }
        port.types(mod, type.startsWith("[") ? type : "L" + type + ";", where);
        boolean unmakeable = opcode == Opcodes.NEW && becameUnmakeable(type);
        if (unmakeable) {
            touch();
            // A class the new release made an interface or abstract (1.21.5's ClickEvent) is never made here: a
            // replacement gives the value (made()), so a null holds the object's place until then, and the frames
            // that named the object not yet constructed name the null.
            super.visitInsn(Opcodes.ACONST_NULL);
            if (lastLabel != null) {
                if (nulled == null) {
                    nulled = new HashSet<>();
                }
                nulled.add(lastLabel);
            }
        } else {
            super.visitTypeInsn(opcode, type);
        }
        lastLabel = null;
        if (opcode == Opcodes.NEW) {
            if (news == null) {
                news = new ArrayDeque<>(4);
            }
            news.push(new String[] { type, null, unmakeable ? "null" : null });
            fresh = true;
        } else {
            fresh = false;
        }
    }

    /** A game class the old release could make and the new one cannot: an interface or abstract now. Not the mod's own copy. */
    boolean becameUnmakeable(String type) {
        if (port.routesDropped == 0) {
            return port.unmakeableInA().contains(type) && !mod.classes.containsKey(type);
        }
        if (mod.classes.containsKey(type)) {
            return false;
        }
        GameDiff.Cls was = port.a.classes.get(type), now = port.b.classes.get(port.cls(type));
        int never = Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT;
        return was != null && now != null && (was.flags & never) == 0 && (now.flags & never) != 0;
    }

    Label lastLabel; // the label just before the next instruction, where a new's frames find it
    private Set<Label> nulled; // the labels of news written as null

    @Override
    public void visitLabel(Label label) {
        super.visitLabel(label);
        lastLabel = label;
    }

    @Override
    public void visitFrame(int type, int numLocal, Object[] local, int numStack, Object[] stack) {
        if (nulled == null) {
            super.visitFrame(type, numLocal, local, numStack, stack);
            return;
        }
        super.visitFrame(type, numLocal, nulls(local, numLocal), numStack, nulls(stack, numStack));
    }

    Object[] nulls(Object[] items, int n) {
        if (items == null || nulled == null || nulled.isEmpty()) {
            return items;
        }
        Object[] out = items.clone();
        for (int i = 0; i < n && i < out.length; i++) {
            if (out[i] instanceof Label l && nulled.contains(l)) {
                out[i] = Opcodes.NULL;
            }
        }
        return out;
    }

    // Objects made with new and not yet constructed, innermost first: {class, "dup" when new was followed by dup,
    // "null" when written as a null}.
    private Deque<String[]> news;
    boolean fresh; // the last instruction was a new

    @Override
    public void visitInsn(int opcode) {
        if (opcode == Opcodes.DUP && fresh && news != null && !news.isEmpty()) {
            news.peek()[1] = "dup";
        }
        fresh = false;
        super.visitInsn(opcode);
    }

    @Override
    public void visitVarInsn(int opcode, int var) {
        fresh = false;
        super.visitVarInsn(opcode, var);
    }

    @Override
    public void visitIntInsn(int opcode, int operand) {
        fresh = false;
        super.visitIntInsn(opcode, operand);
    }

    @Override
    public void visitJumpInsn(int opcode, Label label) {
        fresh = false;
        super.visitJumpInsn(opcode, label);
    }

    @Override
    public void visitMultiANewArrayInsn(String desc, int dims) {
        port.types(mod, desc, where);
        super.visitMultiANewArrayInsn(desc, dims);
    }

    @Override
    public void visitTryCatchBlock(Label start, Label end, Label handler, String type) {
        if (type != null) {
            port.types(mod, "L" + type + ";", where);
        }
        super.visitTryCatchBlock(start, end, handler, type);
    }

    /** MethodVisitor's own visitFieldInsn, for the code of this class that lives in its parts. */
    void emitLdcInsn(Object value) {
        super.visitLdcInsn(value);
    }

    void emitFieldInsn(int arg0, String arg1, String arg2, String arg3) {
        super.visitFieldInsn(arg0, arg1, arg2, arg3);
    }

    /** MethodVisitor's own visitMethodInsn, for the code of this class that lives in its parts. */
    void emitMethodInsn(int arg0, String arg1, String arg2, String arg3, boolean arg4) {
        super.visitMethodInsn(arg0, arg1, arg2, arg3, arg4);
    }

    /** MethodVisitor's own visitTypeInsn, for the code of this class that lives in its parts. */
    void emitTypeInsn(int arg0, String arg1) {
        super.visitTypeInsn(arg0, arg1);
    }

    /** MethodVisitor's own visitInsn, for the code of this class that lives in its parts. */
    void emitInsn(int arg0) {
        super.visitInsn(arg0);
    }

    /** MethodVisitor's own visitVarInsn, for the code of this class that lives in its parts. */
    void emitVarInsn(int arg0, int arg1) {
        super.visitVarInsn(arg0, arg1);
    }

    /** MethodVisitor's own visitInvokeDynamicInsn, for the code of this class that lives in its parts. */
    void emitInvokeDynamicInsn(String arg0, String arg1, Handle arg2, Object... arg3) {
        super.visitInvokeDynamicInsn(arg0, arg1, arg2, arg3);
    }
}
