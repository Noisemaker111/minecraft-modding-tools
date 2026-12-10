import java.io.IOException;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.objectweb.asm.Opcodes;

/**
 * The game's own code the release ported to lacks, copied into the mod from the release ported from: on a port back, the
 * newer game's methods the older one does not have yet; on a port forward, the older game's methods the newer one dropped.
 */
final class NewerCode {

    final JarPort port;

    NewerCode(JarPort port) {
        this.port = port;
    }

    // ---- Copies of game code: a port meets game methods the release ported to does not have.

    static final Pattern CALL = Pattern.compile("call: ([\\w.$]+)\\.([\\w$]+)(\\([^)]*\\)\\S+)");

    /**
     * The game methods the jar calls that b does not have and nothing else answers (a route, a rule, a stand-in), copied
     * from a's own code into a class the jar carries (copiedHome), where a's code uses only what b has, or other such
     * methods. Calls to them are pointed at the copies, an instance method's receiver passed first, and the copies are
     * then ported with the jar's own classes, which checks and opens what they use in b. A method using a field,
     * constructor, class or super call b lacks, or one another class of a's overrides, has no form on b here, and its
     * call stays a break. A port across several updates copies on each step, so a copy carried from one step is the
     * jar's own code on the next.
     *
     * A port back (a newer than b) copies for every such call. A port forward copies only for the calls in only (a's
     * names), those the port itself left unlinked (portForward): a method the newer release dropped is often still there
     * in another shape the port links to (renamed, retyped, relocated, voided), which the copy must not shadow. Returns
     * the members copied (owner.name+desc, a's names), the jar's classes rewritten in entries.
     */
    /** Precomputed copy result passed straight into portOnce so forward-copy never runs copy() twice. */
    record Copied(Map<String, byte[]> entries, List<String> members, Set<String> dirtyKeys) {}

    /** Reusable state from the first port of portForward so second port only re-ports the few dirty classes. */
    static final class FirstCarry {
        Map<String, byte[]> portedNested;
        List<Map<String, Object>> nestedResults;
        Map<String, Integer> nestedChanges;
        Set<String> nestedUsedComponents;
        Map<String, byte[]> nestedTreeStandins;
        Map<String, GameDiff.Library> nestedLibsUsed;
        // Incremental state (valid when first port had no lowered/split/foreign-error).
        boolean canIncremental;
        boolean judged;
        Map<String, byte[]> entriesAfterData;
        Map<String, byte[]> rewrittenBeforeBundle;
        Map<String, List<byte[]>> carriedAll;
        JarPort.Mod firstMod;
        Set<String> planUnlinked;
        Set<String> planSilent;
        Set<String> planGrants;
        Map<String, Integer> planChanged;
        Map<String, List<String>> classUnlinked;
        Map<String, List<String>> classSilent;
        Map<String, List<String>> classGrants;
        Map<String, Map<String, Integer>> classChanged;
    }

    List<String> copy(Map<String, byte[]> entries, String jarName, Set<String> only) {
        return copy(entries, jarName, only, null);
    }

    List<String> copy(Map<String, byte[]> entries, String jarName, Set<String> only, Set<String> dirtyOut) {
        return copy(entries, jarName, only, dirtyOut, null);
    }

