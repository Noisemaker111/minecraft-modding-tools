import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;
import org.objectweb.asm.*;

/** A mixin's injection points (@At) in a target the update changed: kept, moved, or reported gone. */
final class MixinPoints {

    final JarPort port;

    MixinPoints(JarPort port) {
        this.port = port;
    }

    /**
     * Each mixin class's config's injectors.defaultRequire (0 when the config gives none, as Mixin takes it), read from
     * every mixin config in the jar: a JSON file naming a package and its mixin classes.
     */
    static final byte[] PACKAGE_KEY = "package".getBytes(StandardCharsets.ISO_8859_1), ESCAPE = "\\u".getBytes(StandardCharsets.ISO_8859_1);

    static void requires(JarPort.Mod mod, Map<String, byte[]> entries) {
        for (var e : entries.entrySet()) {
            // Only a file that can hold the key "package" is parsed: parsing every data file was a tenth of the port's time.
            if (!e.getKey().endsWith(".json") || e.getKey().contains("/lang/")
                || JarEntries.indexOf(e.getValue(), PACKAGE_KEY) < 0 && JarEntries.indexOf(e.getValue(), ESCAPE) < 0) {
                continue;
            }
            Map<String, Object> config;
            try {
                config = Json.object(Json.parse(new String(e.getValue(), StandardCharsets.UTF_8)));
            } catch (RuntimeException notJson) {
                continue;
            }
            Object pkg = config.get("package");
            if (!(pkg instanceof String p)) {
                continue;
            }
            Object injectors = config.get("injectors");
            int require = injectors instanceof Map<?, ?> m && m.get("defaultRequire") instanceof Number n ? n.intValue() : 0;
            for (String list : List.of("mixins", "client", "server")) {
                for (Object c : config.get(list) instanceof List<?> l ? l : List.of()) {
                    if (c instanceof String name) {
                        mod.requires.put((p + "." + name).replace('.', '/'), require);
                    }
                }
            }
        }
    }

    /**
     * An injector into a method that still links, whose @At names a call or field that method made in the old release and
     * no longer makes in the new one (or not as often as its ordinal needs), finds no place there: Mixin scans 0 targets
     * and, with the require most mods set, stops the game (1.21.2's LoadingOverlay.render stopped calling
     * RenderSystem.blendFunc). Reported for every injector, not only the ones retarget moves.
     */
    static final String MODIFY_VARIABLE = "Lorg/spongepowered/asm/mixin/injection/ModifyVariable;";

    /** How many loads (or stores) of a local of type t a method's own code makes (lambdas apart); -1 when it cannot be read. */
    int locals(GameCode code, GameDiff.Meth m, boolean store, Type t) {
        int[] counts = code == null ? null : code.locals(m.owner.name, m.name, m.desc);
        if (counts == null) {
            return -1;
        }
        int op = t.getOpcode(store ? Opcodes.ISTORE : Opcodes.ILOAD);
        return counts[op] + params(m, t);
    }

    /**
     * The parameters (and receiver) of m that are locals a @ModifyVariable of type t could pick, by the instruction that
     * loads them: Mixin's ordinal counts them with the body's own locals (Yeetus Experimentus' "STORE, ordinal 3" boolean
     * of loadLevel was its fourth boolean after three boolean parameters), so leaving them out let a target that lost
     * them pass.
     */
    static int params(GameDiff.Meth m, Type t) {
        int op = t.getOpcode(Opcodes.ILOAD);
        int n = !m.isStatic() && op == Opcodes.ALOAD ? 1 : 0;
        for (Type p : Type.getArgumentTypes(m.desc)) {
            if (p.getOpcode(Opcodes.ILOAD) == op) {
                n++;
            }
        }
        return n;
    }

    void pointsGone(JarPort.Mod mod, String mixin, String key, List<String> targets, MixinRetargets.Injector inj, String handlerDesc) {
        if (mod.movedMixins.containsKey(mixin)) {
            return;
        }
        for (String text : inj.methods()) {
            if (mod.retargets.containsKey(key + " " + text)) {
                continue;
            }
            List<List<GameDiff.Meth>> into = selected(targets, text);
            if (into == null) {
                into = fromClass(targets, text);
            }
            if (into == null) {
                continue;
            }
            List<GameDiff.Meth> before = into.get(0), now = into.get(1);
            for (String[] point : inj.ats()) {
                String gone = null;
                int needed = point[2] == null ? 1 : Integer.parseInt(point[2]) + 1;
                // A @ModifyVariable's ordinal is its own (the nth local of its type); older handlers gave it on the @At.
                String nth = inj.kind().equals(MODIFY_VARIABLE) && inj.ordinal()[0] >= 0 ? Integer.toString(inj.ordinal()[0]) : point[2];
                if (point[0] != null && Set.of("LOAD", "STORE").contains(point[0]) && inj.kind().equals(MODIFY_VARIABLE) && nth != null) {
                    // @ModifyVariable at a load or store of its nth local of its type: the new method must still have
                    // that many of them at all (an upper bound, so a place it reports gone is gone).
                    int wanted = Integer.parseInt(nth) + 1;
                    Type local = Type.getReturnType(handlerDesc);
                    boolean store = point[0].equals("STORE");
                    int had = most(before, m -> locals(port.code(port.a), m, store, local)), has = most(now, m -> locals(port.code(port.b), m, store, local));
                    if (had >= wanted && has >= 0 && has < wanted) {
                        gone = point[0] + " #" + nth + " of a " + local.getClassName() + " local";
                    }
                } else if (point[0] != null && point[1] != null && Set.of("INVOKE", "INVOKE_ASSIGN", "FIELD").contains(point[0])) {
                    if (mod.retargets.containsKey(key + " " + point[1])) {
                        continue;
                    }
                    MixinMembers.Found at = port.mixinMembers.find(targets, "target", point[1]);
                    Matcher m = MixinMembers.MEMBER.matcher(point[1]);
                    if ((at.kind() != 'm' && at.kind() != 'f') || !m.matches()) {
                        continue;
                    }
                    int had = most(before, x -> uses(port.code(port.a), port.a, x, at.kind(), m.group(1), m.group(2), m.group(3) != null ? m.group(3) : m.group(4)));
                    int has = most(now, x -> uses(port.code(port.b), port.b, x, at.kind(), at.owner(), at.name(), at.desc()));
                    if (had >= needed && has >= 0 && has < needed && !moveAt(mod, key, inj, point, at, m, before, now, false)) {
                        gone = Exposure.dotted(at.owner()) + "." + at.name() + (at.desc() == null ? "" : at.desc());
                    } else if (point[2] != null && had >= needed && has >= needed && had != has) {
                        // Still enough of them, but not as many: the ordinal-th may now be another one.
                        moveAt(mod, key, inj, point, at, m, before, now, true);
                    }
                }
                if (gone != null) {
                    // Mixin stops the game only where the injector requires a place (its require, or its config's
                    // defaultRequire); otherwise the hook is quiet, as an override the game no longer calls is.
                    int require = inj.require()[0] >= 0 ? inj.require()[0] : mod.requires.getOrDefault(mixin, 0);
                    String where = now.size() == 1 ? Exposure.dotted(now.get(0).owner.name) + "." + now.get(0).name + now.get(0).desc : text;
                    gone += " in " + where + " (in " + Exposure.dotted(mixin) + ")";
                    (require > 0 ? mod.unlinked : mod.silent).add((require > 0 ? "mixin injection point gone: " : "mixin injection finds no place: ") + gone);
                }
            }
        }
    }