    List<String> copy(Map<String, byte[]> entries, String jarName, Set<String> only, Set<String> dirtyOut, Map<String, GameDiff.RawCls> preParsed) {
        boolean back = JarPort.compareVersions(port.a.version, port.b.version) > 0;
        if (back ? only != null : only == null || only.isEmpty()) {
            return List.of();
        }
        // Fast byte prefilter for forward copies: a class whose constant pool lacks every unlinked method name cannot call any of them.
        List<JarEntries.Needle> needles = null;
        if (only != null) {
            Set<String> methodNames = new HashSet<>();
            for (String member : only) {
                int dot = member.indexOf('.');
                int paren = member.indexOf('(');
                if (dot >= 0 && paren > dot) {
                    methodNames.add(member.substring(dot + 1, paren));
                }
            }
            needles = new ArrayList<>(methodNames.size());
            for (String n : methodNames) {
                needles.add(new JarEntries.Needle(n));
            }
        }
        List<Map.Entry<String, byte[]>> candidates = new ArrayList<>();
        for (var e : entries.entrySet()) {
            if (!e.getKey().endsWith(".class") || e.getKey().startsWith("META-INF/versions/")) {
                continue;
            }
            byte[] bytes = e.getValue();
            if (needles != null && !containsAny(bytes, needles)) {
                continue;
            }
            if (port.loaderNames.otherLoader(bytes)) {
                continue;
            }
            candidates.add(e);
        }
        if (candidates.isEmpty()) {
            return List.of();
        }
        Map<String, GameDiff.RawCls> own;
        if (preParsed != null && !preParsed.isEmpty()) {
            own = preParsed;
        } else {
            own = new HashMap<>();
            for (var e : entries.entrySet()) {
                if (e.getKey().endsWith(".class") && !e.getKey().startsWith("META-INF/versions/")) {
                    try {
                        GameDiff.RawCls rc = JarPort.parseHeaderOnly(e.getValue());
                        own.put(rc.name, rc);
                    } catch (RuntimeException unreadable) {
                        // read (and reported) with the jar's classes
                    }
                }
            }
        }
        Copier copier = new Copier(port, () -> port.code(port.a), own, copiedHome(jarName), only);
        Map<String, byte[]> redirected = new HashMap<>();
        for (var e : candidates) {
            byte[] out = copier.redirect(e.getValue());
            if (out != null) {
                redirected.put(e.getKey(), out);
            }
        }
        if (copier.copies.isEmpty()) {
            return List.of();
        }
        Map<String, byte[]> written = copier.write();
        entries.putAll(redirected);
        entries.putAll(written);
        if (dirtyOut != null) {
            dirtyOut.addAll(redirected.keySet());
            dirtyOut.addAll(written.keySet());
        }
        return copier.called.stream().sorted().map(Exposure::dotted).toList();
    }