    /**
     * An @At at a call or field its method no longer makes, moved to what the game's new code has in the same place
     * (GameCode.slot): the same instruction at another ordinal (any injector); another signature of the same call, for an
     * @Inject, whose handler takes a place, not the call; another method of the same class and signature (any injector, as
     * its handler's shape is the call's); a field now read or written through the one method of its class that does it,
     * as a call of that method (any injector: a field's redirect and its accessor's take the same values). The @At must
     * select one method on each side, and where it gives no ordinal the new code must have the new point as often as the
     * old code had the old one. Whether it moved; otherwise the point is reported, and GameCode.slot says what the game did.
     * kept: the ordinal still finds a place, but the method makes the call a different number of times now, so the
     * ordinal-th may be another one; it moves to the one the old one lines up with (any injector), and nothing is reported.
     */
    boolean moveAt(JarPort.Mod mod, String key, MixinRetargets.Injector inj, String[] point, MixinMembers.Found at, Matcher target, List<GameDiff.Meth> before, List<GameDiff.Meth> now, boolean kept) {
        if (before.size() != 1 || now.size() != 1 || point[0].equals("INVOKE_ASSIGN") && at.kind() == 'f') {
            return false;
        }
        GameDiff.Meth was = before.get(0), is = now.get(0);
        int ordinal = point[2] == null ? -1 : Integer.parseInt(point[2]);
        String desc = target.group(3) != null ? target.group(3) : target.group(4);
        GameCode.Slot slot = GameCode.slot(port.code(port.a), port.code(port.b), port::cls, new String[] { was.owner.name, was.name, was.desc },
            new String[] { is.owner.name, is.name, is.desc }, at.kind(), target.group(1), target.group(2), desc, ordinal,
            at.kind() == 'm' && desc != null ? port.standIn.reaches(target.group(1), target.group(2), desc) : Set.of());
        String[] x = slot.member();
        if (kept) {
            // The ordinal still finds a place; it moves only where the old one lines up with another one now.
            if (slot.game().equals("ordinal") && slot.ordinal() != ordinal) {
                mod.points.put(key + " " + point[0] + " " + point[1] + " " + point[2], new String[] { point[0], point[1], String.valueOf(slot.ordinal()) });
                return true;
            }
            return false;
        }
        boolean inject = inj.kind().equals(MixinRetargets.INJECT);
        boolean moves = switch (slot.game()) {
            case "ordinal" -> ordinal >= 0;
            case "overload", "same name", "named", "stand-in" -> inject;
            case "renamed", "accessor" -> true;
            default -> false;
        };
        if (!moves || x == null) {
            JarPort.why(key, "A-" + slot.game() + " " + point[1]);
            return false;
        }
        String value = slot.game().equals("accessor") ? "INVOKE" : point[0];
        // The same instruction keeps the @At's own target, named in the new release as every target is (member).
        String text = slot.game().equals("ordinal") ? point[1] : "L" + x[1] + ";" + x[2] + (x[0].equals("f") ? ":" : "") + x[3];
        if (ordinal < 0) {
            // Without an ordinal the injector takes every place: the new code must have the new point as often.
            int had = uses(port.code(port.a), port.a, was, at.kind(), target.group(1), target.group(2), desc);
            int has = uses(port.code(port.b), port.b, is, x[0].charAt(0), x[1], x[2], x[3], true);
            if (had != has) {
                JarPort.why(key, "A-count " + point[1]);
                return false;
            }
        }
        mod.points.put(key + " " + point[0] + " " + point[1] + " " + point[2], new String[] { value, text, ordinal < 0 ? null : String.valueOf(slot.ordinal()) });
        return true;
    }

    /** The most any of the methods gives (an injector finds its place if one of the methods it selects has it); -1 when one cannot be read. */
    static int most(List<GameDiff.Meth> methods, java.util.function.ToIntFunction<GameDiff.Meth> count) {
        int best = 0;
        for (GameDiff.Meth m : methods) {
            int n = count.applyAsInt(m);
            if (n < 0) {
                return -1;
            }
            best = Math.max(best, n);
        }
        return best;
    }

    /**
     * {old release's, new release's} method that "method" names where the snapshot cannot say: an anonymous class's (which
     * the snapshot leaves out, and mixins target by name) or a constructor named without its owner. Read from the one
     * target class itself; null unless exactly one method matches on each side.
     */
    List<List<GameDiff.Meth>> fromClass(List<String> targets, String text) {
        Matcher m = MixinMembers.MEMBER.matcher(MixinMembers.normalizeSelector(text));
        if (targets.size() != 1 || !m.matches() || m.group(1) != null || m.group(4) != null) {
            return null;
        }
        String name = m.group(2), desc = m.group(3), target = targets.get(0);
        GameDiff.Meth before = only(port.a, target, name, desc);
        GameDiff.Meth now = only(port.b, port.cls(target), name, desc == null ? null : port.desc(desc));
        return before == null || now == null ? null : List.of(List.of(before), List.of(now));
    }

    GameDiff.Meth only(GameDiff.Snap snap, String owner, String name, String desc) {
        GameCode code = port.code(snap);
        GameDiff.RawCls rc = code == null ? null : code.declared(code.toJar.getOrDefault(owner, owner));
        if (rc == null) {
            return null;
        }
        GameDiff.Meth found = null;
        for (GameDiff.RawMeth rm : rc.methods.values()) {
            String n = code.names == null || rm.name.startsWith("<") ? rm.name : code.names.method(rc.name, rm.name, rm.desc);
            String d = code.names == null ? rm.desc : code.names.desc(rm.desc);
            if (n.equals(name) && (desc == null || d.equals(desc))) {
                if (found != null) {
                    return null;
                }
                found = new GameDiff.Meth(new GameDiff.Cls(owner, rc.flags, null, List.of(), false), n, d, rm.flags);
            }
        }
        return found;
    }