    private static boolean containsAny(byte[] bytes, List<JarEntries.Needle> needles) {
        for (JarEntries.Needle n : needles) {
            if (n.indexIn(bytes) >= 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * A port forward of one jar: ported as it is, then, where calls stay unlinked that a's own code can answer on b, ported
     * again with copies of that code (copy). The second port is kept only when what stays unlinked is fewer and every bit
     * of it was unlinked before: a copy whose own code fails to link or verify on b answers nothing.
     */
    JarEntries.Unpacked portForward(JarEntries.Unpacked jar, String name, List<Map<String, Object>> results, Set<String> grants) throws IOException {
        // What a port of a nested jar leaves for its tree's outermost jar to carry, as it was before each try.
        Set<String> typesBefore = new TreeSet<>(port.standIn.usedComponents);
        Map<String, byte[]> carriedBefore = new TreeMap<>(port.olderJava.treeStandins);
        List<Map<String, Object>> first = new ArrayList<>();
        FirstCarry carry = new FirstCarry();
        JarEntries.Unpacked once = port.portOnce(jar, name, first, grants, null, null, carry, null);
        if (grants == null && port.verifier.fittingCanRetry && !port.verifier.unfit.isEmpty()) {
            results.addAll(first);
            return once;
        }
        List<String> before = unlinked(first);
        Set<String> gone = new TreeSet<>();
        for (String u : before) {
            Matcher m = CALL.matcher(u);
            if (m.lookingAt()) {
                gone.add(m.group(1).replace('.', '/') + "." + m.group(2) + m.group(3));
            }
        }
        if (gone.isEmpty()) {
            results.addAll(first);
            return once;
        }
        long trying = System.nanoTime();
        Map<String, byte[]> copiedEntries = new LinkedHashMap<>(jar.files());
        Set<String> dirtyKeys = new LinkedHashSet<>();
        List<String> copiedMembers = copy(copiedEntries, name, gone, dirtyKeys, carry.firstMod == null ? null : carry.firstMod.classes);
        JarPort.Stages.add("  forward copy: what to copy", trying);
        if (copiedMembers.isEmpty()) {
            results.addAll(first);
            return once;
        }
        Set<String> typesOnce = new TreeSet<>(port.standIn.usedComponents);
        Map<String, byte[]> carriedOnce = new TreeMap<>(port.olderJava.treeStandins);
        port.standIn.usedComponents.clear();
        port.standIn.usedComponents.addAll(typesBefore);
        port.olderJava.treeStandins.clear();
        port.olderJava.treeStandins.putAll(carriedBefore);
        List<Map<String, Object>> second = new ArrayList<>();
        long again = System.nanoTime();
        JarEntries.Unpacked twice = port.portOnce(jar, name, second, grants, gone, new Copied(copiedEntries, copiedMembers, dirtyKeys), null, carry);
        JarPort.Stages.add("  forward copy: second port", again);
        JarPort.Stages.count("forward copy: second ports");
        List<String> after = unlinked(second);
        if (after.size() < before.size() && new HashSet<>(before).containsAll(after)) {
            JarPort.Stages.count("forward copy: second ports kept");
            results.addAll(second);
            return twice;
        }
        port.standIn.usedComponents.clear();
        port.standIn.usedComponents.addAll(typesOnce);
        port.olderJava.treeStandins.clear();
        port.olderJava.treeStandins.putAll(carriedOnce);
        results.addAll(first);
        return once;
    }

    /** What a port's own jar (its last result; nested jars come before it) left unlinked. */
    static List<String> unlinked(List<Map<String, Object>> results) {
        return Json.array(results.get(results.size() - 1).get("unlinked")).stream().map(String::valueOf).toList();
    }

    /**
     * The package a jar carries one step's copies of the game's code under, its own (as standinHome): a jar nested
     * in another is a module of its own on NeoForge, which refuses one package in two modules.
     */
    String copiedHome(String jarName) {
        return StandinClasses.standinHome(jarName, port.a.version, port.b.version) + "copied/";
    }

    /**
     * Whether the port answers a's member owner.name+desc (a field: desc empty) on its own: a route, a rule or a stand-in.
     * A rule or a retyped call counts only where it links on the release ported to for the member's own operands: one that
     * does not (a reading the game's code gave whose types differ there) answers nothing, and the newer release's own
     * code is still copied for the member.
     */
    boolean handled(String owner, String name, String desc) {
        String key = owner + "." + name + desc;
        if (port.rewrites.containsKey(key) || port.removals.containsKey(key) || port.chains.containsKey(key) || port.chains.containsKey(owner + "." + name) || port.defaults.containsKey(key)) {
            return true;
        }
        for (JarPort.Fix f : port.fixes.getOrDefault(owner, List.of())) {
            Matcher n = f.name().matcher(name);
            if (!n.matches() || f.args() != null && !desc.startsWith(f.args())) {
                continue;
            }
            String expr;
            try {
                expr = FixExpr.fill(f.expr(), n);
            } catch (RuntimeException unreadable) {
                continue;
            }
            if (links(expr, owner, name, desc)) {
                return true;
            }
        }
        for (JarPort.RetypedCall c : port.retypedCalls.getOrDefault(owner, List.of())) {
            if (c.name().equals(name) && c.desc().equals(desc) && links(c.expr(), owner, name, desc)) {
                return true;
            }
        }
        return false;
    }

    final Map<String, Boolean> linking = new HashMap<>();

    /** Whether expr compiles on the release ported to for a use of a's owner.name+desc; true when that member is not read. */
    boolean links(String expr, String owner, String name, String desc) {
        String opDesc;
        boolean receiver;
        if (desc.isEmpty()) {
            GameDiff.Fld fld = port.a.field(owner, name);
            if (fld == null) {
                return true;
            }
            receiver = (fld.flags & Opcodes.ACC_STATIC) == 0;
            opDesc = (receiver ? "(L" + owner + ";)" : "()") + fld.desc;
        } else {
            GameDiff.Meth m = port.a.method(owner, name, desc);
            if (m == null) {
                return true;
            }
            receiver = (m.flags & Opcodes.ACC_STATIC) == 0 && !name.equals("<init>");
            opDesc = name.equals("<init>") ? desc.substring(0, desc.indexOf(')') + 1) + "L" + owner + ";" : receiver ? "(L" + owner + ";" + desc.substring(1) : desc;
        }
        return linking.computeIfAbsent(expr + " " + opDesc + " " + receiver, k -> port.ruleCode.answerLinks(expr, opDesc, receiver));
    }
}