    /**
     * Locals a handler asks for by name (@ModifyVariable's name, MixinExtras' @Local(name)) that the target no longer
     * calls so: a renamed parameter is asked for by its new name (26.4's Gui.setScreen(screen) became newScreen, and
     * Controlling's hook found nothing); any other local whose name is gone is reported. Releases without a local
     * variable table say nothing.
     */
    void localsByName(JarPort.Mod mod, String mixin, String key, List<String> targets, MixinRetargets.Injector inj, GameDiff.RawMeth handler) {
        if (mod.movedMixins.containsKey(mixin)) {
            return;
        }
        // Each request: the names any of which will do, and whether it is a @Local parameter's (which require does not soften).
        Map<List<String>, Boolean> asked = asked(mod.bytes.get(mixin), handler, inj.kind().equals(MODIFY_VARIABLE));
        if (asked.isEmpty()) {
            return;
        }
        List<GameDiff.Meth> before = new ArrayList<>(), now = new ArrayList<>();
        for (String text : inj.methods()) {
            List<List<GameDiff.Meth>> into = mod.retargets.containsKey(key + " " + text) ? null : selected(targets, text);
            if (into == null) {
                into = fromClass(targets, text);
            }
            if (into != null) {
                before.addAll(into.get(0));
                now.addAll(into.get(1));
            }
        }
        if (before.size() != now.size() || before.isEmpty()) {
            return;
        }
        GameCode a = port.code(port.a), b = port.code(port.b);
        asked.forEach((names, sugar) -> {
            Map<String, String> renamed = new LinkedHashMap<>();
            String lost = null, where = null;
            for (int i = 0; i < before.size(); i++) {
                GameDiff.Meth was = before.get(i), is = now.get(i);
                Map<String, String[]> old = a == null ? null : a.localNames(was.owner.name, was.name, was.desc);
                Map<String, String[]> fresh = b == null ? null : b.localNames(is.owner.name, is.name, is.desc);
                if (old == null || fresh == null || fresh.isEmpty()) {
                    return;
                }
                for (String name : names) {
                    String[] local = old.get(name);
                    if (local == null) {
                        continue;
                    }
                    String[] same = fresh.get(name);
                    if (same != null && same[1].equals(port.desc(local[1]))) {
                        return;
                    }
                    String next = renamedParameter(was, is, Integer.parseInt(local[0]), fresh);
                    if (next != null) {
                        renamed.put(name, next);
                    } else {
                        lost = name;
                        where = Exposure.dotted(is.owner.name) + "." + is.name + is.desc;
                    }
                }
            }
            if (!renamed.isEmpty()) {
                mod.localNames.computeIfAbsent(key, k -> new HashMap<>()).putAll(renamed);
            } else if (lost != null) {
                int require = inj.require()[0] >= 0 ? inj.require()[0] : mod.requires.getOrDefault(mixin, 0);
                String gone = "local named " + lost + " in " + where + " (in " + Exposure.dotted(mixin) + ")";
                (sugar || require > 0 ? mod.unlinked : mod.silent).add((sugar || require > 0 ? "mixin local gone: " : "mixin injection finds no place: ") + gone);
            }
        });
    }

    /** The new name of the parameter of was at slot: the same place in an unchanged list, else the one parameter of its type; null when slot is no parameter. */
    String renamedParameter(GameDiff.Meth was, GameDiff.Meth is, int slot, Map<String, String[]> fresh) {
        Type[] old = Type.getArgumentTypes(port.desc(was.desc)), next = Type.getArgumentTypes(is.desc);
        int at = was.isStatic() ? 0 : 1, index = -1;
        for (int i = 0; i < old.length; at += old[i].getSize(), i++) {
            if (at == slot) {
                index = i;
            }
        }
        if (index < 0) {
            return null;
        }
        Type type = old[index];
        if (!Arrays.equals(old, next)) {
            if (Collections.frequency(Arrays.asList(old), type) != 1 || Collections.frequency(Arrays.asList(next), type) != 1) {
                return null;
            }
            index = Arrays.asList(next).indexOf(type);
        }
        int to = is.isStatic() ? 0 : 1;
        for (int i = 0; i < index; i++) {
            to += next[i].getSize();
        }
        for (var e : fresh.entrySet()) {
            if (Integer.parseInt(e.getValue()[0]) == to && e.getValue()[1].equals(type.getDescriptor())) {
                return e.getKey();
            }
        }
        return null;
    }

    static Map<List<String>, Boolean> asked(byte[] mixin, GameDiff.RawMeth handler, boolean modifyVariable) {
        Map<List<String>, Boolean> out = new LinkedHashMap<>();
        if (mixin == null) {
            return out;
        }
        MixinRetargets.visitHandler(mixin, handler, ClassReader.SKIP_CODE, signature -> new MethodVisitor(Opcodes.ASM9) {
            @Override
            public AnnotationVisitor visitAnnotation(String d, boolean visible) {
                return modifyVariable && d.equals(MODIFY_VARIABLE) ? named(false) : null;
            }

            @Override
            public AnnotationVisitor visitParameterAnnotation(int parameter, String d, boolean visible) {
                return d.equals(MixinRetargets.SUGAR + "Local;") ? named(true) : null;
            }

            AnnotationVisitor named(boolean sugar) {
                return new AnnotationVisitor(Opcodes.ASM9) {
                    @Override
                    public AnnotationVisitor visitArray(String n) {
                        if (!"name".equals(n)) {
                            return null;
                        }
                        List<String> names = new ArrayList<>();
                        return new AnnotationVisitor(Opcodes.ASM9) {
                            @Override
                            public void visit(String x, Object v) {
                                names.add((String) v);
                            }

                            @Override
                            public void visitEnd() {
                                if (!names.isEmpty()) {
                                    out.put(names, sugar);
                                }
                            }
                        };
                    }
                };
            }
        });
        return out;
    }

    /**
     * The methods a mixin "method" string selects in the targets, {old release's, new release's}, or null when it cannot
     * be read or selects nothing on a side. A plain string names one method; a regular expression ("/^(connect|m_1)$/", or
     * "name=/.../ desc=/.../") selects every method of the target classes whose name (and descriptor) it matches, as
     * Mixin selects them, so a name either release has is found.
     */
    List<List<GameDiff.Meth>> selected(List<String> targets, String text) {
        Matcher regex = Pattern.compile("^(?:name=)?/(.+?)/(?:\\s+desc=/(.+)/)?$").matcher(text.trim());
        if (!regex.matches()) {
            MixinMembers.Found into = port.mixinMembers.find(targets, "method", text);
            GameDiff.Meth before = port.mixinMembers.oldMethod(targets, text);
            GameDiff.Meth now = into.kind() == 'm' && into.desc() != null ? port.b.method(into.owner(), into.name(), into.desc()) : null;
            return now == null || before == null ? null : List.of(List.of(before), List.of(now));
        }
        Pattern name, desc;
        try {
            name = Pattern.compile(regex.group(1));
            desc = regex.group(2) == null ? null : Pattern.compile(regex.group(2));
        } catch (PatternSyntaxException unreadable) {
            return null;
        }
        List<GameDiff.Meth> before = new ArrayList<>(), now = new ArrayList<>();
        for (String t : targets) {
            for (var side : List.of(new Object[] { port.a, t, before }, new Object[] { port.b, port.cls(t), now })) {
                GameDiff.Cls c = ((GameDiff.Snap) side[0]).classes.get((String) side[1]);
                for (GameDiff.Meth m : c == null ? List.<GameDiff.Meth>of() : c.methods.values()) {
                    if (name.matcher(m.name).find() && (desc == null || desc.matcher(m.desc).find())) {
                        @SuppressWarnings("unchecked") List<GameDiff.Meth> into = (List<GameDiff.Meth>) side[2];
                        into.add(m);
                    }
                }
            }
        }
        return before.isEmpty() || now.isEmpty() ? null : List.of(before, now);
    }

    /** Whether every @At of an injector still finds its place in the methods it injects into, in the new release. */
    boolean pointsKept(List<String> targets, MixinRetargets.Injector inj, List<MixinMembers.Found> into, List<MixinMembers.Found> ats) {
        List<GameDiff.Meth[]> methods = enclosing(targets, inj, into);
        if (methods == null) {
            JarPort.why(String.valueOf(inj.methods()), "P-enclosing");
            return false;
        }
        for (int i = 0; i < ats.size(); i++) {
            String value = inj.ats().get(i)[0];
            if (Set.of("HEAD", "RETURN", "TAIL").contains(value)) {
                continue;
            }
            if (Set.of("STORE", "LOAD").contains(value)) {
                // A store or load of a local finds the same place where the new method declares the same locals and
                // writes (or reads) them in the same order, whatever else its code now does (1.19.4's HUD code, which
                // draws through GuiComponent where 1.20's draws through GuiGraphics).
                boolean load = value.equals("LOAD");
                if (!methods.stream().allMatch(m -> sameLocals(m, load))) {
                    JarPort.why(String.valueOf(inj.methods()), "P-locals " + value);
                    return false;
                }
                continue;
            }
            MixinMembers.Found at = ats.get(i);
            if (!Set.of("INVOKE", "INVOKE_ASSIGN", "FIELD").contains(value) || at == null || at.kind() == 0 || at.desc() == null) {
                JarPort.why(value + " " + inj.ats().get(i)[1], "P-at " + (at == null ? "none" : at.kind() == 0 ? "gone" : at.desc() == null ? "no-desc" : "kind"));
                return false;
            }
            int k = i;
            if (!methods.stream().allMatch(m -> pointKept(inj.ats().get(k), at, m))) {
                JarPort.why(value + " " + inj.ats().get(i)[1] + " ordinal " + inj.ats().get(i)[2], "P-notin");
                return false;
            }
        }
        return true;
    }

    /**
     * An @Inject's @At at a call its moved method no longer makes, as the call the new method makes in the same place
     * where the game shows one (GameCode.slot: another signature of the call, or the same call made on another class
     * with more arguments), where its handler still takes what it took there (takesMoved; index[0] gets a @ModifyArg's
     * new index, or -1). Kind 'r', the new call's text in changed.
     */
    List<MixinMembers.Found> inPlace(List<String> targets, MixinRetargets.Injector inj, String handlerDesc, List<MixinMembers.Found> into, List<MixinMembers.Found> ats, int[] index) {
        List<GameDiff.Meth[]> methods = enclosing(targets, inj, into);
        if (methods == null || methods.size() != 1) {
            return ats;
        }
        GameDiff.Meth[] m = methods.get(0);
        List<MixinMembers.Found> out = new ArrayList<>(ats);
        for (int i = 0; i < ats.size(); i++) {
            String[] point = inj.ats().get(i);
            MixinMembers.Found at = ats.get(i);
            Matcher target = point[1] == null ? null : MixinMembers.MEMBER.matcher(point[1]);
            if (!Set.of("INVOKE", "INVOKE_ASSIGN").contains(point[0]) || target == null || !target.matches() || target.group(3) == null
                || at != null && at.kind() != 0 && at.desc() != null && pointKept(point, at, m)) {
                continue;
            }
            int ordinal = point[2] == null ? -1 : Integer.parseInt(point[2]);
            GameCode.Slot slot = GameCode.slot(port.code(port.a), port.code(port.b), port::cls, new String[] { m[1].owner.name, m[1].name, m[1].desc },
                new String[] { m[0].owner.name, m[0].name, m[0].desc }, 'm', target.group(1), target.group(2), target.group(3), ordinal,
                port.standIn.reaches(target.group(1), target.group(2), target.group(3)));
            String[] x = slot.member();
            boolean inject = inj.kind().equals(MixinRetargets.INJECT);
            if (x == null || !(Set.of("same name", "overload").contains(slot.game()) || inject && Set.of("named", "stand-in").contains(slot.game())) || ordinal >= 0 && slot.ordinal() != ordinal) {
                continue;
            }
            int taken = takesMoved(handlerDesc, inj, target.group(3), x[3]);
            if (taken == NOT_TAKEN) {
                continue;
            }
            // Without an ordinal the injector takes every place: the new method must make the new call as often as the
            // old one made the old call, or the hook would also run at calls that were never the one it chose.
            if (ordinal < 0 && uses(port.code(port.a), port.a, m[1], 'm', target.group(1), target.group(2), target.group(3))
                != uses(port.code(port.b), port.b, m[0], 'm', x[1], x[2], x[3], true)) {
                continue;
            }
            index[0] = taken;
            out.set(i, new MixinMembers.Found(point[1], null, null, 'r', x[1], x[2], x[3], "L" + x[1] + ";" + x[2] + x[3]));
        }
        return out;
    }

    /**
     * Whether an injector's handler still takes what it took at a call moved to another one in its place (oldDesc in old
     * names, newDesc in new ones): an @Inject takes only the place; a @ModifyExpressionValue the result, which must be of
     * the same type; a @ModifyArg one argument, found where the old call's arguments stand in the new one in their
     * order, with the index it has there (-1: unchanged) or, with none given, its type in the new call once. Others take
     * every argument and are not moved (NOT_TAKEN).
     */
    static final int NOT_TAKEN = -2;

    int takesMoved(String handlerDesc, MixinRetargets.Injector inj, String oldDesc, String newDesc) {
        if (inj.kind().equals(MixinRetargets.INJECT)) {
            return -1;
        }
        Type[] was = Type.getArgumentTypes(port.desc(oldDesc)), now = Type.getArgumentTypes(newDesc);
        if (inj.kind().endsWith(MixinRetargets.MODIFY_VALUE)) {
            return Type.getReturnType(port.desc(oldDesc)).equals(Type.getReturnType(newDesc)) ? -1 : NOT_TAKEN;
        }
        Type[] hp = Type.getArgumentTypes(port.desc(handlerDesc));
        if (!inj.kind().endsWith(MixinRetargets.MODIFY_ARG) || hp.length != 1) {
            return NOT_TAKEN;
        }
        // The old arguments in the new call, aligned from the left and from the right: where the two differ, an added
        // argument of the same type stands beside one of them, and which one the hook took is not known.
        int[] at = new int[was.length], late = new int[was.length];
        int j = 0;
        for (int k = 0; k < was.length; k++) {
            while (j < now.length && !now[j].equals(was[k])) {
                j++;
            }
            if (j == now.length) {
                return NOT_TAKEN;
            }
            at[k] = j++;
        }
        j = now.length - 1;
        for (int k = was.length - 1; k >= 0; k--) {
            while (!now[j].equals(was[k])) {
                j--;
            }
            late[k] = j--;
        }
        int index = inj.ordinal().length > 1 ? inj.ordinal()[1] : -1;
        if (index < 0) {
            return Arrays.stream(was).filter(hp[0]::equals).count() == 1 && Arrays.stream(now).filter(hp[0]::equals).count() == 1 ? -1 : NOT_TAKEN;
        }
        if (index >= was.length || !was[index].equals(hp[0]) || at[index] != late[index]) {
            return NOT_TAKEN;
        }
        return at[index] == index ? -1 : at[index];
    }

    /**
     * Whether an @At ({value, target, ordinal}; at its target in new names) finds its place in a method injected into
     * ({new, old}): the new method's own instructions use the member, and as often as the old one's did when the @At picks
     * one occurrence by its ordinal. A use inside a lambda does not count: Mixin injects into the method's own code.
     */
    boolean pointKept(String[] point, MixinMembers.Found at, GameDiff.Meth[] method) {
        char kind = at.kind() == 's' || at.kind() == 'r' ? 'm' : at.kind();
        // Mixin matches a call by the owner its instruction names, so a replacement written by the porter counts only those.
        int now = uses(port.code(port.b), port.b, method[0], kind, at.owner(), at.name(), at.desc(), at.kind() == 'r');
        if (now < 1) {
            return false;
        }
        if (point[2] == null) {
            return true;
        }
        Matcher m = MixinMembers.MEMBER.matcher(point[1]);
        if (!m.matches()) {
            return false;
        }
        String owner = m.group(1) != null ? m.group(1) : null;
        int before = uses(port.code(port.a), port.a, method[1], kind, owner, m.group(2), m.group(3) != null ? m.group(3) : m.group(4));
        return before == now && now > Integer.parseInt(point[2]);
    }

    /** Whether a method injected into ({new, old}) declares and stores (or loads) its locals as it did (GameCode.localUses). */
    boolean sameLocals(GameDiff.Meth[] method, boolean load) {
        GameCode oldCode = port.code(port.a), newCode = port.code(port.b);
        List<String> was = oldCode == null ? null : oldCode.localUses(method[1].owner.name, method[1].name, method[1].desc, load);
        List<String> now = newCode == null ? null : newCode.localUses(method[0].owner.name, method[0].name, method[0].desc, load);
        if (was == null || now == null || now.isEmpty()) {
            return false;
        }
        return was.stream().map(u -> u.indexOf('L') < 0 ? u : u.substring(0, u.indexOf(' ') + 1) + port.desc(u.substring(u.indexOf(' ') + 1))).toList().equals(now);
    }

    /**
     * The methods an injector's targets name, {new release, old release} each, when all are known on both sides. A
     * selector that names no method of the old release (one a mod writes for another release or loader beside the real
     * one: a mod naming render, renderWidget and extractWidgetRenderState, one per release) found nothing there, as Mixin reads
     * it, so only the others say where the injector goes; a lambda (which the snapshot leaves out) is read from the game's
     * own code. Null when one cannot be read or none is left.
     */
    List<GameDiff.Meth[]> enclosing(List<String> targets, MixinRetargets.Injector inj, List<MixinMembers.Found> into) {
        List<GameDiff.Meth[]> out = new ArrayList<>();
        for (int i = 0; i < into.size(); i++) {
            MixinMembers.Found f = into.get(i);
            String text = inj.methods().get(i);
            GameDiff.Meth now = (f.kind() == 'm' || f.kind() == 's') && f.desc() != null ? port.mixinMembers.methodOf(port.b, f.owner(), f.name(), f.desc()) : null;
            GameDiff.Meth before = port.mixinMembers.oldMethod(targets, text);
            if (before == null && now == null && f.kind() == 'm' && f.name() != null && f.name().startsWith("lambda$")) {
                GameDiff.Meth[] lambda = lambda(targets, text, f);
                if (lambda == null) {
                    return null;
                }
                out.add(lambda);
                continue;
            }
            if (before == null && f.kind() != 's' && absent(targets, text)) {
                continue;
            }
            if (now == null || before == null) {
                return null;
            }
            out.add(new GameDiff.Meth[] { now, before });
        }
        return out.isEmpty() ? null : out;
    }

    /** Whether a method selector names nothing the old release's target classes (or their superclasses) have, by name: no method, no lambda. */
    boolean absent(List<String> targets, String text) {
        Matcher m = MixinMembers.MEMBER.matcher(text);
        if (!m.matches() || m.group(4) != null || text.contains("*") || text.startsWith("/") || text.contains("=")) {
            return false;
        }
        GameCode code = port.code(port.a);
        for (String o : m.group(1) != null ? List.of(m.group(1)) : targets) {
            if (!port.a.classes.containsKey(o) || !MixinMembers.named(port.a, o, m.group(2)).isEmpty()) {
                return false;
            }
            if (m.group(2).startsWith("lambda$") && (code == null || code.bodies(o, port::cls) == null
                || code.bodies(o, port::cls).keySet().stream().anyMatch(k -> k.startsWith(m.group(2) + "(")))) {
                return false;
            }
        }
        return true;
    }

    /**
     * A lambda a selector names, {new release, old release}, read from the game's own classes (the snapshot leaves
     * lambdas out): the old one by its name and descriptor, the new one where Found (lambdaTarget) put it. Null when
     * either side's code lacks it.
     */
    GameDiff.Meth[] lambda(List<String> targets, String text, MixinMembers.Found f) {
        Matcher m = MixinMembers.MEMBER.matcher(text);
        GameCode oldCode = port.code(port.a), newCode = port.code(port.b);
        if (!m.matches() || oldCode == null || newCode == null) {
            return null;
        }
        for (String o : m.group(1) != null ? List.of(m.group(1)) : targets) {
            GameDiff.Cls was = port.a.classes.get(o), is = port.b.classes.get(f.owner());
            Map<String, String> before = was == null ? null : oldCode.bodies(o, port::cls);
            Map<String, String> after = is == null ? null : newCode.bodies(f.owner(), x -> x);
            if (before == null || after == null || !after.containsKey(f.name() + f.desc())) {
                continue;
            }
            String old = before.keySet().stream().filter(k -> k.startsWith(m.group(2) + "(") && (m.group(3) == null || k.equals(m.group(2) + port.desc(m.group(3)))))
                .findFirst().orElse(null);
            if (old == null) {
                continue;
            }
            // The old descriptor in the old release's names, as every old method is kept.
            String oldDesc = port.oldDesc(old.substring(m.group(2).length()));
            int flags = Opcodes.ACC_PRIVATE | Opcodes.ACC_SYNTHETIC;
            return new GameDiff.Meth[] { new GameDiff.Meth(is, f.name(), f.desc(), flags), new GameDiff.Meth(was, m.group(2), oldDesc, flags) };
        }
        return null;
    }

    /**
     * How often a method's own instructions (lambdas apart) use a member (owner null: any owner), read from the release's
     * jar; -1 when they cannot be read.
     */
    int uses(GameCode code, GameDiff.Snap s, GameDiff.Meth m, char kind, String owner, String name, String desc) {
        return uses(code, s, m, kind, owner, name, desc, false);
    }

    /** As above; exact counts only instructions naming owner itself, not another class the member resolves to. */
    int uses(GameCode code, GameDiff.Snap s, GameDiff.Meth m, char kind, String owner, String name, String desc, boolean exact) {
        List<String[]> refs = code == null ? null : code.refs(m.owner.name, m.name, m.desc);
        if (refs == null) {
            return -1;
        }
        GameDiff.Cls decl = owner == null ? null : Exposure.declaring(s, owner, kind, name, kind == 'f' ? null : desc);
        int n = 0;
        for (String[] r : refs) {
            if (r[0].charAt(0) != kind || !r[2].equals(name) || desc != null && !desc.equals(r[3])) {
                continue;
            }
            GameDiff.Cls at = Exposure.declaring(s, r[1], kind, r[2], kind == 'f' ? null : r[3]);
            if (owner == null || r[1].equals(owner) || !exact && decl != null && at != null && decl.name.equals(at.name)) {
                n++;
            }
        }
        return n;
    }
}
