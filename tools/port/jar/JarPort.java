import java.io.*;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.attribute.CodeAttribute;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.SimpleRemapper;

/**
 * JarPort - move a compiled mod (.jar) to another game release without its source and without a build.
 *
 * Every reference the mod's classes make to the game (calls, field access, method references, overrides, and what its
 * mixins name: @Shadow members, injection targets, @At targets, accessors) is looked up where the old release declares
 * it, followed through GameDiff's route map, and linked against the new release exactly as the JVM and Mixin will link
 * it: same owner chain, name and descriptor. A reference that links is rewritten to the new name; one that does not is
 * reported, never guessed. Class renames are applied everywhere. The mod's metadata is moved to the new release, nested
 * mods (jar-in-jar) are ported the same way, and signatures that no longer match are removed.
 *
 *   java JarPort --from 1.21.1 --to 1.21.2 --map route.json [--loader neoforge] [--fixes knowledge/fixes.json] [--data-from V] --out OUT.jar|DIR [--report R.json] IN.jar ...
 *
 * --data-from judges the jars' data ids against release V instead of --from: a jar built from source for --to, checked
 * as a port from --to to itself, whose data was written for V (bench/source_ports.py).
 *
 * --fixes applies the port rules' "inClass" replacements (FixExpr) to members nothing in the game's own code replaces.
 *
 * The report lists per jar what was rewritten and every reference that does not link in the new release ("unlinked");
 * a jar with no unlinked reference is expected to load. Exit 0 when every jar was written, whatever it reports.
 */
public final class JarPort {

    final LoaderNames loaderNames = new LoaderNames(this);
    final ModMetadata modMetadata = new ModMetadata(this);
    final BundledMods bundledMods = new BundledMods(this);
    final OlderJava olderJava = new OlderJava(this);
    final AccessFiles accessFiles = new AccessFiles(this);
    final EventBuses eventBuses = new EventBuses(this);
    final PortVerifier verifier = new PortVerifier(this);
    final Linking links = new Linking(this);
    final Overrides overrides = new Overrides(this);
    final FinalOverrides finalOverrides = new FinalOverrides(this);
    final AbstractMethods abstractMethods = new AbstractMethods(this);
    final Constructors constructors = new Constructors(this);
    final MixinMembers mixinMembers = new MixinMembers(this);
    final MixinRetargets mixinRetargets = new MixinRetargets(this);
    final MixinMovedCode mixinMovedCode = new MixinMovedCode(this);
    final MixinPoints mixinPoints = new MixinPoints(this);
    final StoodInMixins stoodInMixins = new StoodInMixins(this);
    final StandinClasses standIn = new StandinClasses(this);
    final NewerCode newerCode = new NewerCode(this);
    final RuleCode ruleCode = new RuleCode(this);
    final Conversions conversions = new Conversions(this);
    final EveryStart everyStart = new EveryStart(this);
    final CarriedLibraries libraries = new CarriedLibraries(this);

    final GameDiff.Snap a, b;
    String loader; // "neoforge" or "fabric": the loader ported for, which a rule may name
    final Exposure.Route route;
    final Exposure.Unlinked unlinkedGame; // what the map's hop found about each member of a it has no link for
    final String to, loaderTo;
    final Map<String, String> classMap = new HashMap<>();
    final Map<String, String> inverse = new HashMap<>();
    final Map<String, List<Map<String, Object>>> removals = new HashMap<>(); // owner.name+desc -> rewrite to nothing
    int routesDropped; // > 0 inside PortVerifier.without() so shared Retype cache is bypassed when routes differ

    /** Lightweight layered Set view: reads base + local additions without copying or mutating base. */
    static final class LayeredSet<E> extends AbstractSet<E> {
        final Set<E> base;
        final Set<E> added = new HashSet<>();

        LayeredSet(Set<E> base) {
            this.base = base;
        }

        @Override
        public boolean contains(Object o) {
            return added.contains(o) || base.contains(o);
        }

        @Override
        public boolean add(E e) {
            return !base.contains(e) && added.add(e);
        }

        @Override
        public int size() {
            return base.size() + added.size();
        }

        @Override
        public Iterator<E> iterator() {
            Set<E> all = new LinkedHashSet<>(base);
            all.addAll(added);
            return all.iterator();
        }
    }

    /** One jar's classes (old names), what was changed in it, and what does not link. */
    static final class Mod {
        final Mod baseMod; // non-null for parallel per-class views
        final Map<String, GameDiff.RawCls> classes;
        final Map<String, Integer> maxLocals; // class.method+desc
        final Set<String> maxLocalsLoaded;
        final Set<String> touchable; // classes in mod/rules whose mention requires running rewrite()

        int maxLocals(String owner, String key) {
            if (baseMod != null) {
                return baseMod.maxLocals(owner, key);
            }
            if (maxLocalsLoaded.add(owner)) {
                byte[] raw = bytes.get(owner);
                if (raw != null) {
                    try {
                        ClassModel cm = ClassFile.of().parse(raw);
                        for (MethodModel m : cm.methods()) {
                            m.findAttribute(java.lang.classfile.Attributes.code()).ifPresent(code ->
                                maxLocals.put(owner + "." + m.methodName().stringValue() + m.methodType().stringValue(), ((CodeAttribute) code).maxLocals())
                            );
                        }
                    } catch (RuntimeException ignored) {}
                }
            }
            return maxLocals.getOrDefault(key, 0);
        }
        Map<String, String[]> renamedDecl = new HashMap<>(); // class.name+desc (or class.field) -> {name, desc}
        Map<String, List<FinalOverrides.Copy>> copies = new HashMap<>(); // class -> game code copied into it
        Map<String, String> superHook = new HashMap<>(); // class.name+desc of a moved override -> what its super call to the game becomes: the hook's name, or "own:" + the class's renamed hook
        final Map<String, List<String>> mixinTargets; // mixin class -> target classes (old names)
        Map<String, Map<String, String>> raised = new TreeMap<>(); // mixin class -> name+desc (new names) of a target method the update moved to a superclass -> that class (MixinMembers.movedUp)
        final Map<String, String[]> accessors; // class.method+desc -> {Accessor|Invoker, value or null}
        final Set<String> shadowFields; // mixin class.field annotated @Shadow; its other fields are its own
        final Set<String> shadowMethods; // mixin class.method+desc annotated @Shadow or @Overwrite
        Map<String, String> shadowTargets = new HashMap<>(); // mixin class.field -> the target (old name) whose field the update broke
        Map<String, String> accessorTargets = new HashMap<>(); // class.method+desc -> the target's new name to write
        final Set<String> widened; // "owner.name" or "owner.name+desc" the mod's access transformer opens
        Set<String> unlinked = new TreeSet<>();
        Set<String> silent = new TreeSet<>(); // overrides the new release no longer calls: the mod loads, a hook is quiet
        final Set<String> skipped; // nested jars the loader does not load on the new release, each with why: left as they are
        Set<String> refused = new TreeSet<>(); // why a mixin handler did not follow its target (why), for the scoreboard
        final Set<String> data; // game ids the mod's data names that the release lacks (DataIds), when judged
        Map<String, Integer> changed = new TreeMap<>();
        String self; // the class being rewritten, and what a method added to it must respect
        boolean selfInterface;
        int selfVersion;
        final Map<String, RuleCode.Added> added = new LinkedHashMap<>(); // rule replacement + operands -> method added to self
        final Map<String, Boolean> subscribers; // @EventBusSubscriber class -> whether it names its bus
        final Map<String, List<String>> listeners; // class -> event types of its @SubscribeEvent methods (old names)
        final Set<String> toModBus; // subscriber classes whose annotation gets bus = MOD
        final Map<String, List<Object[]>> subscriberValues; // its other annotation values: {name, value} or {name, [desc, enum]...}
        final Map<String, List<EventBuses.Listener>> listenerMethods;
        final Map<String, List<EventBuses.Listener>> split; // mixed subscriber -> its mod-bus listeners, moved to a companion
        final Map<String, byte[]> bytes; // class -> its bytes as read, for what a method body reads
        final Map<String, MixinRetargets.Injector> injectors; // mixin class.handler+desc -> its @Inject, @Redirect...
        final Map<String, MixinRetargets.Injector> wraps; // mixin class.handler+desc -> its @WrapMethod's methods
        Map<String, String> retargets = new HashMap<>(); // class.handler+desc + " " + annotation string -> what is written instead
        Map<String, String[]> points = new HashMap<>(); // class.handler+desc + " " + an @At's value, target and ordinal -> those written instead
        Map<String, Map<String, String>> localNames = new HashMap<>(); // class.handler+desc -> a local's old name -> its new one
        Map<String, String[]> invokers = new HashMap<>(); // accessor.method+desc of an @Invoker or @Accessor a stand-in answers -> {target, name, desc} (old names)
        Map<String, String> movedMixins = new HashMap<>(); // mixin class -> the game class it now targets (StoodInMixins), new names
        Map<String, MixinRetargets.Adapter> adapters = new HashMap<>(); // class.handler+desc -> the handler re-declared for its target's new parameters
        Set<String> staticized = new HashSet<>(); // class.handler+desc of handlers made static, as their targets now are
        Map<String, Integer> argIndexes = new HashMap<>(); // class.handler+desc of a @ModifyArg -> the index its argument has in the call's new signature
        Map<String, List<Overrides.Bridge>> bridges = new HashMap<>(); // class -> methods added with a game method's new signature
        final Map<String, List<Overrides.Reference>> references; // class -> adapters its method references are made through
        Set<String> grants; // lines the port adds to the mod's access transformer (new names)
        boolean canWiden; // the loader reads this jar's access transformer
        final Set<String> kept; // name+desc of moved methods also kept as they were, for calls that cannot follow
        final Set<String> unmoved; // class.name+desc of bodies a call in them cannot be given its arguments
        final Map<String, Object[]> twins; // class.name+desc -> {parameter, new type, steps} (Sites.twin)
        final Map<String, Integer> requires; // mixin class -> its config's injectors.defaultRequire
        final Map<String, String[]> supers; // class -> {removed superclass (old name), what it extends now (new name)}
        final Set<String> foreign; // entries of classes built for another loader (otherLoader), left as they are
        final Set<String> modAnnotated; // classes annotated @Mod (recorded during read() to avoid EveryStart rescan)
        final Set<String> semanticallyUnchanged = new HashSet<>(); // entry keys where rewrite() made zero semantic edits
        boolean modAnnotatedReady;
        JarEntries.ByteNameSet touchableBytes = JarEntries.ByteNameSet.EMPTY;
        List<String> droppedBridges; // class names whose via-bridges failed in rewriteOrReport on a parallel view
        int lowered; // the Java this jar's classes were lowered to (lowerJava), 0 when the new release's Java runs them as they came

        Mod() {
            this.baseMod = null;
            this.classes = new HashMap<>();
            this.maxLocals = new java.util.concurrent.ConcurrentHashMap<>();
            this.maxLocalsLoaded = java.util.concurrent.ConcurrentHashMap.newKeySet();
            this.touchable = new HashSet<>();
            this.mixinTargets = new HashMap<>();
            this.accessors = new HashMap<>();
            this.shadowFields = new HashSet<>();
            this.shadowMethods = new HashSet<>();
            this.widened = new HashSet<>();
            this.skipped = new TreeSet<>();
            this.data = new TreeSet<>();
            this.subscribers = new HashMap<>();
            this.listeners = new HashMap<>();
            this.toModBus = new HashSet<>();
            this.subscriberValues = new HashMap<>();
            this.listenerMethods = new HashMap<>();
            this.split = new HashMap<>();
            this.bytes = new HashMap<>();
            this.injectors = new HashMap<>();
            this.wraps = new HashMap<>();
            this.references = new HashMap<>();
            this.grants = new TreeSet<>();
            this.kept = new HashSet<>();
            this.unmoved = new HashSet<>();
            this.twins = new LinkedHashMap<>();
            this.requires = new HashMap<>();
            this.supers = new HashMap<>();
            this.foreign = new HashSet<>();
            this.modAnnotated = new HashSet<>();
        }

        /** Zero-copy view of base for parallel per-class rewrite() or plan(): shares read-only maps, isolates per-class deltas. */
        private Mod(Mod base, boolean forRewrite, String singleClass) {
            this.baseMod = base;
            this.classes = base.classes;
            this.maxLocals = base.maxLocals;
            this.maxLocalsLoaded = base.maxLocalsLoaded;
            this.touchable = base.touchable;
            this.touchableBytes = base.touchableBytes;
            this.mixinTargets = base.mixinTargets;
            this.accessors = base.accessors;
            this.shadowFields = base.shadowFields;
            this.shadowMethods = base.shadowMethods;
            this.subscribers = base.subscribers;
            this.listeners = base.listeners;
            this.toModBus = base.toModBus;
            this.subscriberValues = base.subscriberValues;
            this.listenerMethods = base.listenerMethods;
            this.split = base.split;
            this.bytes = base.bytes;
            this.injectors = base.injectors;
            this.wraps = base.wraps;
            this.requires = base.requires;
            this.foreign = base.foreign;
            this.modAnnotated = base.modAnnotated;
            this.modAnnotatedReady = base.modAnnotatedReady;
            this.canWiden = base.canWiden;
            this.skipped = base.skipped;
            this.data = base.data;
            this.references = base.references;
            if (forRewrite) {
                this.renamedDecl = base.renamedDecl;
                this.copies = base.copies;
                this.superHook = base.superHook;
                this.raised = base.raised;
                this.shadowTargets = base.shadowTargets;
                this.accessorTargets = base.accessorTargets;
                this.invokers = base.invokers;
                this.localNames = base.localNames;
                this.widened = new LayeredSet<>(base.widened);
                this.refused = base.refused;
                this.retargets = base.retargets;
                this.points = base.points;
                this.movedMixins = base.movedMixins;
                this.adapters = base.adapters;
                this.staticized = base.staticized;
                this.argIndexes = base.argIndexes;
                this.bridges = base.bridges;
                this.grants = new TreeSet<>();
                this.kept = new LayeredSet<>(base.kept);
                this.unmoved = new HashSet<>();
                this.twins = new LinkedHashMap<>();
                this.supers = new HashMap<>();
            } else {
                this.widened = base.widened;
                this.grants = base.grants;
                this.kept = base.kept;
                this.unmoved = base.unmoved;
                this.twins = base.twins;
                this.supers = base.supers;
                List<Overrides.Bridge> existingBridges = base.bridges.get(singleClass);
                if (existingBridges != null) {
                    this.bridges.put(singleClass, new ArrayList<>(existingBridges));
                }
            }
        }

        static Mod rewriteView(Mod base) {
            return new Mod(base, true, null);
        }

        static Mod planView(Mod base, String singleClass) {
            return new Mod(base, false, singleClass);
        }

        void change(String kind) {
            changed.merge(kind, 1, Integer::sum);
        }
    }

    /**
     * An override the new release dropped leaves its class inheriting a method that changed higher up (26.4's
     * KeyBindsScreen no longer overrides extractRenderState, and Screen's now takes the graphics alone): the route map
     * records the change at the class that declares it, so the class that dropped its own follows the nearest such one.
     */
    static void inheritedMoves(GameDiff.Snap a, GameDiff.Snap b, Exposure.Route route) {
        Set<String> moved = new HashSet<>();
        for (String key : route.methods.keySet()) {
            moved.add(key.substring(key.lastIndexOf('.', key.indexOf('(')) + 1));
        }
        Map<String, String[]> inherited = new HashMap<>();
        for (GameDiff.Cls c : a.classes.values()) {
            for (var m : c.methods.entrySet()) {
                String signature = m.getKey();
                if (!moved.contains(signature) || route.methods.containsKey(c.name + "." + signature) || m.getValue().isStatic()
                    || (m.getValue().flags & Opcodes.ACC_PRIVATE) != 0 || signature.startsWith("<")) {
                    continue;
                }
                GameDiff.Cls now = b.classes.get(route.cls(c.name));
                if (now == null || now.methods.containsKey(m.getValue().name + route.desc(m.getValue().desc))) {
                    continue;
                }
                Deque<String> todo = new ArrayDeque<>();
                Set<String> seen = new HashSet<>();
                for (GameDiff.Cls k = c; k != null; k = todo.isEmpty() ? null : a.classes.get(todo.poll())) {
                    String[] entry = k == c ? null : route.methods.get(k.name + "." + signature);
                    if (entry != null) {
                        inherited.put(c.name + "." + signature, new String[] { null, entry[1], entry[2] });
                        break;
                    }
                    if (k.sup != null && seen.add(k.sup)) {
                        todo.add(k.sup);
                    }
                    for (String i : k.ifaces) {
                        if (seen.add(i)) {
                            todo.add(i);
                        }
                    }
                }
            }
        }
        route.methods.putAll(inherited);
    }

    /** a and b are the old and the new release (with their loader); map is GameDiff's route map between them. */
    JarPort(GameDiff.Snap a, GameDiff.Snap b, Path map) throws IOException {
        this.a = a;
        this.b = b;
        loader = b.loaderVersion != null ? "neoforge" : "fabric";
        to = b.version;
        loaderTo = b.loaderVersion;
        Map<String, Object> raw = Json.read(map);
        route = Exposure.Route.of(raw);
        inheritedMoves(a, b, route);
        // A library the new release no longer lists may still be there at run time (the loader brings ASM, for one): only
        // what changed inside a library both releases list is checked. A class gone from a library the new release still
        // lists is gone at run time (1.20.5's DataFixerUpper dropped DataResult.PartialResult).
        Set<String> listed = new HashSet<>();
        b.classes.libraries((name, artifact) -> {
            if (artifact != null) {
                listed.add(artifact);
            }
        });
        List<String> carried = new ArrayList<>();
        a.classes.libraries((name, artifact) -> {
            if (!b.classes.containsKey(name) && !listed.contains(artifact)) {
                carried.add(name);
            }
        });
        for (String name : carried) {
            b.classes.carry(name, a.classes);
            libraries.carried(name, a.classes.library(name));
        }
        classMap.putAll(route.classes);
        for (var e : route.classRewrites.entrySet()) {
            classMap.putIfAbsent(e.getKey(), e.getValue());
        }
        classMap.entrySet().removeIf(e -> e.getKey().equals(e.getValue()) || !b.classes.containsKey(e.getValue()));
        for (var e : classMap.entrySet()) {
            inverse.putIfAbsent(e.getValue(), e.getKey());
        }
        unlinkedGame = Exposure.Unlinked.of(raw);
        for (Object o : Json.array(raw.getOrDefault("rewrites", List.of()))) {
            var w = Json.object(o);
            String key = Exposure.Route.internal(Json.text(w, "owner", "")) + "." + Json.text(w, "from", "") + Json.text(w, "desc", "");
            if (Json.text(w, "to", "").isEmpty() && Json.text(w, "toOwner", "").isEmpty()) {
                removals.computeIfAbsent(key, k -> new ArrayList<>()).add(w);
            } else if (majority(w)) {
                rewrites.computeIfAbsent(key, k -> new ArrayList<>()).add(new Call(
                    Exposure.Route.internal(Json.text(w, "toOwner", "")), Json.text(w, "to", ""), Json.text(w, "newDesc", ""),
                    Boolean.TRUE.equals(w.get("newStatic"))
                ));
            }
        }
        for (Object o : Json.array(raw.getOrDefault("argDefaults", List.of()))) {
            var w = Json.object(o);
            if (majority(w)) {
                String key = Exposure.Route.internal(Json.text(w, "owner", "")) + "." + Json.text(w, "from", "") + Json.text(w, "desc", "");
                defaults.put(key, new Default(
                    new Call(Exposure.Route.internal(Json.text(w, "toOwner", "")), Json.text(w, "to", ""), Json.text(w, "newDesc", ""), false),
                    ((Number) w.get("index")).intValue(), Json.text(w, "value", "")
                ));
            }
        }
        for (Object o : Json.array(raw.getOrDefault("chains", List.of()))) {
            var w = Json.object(o);
            if (majority(w)) {
                String key = Exposure.Route.internal(Json.text(w, "owner", "")) + "." + Json.text(w, "from", "") + Json.text(w, "desc", "");
                chains.put(key, new Chain(Exposure.Route.internal(Json.text(w, "newOwner", "")), Json.text(w, "steps", "")));
            }
        }
        // What the game's own code computes in place of a member (GameDiff's Learner), applied as a rule's inClass is: on
        // any update of the port whose old member the release ported from has by that name (a mod names it so), and
        // compiled against the release ported to, so an expression a later update broke is refused, not written.
        for (Object o : Json.array(raw.getOrDefault("retyped", List.of()))) {
            var w = Json.object(o);
            String owner = Exposure.Route.internal(Json.text(w, "owner", ""));
            if (majority(w) && covers(Json.text(w, "step", ""), "")) {
                retypedCalls.computeIfAbsent(owner, k -> new ArrayList<>()).add(new RetypedCall(Json.text(w, "from", ""), Json.text(w, "desc", ""),
                    ((Number) w.get("at")).intValue(), Json.text(w, "as", ""), Json.text(w, "expr", "")));
            }
        }
        for (Object o : Json.array(raw.getOrDefault("learned", List.of()))) {
            var w = Json.object(o);
            String owner = Exposure.Route.internal(Json.text(w, "owner", "")), from = Json.text(w, "from", ""), desc = Json.text(w, "desc", "");
            String member = from.endsWith("=") ? from.substring(0, from.length() - 1) : from; // "name=": a write
            boolean named = desc.isEmpty() ? a.field(owner, member) != null : a.method(owner, from, desc) != null;
            if (w.get("then") != null) {
                if (majority(w) && named && covers(Json.text(w, "step", ""), "")) {
                    chain(w, owner, from, desc);
                }
                continue;
            }
            if (majority(w) && named && covers(Json.text(w, "step", ""), "") && Json.text(w, "expr", "").isEmpty()) {
                // A call the game removed with nothing in its place: dropped as a removal is, its operands still evaluated.
                removals.computeIfAbsent(owner + "." + from + desc, k -> new ArrayList<>()).add(w);
            } else if (majority(w) && named && covers(Json.text(w, "step", ""), "")) {
                fixes.computeIfAbsent(owner, k -> new ArrayList<>()).add(new Fix("game " + Json.text(w, "step", ""),
                    Pattern.compile(Pattern.quote(from)), desc.isEmpty() ? null : desc.substring(0, desc.indexOf(')') + 1), Json.text(w, "expr", ""),
                    w.get("when") == null ? null : Json.text(w, "when", "")));
            }
        }
    }

    final List<PortChains.Spec> pairs = new ArrayList<>();

    /** Whether owner (the mod's, the old release's or the JDK's) is an interface, for a call PortChains writes again; null if unknown. */
    Boolean interfaceIn(Map<String, byte[]> entries, String owner) {
        byte[] own = entries.get(owner + ".class");
        if (own != null) {
            return (new ClassReader(own).getAccess() & Opcodes.ACC_INTERFACE) != 0;
        }
        GameDiff.Cls c = a.classes.get(owner);
        c = c != null ? c : a.libraries.get(owner);
        if (c != null) {
            return (c.flags & Opcodes.ACC_INTERFACE) != 0;
        }
        try {
            return Class.forName(owner.replace('/', '.'), false, null).isInterface();
        } catch (ClassNotFoundException | LinkageError unknown) {
            return null;
        }
    }

    /**
     * Shallow worker clone of a fully configured template JarPort: shares read-only step data (rules, stand-ins,
     * dataStep, metadata platform tables, hierarchyChanged, hand-back maps) while keeping per-worker mutable maps
     * (classMap, inverse, route, verifier, standIn flags, libraries.used) isolated.
     */
    JarPort(JarPort template) {
        this.a = template.a;
        this.b = template.b;
        this.loader = template.loader;
        this.to = template.to;
        this.loaderTo = template.loaderTo;
        this.route = template.route.copy();
        this.unlinkedGame = template.unlinkedGame;
        this.classMap.putAll(template.classMap);
        this.inverse.putAll(template.inverse);
        this.removals.putAll(template.removals);
        this.rewrites.putAll(template.rewrites);
        this.defaults.putAll(template.defaults);
        this.chains.putAll(template.chains);
        this.retypedCalls.putAll(template.retypedCalls);
        this.fixes.putAll(template.fixes);
        this.superFixes.putAll(template.superFixes);
        this.pairs.addAll(template.pairs);
        this.libraries.classes.putAll(template.libraries.classes);
        this.libraries.packages.addAll(template.libraries.packages);
        this.standIn.standins.putAll(template.standIn.standins);
        this.standIn.narrowed.putAll(template.standIn.narrowed);
        this.standIn.answers.putAll(template.standIn.answers);
        this.standIn.befores.putAll(template.standIn.befores);
        this.olderJava.jdkStandins = template.olderJava.jdkStandins;
        this.modMetadata.platformIds = template.modMetadata.platformIds;
        this.modMetadata.platformAliases = template.modMetadata.platformAliases;
        this.modMetadata.packFormats = template.modMetadata.packFormats;
        this.modMetadata.languageRange = template.modMetadata.languageRange;
        this.runtimeNames = template.runtimeNames;
        this.between = template.between;
        this.origin = template.origin;
        this.dataOrigin = template.dataOrigin;
        this.portTo = template.portTo;
        this.decided = template.decided;
        this.dataStep = template.dataStep;
        this.loaderNames.originalsDir = template.loaderNames.originalsDir;
        this.loaderNames.in = template.loaderNames.in;
        this.loaderNames.out = template.loaderNames.out;
        this.loaderNames.handBackMissing = template.loaderNames.handBackMissing;
        this.cachedHierarchyChanged = template.cachedHierarchyChanged;
        this.cachedHierarchyChangedBytes = template.cachedHierarchyChangedBytes;
        this.cachedRuleOwners = template.cachedRuleOwners;
        this.cachedRewriteRelevant = template.cachedRewriteRelevant;
        this.cachedRewriteRelevantBytes = template.cachedRewriteRelevantBytes;
        this.cachedBeforeNameSet = template.cachedBeforeNameSet;
        this.cachedGoneInA = template.cachedGoneInA;
        this.cachedUnmakeableInA = template.cachedUnmakeableInA;
        this.cachedChangedInterfaces = template.cachedChangedInterfaces;
        this.cachedChangedInterfacesBytes = template.cachedChangedInterfacesBytes;
        this.cachedOwnSubclassesA = template.cachedOwnSubclassesA;
        this.cachedUniqueSuppliersB = template.cachedUniqueSuppliersB;
        this.cachedChainIndex = template.cachedChainIndex;
        this.cachedVerifierResolverA = template.cachedVerifierResolverA;
        this.cachedVerifierResolverB = template.cachedVerifierResolverB;
        this.descCache = template.descCache;
        this.oldDescCache = template.oldDescCache;
        this.overrides.suppliers = template.overrides.suppliers;
        this.retype.shared = template.retype.shared != null ? template.retype.shared : template.retype;
        this.routesDropped = template.routesDropped;
        this.links.declaringBy = template.links.declaringBy;
        this.links.declaringOwnBy = template.links.declaringOwnBy;
        this.links.libraryIn = template.links.libraryIn;
        this.ruleCode.parsed = template.ruleCode.parsed;
        this.pool = template.pool;
    }

    java.util.concurrent.ForkJoinPool pool; // shared step work-stealing pool for mega-jar intra-jar parallelism

    private volatile Set<String> cachedHierarchyChanged;
    private volatile JarEntries.ByteNameSet cachedHierarchyChangedBytes;
    private volatile Set<String> cachedRuleOwners;
    private volatile Set<String> cachedRewriteRelevant;
    private volatile JarEntries.ByteNameSet cachedRewriteRelevantBytes;
    private volatile JarEntries.ByteNameSet cachedBeforeNameSet;
    private volatile Set<String> cachedGoneInA;
    private volatile Set<String> cachedUnmakeableInA;
    private volatile Set<String> cachedChangedInterfaces;
    private volatile JarEntries.ByteNameSet cachedChangedInterfacesBytes;
    private volatile Map<String, List<String>> cachedOwnSubclassesA;
    private volatile Map<String, String[]> cachedUniqueSuppliersB;
    private volatile PortChains.Index cachedChainIndex;
    private volatile java.lang.classfile.ClassHierarchyResolver cachedVerifierResolverA;
    private volatile java.lang.classfile.ClassHierarchyResolver cachedVerifierResolverB;

    java.lang.classfile.ClassHierarchyResolver releaseVerifierResolverA() {
        java.lang.classfile.ClassHierarchyResolver r = cachedVerifierResolverA;
        if (r == null) {
            r = Exposure.releaseResolver(a);
            cachedVerifierResolverA = r;
        }
        return r;
    }

    java.lang.classfile.ClassHierarchyResolver releaseVerifierResolverB() {
        java.lang.classfile.ClassHierarchyResolver r = cachedVerifierResolverB;
        if (r == null) {
            r = Exposure.releaseResolver(b);
            cachedVerifierResolverB = r;
        }
        return r;
    }
    private static final String[] AMBIGUOUS_SUPPLIER = new String[0];
    Map<String, String> descCache = new java.util.concurrent.ConcurrentHashMap<>();
    Map<String, String> oldDescCache = new java.util.concurrent.ConcurrentHashMap<>();

    PortChains.Index chainIndex() {
        PortChains.Index idx = cachedChainIndex;
        if (idx == null) {
            idx = new PortChains.Index(pairs);
            cachedChainIndex = idx;
        }
        return idx;
    }

    /** Unique public static zero-arg game method in b returning desc ("()L...;"), indexed once across b.classes.own(). */
    String[] uniqueSupplierB(String zeroArgDesc) {
        Map<String, String[]> idx = cachedUniqueSuppliersB;
        if (idx == null) {
            idx = new HashMap<>();
            for (GameDiff.Cls c : b.classes.own()) {
                if (c.loader || c.library || (c.flags & Opcodes.ACC_PUBLIC) == 0) {
                    continue;
                }
                for (GameDiff.Meth m : c.methods.values()) {
                    if ((m.flags & (Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC)) == (Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC) && m.desc.startsWith("()L")) {
                        if (idx.containsKey(m.desc)) {
                            idx.put(m.desc, AMBIGUOUS_SUPPLIER);
                        } else {
                            idx.put(m.desc, new String[] { c.name, m.name, m.desc });
                        }
                    }
                }
            }
            cachedUniqueSuppliersB = idx;
        }
        String[] hit = idx.get(zeroArgDesc);
        return hit == AMBIGUOUS_SUPPLIER ? null : hit;
    }

    Set<String> unmakeableInA() {
        Set<String> u = cachedUnmakeableInA;
        if (u != null) {
            return u;
        }
        Set<String> built = new HashSet<>();
        int never = Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT;
        for (GameDiff.Cls ac : ownAndDiffLibraries(a.classes, b.classes)) {
            if ((ac.flags & never) == 0) {
                GameDiff.Cls bc = b.classes.get(cls(ac.name));
                if (bc != null && (bc.flags & never) != 0) {
                    built.add(ac.name);
                }
            }
        }
        for (String k : classMap.keySet()) {
            GameDiff.Cls ac = a.classes.get(k);
            if (ac != null && (ac.flags & never) == 0) {
                GameDiff.Cls bc = b.classes.get(cls(k));
                if (bc != null && (bc.flags & never) != 0) {
                    built.add(k);
                }
            }
        }
        cachedUnmakeableInA = built;
        return built;
    }

    /** Game/loader/diff-library interfaces in a that have at least one method absent under its old name+mapped desc in b. */
    Set<String> changedInterfaces() {
        Set<String> ci = cachedChangedInterfaces;
        if (ci != null) {
            return ci;
        }
        Set<String> built = new HashSet<>();
        List<GameDiff.Cls> candidates = new ArrayList<>(ownAndDiffLibraries(a.classes, b.classes));
        for (String k : classMap.keySet()) {
            GameDiff.Cls ac = a.classes.get(k);
            if (ac != null) {
                candidates.add(ac);
            }
        }
        for (GameDiff.Cls ac : candidates) {
            if ((ac.flags & Opcodes.ACC_INTERFACE) == 0) {
                continue;
            }
            String newName = cls(ac.name);
            for (GameDiff.Meth m : ac.methods.values()) {
                if (Exposure.declaring(b, newName, 'm', m.name, desc(m.desc)) == null) {
                    built.add(ac.name);
                    break;
                }
            }
        }
        cachedChangedInterfaces = built;
        return built;
    }

    /** Subclasses map over a.classes.own() (cached once; never forces lazy library jars). */
    Map<String, List<String>> ownSubclassesA() {
        Map<String, List<String>> s = cachedOwnSubclassesA;
        if (s != null) {
            return s;
        }
        Map<String, List<String>> built = new HashMap<>();
        for (GameDiff.Cls k : a.classes.own()) {
            indexSuper(built, k.name, k.sup, k.ifaces);
        }
        cachedOwnSubclassesA = built;
        return built;
    }

    Set<String> goneInA() {
        Set<String> g = cachedGoneInA;
        if (g != null) {
            return g;
        }
        Set<String> built = new HashSet<>();
        for (GameDiff.Cls ac : ownAndDiffLibraries(a.classes, b.classes)) {
            if (!b.classes.containsKey(cls(ac.name))) {
                built.add(ac.name);
            }
        }
        for (String k : classMap.keySet()) {
            if (a.classes.containsKey(k) && !b.classes.containsKey(cls(k))) {
                built.add(k);
            }
        }
        cachedGoneInA = built;
        return built;
    }

    JarEntries.ByteNameSet beforeNameSet() {
        JarEntries.ByteNameSet bs = cachedBeforeNameSet;
        if (bs != null) {
            return bs;
        }
        if (standIn.befores.isEmpty()) {
            cachedBeforeNameSet = JarEntries.ByteNameSet.EMPTY;
            return JarEntries.ByteNameSet.EMPTY;
        }
        Set<String> names = new HashSet<>();
        for (List<StandinClasses.Before> list : standIn.befores.values()) {
            for (StandinClasses.Before b : list) {
                names.add(b.name());
            }
        }
        bs = new JarEntries.ByteNameSet(names);
        cachedBeforeNameSet = bs;
        return bs;
    }

    JarEntries.ByteNameSet rewriteRelevantBytes() {
        JarEntries.ByteNameSet bs = cachedRewriteRelevantBytes;
        if (bs == null) {
            bs = new JarEntries.ByteNameSet(rewriteRelevant());
            cachedRewriteRelevantBytes = bs;
        }
        return bs;
    }

    JarEntries.ByteNameSet hierarchyChangedBytes() {
        JarEntries.ByteNameSet bs = cachedHierarchyChangedBytes;
        if (bs == null) {
            bs = new JarEntries.ByteNameSet(hierarchyChanged());
            cachedHierarchyChangedBytes = bs;
        }
        return bs;
    }

    JarEntries.ByteNameSet changedInterfacesBytes() {
        JarEntries.ByteNameSet bs = cachedChangedInterfacesBytes;
        if (bs == null) {
            bs = new JarEntries.ByteNameSet(changedInterfaces());
            cachedChangedInterfacesBytes = bs;
        }
        return bs;
    }

    private static boolean isExtensibleThirdPartyLib(GameDiff.Cls c) {
        return c.library && (c.flags & Opcodes.ACC_FINAL) == 0 && (c.flags & Opcodes.ACC_PUBLIC) != 0
            && !c.name.startsWith("com/mojang/") && !c.name.startsWith("net/minecraft/") && !c.name.startsWith("net/neoforged/");
    }

    private static List<GameDiff.Cls> ownAndDiffLibraries(GameDiff.Classes from, GameDiff.Classes other) {
        List<GameDiff.Cls> list = new ArrayList<>(from.own());
        for (String name : from.diffLibraryNames(other)) {
            GameDiff.Cls c = from.get(name);
            if (c != null) {
                list.add(c);
            }
        }
        return list;
    }

    /**
     * Exact subset of a.classes that actually changed (class/method/field added, removed, or flags/desc changed) or
     * has a route/rule/standin/chain, closed downward over subclasses in a.classes. Unchanged library classes
     * (SLF4J, Gson, Guava, fastutil, Netty, etc.) are excluded so canSkipRewrite skips ~80% of mod classes safely.
     */
    Set<String> rewriteRelevant() {
        if (cachedRewriteRelevant != null) {
            return cachedRewriteRelevant;
        }
        Set<String> rel = new HashSet<>(ruleOwners());
        rel.addAll(classMap.keySet());
        rel.addAll(route.classes.keySet());
        rel.addAll(route.classRewrites.keySet());
        for (String k : route.methods.keySet()) {
            int dot = k.lastIndexOf('.', k.indexOf('('));
            if (dot > 0) {
                rel.add(k.substring(0, dot));
            }
        }
        for (String k : route.fields.keySet()) {
            int dot = k.lastIndexOf('.');
            if (dot > 0) {
                rel.add(k.substring(0, dot));
            }
        }
        for (String k : route.rewrites) {
            int dot = k.lastIndexOf('.', k.indexOf('('));
            if (dot > 0) {
                rel.add(k.substring(0, dot));
            }
        }
        for (PortChains.Spec sp : pairs) {
            rel.add(sp.xOwner());
            rel.add(sp.yOwner());
        }
        Map<String, List<String>> children = new HashMap<>();
        // Inspect release-own classes + only library classes whose jar differs between a and b (avoids parsing 26k+ identical library classes).
        boolean thirdPartyLibChanged = false;
        for (GameDiff.Cls ac : ownAndDiffLibraries(a.classes, b.classes)) {
            indexSuper(children, ac.name, ac.sup, ac.ifaces);
            if (rel.contains(ac.name)) {
                continue;
            }
            GameDiff.Cls bc = b.classes.get(ac.name);
            if (bc == null || ac.flags != bc.flags || !Objects.equals(ac.sup, bc.sup) || !ac.ifaces.equals(bc.ifaces)
                || ac.methods.size() != bc.methods.size() || ac.fields.size() != bc.fields.size()) {
                rel.add(ac.name);
                thirdPartyLibChanged |= isExtensibleThirdPartyLib(ac);
                continue;
            }
            boolean diff = false;
            for (var me : ac.methods.entrySet()) {
                GameDiff.Meth bm = bc.methods.get(me.getKey());
                if (bm == null || me.getValue().flags != bm.flags) {
                    diff = true;
                    break;
                }
            }
            if (!diff) {
                for (var fe : ac.fields.entrySet()) {
                    GameDiff.Fld bf = bc.fields.get(fe.getKey());
                    if (bf == null || fe.getValue().flags != bf.flags || !fe.getValue().desc.equals(bf.desc)) {
                        diff = true;
                        break;
                    }
                }
            }
            if (diff) {
                rel.add(ac.name);
                thirdPartyLibChanged |= isExtensibleThirdPartyLib(ac);
            }
        }
        if (thirdPartyLibChanged) {
            // Rare: a third-party library itself changed; index unchanged library classes too for full downward closure.
            for (var e : a.classes.entrySet()) {
                GameDiff.Cls ac = e.getValue();
                if (ac.library && a.classes.sameLibraryJar(ac.name, b.classes)) {
                    indexSuper(children, ac.name, ac.sup, ac.ifaces);
                }
            }
        }
        closeDownward(rel, children);
        cachedRewriteRelevant = rel;
        return rel;
    }

    private static void indexSuper(Map<String, List<String>> children, String name, String sup, List<String> ifaces) {
        if (sup != null) {
            children.computeIfAbsent(sup, k -> new ArrayList<>()).add(name);
        }
        for (String iface : ifaces) {
            children.computeIfAbsent(iface, k -> new ArrayList<>()).add(name);
        }
    }

    private static void closeDownward(Set<String> set, Map<String, List<String>> children) {
        Deque<String> q = new ArrayDeque<>(set);
        while (!q.isEmpty()) {
            String cur = q.poll();
            for (String ch : children.getOrDefault(cur, List.of())) {
                if (set.add(ch)) {
                    q.add(ch);
                }
            }
        }
    }

    Set<String> ruleOwners() {
        if (cachedRuleOwners != null) {
            return cachedRuleOwners;
        }
        Set<String> owners = new HashSet<>();
        owners.addAll(fixes.keySet());
        owners.addAll(superFixes.keySet());
        owners.addAll(retypedCalls.keySet());
        owners.addAll(standIn.answers.keySet());
        owners.addAll(standIn.befores.keySet());
        owners.addAll(standIn.narrowed.keySet());
        for (String k : rewrites.keySet()) {
            int dot = k.indexOf('.');
            if (dot > 0) {
                owners.add(k.substring(0, dot));
            }
        }
        for (String k : removals.keySet()) {
            int dot = k.indexOf('.');
            if (dot > 0) {
                owners.add(k.substring(0, dot));
            }
        }
        for (String k : defaults.keySet()) {
            int dot = k.indexOf('.');
            if (dot > 0) {
                owners.add(k.substring(0, dot));
            }
        }
        for (String k : chains.keySet()) {
            int dot = k.indexOf('.');
            if (dot > 0) {
                owners.add(k.substring(0, dot));
            }
        }
        cachedRuleOwners = owners;
        return owners;
    }

    /** Classes in a or b whose (isInterface, sup) changed (or were added/removed), closed downward over subclasses. */
    Set<String> hierarchyChanged() {
        if (cachedHierarchyChanged != null) {
            return cachedHierarchyChanged;
        }
        Set<String> changed = new HashSet<>();
        Map<String, List<String>> children = new HashMap<>();
        boolean thirdPartyLibChanged = false;
        List<GameDiff.Cls> aList = ownAndDiffLibraries(a.classes, b.classes);
        aList.addAll(a.libraries.values());
        for (GameDiff.Cls ac : aList) {
            indexSuper(children, ac.name, ac.sup, List.of());
            GameDiff.Cls bc = b.classes.getOrDefault(ac.name, b.libraries.get(ac.name));
            if (bc == null || ((ac.flags & 0x0200) != 0) != ((bc.flags & 0x0200) != 0) || !Objects.equals(ac.sup, bc.sup)) {
                changed.add(ac.name);
                thirdPartyLibChanged |= isExtensibleThirdPartyLib(ac);
            }
        }
        List<GameDiff.Cls> bList = ownAndDiffLibraries(b.classes, a.classes);
        bList.addAll(b.libraries.values());
        for (GameDiff.Cls bc : bList) {
            indexSuper(children, bc.name, bc.sup, List.of());
            if (!a.classes.containsKey(bc.name) && !a.libraries.containsKey(bc.name)) {
                changed.add(bc.name);
            }
        }
        if (thirdPartyLibChanged) {
            for (GameDiff.Cls ac : a.classes.values()) {
                if (ac.library && a.classes.sameLibraryJar(ac.name, b.classes)) {
                    indexSuper(children, ac.name, ac.sup, List.of());
                }
            }
            for (GameDiff.Cls bc : b.classes.values()) {
                if (bc.library && b.classes.sameLibraryJar(bc.name, a.classes)) {
                    indexSuper(children, bc.name, bc.sup, List.of());
                }
            }
        }
        closeDownward(changed, children);
        cachedHierarchyChanged = changed;
        return changed;
    }

    /**
     * Two old members replaced together (GameDiff's chains): a stand-in static method of the first one's class, taking both
     * members' operands, is added to the old release with the learned expression as its replacement; PortChains rewrites
     * the mod's pair into a call of it before the class is read.
     */
    void chain(Map<String, Object> w, String owner, String from, String desc) {
        var then = Json.object(w.get("then"));
        String yOwner = Exposure.Route.internal(Json.text(then, "owner", "")), yName = Json.text(then, "from", ""), yDesc = Json.text(then, "desc", "");
        GameDiff.Cls xc = a.classes.get(owner);
        boolean field = desc.isEmpty();
        GameDiff.Fld f = field ? a.field(owner, from) : null;
        GameDiff.Meth m = field ? null : a.method(owner, from, desc);
        GameDiff.Meth y = a.method(yOwner, yName, yDesc);
        int at = then.get("at") instanceof Number n ? n.intValue() : 0;
        if (xc == null || y == null) {
            return;
        }
        boolean xStatic = field ? (f.flags & Opcodes.ACC_STATIC) != 0 : m.isStatic();
        boolean first = "first".equals(Json.text(w, "result", ""));
        StringBuilder params = new StringBuilder("(");
        if (at == -2) {
            // A late chain: X's operands, then Y's arguments (the value the new release takes where the object is made); the
            // stand-in gives what X gave, and Y, on the object later, only drops its argument (PortChains).
            if (field || y.isStatic() || m == null) {
                return;
            }
            if (!xStatic) {
                params.append('L').append(owner).append(';');
            }
            params.append(desc, 1, desc.indexOf(')')).append(yDesc, 1, yDesc.indexOf(')')).append(')');
            String fake = from + "+" + yName + "+late", fakeDesc = params + desc.substring(desc.indexOf(')') + 1);
            registerChainFix(xc, w, owner, fake, params.toString(), fakeDesc);
            pairs.add(new PortChains.Spec('m', xStatic, owner, from, desc, yOwner, yName, yDesc, false, -2, false, fake, fakeDesc,
                (xc.flags & Opcodes.ACC_INTERFACE) != 0));
            return;
        }
        if (at < 0) {
            // A sibling: Y on X's receiver, with X's value (kept in a local) passed after Y's receiver.
            if (field || y.isStatic() || xStatic) {
                return;
            }
            params.append('L').append(yOwner).append(';').append(desc.substring(desc.indexOf(')') + 1)).append(yDesc, 1, yDesc.indexOf(')')).append(')');
            String fake = from + "+" + yName + "+r", fakeDesc = params + yDesc.substring(yDesc.indexOf(')') + 1);
            registerChainFix(xc, w, owner, fake, params.toString(), fakeDesc);
            pairs.add(new PortChains.Spec('m', false, owner, from, desc, yOwner, yName, yDesc, false, -1, false, fake, fakeDesc,
                (xc.flags & Opcodes.ACC_INTERFACE) != 0));
            return;
        }
        if (!xStatic) {
            params.append('L').append(owner).append(';');
        }
        if (!field) {
            params.append(desc, 1, desc.indexOf(')'));
        }
        List<Type> yOps = new ArrayList<>();
        if (!y.isStatic()) {
            yOps.add(Type.getObjectType(yOwner));
        }
        yOps.addAll(List.of(Type.getArgumentTypes(yDesc)));
        if (at >= yOps.size()) {
            return;
        }
        for (int i = 0; i < yOps.size(); i++) {
            if (i != at) {
                params.append(yOps.get(i).getDescriptor());
            }
        }
        params.append(')');
        String result = first ? (field ? f.desc : desc.substring(desc.indexOf(')') + 1)) : yDesc.substring(yDesc.indexOf(')') + 1);
        String fake = from + "+" + yName + (at == 0 ? "" : "+" + at), fakeDesc = params + result;
        registerChainFix(xc, w, owner, fake, params.toString(), fakeDesc);
        pairs.add(new PortChains.Spec(field ? 'f' : 'm', xStatic, owner, from, desc, yOwner, yName, yDesc, y.isStatic(), at, first, fake, fakeDesc,
            (xc.flags & Opcodes.ACC_INTERFACE) != 0));
    }

    private void registerChainFix(GameDiff.Cls xc, Map<String, Object> w, String owner, String fake, String params, String fakeDesc) {
        xc.methods.put(fake + fakeDesc, new GameDiff.Meth(xc, fake, fakeDesc, Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC));
        fixes.computeIfAbsent(owner, k -> new ArrayList<>()).add(new Fix("game chain " + Json.text(w, "step", ""), Pattern.compile(Pattern.quote(fake)),
            params, Json.text(w, "expr", "")));
    }

    /**
     * A call whose operand at ($0 its receiver) was a parameter the game retyped, and what the game's own code wrote in its
     * place with that operand as the new type (GameDiff.Retyped): font.draw(pose, ...) -> $1.drawString($0, ...).
     */
    record RetypedCall(String name, String desc, int at, String as, String expr) {}

    final Map<String, List<RetypedCall>> retypedCalls = new HashMap<>(); // owner (old names) -> calls

    /** A replacement the game's own code shows in more than half of the places it changed. */
    static boolean majority(Map<String, Object> w) {
        Object votes = w.get("votes"), of = w.get("of");
        return !(votes instanceof Number v) || !(of instanceof Number n) || v.intValue() * 2 > n.intValue();
    }

    /** A call in the new release's names. */
    record Call(String owner, String name, String desc, boolean isStatic) {}

    /** A parameter the game added, and the one value its own code passes there ("a.b.C::m", "a.b.C.FIELD", "a.b.C.m()"). */
    record Default(Call to, int index, String value) {}

    /** What replaces a member read from the same receiver: "f:name" and "m:name" steps; the last takes the old call's arguments. */
    record Chain(String newOwner, String steps) {}

    final Map<String, List<Call>> rewrites = new HashMap<>(); // owner.name+desc (old names) -> calls the game's code switched to
    final Map<String, Default> defaults = new HashMap<>();
    final Map<String, Chain> chains = new HashMap<>(); // owner.name+desc, or owner.name for a field

    /**
     * What a port holds whatever its workers. The releases: one small mod ported Fabric 1.20.1 -> 26.3 peaked at 1.4 GB
     * after collections (the step's releases, the next one read ahead, their code; 0.8 GB live for 1.20.1 -> 1.19.4).
     * The jars: each is kept between steps as its files, uncompressed (Fabric 1.20.1's 150 mods: 540 MB of jars, 834 MB
     * of files), and written as its last step ends. Measured live (2026-11-25, 1.20.1 -> 1.19.4): 2.6 GB with 1 worker.
     */
    static final long RELEASES_HEAP = 1536L << 20;
    static final long JAR_HEAP = 2;
    /**
     * Room per worker for the mod it is porting: live heap grew about 300 MB a worker on Fabric 1.20.1 -> 1.19.4 (2.6 GB
     * with 1, 3.5 GB with 4, the four biggest jars at once), and 4 workers left 1.3 GB spent 77 s in collections and 8
     * workers left 3.3 GB spent 29 s, as long as 4 with 6 GB to spare.
     */
    static final long PORT_WORKER = 400L << 20;

    /**
     * --report-only: only the report is read (bench/exposure.py jars of every mod, which deleted the 150 jars it had
     * written): each jar is ported, zipped and hashed as ever, so its row is the same, and never written to disk.
     */
    static boolean REPORT_ONLY;

    /**
     * Where a port's time goes, by stage, summed over the threads that ran it (a step's workers run side by side, so a
     * stage's seconds can be more than the wall time): read into the report's "stages" and printed on stderr as each step
     * ends, so a slow port says which part is slow while it runs instead of one number for the whole process.
     */
    static final class Stages {
        static final Map<String, java.util.concurrent.atomic.LongAdder> NANOS = new java.util.concurrent.ConcurrentHashMap<>();
        static final long STARTED = System.nanoTime();

        /** Adds the time since started (a System.nanoTime) to stage. */
        static void add(String stage, long started) {
            NANOS.computeIfAbsent(stage, k -> new java.util.concurrent.atomic.LongAdder()).add(System.nanoTime() - started);
        }

        static final Map<String, java.util.concurrent.atomic.LongAdder> COUNTS = new java.util.concurrent.ConcurrentHashMap<>();
        static final Map<String, java.util.concurrent.atomic.LongAdder> BYTES_IN = new java.util.concurrent.ConcurrentHashMap<>();
        static final Map<String, java.util.concurrent.atomic.LongAdder> BYTES_OUT = new java.util.concurrent.ConcurrentHashMap<>();
        static final Map<String, java.util.concurrent.atomic.LongAdder> ITEMS = new java.util.concurrent.ConcurrentHashMap<>();
        static final Map<String, Double> JARS = new java.util.concurrent.ConcurrentHashMap<>();
        static final String RUN_ID = "jarport-" + Long.toString(System.currentTimeMillis(), 36) + "-" + ProcessHandle.current().pid();

        /** Counts one more of what (a second port kept, a verifier round ...). */
        static void count(String what) {
            COUNTS.computeIfAbsent(what, k -> new java.util.concurrent.atomic.LongAdder()).increment();
        }

        static void bytes(String stage, long in, long out, long items) {
            if (in > 0) {
                BYTES_IN.computeIfAbsent(stage, k -> new java.util.concurrent.atomic.LongAdder()).add(in);
            }
            if (out > 0) {
                BYTES_OUT.computeIfAbsent(stage, k -> new java.util.concurrent.atomic.LongAdder()).add(out);
            }
            if (items > 0) {
                ITEMS.computeIfAbsent(stage, k -> new java.util.concurrent.atomic.LongAdder()).add(items);
            }
        }

        static double processCpuSeconds() {
            var os = java.lang.management.ManagementFactory.getOperatingSystemMXBean();
            if (os instanceof com.sun.management.OperatingSystemMXBean sun) {
                long ns = sun.getProcessCpuTime();
                if (ns >= 0) {
                    return ns / 1e9;
                }
            }
            return 0.0;
        }

        static double peakMb() {
            long peak = 0;
            for (var pool : java.lang.management.ManagementFactory.getMemoryPoolMXBeans()) {
                var u = pool.getPeakUsage();
                if (u != null && u.getUsed() > 0) {
                    peak += u.getUsed();
                }
            }
            return peak / (1024.0 * 1024.0);
        }

        /** Emits permanent JSONL stage records to $MMT_PERF_LOG or .runs/perf/stages.jsonl (never throws). */
        static void flushJsonl(String cmd, long totalBytesIn, long totalBytesOut, int totalItems) {
            try {
                String env = System.getenv("MMT_PERF_LOG");
                Path log = env != null && !env.isBlank() ? Path.of(env) : Path.of(".runs", "perf", "stages.jsonl");
                Files.createDirectories(log.toAbsolutePath().getParent());
                double cpuS = Math.round(processCpuSeconds() * 1000.0) / 1000.0;
                double peak = Math.round(peakMb() * 10.0) / 10.0;
                String ts = java.time.Instant.now().toString();
                StringBuilder sb = new StringBuilder();
                List<String> keys = new ArrayList<>(NANOS.keySet());
                Collections.sort(keys);
                for (String k : keys) {
                    String trimmed = k.trim();
                    String parent = k.startsWith("  ") ? "jar port (all of it)" : "total";
                    double ms = Math.round(NANOS.get(k).sum() / 1e5) / 10.0;
                    long bi = BYTES_IN.containsKey(k) ? BYTES_IN.get(k).sum() : 0L;
                    long bo = BYTES_OUT.containsKey(k) ? BYTES_OUT.get(k).sum() : 0L;
                    long it = ITEMS.containsKey(k) ? ITEMS.get(k).sum() : 0L;
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("run", RUN_ID);
                    row.put("cmd", cmd);
                    row.put("stage", trimmed);
                    row.put("parent", parent);
                    row.put("ms", ms);
                    row.put("bytes_in", bi);
                    row.put("bytes_out", bo);
                    row.put("items", it);
                    row.put("cpu_s", Math.round((ms / 1000.0) * 1000.0) / 1000.0);
                    row.put("peak_mb", peak);
                    row.put("ts", ts);
                    sb.append(Json.write(row)).append('\n');
                }
                Map<String, Object> total = new LinkedHashMap<>();
                total.put("run", RUN_ID);
                total.put("cmd", cmd);
                total.put("stage", "total");
                total.put("ms", Math.round((System.nanoTime() - STARTED) / 1e5) / 10.0);
                total.put("bytes_in", totalBytesIn);
                total.put("bytes_out", totalBytesOut);
                total.put("items", totalItems);
                total.put("cpu_s", cpuS);
                total.put("peak_mb", peak);
                total.put("ts", ts);
                sb.append(Json.write(total)).append('\n');
                Files.writeString(log, sb.toString(), StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (Throwable ignored) {
                // Never fail a port on perf logging.
            }
        }

        /** Adds the seconds since started to one jar's port, for the slowest jars. */
        static void jar(String name, long started) {
            JARS.merge(name, (System.nanoTime() - started) / 1e9, Double::sum);
        }

        /** Each stage's seconds (one decimal), each count, and the ten slowest jars' seconds. */
        static Map<String, Object> seconds() {
            Map<String, Object> out = new TreeMap<>();
            NANOS.forEach((k, v) -> out.put(k, Math.round(v.sum() / 1e8) / 10.0));
            COUNTS.forEach((k, v) -> out.put("count: " + k, v.sum()));
            JARS.entrySet().stream().sorted(Map.Entry.<String, Double>comparingByValue().reversed()).limit(10)
                .forEach(e -> out.put("jar: " + e.getKey(), Math.round(e.getValue() * 10) / 10.0));
            return out;
        }

        static void say(String text) {
            System.err.printf("[JarPort %6.1f s] %s%n", (System.nanoTime() - STARTED) / 1e9, text);
        }
    }

    public static void main(String[] args) throws Exception {
        String from = null, to = null, out = null, loader = null, report = null, book = null, chain = null, plan = null, dataFrom = null, changedStandins = null;
        boolean runtime = false, hopsOnly = false;
        Path originalsDir = null;
        List<String> via = new ArrayList<>(), maps = new ArrayList<>();
        List<Path> jars = new ArrayList<>();
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--runtime-names" -> runtime = true;
                case "--report-only" -> REPORT_ONLY = true;
                case "--from" -> from = args[++i];
                case "--to" -> to = args[++i];
                case "--via" -> via.addAll(Arrays.stream(args[++i].split(",")).filter(v -> !v.isBlank()).toList());
                case "--map" -> maps.add(args[++i]);
                case "--hops" -> hopsOnly = true;
                case "--chain" -> chain = args[++i];
                case "--out" -> out = args[++i];
                case "--loader" -> loader = args[++i];
                case "--report" -> report = args[++i];
                case "--fixes" -> book = args[++i];
                case "--cache" -> VersionMap.cache = Path.of(args[++i]).toAbsolutePath();
                case "--originals" -> originalsDir = Path.of(args[++i]);
                case "--plan" -> plan = args[++i];
                case "--data-from" -> dataFrom = args[++i];
                case "--affected" -> changedStandins = args[++i];
                default -> jars.add(Path.of(args[i]));
            }
        }
        if (changedStandins != null) {
            if (from == null || to == null || maps.size() != 1 || book == null) {
                System.err.println("usage: JarPort --affected OLD/CLASS,... --from V --to V --map route.json --fixes knowledge/fixes.json [--loader neoforge|fabric] IN.jar ...");
                System.exit(2);
            }
            List<String> changed = Arrays.stream(changedStandins.split(",")).filter(v -> !v.isBlank()).toList();
            System.out.println(Json.write(affected(from, to, maps.get(0), loader, book, changed, jars)));
            long totalIn = 0;
            for (Path j : jars) {
                if (Files.isRegularFile(j)) {
                    totalIn += Files.size(j);
                }
            }
            Stages.flushJsonl("jarport-affected", totalIn, 0, jars.size());
            return;
        }
        if (hopsOnly) {
            if (chain == null || book == null) {
                System.err.println("usage: JarPort --hops --chain V1,V2,... --fixes knowledge/fixes.json [--loader neoforge|fabric]");
                System.exit(2);
            }
            System.out.println(String.join(",", hops(List.of(chain.split(",")), Path.of(book).resolveSibling("standins"), loader == null ? "" : loader)));
            return;
        }
        List<Target> targets = new ArrayList<>();
        if (plan != null) {
            for (Object o : Json.array(Json.read(Path.of(plan)).get("ports"))) {
                Map<String, Object> t = Json.object(o);
                List<String> stops = new ArrayList<>();
                stops.add(from);
                for (Object v : Json.array(t.getOrDefault("via", List.of()))) {
                    stops.add(v.toString());
                }
                stops.add(Json.text(t, "to", ""));
                targets.add(new Target(stops, Json.array(t.get("maps")).stream().map(Object::toString).toList(), Path.of(Json.text(t, "out", "")),
                    t.get("report") == null ? null : Json.text(t, "report", "")));
            }
        } else if (to != null && out != null) {
            List<String> stops = new ArrayList<>();
            stops.add(from);
            stops.addAll(via);
            stops.add(to);
            targets.add(new Target(stops, maps, Path.of(out), report));
        }
        if (from == null || targets.isEmpty() || jars.isEmpty() || targets.stream().anyMatch(t -> t.maps().size() != t.stops().size() - 1)) {
            System.err.println("usage: JarPort --from V [--via V,...] --to V --map route.json (one per step) [--loader neoforge|fabric] [--runtime-names] [--fixes knowledge/fixes.json] [--data-from V] --out OUT.jar|DIR [--report R.json] IN.jar ...");
            System.err.println("       JarPort --from V --plan PLAN.json ... IN.jar ...   (PLAN: {\"ports\": [{\"to\", \"via\", \"maps\", \"out\", \"report\"}, ...]}, ports that share their steps before the last)");
            System.exit(2);
        }
        portAll(targets, jars, loader, runtime, book, originalsDir, dataFrom);
        long totalIn = 0;
        for (Path j : jars) {
            if (Files.isRegularFile(j)) {
                totalIn += Files.size(j);
            }
        }
        Stages.flushJsonl("jarport", totalIn, Stages.BYTES_OUT.values().stream().mapToLong(java.util.concurrent.atomic.LongAdder::sum).sum(), jars.size());
    }

    /**
     * The jars whose port of one step from..to an edit of some of its stand-ins can change, for a run that ports only those
     * (bench/exposure.py jars --affected) after a whole run. changed: the old classes whose stand-in files were added,
     * edited or removed. A stand-in reaches a port only through the old class it stands in for: the class map moves that
     * class, its methods answer that class's members (a member a mod reaches through a subclass resolves to it), a mixin
     * names it as a target, and a port carries the stand-ins its rewritten code names (bundle), with the stand-ins those
     * name. The release holds stand-ins as library classes, which no search over the game's own classes reads
     * (Overrides.supplier). So a jar can change only if its classes or files name a changed class, a stand-in that uses
     * one, or a subclass of either in the old release, or it carries stand-ins of an earlier port (Linking reads the
     * release's packages, stand-ins' included). Where a changed stand-in is one of the update's stand-in types, every jar
     * carrying the types jar (StandinClasses.typesJar, the same for every mod) changes too: typesChanged says so, and the
     * caller adds the mods whose last port carried it. Returns {closure, typesChanged, affected: jar file names}.
     */
    static Map<String, Object> affected(String from, String to, String map, String loader, String book, List<String> changed, List<Path> jars) throws Exception {
        var nowFut = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            try {
                return Exposure.snap(to, loader, false);
            } catch (Exception e) {
                throw new java.util.concurrent.CompletionException(e);
            }
        });
        GameDiff.Snap was = Exposure.snap(from, loader, false);
        GameDiff.Snap now;
        try {
            now = nowFut.join();
        } catch (java.util.concurrent.CompletionException e) {
            throw e.getCause() instanceof Exception ex ? ex : e;
        }
        return affected(was, now, map, loader, book, changed, jars);
    }

    /** affected, on the releases was (from) and now (to) as read. */
    static Map<String, Object> affected(GameDiff.Snap was, GameDiff.Snap now, String map, String loader, String book, List<String> changed, List<Path> jars) throws Exception {
        String from = was.version;
        String to = now.version;
        JarPort port = new JarPort(was, now, Path.of(map));
        if (loader != null) {
            port.loader = loader;
        }
        port.fixes(Path.of(book));
        Stages.say("--affected: releases read, stand-ins compiled");
        // The changed classes, and every stand-in that names one (its code calls or is the changed one).
        Set<String> closure = new TreeSet<>(changed);
        for (boolean grew = true; grew; ) {
            grew = false;
            for (var e : port.standIn.standins.entrySet()) {
                String old = e.getKey().substring(StandinClasses.STANDIN.length());
                if (closure.contains(old)) {
                    continue;
                }
                String text = new String(e.getValue(), StandardCharsets.ISO_8859_1);
                if (closure.stream().anyMatch(c -> text.contains(StandinClasses.STANDIN + c))) {
                    closure.add(old);
                    grew = true;
                }
            }
        }
        boolean typesChanged = false;
        for (String type : port.standIn.standinTypes()) {
            String old = type.substring(StandinClasses.STANDIN.length());
            typesChanged |= closure.contains(old) || closure.contains(old.contains("$") ? old.substring(0, old.indexOf('$')) : old);
        }
        for (String c : closure) {
            // A removed stand-in may have been a type, and an edited one for a class the new release lacks may have been
            // one before the edit, or stopped being one (StandinClasses.standinTypes): the types jar every carrier holds changed.
            String outer = c.contains("$") ? c.substring(0, c.indexOf('$')) : c;
            typesChanged |= !port.standIn.standins.containsKey(StandinClasses.STANDIN + c) || !now.classes.containsKey(outer);
        }
        // Every old class that is or extends one of them (superclasses and interfaces, in the old release).
        // When every class in closure is one of was's own (game/loader), no library class can extend them, so skip reading 27k library classes.
        Set<String> named = new HashSet<>(closure);
        Map<String, Boolean> reaches = new HashMap<>();
        boolean allOwn = !closure.isEmpty();
        for (String c : closure) {
            if (!was.classes.own(c)) {
                allOwn = false;
                break;
            }
        }
        if (allOwn) {
            for (GameDiff.Cls cls : was.classes.own()) {
                if (reaches(was, cls.name, closure, reaches, new HashSet<>())) {
                    named.add(cls.name);
                }
            }
        } else {
            for (String c : was.classes.keySet()) {
                if (reaches(was, c, closure, reaches, new HashSet<>())) {
                    named.add(c);
                }
            }
        }
        Stages.say("--affected: " + closure.size() + " stand-ins reached, " + named.size() + " old classes named; reading the jars ...");
        boolean obfuscated = "fabric".equals(loader) && compareVersions(from, UNOBFUSCATED) < 0;
        // Each package root the names start with (net/minecraft/, com/mojang/ ...), in both spellings: a file is searched for
        // these first, and a name read only where one starts, so a texture or a sound costs one pass of a byte search.
        Set<String> roots = new TreeSet<>();
        for (String c : named) {
            int first = c.indexOf('/');
            int second = first < 0 ? -1 : c.indexOf('/', first + 1);
            String root = second < 0 ? c : c.substring(0, second + 1);
            roots.add(root);
            roots.add(root.replace('/', '.'));
        }
        List<JarEntries.Needle> marks = roots.stream().map(JarEntries.Needle::new).toList();
        List<String> hit = java.util.Collections.synchronizedList(new ArrayList<>());
        jars.parallelStream().forEach(jar -> {
            try {
                if (names(jar, jar.getFileName().toString(), named, marks, obfuscated)) {
                    hit.add(jar.getFileName().toString());
                }
            } catch (IOException | RuntimeException unreadable) {
                // A jar this cannot read is one its port may fail on as well: it is ported again.
                hit.add(jar.getFileName().toString());
            }
        });
        hit.sort(null);
        Stages.say("--affected: " + hit.size() + " of " + jars.size() + " jars name one");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("closure", new ArrayList<>(closure));
        out.put("typesChanged", typesChanged);
        out.put("named", named.size());
        out.put("affected", hit);
        return out;
    }

    /** Whether c is one of targets or extends or implements one, in release s. */
    static boolean reaches(GameDiff.Snap s, String c, Set<String> targets, Map<String, Boolean> known, Set<String> walking) {
        if (c == null) {
            return false;
        }
        if (targets.contains(c)) {
            return true;
        }
        Boolean k = known.get(c);
        if (k != null) {
            return k;
        }
        GameDiff.Cls cls = s.classes.get(c);
        if (cls == null || !walking.add(c)) {
            return false;
        }
        boolean r = reaches(s, cls.sup, targets, known, walking);
        for (String i : cls.ifaces) {
            r = r || reaches(s, i, targets, known, walking);
        }
        known.put(c, r);
        return r;
    }

    static final JarEntries.Needle STANDIN_NEEDLE = new JarEntries.Needle(StandinClasses.STANDIN);

    /** Streaming Path-based variant of names() using ZipFile central directory to skip passive assets and short-circuit on first hit. */
    static boolean names(Path jar, String name, Set<String> named, List<JarEntries.Needle> marks, boolean obfuscated) throws IOException {
        List<String> nestedNames = null;
        List<byte[]> nestedJars = null;
        try (java.util.zip.ZipFile zf = new java.util.zip.ZipFile(jar.toFile())) {
            java.util.Enumeration<? extends java.util.zip.ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                java.util.zip.ZipEntry e = en.nextElement();
                if (e.isDirectory()) {
                    continue;
                }
                String n = e.getName();
                if (JarEntries.isPassive(n)) {
                    continue;
                }
                byte[] data = JarEntries.readSizedEntry(zf, e);
                if (n.endsWith(".jar")) {
                    if (nestedJars == null) {
                        nestedNames = new ArrayList<>();
                        nestedJars = new ArrayList<>();
                    }
                    nestedNames.add(n);
                    nestedJars.add(data);
                    continue;
                }
                if (obfuscated && n.endsWith(".class") && LoaderNames.INTERMEDIARY_NEEDLE.indexIn(data) >= 0) {
                    return true;
                }
                if (dataMatchesAffected(data, named, marks)) {
                    return true;
                }
            }
        }
        if (nestedJars != null) {
            for (int i = 0; i < nestedJars.size(); i++) {
                if (names(nestedJars.get(i), name + "!" + nestedNames.get(i), named, marks, obfuscated)) {
                    return true;
                }
            }
        }
        return false;
    }

    static boolean names(byte[] jar, String name, Set<String> named, List<JarEntries.Needle> marks, boolean obfuscated) throws IOException {
        return namesIn(JarEntries.entries(jar, name, new HashMap<>()), name, named, marks, obfuscated);
    }

    private static boolean dataMatchesAffected(byte[] data, Set<String> named, List<JarEntries.Needle> marks) {
        if (STANDIN_NEEDLE.indexIn(data) >= 0) {
            return true;
        }
        for (JarEntries.Needle mark : marks) {
            for (int at = mark.indexIn(data, 0); at >= 0; at = mark.indexIn(data, at + 1)) {
                int end = at;
                while (end < data.length && nameByte(data[end])) {
                    end++;
                }
                if (named(new String(data, at, end - at, StandardCharsets.ISO_8859_1).replace('.', '/'), named)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean namesIn(Map<String, byte[]> entries, String name, Set<String> named, List<JarEntries.Needle> marks, boolean obfuscated) throws IOException {
        if (obfuscated && LoaderNames.intermediary(entries)) {
            return true;
        }
        for (var e : entries.entrySet()) {
            byte[] data = e.getValue();
            if (e.getKey().endsWith(".jar")) {
                if (names(data, name + "!" + e.getKey(), named, marks, obfuscated)) {
                    return true;
                }
                continue;
            }
            if (dataMatchesAffected(data, named, marks)) {
                return true;
            }
        }
        return false;
    }

    /** A byte a class name, written internal or dotted, can hold. */
    static boolean nameByte(byte b) {
        return b >= 'a' && b <= 'z' || b >= 'A' && b <= 'Z' || b >= '0' && b <= '9' || b == '_' || b == '$' || b == '/' || b == '.';
    }

    /** Whether t, any part of it up to a '/' (a member after the class), or its outer class is in named. */
    static boolean named(String t, Set<String> named) {
        for (int i = t.indexOf('/'); i >= 0; i = t.indexOf('/', i + 1)) {
            if (outer(t.substring(0, i), named)) {
                return true;
            }
        }
        return outer(t, named);
    }

    static boolean outer(String c, Set<String> named) {
        int dollar = c.indexOf('$');
        return named.contains(c) || dollar > 0 && named.contains(c.substring(0, dollar));
    }

    /** One port of a plan: the releases it stops at (the first the release ported from), each step's route map, and where its jars and report go. */
    record Target(List<String> stops, List<String> maps, Path out, String report) {
        String to() {
            return stops.get(stops.size() - 1);
        }
    }

    /**
     * Ports the jars to every target of a plan in one process. The targets share every step before their last (a port to
     * a later release passes the stops of a port to an earlier one: JarPort.hops), so those steps run once, as one trunk,
     * and each target branches off it with its own last step: the most-used release's mods ported to every release
     * after it took one step per release instead of one per release times the releases before it. A branch reads its
     * own copy of its release and of every result before it, so what one target's last step adds is never seen by
     * another, and each target's jars and report are what a port to it alone writes. A jar whose nested jars the port
     * carries differ by target (bundleChoices: a bundle of one module per release) is ported to each target on its own,
     * as its very first step already depends on the release the port ends at.
     */
    static void portAll(List<Target> targets, List<Path> jars, String loader, boolean runtime, String book, Path originalsDir, String dataFrom) throws Exception {
        List<Path> apart = new ArrayList<>(), shared = new ArrayList<>();
        for (Path jar : jars) {
            (targets.size() > 1 && !sameChoices(jar, targets, loader) ? apart : shared).add(jar);
        }
        // Each ported jar is written as its last step ends, not held until every jar is ported.
        Map<Target, Boolean> folders = new HashMap<>();
        for (Target t : targets) {
            boolean folder = jars.size() > 1 || Files.isDirectory(t.out());
            if (folder) {
                Files.createDirectories(t.out());
            }
            folders.put(t, folder);
        }
        java.util.function.BiFunction<Target, Path, Path> dest = (t, jar) -> folders.get(t) ? t.out().resolve(jar.getFileName().toString()) : t.out();
        Map<Target, Trunk> own = new HashMap<>();
        if (!apart.isEmpty()) {
            for (Target t : targets) {
                portTrunk(List.of(t), apart, loader, runtime, book, originalsDir, dataFrom, dest, own::put);
            }
        }
        java.util.function.BiConsumer<Target, Trunk> written = (t, state) -> {
            if (own.containsKey(t)) {
                state.add(own.get(t));
            }
            try {
                write(t, jars, state, loader, jar -> dest.apply(t, jar));
            } catch (IOException failed) {
                throw new java.io.UncheckedIOException(failed);
            }
        };
        if (shared.isEmpty()) {
            targets.forEach(t -> written.accept(t, new Trunk()));
        } else {
            portTrunk(targets, shared, loader, runtime, book, originalsDir, dataFrom, dest, written);
        }
    }

    /** Whether the port carries the same nested jars of jar to every target (bundleChoices); a jar it cannot read is shared, and its port says why. */
    static boolean sameChoices(Path jar, List<Target> targets, String loader) {
        if (!"fabric".equals(loader)) {
            return true;
        }
        try {
            byte[] bytes = Files.readAllBytes(jar);
            String name = jar.getFileName().toString();
            Map<String, Map<String, String>> first = null;
            for (Target t : targets) {
                Map<String, Map<String, String>> choices = new TreeMap<>();
                bundleChoices(bytes, name, t.stops().get(0), t.to(), choices);
                if (first == null) {
                    first = choices;
                } else if (!first.equals(choices)) {
                    return false;
                }
            }
        } catch (IOException | RuntimeException unreadable) {
            return true;
        }
        return true;
    }

    /** The jars of jar and every nested jar it carries that the loader passes over from to until (notLoaded), by name as port names them. */
    static void bundleChoices(byte[] jar, String name, String from, String until, Map<String, Map<String, String>> out) throws IOException {
        Map<String, byte[]> entries = JarEntries.entries(jar, name, new HashMap<>());
        Map<String, String> skipped = fabricNotLoaded(entries, from, until);
        if (!skipped.isEmpty()) {
            out.put(name, skipped);
        }
        for (String n : JarEntries.nested(entries)) {
            if (!skipped.containsKey(n)) {
                bundleChoices(entries.get(n), name + "!" + n.substring(n.lastIndexOf('/') + 1), from, until, out);
            }
        }
    }

    /** Ports jars along the plan's trunk and hands each target's result to branched as its last step ends. */
    static void portTrunk(List<Target> targets, List<Path> jars, String loader, boolean runtime, String book, Path originalsDir, String dataFrom,
                          java.util.function.BiFunction<Target, Path, Path> dest, java.util.function.BiConsumer<Target, Trunk> branched) throws Exception {
        Target longest = targets.stream().max(Comparator.comparingInt((Target t) -> t.stops().size())).orElseThrow();
        List<String> trunk = longest.stops().subList(0, longest.stops().size() - 1);
        List<String> trunkMaps = longest.maps().subList(0, longest.maps().size() - 1);
        Map<Integer, List<Target>> branches = new TreeMap<>();
        for (Target t : targets) {
            int at = t.stops().size() - 2;
            if (!t.stops().subList(0, at + 1).equals(trunk.subList(0, at + 1)) || !t.maps().subList(0, at).equals(trunkMaps.subList(0, at))) {
                throw new IllegalArgumentException("the ports of a plan share every step before their last: " + t.stops() + " and " + longest.stops());
            }
            branches.computeIfAbsent(at, k -> new ArrayList<>()).add(t);
        }
        // Step by step, every jar through one step before the next: each step holds two releases of the game, and a port
        // across a dozen updates would not fit holding all of them. Within a step the jars are ported on every processor,
        // each worker with a porter of its own on the step's two releases: a jar's port does not depend on the jars beside it.
        long jarBytes = 0;
        for (Path jar : jars) {
            jarBytes += Files.size(jar);
        }
        Integer asked = Integer.getInteger("jarport.workers");
        int intraWorkers = asked != null ? Math.max(1, asked) : GameDiff.workers(Runtime.getRuntime().availableProcessors(), PORT_WORKER, RELEASES_HEAP + JAR_HEAP * jarBytes);
        int workers = Math.min(jars.size(), intraWorkers);
        // Biggest first, so no big jar starts when the others are done.
        List<Path> order = new ArrayList<>(jars);
        order.sort(Comparator.comparingLong((Path j) -> j.toFile().length()).reversed().thenComparing(Path::toString));
        // The releases in the order the steps read them, each read while the step before it ports: a branch's release,
        // then the trunk's next one, which is also the old release of the next branches.
        List<String> reads = new ArrayList<>();
        for (int p = 0; p < trunk.size(); p++) {
            for (Target t : branches.getOrDefault(p, List.of())) {
                reads.add(t.to());
            }
            if (p + 1 < trunk.size()) {
                reads.add(trunk.get(p + 1));
            }
        }
        Reads reader = new Reads(reads, loader);
        Trunk state = new Trunk();
        long reading = System.nanoTime();
        GameDiff.Snap was = Exposure.snap(trunk.get(0), loader, false);
        Stages.add("releases read (waited)", reading);
        for (int p = 0; p < trunk.size(); p++) {
            for (Target t : branches.getOrDefault(p, List.of())) {
                Trunk mine = state.copy();
                reading = System.nanoTime();
                GameDiff.Snap now = reader.next();
                Stages.add("releases read (waited)", reading);
                step(was, now, t.maps().get(p), trunk.get(0), dataFrom, trunk.get(p), t.to(), t.to(), jar -> dest.apply(t, jar), p == 0, mine, order, workers, intraWorkers, loader, runtime, book, originalsDir);
                branched.accept(t, mine);
                done(t.to(), reader);
            }
            if (p + 1 < trunk.size()) {
                reading = System.nanoTime();
                GameDiff.Snap now = reader.next();
                Stages.add("releases read (waited)", reading);
                step(was, now, trunkMaps.get(p), trunk.get(0), dataFrom, trunk.get(p), trunk.get(p + 1), longest.to(), null, p == 0, state, order, workers, intraWorkers, loader, runtime, book, originalsDir);
                done(trunk.get(p), reader);
                was = now;
            }
        }
        reader.shutdown();
    }

    /** Every jar's port so far: its files after a step before the last, the hash of what the last wrote, each step's results, and the step it failed at. */
    static final class Trunk {
        final Map<Path, JarEntries.Unpacked> unpacked = new java.util.concurrent.ConcurrentHashMap<>();
        final Map<Path, String> ported = new java.util.concurrent.ConcurrentHashMap<>();
        final Map<Path, java.util.function.Supplier<Map<String, Set<String>>>> originalSuppliers = new java.util.concurrent.ConcurrentHashMap<>();
        final Map<Path, Map<String, Set<String>>> originals = new java.util.concurrent.ConcurrentHashMap<>();
        final Map<Path, List<Map<String, Object>>> nested = new java.util.concurrent.ConcurrentHashMap<>();
        final Map<Path, String> errors = new java.util.concurrent.ConcurrentHashMap<>();
        // Each jar's choice of nested jars (JarPort.decided), made at its first step; a branch shares it, as the jars on
        // one trunk choose the same for every target (portAll).
        Map<String, Map<String, String>> decided = new java.util.concurrent.ConcurrentHashMap<>();

        /** Another port's jars, of other names, joined to these. */
        void add(Trunk other) {
            unpacked.putAll(other.unpacked);
            ported.putAll(other.ported);
            originals.putAll(other.originals);
            originalSuppliers.putAll(other.originalSuppliers);
            nested.putAll(other.nested);
            errors.putAll(other.errors);
        }

        /** A copy a branch ports on: the files are never written in place, but each step adds to and edits its last results. */
        Trunk copy() {
            Trunk c = new Trunk();
            c.decided = decided;
            c.unpacked.putAll(unpacked);
            c.ported.putAll(ported);
            c.originals.putAll(originals);
            c.originalSuppliers.putAll(originalSuppliers);
            c.errors.putAll(errors);
            for (var e : nested.entrySet()) {
                List<Map<String, Object>> results = new ArrayList<>();
                for (Map<String, Object> r : e.getValue()) {
                    @SuppressWarnings("unchecked") Map<String, Object> copied = (Map<String, Object>) copied(r);
                    results.add(copied);
                }
                c.nested.put(e.getKey(), results);
            }
            return c;
        }
    }

    /** A step's result as it was: maps and lists copied, sorted maps kept sorted. */
    static Object copied(Object value) {
        if (value instanceof Map<?, ?> m) {
            Map<Object, Object> c = m instanceof SortedMap ? new TreeMap<>() : new LinkedHashMap<>();
            m.forEach((k, v) -> c.put(k, copied(v)));
            return c;
        }
        if (value instanceof List<?> l) {
            List<Object> c = new ArrayList<>();
            for (Object v : l) {
                c.add(copied(v));
            }
            return c;
        }
        return value;
    }

    /** Releases read up to two ahead concurrently, so a single-hop port reads from and to in parallel. */
    static final class Reads {
        final java.util.concurrent.ExecutorService thread = java.util.concurrent.Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r);
            t.setDaemon(true);
            return t;
        });
        final Deque<String> upcoming;
        final String loader;
        final Deque<java.util.concurrent.Future<GameDiff.Snap>> coming = new ArrayDeque<>();

        Reads(List<String> versions, String loader) {
            upcoming = new ArrayDeque<>(versions);
            this.loader = loader;
            ahead();
        }

        void ahead() {
            while (coming.size() < 2 && !upcoming.isEmpty()) {
                String version = upcoming.pollFirst();
                coming.addLast(thread.submit(() -> Exposure.snap(version, loader, false)));
            }
        }

        GameDiff.Snap next() throws Exception {
            try {
                return coming.pollFirst().get();
            } catch (java.util.concurrent.ExecutionException failed) {
                throw failed.getCause() instanceof Exception e ? e : failed;
            } finally {
                ahead();
            }
        }

        boolean later(String version) {
            return upcoming.contains(version);
        }

        void shutdown() {
            thread.shutdown();
        }
    }

    /** Lets go of what was read for a release no step still to come reads. */
    static void done(String version, Reads reader) {
        if (reader.later(version)) {
            return;
        }
        Exposure.forget(version);
        GameCode.SHARED.remove(version);
        Object[] gone = GameCode.READ.remove(version);
        if (gone != null) {
            if (gone[0] instanceof GameCode.LazyJar lj) {
                lj.close();
            }
            synchronized (GameCode.CALLERS) {
                GameCode.CALLERS.remove(gone[0]);
            }
            synchronized (GameCode.MADE) {
                GameCode.MADE.remove(gone[0]);
            }
        }
    }

    /** Every jar of state through one step from was to now; dest: where each jar goes when this is the step into the release a target asked for (else null). */
    static void step(GameDiff.Snap was, GameDiff.Snap now, String map, String origin, String dataOrigin, String from, String to, String portTo,
                     java.util.function.Function<Path, Path> dest, boolean first, Trunk state, List<Path> order, int workers, int intraWorkers, String loader, boolean runtime, String book,
                     Path originalsDir) throws Exception {
        boolean last = dest != null;
        long stepStarted = System.nanoTime();
        Stages.say("step " + from + " -> " + to + ": " + order.size() + " jars on " + workers + " workers ...");
        // What making the porters adds to the new release (the step's stand-ins, libraries carried from the old one) is
        // taken out again after the step, so the next step reads the release as it was read.
        Set<String> read = new HashSet<>(now.classes.keySet());
        // Build worker 0 once (parses route map, rules, stand-ins, data step, hand-back maps, hierarchy delta), then clone
        // cheaply for workers 1..N instead of re-parsing everything serially N times.
        List<JarPort> porters = new ArrayList<>();
        long making = System.nanoTime();
        JarPort template = new JarPort(was, now, Path.of(map));
        if (loader != null) {
            template.loader = loader;
        }
        template.runtimeNames = runtime && last;
        template.between = !last;
        template.loaderNames.originalsDir = originalsDir;
        template.origin = origin;
        template.dataOrigin = dataOrigin;
        template.portTo = portTo;
        template.decided = state.decided;
        java.util.concurrent.ForkJoinPool pool = intraWorkers > 1 ? new java.util.concurrent.ForkJoinPool(intraWorkers) : null;
        template.pool = pool;
        // Run independent startup I/O (Fabric API metadata, DataIds registry reports, stand-in compilation) in parallel.
        java.util.concurrent.CompletableFuture<Void> platformFut = "fabric".equals(loader)
            ? java.util.concurrent.CompletableFuture.runAsync(() -> {
                try {
                    template.modMetadata.platform(Exposure.FabricApi.of(from), Exposure.FabricApi.of(to));
                } catch (Exception e) {
                    throw new java.util.concurrent.CompletionException(e);
                }
            })
            : java.util.concurrent.CompletableFuture.completedFuture(null);
        java.util.concurrent.CompletableFuture<DataIds.Step> dataFut = template.origin != null
            ? java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                String written = template.dataOrigin != null ? template.dataOrigin : template.origin;
                return DataIds.Step.of(written, template.a.version, template.b.version, !template.between);
            })
            : java.util.concurrent.CompletableFuture.completedFuture(null);
        if (book != null) {
            template.fixes(Path.of(book));
        }
        try {
            platformFut.join();
            template.dataStep = dataFut.join();
        } catch (java.util.concurrent.CompletionException e) {
            throw e.getCause() instanceof Exception ex ? ex : e;
        }
        template.retype.shared = template.retype;
        if (order.size() > 1) {
            // Pre-warm shared step indices in parallel across workers for multi-jar runs; single-mod runs compute lazily on demand.
            List<Runnable> warms = new ArrayList<>();
            warms.add(() -> {
                template.releaseVerifierResolverB();
                template.modMetadata.packFormats();
                template.modMetadata.languageRange();
            });
            warms.add(() -> {
                template.hierarchyChangedBytes();
                template.changedInterfacesBytes();
            });
            warms.add(() -> {
                template.ruleOwners();
                template.rewriteRelevantBytes();
                template.beforeNameSet();
            });
            warms.add(() -> {
                template.goneInA();
                template.unmakeableInA();
                template.ownSubclassesA();
                template.uniqueSupplierB("()Ljava/lang/Object;");
                template.chainIndex();
            });
            if ("fabric".equals(loader) && compareVersions(template.b.version, UNOBFUSCATED) < 0) {
                warms.add(() -> {
                    ModNames.Back back = template.loaderNames.handBack();
                    if (back != null) {
                        back.byMojang();
                        back.gameNames();
                    }
                });
            }
            if (pool != null) {
                JarEntries.runChunks(pool, warms.size(), 1, (lo, hi) -> {
                    for (int i = lo; i < hi; i++) {
                        warms.get(i).run();
                    }
                });
            } else {
                warms.forEach(Runnable::run);
            }
        }
        // Keep template immutable (workers share template.retype, which reads template.classMap/route); every worker gets its own clone.
        for (int w = 0; w < workers; w++) {
            porters.add(new JarPort(template));
        }
        Stages.add("porters made (rules, stand-ins)", making);
        java.util.concurrent.atomic.AtomicInteger next = new java.util.concurrent.atomic.AtomicInteger();
        java.util.function.Consumer<JarPort> runWorker = port -> {
            for (int j; (j = next.getAndIncrement()) < order.size(); ) {
                Path jar = order.get(j);
                if (state.errors.containsKey(jar)) {
                    continue;
                }
                String name = jar.getFileName().toString();
                try {
                    long reading = System.nanoTime();
                    long whole = reading;
                    JarEntries.Unpacked in;
                    if (first) {
                        long fileBytes = Files.size(jar);
                        Stages.bytes("jar read", fileBytes, 0, 1);
                        JarEntries.Unpacked raw = JarEntries.Unpacked.of(jar, name);
                        boolean isInter = "fabric".equals(port.loader) && LoaderNames.intermediary(raw.files());
                        if (!state.originals.containsKey(jar) && !state.originalSuppliers.containsKey(jar)) {
                            if (isInter) {
                                state.originals.put(jar, port.loaderNames.originals(raw, true, name));
                            } else if ("fabric".equals(port.loader)) {
                                // Lazy: only read originalsDir if ModNames.Back.Jar actually needs originals for this jar.
                                state.originalSuppliers.put(jar, () -> state.originals.computeIfAbsent(jar, k -> {
                                    try {
                                        return port.loaderNames.originals(raw, false, name);
                                    } catch (IOException e) {
                                        return Map.of();
                                    }
                                }));
                            } else {
                                state.originals.put(jar, Map.of());
                            }
                        }
                        in = port.read(raw, isInter, name);
                    } else {
                        in = port.read(state.unpacked.get(jar), name);
                    }
                    Stages.add("jar read", reading);
                    List<Map<String, Object>> results = state.nested.computeIfAbsent(jar, k -> new ArrayList<>());
                    long porting = System.nanoTime();
                    TRIES.set(0);
                    JarEntries.Unpacked out = port.step(in, name, results);
                    Stages.add("jar port (all of it)", porting);
                    if (last) {
                        state.unpacked.remove(jar);
                        long zipping = System.nanoTime();
                        java.util.function.Supplier<Map<String, Set<String>>> origSup = state.originalSuppliers.get(jar);
                        if (origSup == null) {
                            Map<String, Set<String>> eager = state.originals.getOrDefault(jar, Map.of());
                            origSup = () -> eager;
                        }
                        JarEntries.Unpacked ready = port.finalizePort(out, results, origSup);
                        Stages.add("jar zip and hand-back", zipping);
                        long writing = System.nanoTime();
                        long[] outBytes = new long[1];
                        int level = port.between ? Deflater.NO_COMPRESSION : Deflater.DEFAULT_COMPRESSION;
                        // What the port wrote, as a hash: a mod whose ported jar is the same as before needs no new proof in game.
                        String hash = REPORT_ONLY
                            ? ready.sha256Hex(level, outBytes, port.pool)
                            : ready.writeAndSha256Hex(dest.apply(jar), level, outBytes, port.pool);
                        Stages.bytes("jar zip and hand-back", 0, outBytes[0], 1);
                        if (!REPORT_ONLY) {
                            Stages.bytes("jar write and hash", 0, outBytes[0], 1);
                        }
                        state.ported.put(jar, hash);
                        Stages.add("jar write and hash", writing);
                    } else {
                        state.unpacked.put(jar, out);
                    }
                    Stages.jar(name, whole);
                } catch (Exception | Error failed) {
                    // An error too (a jar too big for the heap): the jar is reported failed, and this worker goes on to the next.
                    state.errors.put(jar, String.valueOf(failed));
                    state.unpacked.remove(jar);
                    state.ported.remove(jar);
                }
            }
        };
        if (pool != null) {
            try {
                List<java.util.concurrent.ForkJoinTask<?>> tasks = new ArrayList<>(porters.size());
                for (JarPort port : porters) {
                    tasks.add(pool.submit(() -> runWorker.accept(port)));
                }
                for (java.util.concurrent.ForkJoinTask<?> task : tasks) {
                    task.join();
                }
            } finally {
                pool.shutdown();
            }
        } else {
            runWorker.accept(porters.get(0));
        }
        now.classes.keySet().retainAll(read);
        // What the game's own code did about each reference this step could not link, from the releases as the step read them.
        Map<String, Map<String, Object>> said = new HashMap<>();
        long answering = System.nanoTime();
        for (Path jar : order) {
            answer(was, now, porters.get(0).unlinkedGame, state.nested.getOrDefault(jar, List.of()), said);
        }
        Stages.add("game's answers (Exposure.says)", answering);
        Stages.say("step " + from + " -> " + to + " done in " + String.format("%.1f", (System.nanoTime() - stepStarted) / 1e9) + " s; thread-seconds so far " + Stages.seconds());
    }

    /**
     * Adds to each result of a step from a to b what the game's own code did about each reference it could not link
     * (Exposure.says), as "game": {reference without where it is: answer}. A result of a step before has its answers.
     * said: the answers of this step so far, as many mods ask about one reference.
     */
    static void answer(GameDiff.Snap a, GameDiff.Snap b, Exposure.Unlinked hop, List<Map<String, Object>> results, Map<String, Map<String, Object>> said) {
        for (Map<String, Object> result : results) {
            if (result.containsKey("game")) {
                continue;
            }
            Map<String, Object> game = new TreeMap<>();
            for (Object u : Json.array(result.get("unlinked"))) {
                String member = u.toString().replaceAll(" \\(in [^)]*\\)$", "");
                if (!said.containsKey(member)) {
                    said.put(member, Exposure.says(a, b, hop, member));
                }
                if (said.get(member) != null) {
                    game.put(member, said.get(member));
                }
            }
            result.put("game", game);
        }
    }

    /** A target's ported jars and its report: each jar's references that did not link, at every step. */
    static void write(Target t, List<Path> jars, Trunk state, String loader, java.util.function.Function<Path, Path> dest) throws IOException {
        List<Object> rows = new ArrayList<>();
        int linked = 0;
        Map<String, Set<String>> byMods = new HashMap<>();
        for (Path jar : jars) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("mod", jar.getFileName().toString());
            if (state.errors.containsKey(jar)) {
                row.put("error", state.errors.get(jar));
            } else if (!state.ported.containsKey(jar)) {
                row.put("error", "the port wrote no jar");
            } else try {
                // Every step's results: a reference one step could not link stays as it was, in that step's names, and breaks there.
                Set<String> unlinked = new TreeSet<>(), silent = new TreeSet<>(), skipped = new TreeSet<>(), refused = new TreeSet<>(), data = new TreeSet<>();
                boolean judged = false;
                Map<String, Integer> changed = new TreeMap<>();
                Map<String, Object> game = new TreeMap<>();
                for (Map<String, Object> n : state.nested.getOrDefault(jar, List.of())) {
                    for (var e : Json.object(n.get("game")).entrySet()) {
                        game.putIfAbsent(e.getKey(), e.getValue());
                    }
                    for (Object u : Json.array(n.get("unlinked"))) {
                        if (unlinked.add(n.get("jar") + ": " + u)) {
                            byMods.computeIfAbsent(u.toString().replaceAll(" \\(in [^)]*\\)$", ""), k -> new TreeSet<>()).add(jar.getFileName().toString());
                        }
                    }
                    for (Object u : Json.array(n.get("silent"))) {
                        silent.add(n.get("jar") + ": " + u);
                    }
                    for (Object u : n.get("skipped") == null ? List.of() : Json.array(n.get("skipped"))) {
                        skipped.add(n.get("jar") + ": " + u);
                    }
                    if (n.get("data") != null) {
                        judged = true;
                        for (Object u : Json.array(n.get("data"))) {
                            data.add(n.get("jar") + ": " + u);
                        }
                    }
                    for (Object u : n.get("refused") == null ? List.of() : Json.array(n.get("refused"))) {
                        refused.add(u.toString());
                    }
                    for (var e : Json.object(n.get("changed")).entrySet()) {
                        changed.merge(e.getKey(), ((Number) e.getValue()).intValue(), Integer::sum);
                    }
                }
                row.put("out", dest.apply(jar).toString());
                row.put("ported", state.ported.get(jar));
                row.put("changed", changed);
                row.put("unlinked", new ArrayList<>(unlinked));
                row.put("silent", new ArrayList<>(silent));
                row.put("skipped", new ArrayList<>(skipped));
                row.put("refused", new ArrayList<>(refused));
                // What the game's own code did about each reference that does not link (Exposure.says), at the step it broke.
                row.put("game", game);
                if (judged) {
                    // What the mod's data names that the release lacks: the server stops on it, which linking cannot show.
                    row.put("data", new ArrayList<>(data));
                }
                linked += unlinked.isEmpty() ? 1 : 0;
            } catch (RuntimeException failed) {
                row.put("error", String.valueOf(failed));
            }
            rows.add(row);
            System.out.println(row.get("mod") + ": " + (row.containsKey("error") ? row.get("error")
                : Json.array(row.get("unlinked")).size() + " unlinked, changed " + row.get("changed")));
        }
        System.out.printf("%d of %d jars link against %s%n", linked, jars.size(), t.to());
        if (t.report() != null) {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("from", t.stops().get(0));
            r.put("to", t.to());
            r.put("loader", loader == null ? "" : loader);
            r.put("linked", linked);
            r.put("mods", rows);
            // What to teach the porter next: each reference that does not link, by how many mods it holds back.
            List<Object> ranked = new ArrayList<>();
            byMods.entrySet().stream()
                .sorted(Comparator.comparing((Map.Entry<String, Set<String>> e) -> -e.getValue().size()).thenComparing(Map.Entry::getKey))
                .forEach(e -> ranked.add(Map.of("member", e.getKey(), "mods", e.getValue().size())));
            r.put("unlinkedByMods", ranked);
            // Where the whole process's time went so far (Stages): not part of any mod's answer.
            r.put("stages", Stages.seconds());
            Files.writeString(Path.of(t.report()), Json.write(r), StandardCharsets.UTF_8);
        }
    }

    /** A whole jar, nested mods included; each jar's result is added to results. */
    byte[] port(byte[] jar, String name, List<Map<String, Object>> results) throws IOException {
        Map<String, Set<String>> originals = loaderNames.originals(jar, name);
        return port(step(read(jar, name), name, results), results, originals);
    }

    /** A jar as this step reads it: in Mojang's names where Fabric's intermediary names it (LoaderNames.intermediary). */
    JarEntries.Unpacked read(byte[] jar, String name) throws IOException {
        JarEntries.Unpacked raw = JarEntries.Unpacked.of(jar, name);
        return read(raw, loader.equals("fabric") && compareVersions(a.version, UNOBFUSCATED) < 0 && LoaderNames.intermediary(raw.files()), name);
    }

    /** Already-unpacked jar: remaps active entries only when Fabric intermediary is detected. */
    JarEntries.Unpacked read(JarEntries.Unpacked raw, boolean isIntermediary, String name) throws IOException {
        if (isIntermediary && loader.equals("fabric") && compareVersions(a.version, UNOBFUSCATED) < 0) {
            return loaderNames.fabricIn().jarUnpacked(raw, new ModNames.Counts(), pool);
        }
        return raw;
    }

    /** The step before's port of a jar as this step reads it. */
    JarEntries.Unpacked read(JarEntries.Unpacked jar, String name) throws IOException {
        if (loader.equals("fabric") && compareVersions(a.version, UNOBFUSCATED) < 0 && LoaderNames.intermediary(jar.files())) {
            return loaderNames.fabricIn().jarUnpacked(jar, new ModNames.Counts(), pool);
        }
        return jar;
    }

    /** One step of a port, the jar as the step read it; the next step reads what it gives. */
    JarEntries.Unpacked step(JarEntries.Unpacked jar, String name, List<Map<String, Object>> results) throws IOException {
        return verifier.fitting(jar, name, results);
    }

    /** Runs Fabric hand-back checks in-memory on ported, and remaps back only when runtimeNames is requested. */
    JarEntries.Unpacked finalizePort(JarEntries.Unpacked ported, List<Map<String, Object>> results, Map<String, Set<String>> originals) throws IOException {
        Map<String, Set<String>> safe = originals == null ? Map.of() : originals;
        return finalizePort(ported, results, () -> safe);
    }

    JarEntries.Unpacked finalizePort(JarEntries.Unpacked ported, List<Map<String, Object>> results, java.util.function.Supplier<Map<String, Set<String>>> originalsSupplier) throws IOException {
        boolean fabric = loader.equals("fabric");
        if (fabric && compareVersions(b.version, UNOBFUSCATED) < 0 && !results.isEmpty()) {
            // Fabric runs the jar in intermediary: a method whose name the hand-back cannot give is never called, and
            // two methods given one intermediary name fail class loading (ClassFormatError). Checked directly in memory.
            @SuppressWarnings("unchecked") List<Object> unlinked = (List<Object>) results.get(results.size() - 1).get("unlinked");
            ModNames.Back back = loaderNames.handBack();
            ModNames.Back.Jar shared = back == null ? null : back.checkUnpacked(ported.files(), originalsSupplier, unlinked, pool);
            if (runtimeNames && back != null && shared != null) {
                return back.jarUnpacked(ported, shared);
            }
            return ported;
        }
        if (fabric && runtimeNames && compareVersions(b.version, UNOBFUSCATED) < 0) {
            return loaderNames.fabricOut().jarUnpacked(ported, originalsSupplier.get());
        }
        return ported;
    }

    /** The jar the last step of a port gives (step), the only one a Fabric jar is handed back from. */
    byte[] port(JarEntries.Unpacked ported, List<Map<String, Object>> results, Map<String, Set<String>> originals) throws IOException {
        JarEntries.Unpacked ready = finalizePort(ported, results, originals);
        return ready.zip(between ? Deflater.NO_COMPRESSION : Deflater.DEFAULT_COMPRESSION);
    }

    /** The first release Fabric runs in Mojang's names; before it, in that release's intermediary. */
    static final String UNOBFUSCATED = "26.1";

    boolean runtimeNames; // hand a Fabric jar back in the names Fabric runs, not Mojang's
    // A step before the last of a port: only the next step reads its jar, so JarPort's steps hand it on as its files
    // (JarEntries.Unpacked) and a jar zipped from it is not compressed (compressing every step's jars was a quarter of a
    // long port); only the last step's jar is the port. Nested jars stay compressed: a later step may keep one as it is
    // (a module the newer platform provides), bytes and all.
    boolean between;

    static final Pattern MOJANG_NAMED = Pattern.compile("net/minecraft/(?!class_\\d)[a-z]");

    /**
     * grants: what every access transformer in the outermost jar and its nested jars opens (null: read it here). The loader
     * applies an access transformer to the game for every mod, so a nested helper may rely on its parent's.
     */
    byte[] port(byte[] jar, String name, List<Map<String, Object>> results, Set<String> grants) throws IOException {
        return port(JarEntries.Unpacked.of(jar, name), name, results, grants).zip(between && grants == null ? Deflater.NO_COMPRESSION : Deflater.DEFAULT_COMPRESSION, pool);
    }

    /** The port of a jar as its files (JarEntries.Unpacked), which it leaves as they are. */
    JarEntries.Unpacked port(JarEntries.Unpacked jar, String name, List<Map<String, Object>> results, Set<String> grants) throws IOException {
        if (grants != null) {
            return portOf(jar, name, results, grants);
        }
        // A jar's whole port, timed by which try it is: the verifier (PortVerifier.fitting) ports a jar again without the
        // routes it refused, and a stand-in may be tried in a route's place.
        long started = System.nanoTime();
        try {
            return portOf(jar, name, results, null);
        } finally {
            Stages.add(TRIES.get() == 0 ? "  first port" : "  verifier: ported again", started);
            Stages.count(TRIES.get() == 0 ? "first ports" : "verifier: ported again");
            TRIES.set(TRIES.get() + 1);
        }
    }

    /** How many whole ports of the jar this thread is on have run (port), for Stages. */
    static final ThreadLocal<Integer> TRIES = ThreadLocal.withInitial(() -> 0);

    JarEntries.Unpacked portOf(JarEntries.Unpacked jar, String name, List<Map<String, Object>> results, Set<String> grants) throws IOException {
        if (compareVersions(a.version, b.version) < 0) {
            return newerCode.portForward(jar, name, results, grants);
        }
        return portOnce(jar, name, results, grants, null, null, null, null);
    }

    /** One port of a jar; olderCopies: on a port forward, the calls (a's names) to copy a's own code for (NewerCode.copy). */
    JarEntries.Unpacked portOnce(JarEntries.Unpacked jar, String name, List<Map<String, Object>> results, Set<String> grants, Set<String> olderCopies, NewerCode.Copied preCopied, NewerCode.FirstCarry carryOut, NewerCode.FirstCarry carryIn) throws IOException {
        if (carryIn != null && carryIn.canIncremental && preCopied != null && !preCopied.dirtyKeys().isEmpty()) {
            return portIncrementalSecond(jar, name, results, grants, preCopied, carryIn);
        }
        Map<String, Long> times = new HashMap<>(jar.times());
        Map<String, byte[]> entries = preCopied != null ? preCopied.entries() : new LinkedHashMap<>(jar.files());
        String renamed = null;
        if (loader.equals("neoforge")) {
            String wanted = modMetadata.metadataFile(), other = wanted.equals(ModMetadata.NEW_TOML) ? ModMetadata.OLD_TOML : ModMetadata.NEW_TOML;
            if (entries.containsKey(other) && !entries.containsKey(wanted)) {
                renamed = wanted.substring(wanted.lastIndexOf('/') + 1);
                entries = Overrides.moved(entries, times, other, wanted);
            }
        }
        Map<String, String> notLoaded = bundledMods.notLoaded(entries, name);
        Set<String> nested = JarEntries.nested(entries);
        nested.removeAll(notLoaded.keySet());
        List<String> copied = preCopied != null ? preCopied.members() : newerCode.copy(entries, name, olderCopies);
        boolean outermost = initOutermost(grants == null, entries, name);
        if (outermost) {
            grants = new HashSet<>();
            for (String text : accessFiles.accessTransformers(entries, name)) {
                accessFiles.widen(grants, text);
            }
        }
        Mod mod = new Mod();
        if (renamed != null) {
            mod.change("metadata renamed to " + renamed);
        }
        notLoaded.forEach((n, why) -> mod.skipped.add(n + ": " + why));
        if (!copied.isEmpty()) {
            mod.change((olderCopies == null ? "newer" : "older") + " game code copied for: " + copied);
        }
        mod.widened.addAll(grants);
        boolean judged = data(mod, entries);
        // NeoForge's loader (FML 1 to 11) reads the access transformers its metadata lists, or else
        // META-INF/accesstransformer.cfg, for every mod file, nested ones included.
        // Fabric's reads the access widener fabric.mod.json names, for every mod file too.
        byte[] fmj = entries.get("fabric.mod.json");
        mod.canWiden = loader.equals("neoforge") && entries.containsKey(modMetadata.metadataFile()) || fmj != null;
        boolean nativeGame = false; // a class naming the game as this loader's build does
        Map<String, byte[]> jarEntries = entries;
        List<Map.Entry<String, byte[]>> classEntries = new ArrayList<>();
        for (var e : entries.entrySet()) {
            if (e.getKey().endsWith(".class") && !e.getKey().startsWith("META-INF/versions/")) {
                classEntries.add(e);
            }
        }
        mod.modAnnotatedReady = true;
        if (pool != null && classEntries.size() >= 256) {
            int n = classEntries.size();
            boolean[] isForeign = new boolean[n];
            boolean[] isNative = new boolean[n];
            byte[][] chained = new byte[n][];
            Mod[] parsedMods = new Mod[n];
            PortChains.Index cIdx = chainIndex();
            runChunks(n, 32, (lo, hi) -> {
                for (int i = lo; i < hi; i++) {
                    byte[] rawBytes = classEntries.get(i).getValue();
                    if (loaderNames.otherLoader(rawBytes)) {
                        isForeign[i] = true;
                        continue;
                    }
                    if (JarEntries.GAME_NEEDLE.indexIn(rawBytes) >= 0) {
                        isNative[i] = MOJANG_NAMED.matcher(new String(rawBytes, StandardCharsets.ISO_8859_1)).find();
                    }
                    byte[] after = PortChains.apply(rawBytes, pairs, cIdx, (o, k, nm, d) -> {
                        GameDiff.Cls c = Exposure.declaring(a, o, k, nm, d);
                        return c == null ? null : c.name;
                    }, owner -> interfaceIn(jarEntries, owner));
                    chained[i] = after;
                    Mod local = new Mod();
                    read(local, after);
                    parsedMods[i] = local;
                }
            });
            for (int i = 0; i < n; i++) {
                var e = classEntries.get(i);
                if (isForeign[i]) {
                    mod.foreign.add(e.getKey());
                    mod.change("classes built for another loader left as they are");
                    continue;
                }
                nativeGame |= isNative[i];
                e.setValue(chained[i]);
                mergeReadMod(mod, parsedMods[i]);
            }
        } else {
            PortChains.Index cIdx = chainIndex();
            for (var e : classEntries) {
                if (loaderNames.otherLoader(e.getValue())) {
                    mod.foreign.add(e.getKey());
                    mod.change("classes built for another loader left as they are");
                    continue;
                }
                if (!nativeGame && JarEntries.GAME_NEEDLE.indexIn(e.getValue()) >= 0) {
                    nativeGame = MOJANG_NAMED.matcher(new String(e.getValue(), StandardCharsets.ISO_8859_1)).find();
                }
                e.setValue(PortChains.apply(e.getValue(), pairs, cIdx, (o, k, nm, d) -> {
                    GameDiff.Cls c = Exposure.declaring(a, o, k, nm, d);
                    return c == null ? null : c.name;
                }, owner -> interfaceIn(jarEntries, owner)));
                read(mod, e.getValue());
            }
        }
        if (!mod.foreign.isEmpty() && !nativeGame) {
            // Not a jar for this loader at all (a Forge build listed for NeoForge): no class of it names the game as this
            // loader's build does, so the ones naming nothing of the game are that build's too. It never loaded here.
            if (name.contains("!")) {
                // A jar nested for the other loader of a jar for several (Fabric API's modules beside the NeoForge classes)
                // is never loaded by this one.
                mod.skipped.add("nested jar for another loader, not loaded here: " + name);
            } else {
                mod.unlinked.add("built for another loader: every class names the game as another loader's build does");
            }
        }
        MixinPoints.requires(mod, entries);
        everyStart.check(mod, entries);
        PLANNING.set(mod);
        long planning = System.nanoTime();
        try {
            plan(mod);
        } finally {
            PLANNING.remove();
            Stages.add("  plan (links, mixins)", planning);
        }
        eventBuses.buses(mod);
        for (var e : mod.split.entrySet()) {
            String file = e.getKey() + "$ModBusListeners.class";
            entries.put(file, eventBuses.companion(mod, e.getKey(), e.getValue()));
            mod.change("mod-bus listeners moved to a companion class");
        }
        // Classes first: what they need opened goes into the access transformer written after them.
        Map<String, byte[]> rewritten = new HashMap<>();
        // A mod method moved to a game method's new parameter types that some call cannot follow (no new arguments at
        // hand there) is kept as well, as it was: that call still links, as it did before the port.
        Set<String> wasUnlinked = new TreeSet<>(mod.unlinked), wasSilent = new TreeSet<>(mod.silent), wasGranted = new TreeSet<>(mod.grants);
        Map<String, Integer> wasChanged = new TreeMap<>(mod.changed);
        Set<String> twinned = new HashSet<>();
        long rewriting = System.nanoTime();
        buildTouchable(mod);
        Map<String, List<String>> classU = null;
        Map<String, List<String>> classS = null;
        Map<String, List<String>> classG = null;
        Map<String, Map<String, Integer>> classC = null;
        Set<String> scratchU = carryOut != null ? new TreeSet<>() : null;
        Set<String> scratchS = carryOut != null ? new TreeSet<>() : null;
        Set<String> scratchG = carryOut != null ? new TreeSet<>() : null;
        Map<String, Integer> scratchC = carryOut != null ? new TreeMap<>() : null;
        List<Map.Entry<String, byte[]>> rewriteTargets = new ArrayList<>();
        for (var e : entries.entrySet()) {
            if (e.getKey().endsWith(".class") && !e.getKey().startsWith("META-INF/versions/") && !mod.foreign.contains(e.getKey())) {
                rewriteTargets.add(e);
            }
        }
        int lastPass = 0;
        boolean useParallelRewrite = pool != null && rewriteTargets.size() >= 256;
        byte[][] outArr = useParallelRewrite ? new byte[rewriteTargets.size()][] : null;
        Mod[] viewArr = useParallelRewrite ? new Mod[rewriteTargets.size()] : null;
        boolean[] unchangedArr = useParallelRewrite ? new boolean[rewriteTargets.size()] : null;
        Set<String> prevKept = useParallelRewrite ? new HashSet<>(mod.kept) : null;
        Set<String> prevUnmoved = useParallelRewrite ? new HashSet<>(mod.unmoved) : null;
        Set<String> prevSupers = useParallelRewrite ? new HashSet<>(mod.supers.keySet()) : null;
        Set<String> dirtyOwners = null;
        JarEntries.ByteNameSet dirtyBytes = null;
        for (int pass = 0; pass < 8; pass++) {
            lastPass = pass;
            int kept = mod.kept.size(), unmoved = mod.unmoved.size();
            rewritten.clear();
            mod.semanticallyUnchanged.clear();
            if (carryOut != null) {
                classU = new HashMap<>();
                classS = new HashMap<>();
                classG = new HashMap<>();
                classC = new HashMap<>();
            }
            Set<String> droppedInPass = null;
            if (useParallelRewrite) {
                int n = rewriteTargets.size();
                Set<String> dirty = dirtyOwners;
                JarEntries.ByteNameSet dirtySet = dirtyBytes;
                runChunks(n, 32, (lo, hi) -> {
                    for (int i = lo; i < hi; i++) {
                        if (dirty != null && outArr[i] != null) {
                            Mod prevView = viewArr[i];
                            boolean mustRerun = prevView != null && (!prevView.unmoved.isEmpty() || !prevView.twins.isEmpty() || !prevView.grants.isEmpty()
                                || prevView.droppedBridges != null || (prevView.widened instanceof LayeredSet<String> lw && !lw.added.isEmpty()));
                            if (!mustRerun) {
                                String entryKey = rewriteTargets.get(i).getKey();
                                String clsName = entryKey.substring(0, entryKey.length() - 6);
                                byte[] rawBytes = rewriteTargets.get(i).getValue();
                                if (!dirty.contains(clsName) && (canSkipRewrite(mod, rawBytes) || !JarEntries.referencesAny(rawBytes, dirtySet, null))) {
                                    continue;
                                }
                            }
                        }
                        byte[] rawBytes = rewriteTargets.get(i).getValue();
                        if (canSkipRewrite(mod, rawBytes)) {
                            outArr[i] = rawBytes;
                            viewArr[i] = null;
                            unchangedArr[i] = false;
                        } else {
                            Mod view = Mod.rewriteView(mod);
                            boolean[] touched = new boolean[1];
                            outArr[i] = rewriteOrReport(view, rawBytes, touched);
                            viewArr[i] = view;
                            unchangedArr[i] = !touched[0] && view.unlinked.isEmpty() && view.silent.isEmpty()
                                && view.grants.isEmpty() && view.changed.isEmpty() && view.unmoved.isEmpty()
                                && view.twins.isEmpty() && view.supers.isEmpty() && view.droppedBridges == null;
                        }
                    }
                });
                for (int i = 0; i < n; i++) {
                    String key = rewriteTargets.get(i).getKey();
                    rewritten.put(key, outArr[i]);
                    if (unchangedArr[i]) {
                        mod.semanticallyUnchanged.add(key);
                    }
                    Mod view = viewArr[i];
                    if (view != null) {
                        if (view.droppedBridges != null) {
                            if (droppedInPass == null) {
                                droppedInPass = new HashSet<>();
                            }
                            droppedInPass.addAll(view.droppedBridges);
                        }
                        mergeRewriteView(mod, key, view, carryOut != null, classU, classS, classG, classC);
                    }
                }
            } else {
                Set<String> origU = mod.unlinked;
                Set<String> origS = mod.silent;
                Set<String> origG = mod.grants;
                Map<String, Integer> origC = mod.changed;
                boolean[] touched = new boolean[1];
                for (var e : rewriteTargets) {
                    byte[] rawBytes = e.getValue();
                    if (canSkipRewrite(mod, rawBytes)) {
                        rewritten.put(e.getKey(), rawBytes);
                    } else if (carryOut != null) {
                        scratchU.clear();
                        scratchS.clear();
                        scratchG.clear();
                        scratchC.clear();
                        mod.unlinked = scratchU;
                        mod.silent = scratchS;
                        mod.grants = scratchG;
                        mod.changed = scratchC;
                        touched[0] = false;
                        byte[] outBytes;
                        try {
                            outBytes = rewriteOrReport(mod, rawBytes, touched);
                        } finally {
                            mod.unlinked = origU;
                            mod.silent = origS;
                            mod.grants = origG;
                            mod.changed = origC;
                        }
                        rewritten.put(e.getKey(), outBytes);
                        if (!touched[0] && scratchU.isEmpty() && scratchS.isEmpty() && scratchG.isEmpty() && scratchC.isEmpty()) {
                            mod.semanticallyUnchanged.add(e.getKey());
                        }
                        recordPerClassDeltas(e.getKey(), scratchU, scratchS, scratchG, scratchC, origU, origS, origG, origC, classU, classS, classG, classC);
                    } else {
                        touched[0] = false;
                        int uBefore = mod.unlinked.size(), sBefore = mod.silent.size(), gBefore = mod.grants.size(), cBefore = mod.changed.size();
                        rewritten.put(e.getKey(), rewriteOrReport(mod, rawBytes, touched));
                        if (!touched[0] && mod.unlinked.size() == uBefore && mod.silent.size() == sBefore && mod.grants.size() == gBefore && mod.changed.size() == cBefore) {
                            mod.semanticallyUnchanged.add(e.getKey());
                        }
                    }
                }
            }
            // Helpers a moved body passes a worked-out parameter to move too, one level more each pass.
            int added = 0;
            Set<String> newTwinOwners = useParallelRewrite ? new HashSet<>() : null;
            for (var e : mod.twins.entrySet()) {
                if (twinned.add(e.getKey())) {
                    if (twin(mod, e.getKey(), e.getValue())) {
                        added++;
                        if (newTwinOwners != null) {
                            int dot = e.getKey().indexOf('.');
                            if (dot > 0) {
                                newTwinOwners.add(e.getKey().substring(0, dot));
                            }
                        }
                    }
                }
            }
            if (added > 0) {
                for (String k : mod.twins.keySet()) {
                    int dot = k.indexOf('.');
                    if (dot > 0) {
                        mod.touchable.add(k.substring(0, dot));
                    }
                }
                mod.touchableBytes = new JarEntries.ByteNameSet(mod.touchable);
            }
            if (mod.kept.size() == kept && mod.unmoved.size() == unmoved && added == 0) {
                break;
            }
            if (useParallelRewrite) {
                dirtyOwners = computePassDirtyOwners(mod, prevKept, prevUnmoved, prevSupers, newTwinOwners, droppedInPass);
                dirtyBytes = dirtyOwners.isEmpty() ? JarEntries.ByteNameSet.EMPTY : new JarEntries.ByteNameSet(dirtyOwners);
                prevKept.addAll(mod.kept);
                prevUnmoved.addAll(mod.unmoved);
                prevSupers.addAll(mod.supers.keySet());
            }
            // A body that cannot be moved whole stays as it was, an override the game no longer calls, as before the port.
            for (String key : mod.unmoved) {
                String owner = key.substring(0, key.indexOf('.')), member = key.substring(key.indexOf('.') + 1);
                if (mod.bridges.getOrDefault(owner, new ArrayList<>()).removeIf(br -> br.via() != null && (br.target() + br.targetDesc()).equals(member))) {
                    wasSilent.add("override no longer called: " + Exposure.dotted(owner) + "." + member + " (a call in it needs what the game passes now)");
                }
            }
            mod.unlinked.clear();
            mod.unlinked.addAll(wasUnlinked);
            mod.silent.clear();
            mod.silent.addAll(wasSilent);
            mod.grants.clear();
            mod.grants.addAll(wasGranted);
            mod.changed.clear();
            mod.changed.putAll(wasChanged);
        }
        Stages.add("  rewrite classes", rewriting);
        if (!between && needsLowerJava(mod, rewritten, entries)) {
            long lowering = System.nanoTime();
            olderJava.lowerJava(mod, rewritten, entries, name);
            Stages.add("  lower to older Java", lowering);
        }
        if (carryOut != null) {
            carryOut.firstMod = mod;
        }
        if (carryOut != null && lastPass == 0 && mod.lowered == 0 && mod.split.isEmpty()) {
            carryOut.canIncremental = true;
            carryOut.judged = judged;
            carryOut.entriesAfterData = new LinkedHashMap<>(entries);
            carryOut.rewrittenBeforeBundle = new HashMap<>(rewritten);
            carryOut.carriedAll = outermost && tree != null ? tree.copies : null;
            carryOut.planUnlinked = wasUnlinked;
            carryOut.planSilent = wasSilent;
            carryOut.planGrants = wasGranted;
            carryOut.planChanged = wasChanged;
            carryOut.classUnlinked = classU;
            carryOut.classSilent = classS;
            carryOut.classGrants = classG;
            carryOut.classChanged = classC;
        }
        long verifying = System.nanoTime();
        verifier.verify(mod, rewritten, entries);
        Stages.add("  verifier", verifying);
        return finalizePort(jar, name, mod, entries, rewritten, times, outermost, judged, fmj, nested, results, grants, carryIn, carryOut);
    }

    private boolean initOutermost(boolean outermost, Map<String, byte[]> entries, String name) throws IOException {
        if (outermost) {
            standIn.usedComponents.clear();
            libraries.used.clear();
            olderJava.treeStandins.clear();
            Map<String, List<byte[]>> all = new HashMap<>();
            carried(entries, name, all);
            tree = new Carried(all);
        }
        return outermost;
    }

    private JarEntries.Unpacked finalizePort(JarEntries.Unpacked jar, String name, Mod mod, Map<String, byte[]> entries, Map<String, byte[]> rewritten,
                                             Map<String, Long> times, boolean outermost, boolean judged, byte[] fmj, Set<String> nested,
                                             List<Map<String, Object>> results, Set<String> grants, NewerCode.FirstCarry carryIn, NewerCode.FirstCarry carryOut) throws IOException {
        standIn.bundle(mod, rewritten, entries, name);
        List<String> atFiles = AccessFiles.atFiles(entries);
        boolean useAt = fmj == null || (loader.equals("neoforge") && entries.containsKey(modMetadata.metadataFile()));
        String widener = fmj == null ? null : ModMetadata.widenerFile(fmj);
        if (!useAt && widener == null && !mod.grants.isEmpty()) {
            widener = "mmt-port.accesswidener";
            entries.put(widener, "accessWidener v2 named\n".getBytes(StandardCharsets.UTF_8));
        }
        if (useAt && !mod.grants.isEmpty()) {
            entries.putIfAbsent(atFiles.get(0), new byte[0]);
        }
        // The platform's own modules the jar nests, by file: left out, and asked of the platform the game runs (see below).
        // Not when the jar is the platform itself (Fabric API, every module nested), which players replace by the release's
        // own build and which, emptied, would link with nothing in it.
        Map<String, String> platformNested = new TreeMap<>();
        boolean platformItself = fmj != null && modMetadata.platformId(fmj) != null;
        for (var e : entries.entrySet()) {
            if (!platformItself && nested.contains(e.getKey()) && modMetadata.platformModule(e.getValue()) instanceof String id) {
                platformNested.put(e.getKey(), id);
            }
        }
        // Nested jars first: whether any jar of the tree uses a stand-in type decides what the outermost one carries.
        Map<String, byte[]> portedNested;
        if (carryIn != null && carryIn.portedNested != null) {
            portedNested = carryIn.portedNested;
            results.addAll(carryIn.nestedResults);
            carryIn.nestedChanges.forEach((k, v) -> mod.changed.merge(k, v, Integer::sum));
            if (carryIn.nestedUsedComponents != null) {
                standIn.usedComponents.addAll(carryIn.nestedUsedComponents);
            }
            olderJava.treeStandins.putAll(carryIn.nestedTreeStandins);
            libraries.used.putAll(carryIn.nestedLibsUsed);
        } else {
            portedNested = new HashMap<>();
            int resultsBeforeNested = results.size();
            Map<String, Integer> changedBeforeNested = carryOut != null ? new HashMap<>(mod.changed) : null;
            Set<String> compsBeforeNested = carryOut != null ? new LinkedHashSet<>(standIn.usedComponents) : null;
            Map<String, byte[]> standinsBeforeNested = carryOut != null ? new HashMap<>(olderJava.treeStandins) : null;
            Map<String, GameDiff.Library> libsBeforeNested = carryOut != null ? new HashMap<>(libraries.used) : null;
            Set<String> loadedByItself = JarEntries.selfLoaded(entries, JarEntries.listed(entries));
            List<Map.Entry<String, byte[]>> nestedJobs = new ArrayList<>();
            List<Boolean> nestedIntermediary = new ArrayList<>();
            for (var e : entries.entrySet()) {
                String n = e.getKey();
                boolean own = loadedByItself.contains(n);
                if (own && !loader.equals("fabric") && compareVersions(a.version, UNOBFUSCATED) < 0 && LoaderNames.intermediary(e.getValue())) {
                    nestedJobs.add(e);
                    nestedIntermediary.add(true);
                    continue;
                }
                String foreignName = own ? JarEntries.notIn(e.getValue(), a.classes::containsKey) : null;
                if (n.startsWith(CarriedLibraries.HOME)) {
                    portedNested.put(n, e.getValue()); // a library an earlier step carried: not the mod's code, nothing in it to port
                } else if (foreignName != null) {
                    portedNested.put(n, e.getValue());
                    mod.change("jar its own code renames at start left as it came: " + n + " names " + Exposure.dotted(foreignName) + ", which " + a.version + " lacks");
                } else if ((nested.contains(n) || n.startsWith("META-INF/jarjar/") && n.endsWith(".jar")) && modMetadata.platformModule(e.getValue()) == null) {
                    nestedJobs.add(e);
                    nestedIntermediary.add(false);
                }
            }
            if (pool != null && nestedJobs.size() >= 2) {
                int nj = nestedJobs.size();
                byte[][] jobOut = new byte[nj][];
                @SuppressWarnings("unchecked") List<Map<String, Object>>[] jobResults = new List[nj];
                JarPort[] jobChildren = new JarPort[nj];
                Set<String> sharedGrants = grants == null ? Set.of() : Set.copyOf(grants);
                JarEntries.runTasks(pool, nj, idx -> {
                    String n = nestedJobs.get(idx).getKey();
                    byte[] rawNested = nestedJobs.get(idx).getValue();
                    boolean interJob = nestedIntermediary.get(idx);
                    JarPort child = new JarPort(this);
                    child.tree = this.tree;
                    List<Map<String, Object>> localRes = new ArrayList<>();
                    String nestedName = name + "!" + n.substring(n.lastIndexOf('/') + 1);
                    if (interJob) {
                        byte[] read = child.loaderNames.fabricIn().jar(rawNested, new ModNames.Counts(), pool);
                        byte[] ported = child.port(read, nestedName, localRes, sharedGrants);
                        ModNames.Back back = compareVersions(b.version, UNOBFUSCATED) < 0 ? child.loaderNames.handBack() : null;
                        jobOut[idx] = back == null ? ported : back.jar(ported, ModNames.Back.methodNames(rawNested, back.interestingOrigNames()));
                    } else {
                        jobOut[idx] = child.port(rawNested, nestedName, localRes, sharedGrants);
                    }
                    jobResults[idx] = localRes;
                    jobChildren[idx] = child;
                });
                for (int i = 0; i < nj; i++) {
                    String n = nestedJobs.get(i).getKey();
                    portedNested.put(n, jobOut[i]);
                    if (nestedIntermediary.get(i)) {
                        mod.change("jar in Fabric's intermediary names its own code renames at start, ported through Mojang's");
                    }
                    results.addAll(jobResults[i]);
                    JarPort child = jobChildren[i];
                    standIn.usedComponents.addAll(child.standIn.usedComponents);
                    olderJava.treeStandins.putAll(child.olderJava.treeStandins);
                    libraries.used.putAll(child.libraries.used);
                    verifier.unfit.addAll(child.verifier.unfit);
                }
            } else {
                for (int i = 0; i < nestedJobs.size(); i++) {
                    String n = nestedJobs.get(i).getKey();
                    byte[] rawNested = nestedJobs.get(i).getValue();
                    String nestedName = name + "!" + n.substring(n.lastIndexOf('/') + 1);
                    if (nestedIntermediary.get(i)) {
                        byte[] read = loaderNames.fabricIn().jar(rawNested, new ModNames.Counts(), pool);
                        byte[] ported = port(read, nestedName, results, grants);
                        ModNames.Back back = compareVersions(b.version, UNOBFUSCATED) < 0 ? loaderNames.handBack() : null;
                        portedNested.put(n, back == null ? ported : back.jar(ported, ModNames.Back.methodNames(rawNested, back.interestingOrigNames())));
                        mod.change("jar in Fabric's intermediary names its own code renames at start, ported through Mojang's");
                    } else {
                        portedNested.put(n, port(rawNested, nestedName, results, grants));
                    }
                }
            }
            if (carryOut != null) {
                carryOut.portedNested = portedNested;
                carryOut.nestedResults = new ArrayList<>(results.subList(resultsBeforeNested, results.size()));
                Map<String, Integer> deltaChanges = new LinkedHashMap<>();
                for (var ce : mod.changed.entrySet()) {
                    int diff = ce.getValue() - changedBeforeNested.getOrDefault(ce.getKey(), 0);
                    if (diff > 0) {
                        deltaChanges.put(ce.getKey(), diff);
                    }
                }
                carryOut.nestedChanges = deltaChanges;
                Set<String> deltaComps = new LinkedHashSet<>();
                for (String c : standIn.usedComponents) {
                    if (!compsBeforeNested.contains(c)) {
                        deltaComps.add(c);
                    }
                }
                carryOut.nestedUsedComponents = deltaComps;
                Map<String, byte[]> deltaStandins = new TreeMap<>();
                for (var se : olderJava.treeStandins.entrySet()) {
                    if (!standinsBeforeNested.containsKey(se.getKey())) {
                        deltaStandins.put(se.getKey(), se.getValue());
                    }
                }
                carryOut.nestedTreeStandins = deltaStandins;
                Map<String, GameDiff.Library> deltaLibs = new TreeMap<>();
                for (var le : libraries.used.entrySet()) {
                    if (!libsBeforeNested.containsKey(le.getKey())) {
                        deltaLibs.put(le.getKey(), le.getValue());
                    }
                }
                carryOut.nestedLibsUsed = deltaLibs;
            }
        }
        JarEntries.redigest(entries, entries, portedNested, pool);
        if (outermost) {
            olderJava.carryStandins(mod, entries);
        }
        Map<String, String> typesPaths = new LinkedHashMap<>();
        if (outermost && !standIn.usedComponents.isEmpty()) {
            try {
                for (String comp : standIn.usedComponents) {
                    String typesPath = standIn.carryTypes(entries, fmj != null, comp);
                    typesPaths.put(comp, typesPath);
                    mod.change("stand-in types carried in " + typesPath);
                }
            } catch (RuntimeException unreadable) {
                // Metadata Json cannot read cannot list the jar, and the loader loads no jar it does not list.
                mod.unlinked.add("stand-in types not carried: the jar's metadata cannot be read (" + unreadable.getMessage() + ")");
                typesPaths.clear();
            }
        }
        Map<String, byte[]> written = new LinkedHashMap<>();
        for (var e : entries.entrySet()) {
            String n = e.getKey();
            byte[] data = e.getValue();
            if (n.matches("META-INF/[^/]+\\.(SF|RSA|DSA|EC)")) {
                continue;
            }
            if (n.equals("META-INF/MANIFEST.MF")) {
                data = JarEntries.unsigned(data);
            } else if (n.equals(ModMetadata.NEW_TOML) || n.equals(ModMetadata.OLD_TOML)) {
                data = modMetadata.metadata(mod, new String(data, StandardCharsets.UTF_8)).getBytes(StandardCharsets.UTF_8);
            } else if (n.equals("fabric.mod.json")) {
                data = OlderJava.runsOn(modMetadata.fabricMetadata(data, widener, platformNested), mod.lowered);
            } else if (n.equals("pack.mcmeta")) {
                data = modMetadata.packMetadata(mod, data);
            } else if (n.equals(widener)) {
                String text = accessFiles.accessWidener(mod, new String(data, StandardCharsets.UTF_8));
                if (!useAt && !mod.grants.isEmpty()) {
                    text += (text.endsWith("\n") ? "" : "\n") + "# Opened by mmt port: closed in " + to + ", used by this mod\n" + accessFiles.widenerLines(mod.grants);
                    mod.change("members opened through the mod's access widener");
                }
                data = text.getBytes(StandardCharsets.UTF_8);
            } else if (nested.contains(n) || n.startsWith("META-INF/jarjar/") && n.endsWith(".jar")) {
                String nestedId = platformItself ? modMetadata.platformModule(data) : platformNested.get(n);
                if (platformItself && nestedId != null) {
                    mod.skipped.add(n + ": the platform's own module, in the platform itself: the release's own build runs instead");
                } else if (nestedId != null) {
                    // The platform's own module (a Fabric API module a mod nests) is the old release's build of it. Fabric
                    // Loader runs the newest copy of a mod id, which on a port back is this one, made for the newer game
                    // (Mod Menu's fabric-screen-api-v1 from 1.20.1 failed its mixins in a 1.19.4 client). Left out, the
                    // mod depends on the id instead (fabricMetadata), which the release's own platform provides.
                    mod.skipped.add(n + ": the platform's own module, left out: the release's own " + nestedId + " runs instead");
                    continue;
                } else {
                    data = portedNested.get(n);
                }
            } else if (rewritten.containsKey(n)) {
                data = rewritten.get(n);
            } else if (atFiles.contains(n)) {
                String text = accessFiles.accessTransformer(mod, new String(data, StandardCharsets.UTF_8));
                if (useAt && n.equals(atFiles.get(0)) && !mod.grants.isEmpty()) {
                    text += (text.isEmpty() || text.endsWith("\n") ? "" : "\n") + "# Opened by mmt port: closed in " + to + ", used by this mod\n" + String.join("\n", mod.grants) + "\n";
                    mod.change("members opened through the mod's access transformer");
                }
                data = text.getBytes(StandardCharsets.UTF_8);
            }
            if (mod.lowered > 0 && n.endsWith(".json") && !n.equals("fabric.mod.json")) {
                data = OlderJava.mixinLevel(data, mod.lowered);
            }
            if (n.endsWith(".class")) {
                libraries.scan(data);
            }
            written.put(n, data);
        }
        for (var e : typesPaths.entrySet()) {
            String comp = e.getKey();
            String typesPath = e.getValue();
            // Written after the loop: the types are on the new release already, so this step does not port them again.
            if (written.containsKey(typesPath)) {
                throw new ZipException("duplicate entry: " + typesPath);
            }
            byte[] types = standIn.typesJar(comp);
            libraries.scanJar(types, typesPath);
            written.put(typesPath, types);
            times.put(typesPath, 0L);
        }
        if (outermost) {
            try {
                libraries.nest(mod, written, times, fmj != null);
            } catch (RuntimeException unreadable) {
                mod.unlinked.add("library not carried: the jar's metadata cannot be read (" + unreadable.getMessage() + ")");
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("jar", name);
        result.put("changed", mod.changed);
        result.put("unlinked", new ArrayList<>(mod.unlinked));
        result.put("silent", new ArrayList<>(mod.silent));
        result.put("skipped", new ArrayList<>(mod.skipped));
        result.put("refused", new ArrayList<>(mod.refused));
        if (judged) {
            result.put("data", new ArrayList<>(mod.data));
        }
        results.add(result);
        if (outermost) {
            // Read only while its jar is ported: held after, it is a jar's classes more than the worker's next jar needs.
            tree = new Carried(Map.of());
        }
        return JarEntries.Unpacked.written(written, times, jar.passive());
    }

    /**
     * Incremental second port for NewerCode.portForward: copy() only edits a handful of redirected classes and adds
     * copied static helper classes, leaving all other classes, DataIds, and nested jars identical to first port.
     */
    private JarEntries.Unpacked portIncrementalSecond(JarEntries.Unpacked jar, String name, List<Map<String, Object>> results, Set<String> grants,
                                                      NewerCode.Copied preCopied, NewerCode.FirstCarry carryIn) throws IOException {
        Map<String, Long> times = new HashMap<>(jar.times());
        Map<String, byte[]> entries = new LinkedHashMap<>(carryIn.entriesAfterData);
        Set<String> dirtyKeys = preCopied.dirtyKeys();
        for (String dk : dirtyKeys) {
            byte[] b = preCopied.entries().get(dk);
            if (b != null) {
                entries.put(dk, b);
            }
        }
        boolean outermost = grants == null;
        if (outermost) {
            standIn.usedComponents.clear();
            libraries.used.clear();
            olderJava.treeStandins.clear();
            if (carryIn.carriedAll != null) {
                Map<String, List<byte[]>> all = new HashMap<>(carryIn.carriedAll.size() * 2);
                carryIn.carriedAll.forEach((k, v) -> all.put(k, new ArrayList<>(v)));
                for (String dk : dirtyKeys) {
                    byte[] b = entries.get(dk);
                    if (b != null && dk.endsWith(".class") && !dk.startsWith("META-INF/versions/")) {
                        try {
                            String cn = JarEntries.readClassName(b);
                            List<byte[]> list = all.computeIfAbsent(cn, x -> new ArrayList<>());
                            if (list.isEmpty()) {
                                list.add(b);
                            } else {
                                list.set(0, b);
                            }
                        } catch (RuntimeException unreadable) {
                            // read() skips such a class too
                        }
                    }
                }
                tree = new Carried(all);
            } else {
                initOutermost(true, entries, name);
            }
        }
        Mod firstMod = carryIn.firstMod;
        Mod mod = new Mod();
        mod.foreign.addAll(firstMod.foreign);
        mod.classes.putAll(firstMod.classes);
        mod.bytes.putAll(firstMod.bytes);
        mod.renamedDecl.putAll(firstMod.renamedDecl);
        mod.copies.putAll(firstMod.copies);
        mod.superHook.putAll(firstMod.superHook);
        mod.mixinTargets.putAll(firstMod.mixinTargets);
        mod.raised.putAll(firstMod.raised);
        mod.accessors.putAll(firstMod.accessors);
        mod.shadowFields.addAll(firstMod.shadowFields);
        mod.shadowMethods.addAll(firstMod.shadowMethods);
        mod.shadowTargets.putAll(firstMod.shadowTargets);
        mod.accessorTargets.putAll(firstMod.accessorTargets);
        mod.widened.addAll(firstMod.widened);
        mod.skipped.addAll(firstMod.skipped);
        mod.refused.addAll(firstMod.refused);
        mod.data.addAll(firstMod.data);
        mod.subscribers.putAll(firstMod.subscribers);
        mod.listeners.putAll(firstMod.listeners);
        mod.toModBus.addAll(firstMod.toModBus);
        mod.subscriberValues.putAll(firstMod.subscriberValues);
        mod.listenerMethods.putAll(firstMod.listenerMethods);
        mod.injectors.putAll(firstMod.injectors);
        mod.wraps.putAll(firstMod.wraps);
        mod.retargets.putAll(firstMod.retargets);
        mod.points.putAll(firstMod.points);
        mod.localNames.putAll(firstMod.localNames);
        mod.invokers.putAll(firstMod.invokers);
        mod.movedMixins.putAll(firstMod.movedMixins);
        mod.adapters.putAll(firstMod.adapters);
        mod.staticized.addAll(firstMod.staticized);
        mod.argIndexes.putAll(firstMod.argIndexes);
        mod.bridges.putAll(firstMod.bridges);
        mod.references.putAll(firstMod.references);
        mod.requires.putAll(firstMod.requires);
        mod.supers.putAll(firstMod.supers);
        mod.kept.addAll(firstMod.kept);
        mod.unmoved.addAll(firstMod.unmoved);
        mod.twins.putAll(firstMod.twins);
        mod.canWiden = firstMod.canWiden;
        mod.unlinked.addAll(carryIn.planUnlinked);
        mod.silent.addAll(carryIn.planSilent);
        mod.grants.addAll(carryIn.planGrants);
        mod.changed.putAll(carryIn.planChanged);
        if (!preCopied.members().isEmpty()) {
            mod.change("older game code copied for: " + preCopied.members());
        }
        // Re-apply non-dirty classes' exact rewrite deltas from first port.
        for (var e : carryIn.classUnlinked.entrySet()) {
            if (!dirtyKeys.contains(e.getKey())) {
                mod.unlinked.addAll(e.getValue());
            }
        }
        for (var e : carryIn.classSilent.entrySet()) {
            if (!dirtyKeys.contains(e.getKey())) {
                mod.silent.addAll(e.getValue());
            }
        }
        for (var e : carryIn.classGrants.entrySet()) {
            if (!dirtyKeys.contains(e.getKey())) {
                mod.grants.addAll(e.getValue());
            }
        }
        for (var e : carryIn.classChanged.entrySet()) {
            if (!dirtyKeys.contains(e.getKey())) {
                e.getValue().forEach((k, v) -> mod.changed.merge(k, v, Integer::sum));
            }
        }
        // Read & rewrite ONLY the dirty classes (typically 2-5 classes out of thousands).
        Map<String, byte[]> rewritten = new HashMap<>(carryIn.rewrittenBeforeBundle);
        Map<String, byte[]> jarEntries = entries;
        List<String> dirtyToRewrite = new ArrayList<>();
        for (String dk : dirtyKeys) {
            byte[] raw = entries.get(dk);
            if (raw == null || !dk.endsWith(".class") || dk.startsWith("META-INF/versions/") || mod.foreign.contains(dk)) {
                continue;
            }
            byte[] chained = PortChains.apply(raw, pairs, (o, k, n, d) -> {
                GameDiff.Cls c = Exposure.declaring(a, o, k, n, d);
                return c == null ? null : c.name;
            }, owner -> interfaceIn(jarEntries, owner));
            entries.put(dk, chained);
            read(mod, chained);
            dirtyToRewrite.add(dk);
        }
        int keptBefore = mod.kept.size();
        int unmovedBefore = mod.unmoved.size();
        int twinsBefore = mod.twins.size();
        for (String dk : dirtyToRewrite) {
            byte[] raw = entries.get(dk);
            rewritten.put(dk, rewriteOrReport(mod, raw));
        }
        // If dirty rewrite triggered new kept/unmoved/twins (rare), fall back cleanly to full portOnce.
        if (mod.kept.size() != keptBefore || mod.unmoved.size() != unmovedBefore || mod.twins.size() != twinsBefore) {
            return portOnce(jar, name, results, grants, Set.of(), preCopied, null, null);
        }
        mod.semanticallyUnchanged.addAll(firstMod.semanticallyUnchanged);
        mod.semanticallyUnchanged.removeAll(dirtyToRewrite);
        if (mod.unlinked.isEmpty() && !firstMod.unlinked.isEmpty()) {
            verifier.verify(mod, rewritten, entries);
        } else {
            verifier.verify(mod, rewritten, entries, new HashSet<>(dirtyToRewrite));
        }
        byte[] fmj = entries.get("fabric.mod.json");
        Map<String, String> notLoaded = bundledMods.notLoaded(entries, name);
        Set<String> nested = JarEntries.nested(entries);
        nested.removeAll(notLoaded.keySet());
        return finalizePort(jar, name, mod, entries, rewritten, times, outermost, carryIn.judged, fmj, nested, results, grants, carryIn, null);
    }

    /** The data pass (DataIds) on a jar's own entries; whether it judged the ids against the release ported to. */
    boolean data(Mod mod, Map<String, byte[]> entries) {
        if (dataStep == null && origin == null) {
            return false; // a porter made in code (tests) has no releases to read reports of unless it is given a step
        }
        if (dataStep == null) {
            String written = dataOrigin != null ? dataOrigin : origin != null ? origin : a.version;
            dataStep = DataIds.Step.of(written, a.version, b.version, !between);
        }
        if (dataStep.idle()) {
            return false;
        }
        DataIds pass = new DataIds(dataStep);
        pass.apply(entries, pool);
        pass.changed.forEach((kind, n) -> mod.changed.merge(kind, n, Integer::sum));
        mod.silent.addAll(pass.silent);
        mod.data.addAll(pass.left);
        return dataStep.target() != null;
    }

    // The last release of the whole port, which with origin decides the nested jars it carries (notLoaded): a step between
    // them would retarget a module it carries to a release its bundle has no module for. Null: this step's own releases.
    String portTo;
    // A port of several steps: each jar's choice of nested jars by its name as port names it (outer.jar!inner.jar), made
    // at the first step and kept for every step after, where a module a step ported asks for that step's release. Null: chosen each time.
    Map<String, Map<String, String>> decided;

    /** notLoaded for Fabric Loader on a port from from to until. */
    static Map<String, String> fabricNotLoaded(Map<String, byte[]> entries, String from, String until) {
        Map<String, String> out = new TreeMap<>();
        Map<String, Object> ranges = new TreeMap<>();
        for (String n : JarEntries.nested(entries)) {
            Object range = BundledMods.fabricMinecraft(entries.get(n));
            if (range != null) {
                ranges.put(n, range);
            }
        }
        String forNew = null;
        for (var e : ranges.entrySet()) {
            if (forNew == null && BundledMods.fabricAccepts(e.getValue(), until) && !BundledMods.fabricAccepts(e.getValue(), from)) {
                forNew = e.getKey();
            }
        }
        for (var e : ranges.entrySet()) {
            boolean old = BundledMods.fabricAccepts(e.getValue(), from);
            boolean now = BundledMods.fabricAccepts(e.getValue(), until);
            String range = "minecraft " + Json.write(e.getValue());
            if (!old && !now) {
                out.put(e.getKey(), "not loaded on " + from + " or " + until + " (" + range + ")");
            } else if (old && !now && forNew != null) {
                out.put(e.getKey(), "for " + from + " (" + range + "); the loader runs " + forNew.substring(forNew.lastIndexOf('/') + 1) + " on " + until + " instead");
            }
        }
        return out;
    }

    /** Parses only class declarations (no bytecode decode) via ASM SKIP_CODE — ~20x faster than GameDiff.parse(bytes). */
    static GameDiff.RawCls parseHeaderOnly(byte[] bytes) {
        ClassReader r = new ClassReader(bytes);
        GameDiff.RawCls rc = new GameDiff.RawCls();
        rc.bytes = bytes;
        rc.name = r.getClassName();
        rc.flags = r.getAccess();
        rc.sup = r.getSuperName();
        rc.ifaces = List.of(r.getInterfaces());
        r.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public FieldVisitor visitField(int access, String name, String desc, String signature, Object value) {
                rc.fields.put(name, new String[] { desc, Integer.toString(access), value == null ? null : String.valueOf(value) });
                return null;
            }

            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
                addRawMeth(rc, access, name, desc);
                return null;
            }
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return rc;
    }

    private static void addRawMeth(GameDiff.RawCls rc, int access, String name, String desc) {
        GameDiff.RawMeth m = new GameDiff.RawMeth();
        m.name = name;
        m.desc = desc;
        m.flags = access;
        m.hasCode = (access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) == 0;
        rc.methods.put(name + desc, m);
    }

    void read(Mod mod, byte[] bytes) {
        ClassReader reader;
        try {
            reader = new ClassReader(bytes);
        } catch (RuntimeException unreadable) {
            return;
        }
        GameDiff.RawCls rc = new GameDiff.RawCls();
        rc.bytes = bytes;
        rc.name = reader.getClassName();
        rc.flags = reader.getAccess();
        rc.sup = reader.getSuperName();
        rc.ifaces = List.of(reader.getInterfaces());
        try {
            reader.accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public AnnotationVisitor visitAnnotation(String desc, boolean visible) {
                    if (EveryStart.MOD_ANNOTATIONS.contains(desc)) {
                        mod.modAnnotated.add(rc.name);
                    }
                    if (desc.equals(EventBuses.SUBSCRIBER)) {
                        mod.subscribers.put(rc.name, false);
                        List<Object[]> values = mod.subscriberValues.computeIfAbsent(rc.name, k -> new ArrayList<>());
                        return new AnnotationVisitor(Opcodes.ASM9) {
                            @Override
                            public void visit(String name, Object value) {
                                values.add(new Object[] { name, value });
                            }

                            @Override
                            public void visitEnum(String name, String d, String value) {
                                if ("bus".equals(name)) {
                                    mod.subscribers.put(rc.name, true);
                                }
                            }

                            @Override
                            public AnnotationVisitor visitArray(String name) {
                                List<String[]> items = new ArrayList<>();
                                values.add(new Object[] { name, items });
                                return new AnnotationVisitor(Opcodes.ASM9) {
                                    @Override
                                    public void visitEnum(String n, String d, String value) {
                                        items.add(new String[] { d, value });
                                    }
                                };
                            }
                        };
                    }
                    if (!desc.equals("Lorg/spongepowered/asm/mixin/Mixin;")) {
                        return null;
                    }
                    List<String> targets = mod.mixinTargets.computeIfAbsent(rc.name, k -> new ArrayList<>());
                    return new AnnotationVisitor(Opcodes.ASM9) {
                        @Override
                        public AnnotationVisitor visitArray(String name) {
                            return new AnnotationVisitor(Opcodes.ASM9) {
                                @Override
                                public void visit(String n, Object value) {
                                    if (value instanceof Type t) {
                                        targets.add(t.getInternalName());
                                    } else if (value instanceof String s) {
                                        String t = s.startsWith("L") && s.endsWith(";") ? s.substring(1, s.length() - 1) : s;
                                        targets.add(t.replace('.', '/'));
                                    }
                                }
                            };
                        }

                        @Override
                        public void visit(String name, Object value) {
                            if (value instanceof Type t) {
                                targets.add(t.getInternalName());
                            }
                        }
                    };
                }

                @Override
                public FieldVisitor visitField(int access, String name, String desc, String signature, Object value) {
                    rc.fields.put(name, new String[] { desc, Integer.toString(access), value == null ? null : String.valueOf(value) });
                    return new FieldVisitor(Opcodes.ASM9) {
                        @Override
                        public AnnotationVisitor visitAnnotation(String annotation, boolean visible) {
                            if (annotation.equals(MixinMembers.SHADOW)) {
                                mod.shadowFields.add(rc.name + "." + name);
                            }
                            return null;
                        }
                    };
                }

                // @Accessor("field") / @Invoker("method"), or with no value the name Mixin infers from the method's own name.
                @Override
                public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
                    addRawMeth(rc, access, name, desc);
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override
                        public AnnotationVisitor visitAnnotation(String annotation, boolean visible) {
                            Type[] params = Type.getArgumentTypes(desc);
                            if (annotation.equals(EventBuses.LISTENER) && params.length == 1 && params[0].getSort() == Type.OBJECT) {
                                mod.listeners.computeIfAbsent(rc.name, k -> new ArrayList<>()).add(params[0].getInternalName());
                                EventBuses.Listener l = new EventBuses.Listener(name, desc, access, params[0].getInternalName(), new ArrayList<>());
                                mod.listenerMethods.computeIfAbsent(rc.name, k -> new ArrayList<>()).add(l);
                                return new AnnotationVisitor(Opcodes.ASM9) {
                                    @Override
                                    public void visit(String n, Object value) {
                                        l.values().add(new Object[] { n, value });
                                    }

                                    @Override
                                    public void visitEnum(String n, String d, String value) {
                                        l.values().add(new Object[] { n, d, value });
                                    }
                                };
                            }
                            if (annotation.equals(MixinMembers.SHADOW) || annotation.equals(MixinMembers.OVERWRITE)) {
                                mod.shadowMethods.add(rc.name + "." + name + desc);
                            }
                            if (annotation.equals(MixinRetargets.WRAP_METHOD)) {
                                MixinRetargets.Injector inj = new MixinRetargets.Injector(annotation, new ArrayList<>(), new ArrayList<>(), new int[] { -1 }, new int[] { -1, -1, -1 }, new boolean[1], new boolean[1]);
                                mod.wraps.put(rc.name + "." + name + desc, inj);
                                return MixinRetargets.injection(inj, null);
                            }
                            if (MixinRetargets.INJECTORS.contains(annotation)) {
                                MixinRetargets.Injector inj = new MixinRetargets.Injector(annotation, new ArrayList<>(), new ArrayList<>(), new int[] { -1 }, new int[] { -1, -1, -1 }, new boolean[1], new boolean[1]);
                                mod.injectors.put(rc.name + "." + name + desc, inj);
                                return MixinRetargets.injection(inj, null);
                            }
                            String kind = MixinMembers.ACCESSORS.get(annotation);
                            if (kind == null) {
                                return null;
                            }
                            String key = rc.name + "." + name + desc;
                            mod.accessors.put(key, new String[] { kind, null });
                            return new AnnotationVisitor(Opcodes.ASM9) {
                                @Override
                                public void visit(String n, Object value) {
                                    if ("value".equals(n) && value instanceof String s && !s.isEmpty()) {
                                        mod.accessors.put(key, new String[] { kind, s });
                                    }
                                }
                            };
                        }
                    };
                }
            }, ClassReader.SKIP_CODE);
        } catch (RuntimeException unreadable) {
            return;
        }
        mod.classes.put(rc.name, rc);
        mod.bytes.put(rc.name, bytes);
    }

    /** Computes the set of mod/rule classes whose reference in a class's constant pool requires running rewrite(). */
    void buildTouchable(Mod mod) {
        Set<String> t = mod.touchable;
        t.clear();
        t.addAll(ruleOwners());
        t.addAll(mod.mixinTargets.keySet());
        t.addAll(mod.bridges.keySet());
        t.addAll(mod.references.keySet());
        t.addAll(mod.subscribers.keySet());
        t.addAll(mod.listeners.keySet());
        t.addAll(mod.split.keySet());
        t.addAll(mod.movedMixins.keySet());
        t.addAll(mod.copies.keySet());
        t.addAll(mod.supers.keySet());
        t.addAll(mod.raised.keySet());
        for (String k : mod.renamedDecl.keySet()) {
            int dot = k.indexOf('.');
            if (dot > 0) {
                t.add(k.substring(0, dot));
            }
        }
        for (String k : mod.accessors.keySet()) {
            int dot = k.indexOf('.');
            if (dot > 0) {
                t.add(k.substring(0, dot));
            }
        }
        for (String k : mod.injectors.keySet()) {
            int dot = k.indexOf('.');
            if (dot > 0) {
                t.add(k.substring(0, dot));
            }
        }
        for (String k : mod.shadowFields) {
            int dot = k.indexOf('.');
            if (dot > 0) {
                t.add(k.substring(0, dot));
            }
        }
        for (String k : mod.twins.keySet()) {
            int dot = k.indexOf('.');
            if (dot > 0) {
                t.add(k.substring(0, dot));
            }
        }
        for (String w : mod.widened) {
            int dot = w.indexOf('.');
            if (dot > 0) {
                t.add(w.substring(0, dot));
            } else {
                t.add(w);
            }
        }
        Set<String> rel = rewriteRelevant();
        // Any mod class that directly or transitively extends/implements a changed/relevant class or an unknown external class.
        Map<String, List<String>> modChildren = new HashMap<>();
        Deque<String> q = new ArrayDeque<>();
        for (GameDiff.RawCls rc : mod.classes.values()) {
            boolean touchesExternal = false;
            if (rc.sup != null) {
                if (mod.classes.containsKey(rc.sup)) {
                    modChildren.computeIfAbsent(rc.sup, k -> new ArrayList<>()).add(rc.name);
                } else if (rel.contains(rc.sup) || (!a.classes.containsKey(rc.sup) && !isSafeNonGameSuper(rc.sup))) {
                    touchesExternal = true;
                }
            }
            for (String iface : rc.ifaces) {
                if (mod.classes.containsKey(iface)) {
                    modChildren.computeIfAbsent(iface, k -> new ArrayList<>()).add(rc.name);
                } else if (rel.contains(iface) || (!a.classes.containsKey(iface) && !isSafeNonGameSuper(iface))) {
                    touchesExternal = true;
                }
            }
            if (touchesExternal && t.add(rc.name)) {
                q.add(rc.name);
            }
        }
        q.addAll(t);
        while (!q.isEmpty()) {
            String cur = q.poll();
            for (String ch : modChildren.getOrDefault(cur, List.of())) {
                if (t.add(ch)) {
                    q.add(ch);
                }
            }
        }
        mod.touchableBytes = t.isEmpty() ? JarEntries.ByteNameSet.EMPTY : new JarEntries.ByteNameSet(t);
    }

    /** Fast 2-byte class-version check: skips Downgrade entirely when every class already runs on target release's Java. */
    private boolean needsLowerJava(Mod mod, Map<String, byte[]> rewritten, Map<String, byte[]> entries) {
        int maxMajor = (b.java > 0 ? b.java : StandinClasses.standinJava(b.version)) + 44;
        for (byte[] raw : rewritten.values()) {
            if (raw != null && raw.length >= 8 && (((raw[6] & 0xFF) << 8) | (raw[7] & 0xFF)) > maxMajor) {
                return true;
            }
        }
        for (String n : mod.foreign) {
            byte[] raw = entries.get(n);
            if (raw != null && raw.length >= 8 && (((raw[6] & 0xFF) << 8) | (raw[7] & 0xFF)) > maxMajor) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> computePassDirtyOwners(Mod mod, Set<String> prevKept, Set<String> prevUnmoved,
                                                      Set<String> prevSupers, Set<String> newTwinOwners, Set<String> droppedInPass) {
        Set<String> dirty = new HashSet<>();
        if (mod.kept.size() > prevKept.size()) {
            Set<String> addedKept = new HashSet<>(mod.kept);
            addedKept.removeAll(prevKept);
            for (var be : mod.bridges.entrySet()) {
                for (Overrides.Bridge br : be.getValue()) {
                    if (addedKept.contains(br.target() + br.targetDesc())) {
                        dirty.add(be.getKey());
                        break;
                    }
                }
            }
        }
        if (mod.unmoved.size() > prevUnmoved.size()) {
            for (String u : mod.unmoved) {
                if (!prevUnmoved.contains(u)) {
                    int dot = u.indexOf('.');
                    if (dot > 0) {
                        dirty.add(u.substring(0, dot));
                    }
                }
            }
        }
        if (mod.supers.size() > prevSupers.size()) {
            for (String s : mod.supers.keySet()) {
                if (!prevSupers.contains(s)) {
                    dirty.add(s);
                }
            }
        }
        dirty.addAll(mod.raised.keySet());
        if (newTwinOwners != null) {
            dirty.addAll(newTwinOwners);
        }
        if (droppedInPass != null) {
            dirty.addAll(droppedInPass);
        }
        if (dirty.isEmpty()) {
            return dirty;
        }
        Map<String, List<String>> modSub = new HashMap<>();
        for (GameDiff.RawCls rc : mod.classes.values()) {
            if (rc.sup != null && mod.classes.containsKey(rc.sup)) {
                modSub.computeIfAbsent(rc.sup, k -> new ArrayList<>()).add(rc.name);
            }
            for (String iface : rc.ifaces) {
                if (mod.classes.containsKey(iface)) {
                    modSub.computeIfAbsent(iface, k -> new ArrayList<>()).add(rc.name);
                }
            }
        }
        closeDownward(dirty, modSub);
        return dirty;
    }

    private static boolean isSafeNonGameSuper(String name) {
        return name.startsWith("java/") || name.startsWith("javax/") || name.startsWith("kotlin/") || name.startsWith("kotlinx/") || name.startsWith("scala/");
    }

    /** Fast constant-pool prefilter: if a class references zero changed/ruled/mapped/touchable types, rewrite() is an identity no-op. */
    boolean canSkipRewrite(Mod mod, byte[] bytes) {
        return !JarEntries.referencesAny(bytes, rewriteRelevantBytes(), mod.touchableBytes);
    }

    // ---- Linking: where the old release declares a member, and whether the new one has it as the JVM sees it.

    String cls(String internal) {
        return classMap.getOrDefault(internal, internal);
    }

    String desc(String d) {
        if (d == null || d.indexOf('L') < 0 || classMap.isEmpty()) {
            return d;
        }
        if (routesDropped == 0) {
            return descCache.computeIfAbsent(d, k -> mapDesc(k, classMap));
        }
        return mapDesc(d, classMap);
    }

    String oldDesc(String d) {
        if (d == null || d.indexOf('L') < 0 || inverse.isEmpty()) {
            return d;
        }
        if (routesDropped == 0) {
            return oldDescCache.computeIfAbsent(d, k -> mapDesc(k, inverse));
        }
        return mapDesc(d, inverse);
    }

    static final Pattern CLASS_IN_DESC = Pattern.compile("L([^;<]+)([;<])");

    static String mapDesc(String d, Map<String, String> names) {
        return d == null ? null : Exposure.renameClasses(d, true, n -> names.getOrDefault(n, n));
    }

    record Decl(String owner, boolean game) {}

    Carried tree = new Carried(Map.of()); // every class the jar being ported and its nested jars carry

    /**
     * The classes a jar and its nested jars carry, each read only when asked for: a long port asked for few of them at each
     * step, and reading every class of every jar at every step was a twentieth of the port. A name carried twice is the
     * first copy that reads.
     */
    static final class Carried {
        final Map<String, List<byte[]>> copies;
        final Map<String, Optional<GameDiff.RawCls>> read = new java.util.concurrent.ConcurrentHashMap<>();

        Carried(Map<String, List<byte[]>> copies) {
            this.copies = copies;
        }

        GameDiff.RawCls get(String name) {
            return read.computeIfAbsent(name, n -> {
                for (byte[] bytes : copies.getOrDefault(n, List.of())) {
                    try {
                        return Optional.of(parseHeaderOnly(bytes));
                    } catch (RuntimeException unreadable) {
                        // read() skips such a class too
                    }
                }
                return Optional.empty();
            }).orElse(null);
        }
    }

    /** Every class in a jar and its nested jars, by name. */
    void carried(Map<String, byte[]> entries, String name, Map<String, List<byte[]>> out) throws IOException {
        for (var e : entries.entrySet()) {
            if (e.getKey().endsWith(".class") && !e.getKey().startsWith("META-INF/versions/")) {
                try {
                    out.computeIfAbsent(JarEntries.readClassName(e.getValue()), k -> new ArrayList<>()).add(e.getValue());
                } catch (RuntimeException unreadable) {
                    // read() skips such a class too
                }
            }
        }
        for (String n : bundledMods.loadedNested(entries, name)) {
            String inner = name + "!" + n.substring(n.lastIndexOf('/') + 1);
            carried(JarEntries.entriesCodeAndMeta(entries.get(n), inner), inner, out);
        }
    }

    // ---- What changes in the mod's own declarations: overrides of renamed game methods, mixin shadows and accessors.

    void plan(Mod mod) {
        standIn.narrowedOverloads(mod);
        // Compute which mod classes transitively extend/implement any class in a.classes (or classMap).
        // Classes that only extend java/lang/Object (or other non-game mod classes) can never override a game method,
        // inherit an unimplemented game abstract method, or delegate to a changed game super-constructor (~75% of classes).
        Set<String> reachesGame = new HashSet<>();
        Map<String, List<String>> modSub = new HashMap<>();
        Deque<String> rq = new ArrayDeque<>();
        for (GameDiff.RawCls rc : mod.classes.values()) {
            boolean direct = false;
            if (rc.sup != null) {
                if (mod.classes.containsKey(rc.sup)) {
                    modSub.computeIfAbsent(rc.sup, k -> new ArrayList<>()).add(rc.name);
                } else if (a.classes.containsKey(rc.sup) || classMap.containsKey(rc.sup)) {
                    direct = true;
                }
            }
            for (String iface : rc.ifaces) {
                if (mod.classes.containsKey(iface)) {
                    modSub.computeIfAbsent(iface, k -> new ArrayList<>()).add(rc.name);
                } else if (a.classes.containsKey(iface) || classMap.containsKey(iface)) {
                    direct = true;
                }
            }
            if (direct && reachesGame.add(rc.name)) {
                rq.add(rc.name);
            }
        }
        while (!rq.isEmpty()) {
            String cur = rq.poll();
            for (String ch : modSub.getOrDefault(cur, List.of())) {
                if (reachesGame.add(ch)) {
                    rq.add(ch);
                }
            }
        }
        List<GameDiff.RawCls> allClasses = new ArrayList<>(mod.classes.values());
        if (pool != null && allClasses.size() >= 256) {
            int n = allClasses.size();
            JarEntries.ByteNameSet changedIfaces = routesDropped == 0 ? changedInterfacesBytes() : null;
            @SuppressWarnings("unchecked") List<Object[]>[] scanned = new List[n];
            runChunks(n, 32, (lo, hi) -> {
                for (int i = lo; i < hi; i++) {
                    scanned[i] = Overrides.scanLambdas(mod.bytes.get(allClasses.get(i).name), changedIfaces);
                }
            });
            for (int i = 0; i < n; i++) {
                overrides.applyLambdas(mod, allClasses.get(i), scanned[i]);
            }
            List<GameDiff.RawCls> active = new ArrayList<>();
            for (GameDiff.RawCls rc : allClasses) {
                if (!mod.mixinTargets.getOrDefault(rc.name, List.of()).isEmpty() || reachesGame.contains(rc.name)) {
                    active.add(rc);
                }
            }
            if (active.size() >= 64) {
                int m = active.size();
                Mod[] views = new Mod[m];
                runChunks(m, 16, (lo, hi) -> {
                    for (int i = lo; i < hi; i++) {
                        GameDiff.RawCls rc = active.get(i);
                        Mod view = Mod.planView(mod, rc.name);
                        Mod prev = PLANNING.get();
                        PLANNING.set(view);
                        try {
                            planSingleClass(view, rc, reachesGame);
                        } finally {
                            if (prev == null) {
                                PLANNING.remove();
                            } else {
                                PLANNING.set(prev);
                            }
                        }
                        views[i] = view;
                    }
                });
                for (int i = 0; i < m; i++) {
                    mergePlanView(mod, active.get(i).name, views[i]);
                }
            } else {
                for (GameDiff.RawCls rc : active) {
                    planSingleClass(mod, rc, reachesGame);
                }
            }
        } else {
            for (GameDiff.RawCls rc : allClasses) {
                overrides.lambdas(mod, rc);
                planSingleClass(mod, rc, reachesGame);
            }
        }
        for (GameDiff.RawCls rc : allClasses) {
            if (reachesGame.contains(rc.name) && mod.mixinTargets.getOrDefault(rc.name, List.of()).isEmpty()) {
                abstractMethods.abstracts(mod, rc);
            }
        }
        // A mod class's constructor moves after its mod superclass's has (1.17: a renderer extending the mod's own renderer).
        for (boolean grew = true; grew;) {
            grew = false;
            for (GameDiff.RawCls rc : allClasses) {
                if (reachesGame.contains(rc.name) && mod.mixinTargets.getOrDefault(rc.name, List.of()).isEmpty()) {
                    for (GameDiff.RawMeth m : List.copyOf(rc.methods.values())) {
                        grew |= m.name.equals("<init>") && constructors.constructor(mod, rc, m);
                    }
                }
            }
        }
    }

    /** Executes [0, n) in work-stealing chunks on pool (caller's ForkJoinPool worker helps execute). */
    void runChunks(int n, int chunkSize, JarEntries.IntRange body) {
        JarEntries.runChunks(pool, n, chunkSize, body);
    }

    private static void mergeReadMod(Mod target, Mod src) {
        if (src == null) {
            return;
        }
        target.classes.putAll(src.classes);
        target.bytes.putAll(src.bytes);
        target.modAnnotated.addAll(src.modAnnotated);
        target.subscribers.putAll(src.subscribers);
        src.subscriberValues.forEach((k, v) -> target.subscriberValues.computeIfAbsent(k, x -> new ArrayList<>()).addAll(v));
        src.mixinTargets.forEach((k, v) -> target.mixinTargets.computeIfAbsent(k, x -> new ArrayList<>()).addAll(v));
        target.shadowFields.addAll(src.shadowFields);
        target.shadowMethods.addAll(src.shadowMethods);
        src.listeners.forEach((k, v) -> target.listeners.computeIfAbsent(k, x -> new ArrayList<>()).addAll(v));
        src.listenerMethods.forEach((k, v) -> target.listenerMethods.computeIfAbsent(k, x -> new ArrayList<>()).addAll(v));
        target.injectors.putAll(src.injectors);
        target.wraps.putAll(src.wraps);
        target.accessors.putAll(src.accessors);
    }

    private static void mergePlanView(Mod target, String cls, Mod view) {
        target.unlinked.addAll(view.unlinked);
        target.silent.addAll(view.silent);
        target.refused.addAll(view.refused);
        view.changed.forEach((k, v) -> target.changed.merge(k, v, Integer::sum));
        target.renamedDecl.putAll(view.renamedDecl);
        view.copies.forEach((k, v) -> target.copies.computeIfAbsent(k, x -> new ArrayList<>()).addAll(v));
        target.superHook.putAll(view.superHook);
        view.raised.forEach((k, v) -> target.raised.computeIfAbsent(k, x -> new TreeMap<>()).putAll(v));
        target.shadowTargets.putAll(view.shadowTargets);
        target.accessorTargets.putAll(view.accessorTargets);
        target.invokers.putAll(view.invokers);
        view.localNames.forEach((k, v) -> target.localNames.computeIfAbsent(k, x -> new HashMap<>()).putAll(v));
        target.retargets.putAll(view.retargets);
        target.points.putAll(view.points);
        target.movedMixins.putAll(view.movedMixins);
        target.adapters.putAll(view.adapters);
        target.staticized.addAll(view.staticized);
        target.argIndexes.putAll(view.argIndexes);
        List<Overrides.Bridge> b = view.bridges.get(cls);
        if (b != null) {
            target.bridges.put(cls, b);
        }
    }

    private static void recordPerClassDeltas(String key, Set<String> u, Set<String> s, Set<String> g, Map<String, Integer> c,
                                             Set<String> origU, Set<String> origS, Set<String> origG, Map<String, Integer> origC,
                                             Map<String, List<String>> classU, Map<String, List<String>> classS,
                                             Map<String, List<String>> classG, Map<String, Map<String, Integer>> classC) {
        if (!u.isEmpty()) {
            classU.put(key, new ArrayList<>(u));
            origU.addAll(u);
        }
        if (!s.isEmpty()) {
            classS.put(key, new ArrayList<>(s));
            origS.addAll(s);
        }
        if (!g.isEmpty()) {
            classG.put(key, new ArrayList<>(g));
            origG.addAll(g);
        }
        if (!c.isEmpty()) {
            classC.put(key, new HashMap<>(c));
            c.forEach((k, v) -> origC.merge(k, v, Integer::sum));
        }
    }

    private static void mergeRewriteView(Mod target, String key, Mod view, boolean recordPerClass,
                                         Map<String, List<String>> classU, Map<String, List<String>> classS,
                                         Map<String, List<String>> classG, Map<String, Map<String, Integer>> classC) {
        if (recordPerClass) {
            recordPerClassDeltas(key, view.unlinked, view.silent, view.grants, view.changed,
                target.unlinked, target.silent, target.grants, target.changed, classU, classS, classG, classC);
        } else {
            target.unlinked.addAll(view.unlinked);
            target.silent.addAll(view.silent);
            target.grants.addAll(view.grants);
            view.changed.forEach((k, v) -> target.changed.merge(k, v, Integer::sum));
        }
        if (view.widened instanceof LayeredSet<String> lw && !lw.added.isEmpty()) {
            target.widened.addAll(lw.added);
        }
        if (view.kept instanceof LayeredSet<String> lk && !lk.added.isEmpty()) {
            target.kept.addAll(lk.added);
        }
        if (!view.unmoved.isEmpty()) {
            target.unmoved.addAll(view.unmoved);
        }
        if (!view.twins.isEmpty()) {
            target.twins.putAll(view.twins);
        }
        if (!view.supers.isEmpty()) {
            target.supers.putAll(view.supers);
        }
        if (view.droppedBridges != null) {
            for (String owner : view.droppedBridges) {
                List<Overrides.Bridge> own = target.bridges.get(owner);
                if (own != null) {
                    own.removeIf(br -> br.via() != null);
                }
            }
        }
    }

    private void planSingleClass(Mod mod, GameDiff.RawCls rc, Set<String> reachesGame) {
        List<String> targets = mod.mixinTargets.getOrDefault(rc.name, List.of());
        if (!targets.isEmpty()) {
            for (String t : targets) {
                if (a.classes.containsKey(t) && !b.classes.containsKey(cls(t))) {
                    mod.unlinked.add("mixin target class gone: " + Exposure.dotted(t) + " (in " + Exposure.dotted(rc.name) + ")");
                } else if (a.classes.containsKey(t) && cls(t).startsWith(StandinClasses.STANDIN)
                    && mod.injectors.keySet().stream().anyMatch(k -> k.startsWith(rc.name + "."))) {
                    if (targets.size() == 1 && stoodInMixins.move(mod, rc, t)) {
                        break;
                    }
                    mod.unlinked.add("mixin target class gone: " + Exposure.dotted(t) + ", only a stand-in has it (in " + Exposure.dotted(rc.name) + ")");
                }
            }
            if (mod.movedMixins.containsKey(rc.name)) {
                return;
            }
            mixinMembers.selfCasts(mod, rc.name, targets);
            for (var f : rc.fields.entrySet()) {
                if (mod.shadowFields.contains(rc.name + "." + f.getKey())) {
                    mixinMembers.shadowField(mod, rc.name, targets, f.getKey(), f.getValue()[0]);
                }
            }
            for (GameDiff.RawMeth m : rc.methods.values()) {
                String key = rc.name + "." + m.name + m.desc;
                if (mod.accessors.containsKey(key)) {
                    mixinMembers.accessor(mod, rc.name, targets, m, mod.accessors.get(key));
                } else if (!m.name.startsWith("<")) {
                    mixinMembers.shadowMethod(mod, rc.name, targets, m.name, m.desc, m.flags);
                }
                if (mod.wraps.containsKey(key)) {
                    mixinRetargets.wrapConsumer(mod, key, targets, m, mod.wraps.get(key).methods());
                }
                MixinRetargets.Injector inj = mod.injectors.get(key);
                if (inj != null && inj.kind().equals(MixinRetargets.INJECT)) {
                    mixinRetargets.retarget(mod, key, targets, m, inj);
                } else if (inj != null) {
                    mixinRetargets.retargetOther(mod, key, targets, m, inj);
                }
                if (inj != null) {
                    mixinPoints.pointsGone(mod, rc.name, key, targets, inj, m.desc);
                    mixinPoints.localsByName(mod, rc.name, key, targets, inj, m);
                }
            }
            return;
        }
        if (!reachesGame.contains(rc.name)) {
            return;
        }
        for (GameDiff.RawMeth m : rc.methods.values()) {
            if (!m.name.startsWith("<") && (m.flags & (Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE)) == 0) {
                overrides.override(mod, rc, m);
            }
        }
    }

    // ---- Rewriting one class.

    /**
     * A helper of the mod (class.name+desc, old names) moved whole to take its parameter at want[0] as the new type
     * want[1] (new names), the old value worked out first through the steps want[2], as the moved body that calls it
     * worked it out: a Bridge with via, like an override's. False when it cannot move (no stack map frames).
     */
    boolean twin(Mod mod, String key, Object[] want) {
        String owner = key.substring(0, key.indexOf('.')), member = key.substring(key.indexOf('.') + 1);
        GameDiff.RawCls rc = mod.classes.get(owner);
        GameDiff.RawMeth m = rc == null ? null : rc.methods.get(member);
        byte[] bytes = mod.bytes.get(owner);
        if (m == null || bytes == null || (new ClassReader(bytes).readShort(6) & 0xFFFF) < Opcodes.V1_6) {
            return false;
        }
        int k = (Integer) want[0];
        Type[] was = Type.getArgumentTypes(m.desc), now = new Type[was.length];
        int[] from = new int[was.length];
        String[][] via = new String[was.length][];
        for (int i = 0; i < was.length; i++) {
            now[i] = i == k ? Type.getType((String) want[1]) : Type.getType(desc(was[i].getDescriptor()));
            from[i] = i;
        }
        via[k] = (String[]) want[2];
        String newDesc = Type.getMethodDescriptor(Type.getType(desc(Type.getReturnType(m.desc).getDescriptor())), now);
        if (rc.methods.containsKey(m.name + oldDesc(newDesc))) {
            return false;
        }
        mod.bridges.computeIfAbsent(owner, x -> new ArrayList<>()).add(new Overrides.Bridge(m.name, newDesc, m.name, m.desc, from, m.flags, via));
        mod.change("helper moved to what the game passes now");
        return true;
    }

    /**
     * rewrite, and when a body moved to a game method's new parameter types cannot be written (code the stack tracking
     * cannot follow), the class again without moving it: that override is reported, so the mod is not said to link.
     */
    byte[] rewriteOrReport(Mod mod, byte[] bytes) {
        return rewriteOrReport(mod, bytes, null);
    }

    byte[] rewriteOrReport(Mod mod, byte[] bytes, boolean[] touched) {
        try {
            return rewrite(mod, bytes, touched);
        } catch (RuntimeException failed) {
            if (touched != null) {
                touched[0] = true;
            }
            String clsName = new ClassReader(bytes).getClassName();
            List<Overrides.Bridge> own = mod.bridges.get(clsName);
            if (own == null || own.stream().noneMatch(br -> br.via() != null)) {
                throw failed;
            }
            for (Overrides.Bridge br : own) {
                if (br.via() != null) {
                    mod.unlinked.add("override not moved to the game's new parameter types: " + Exposure.dotted(clsName) + "." + br.target() + br.targetDesc() + " (" + failed.getClass().getSimpleName() + ")");
                }
            }
            if (mod.baseMod != null) {
                Map<String, List<Overrides.Bridge>> copy = new HashMap<>(mod.bridges);
                List<Overrides.Bridge> filtered = new ArrayList<>(own);
                filtered.removeIf(br -> br.via() != null);
                copy.put(clsName, filtered);
                mod.bridges = copy;
                if (mod.droppedBridges == null) {
                    mod.droppedBridges = new ArrayList<>();
                }
                mod.droppedBridges.add(clsName);
            } else {
                own.removeIf(br -> br.via() != null);
            }
            return rewrite(mod, bytes);
        }
    }

    /** The internal name of a method's last parameter's class, or "" when it is not a class. */
    static String lastParam(String desc) {
        Type[] params = Type.getArgumentTypes(desc);
        Type last = params[params.length - 1];
        return last.getSort() == Type.OBJECT ? last.getInternalName() : "";
    }

    /**
     * A method that takes a value of a class whose stand-in narrows a broader one last and gives nothing (an event
     * listener, or the body of a lambda passed as one) returns at once for a value the old class did not mean: 1.20.4
     * posts TickEvent.ClientTickEvent at both phases, where 1.20.5 posted ClientTickEvent.Pre and Post apart.
     */
    static final class Narrowed extends MethodVisitor {

        final String test;
        final int slot;

        Narrowed(MethodVisitor mv, String test, boolean isStatic, String desc) {
            super(Opcodes.ASM9, mv);
            this.test = test;
            Type[] params = Type.getArgumentTypes(desc);
            int at = isStatic ? 0 : 1;
            for (int i = 0; i < params.length - 1; i++) {
                at += params[i].getSize();
            }
            this.slot = at;
        }

        @Override
        public void visitCode() {
            super.visitCode();
            Label go = new Label();
            super.visitVarInsn(Opcodes.ALOAD, slot);
            super.visitMethodInsn(Opcodes.INVOKESTATIC, test, "isInstance", "(Ljava/lang/Object;)Z", false);
            super.visitJumpInsn(Opcodes.IFNE, go);
            super.visitInsn(Opcodes.RETURN);
            super.visitLabel(go);
            // The frame here is the method's first one, its parameters as declared; the nop keeps it apart from a frame
            // the body may have at its own first instruction.
            super.visitFrame(Opcodes.F_SAME, 0, null, 0, null);
            super.visitInsn(Opcodes.NOP);
        }

        @Override
        public void visitMaxs(int maxStack, int maxLocals) {
            super.visitMaxs(Math.max(maxStack, 1), maxLocals);
        }
    }

    byte[] rewrite(Mod mod, byte[] bytes) {
        return rewrite(mod, bytes, null);
    }

    byte[] rewrite(Mod mod, byte[] bytes, boolean[] touched) {
        ClassReader reader = new ClassReader(bytes);
        ClassWriter writer = new ClassWriter(0) {
            @Override
            protected String getCommonSuperClass(String type1, String type2) {
                return "java/lang/Object";
            }
        };
        ClassVisitor nests = new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public void visitInnerClass(String name, String outerName, String innerName, int access) {
                // A nested class that became its outer class (DataFixerUpper 7's DataResult.Error is a failed 6.0
                // DataResult) names one class as both, which the JVM refuses to load.
                if (!name.equals(outerName)) {
                    super.visitInnerClass(name, outerName, innerName, access);
                } else if (touched != null) {
                    touched[0] = true;
                }
            }
        };
        // Fast class-only Remapper: classMap holds only internal class names, so method/field/indy names never allocate or probe classMap.
        org.objectweb.asm.commons.Remapper classOnlyRemapper = new org.objectweb.asm.commons.Remapper() {
            @Override
            public String map(String internalName) {
                String mapped = classMap.get(internalName);
                if (mapped != null) {
                    if (touched != null && !mapped.equals(internalName)) {
                        touched[0] = true;
                    }
                    return mapped;
                }
                return internalName;
            }

            @Override
            public String mapType(String internalName) {
                if (internalName == null) {
                    return null;
                }
                if (!internalName.isEmpty() && internalName.charAt(0) == '[') {
                    return super.mapType(internalName);
                }
                return map(internalName);
            }

            @Override
            public String mapSignature(String signature, boolean typeSignature) {
                if (signature == null || classMap.isEmpty() || !signatureReferencesMapped(signature)) {
                    return signature;
                }
                String mapped = super.mapSignature(signature, typeSignature);
                if (touched != null && !mapped.equals(signature)) {
                    touched[0] = true;
                }
                return mapped;
            }

            private boolean signatureReferencesMapped(String sig) {
                if (sig.indexOf('.') >= 0) {
                    return true;
                }
                int len = sig.length();
                for (int at = sig.indexOf('L'); at >= 0; ) {
                    int end = at + 1;
                    while (end < len) {
                        char ch = sig.charAt(end);
                        if (ch == ';' || ch == '<') {
                            break;
                        }
                        end++;
                    }
                    if (end >= len) {
                        break;
                    }
                    if (end > at + 1 && classMap.containsKey(sig.substring(at + 1, end))) {
                        return true;
                    }
                    at = sig.indexOf('L', end + 1);
                }
                return false;
            }

            @Override
            public String mapDesc(String descriptor) {
                String mapped = desc(descriptor);
                if (touched != null && mapped != descriptor && !mapped.equals(descriptor)) {
                    touched[0] = true;
                }
                return mapped;
            }

            @Override
            public String mapMethodDesc(String methodDescriptor) {
                String mapped = desc(methodDescriptor);
                if (touched != null && mapped != methodDescriptor && !mapped.equals(methodDescriptor)) {
                    touched[0] = true;
                }
                return mapped;
            }

            @Override
            public String mapMethodName(String owner, String name, String descriptor) {
                return name;
            }

            @Override
            public String mapInvokeDynamicMethodName(String name, String descriptor) {
                return name;
            }

            @Override
            public String mapRecordComponentName(String owner, String name, String descriptor) {
                return name;
            }

            @Override
            public String mapFieldName(String owner, String name, String descriptor) {
                return name;
            }
        };
        ClassVisitor remap = new ClassRemapper(nests, classOnlyRemapper);
        String[] self = new String[1];
        JarEntries.ByteNameSet bNames = beforeNameSet();
        Map<String, List<KeyFirst.Point>> keyFirst = bNames.empty || !bNames.containsAnyUtf8(bytes) ? Map.of() : KeyFirst.points(this, bytes);
        if (!keyFirst.isEmpty() && touched != null) {
            touched[0] = true;
        }
        ClassVisitor sites = new ClassVisitor(Opcodes.ASM9, remap) {
            List<String> targets = List.of();
            List<String> callers = List.of();
            String dottedSelf = "";

            @Override
            public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
                self[0] = name;
                dottedSelf = Exposure.dotted(name);
                mod.self = name;
                mod.selfInterface = (access & Opcodes.ACC_INTERFACE) != 0;
                mod.selfVersion = version & 0xFFFF;
                mod.added.clear();
                targets = mod.mixinTargets.getOrDefault(name, List.of());
                if (!targets.isEmpty() && touched != null) {
                    touched[0] = true;
                }
                // A mixin's code runs inside each target class, so access is checked from there.
                callers = targets.isEmpty() ? List.of(name) : targets.stream().map(JarPort.this::cls).toList();
                // A target in another mod is unknown here. Mixin makes a mixin extend its target's superclass, so the
                // mixin's own parents stand in for the target's (protected members of the game class they extend).
                if (!targets.isEmpty() && targets.stream().anyMatch(t -> !mod.classes.containsKey(t) && !a.classes.containsKey(t))) {
                    callers = new ArrayList<>(callers);
                    callers.add(name);
                }
                String where = dottedSelf;
                String replaced = superName == null || (access & Opcodes.ACC_INTERFACE) != 0 ? null : links.successor(superName);
                if (replaced != null && !targets.isEmpty() && replaced.startsWith(StandinClasses.STANDIN) && b.classes.containsKey(superName)) {
                    replaced = null; // a mixin extends what its target extends, which still names the kept class
                }
                if (replaced != null) {
                    if (touched != null) {
                        touched[0] = true;
                    }
                    // Mixin wants a mixin to extend its target's superclass, which the new release names itself.
                    GameDiff.Cls target = targets.size() == 1 ? b.classes.get(cls(targets.get(0))) : null;
                    if (target != null && target.sup != null) {
                        replaced = target.sup;
                    }
                    mod.supers.put(name, new String[] { superName, replaced });
                    mod.change(replaced.startsWith(StandinClasses.STANDIN) && b.classes.containsKey(superName) ? "superclass the update reshaped extended through its stand-in" : "superclass the game removed replaced by the one its own subclasses extend now");
                    if (links.becameInterface(superName) && (interfaces == null || !Arrays.asList(interfaces).contains(superName))) {
                        interfaces = interfaces == null ? new String[] { superName } : java.util.stream.Stream.concat(Arrays.stream(interfaces), java.util.stream.Stream.of(superName)).toArray(String[]::new);
                    }
                    superName = inverse.getOrDefault(replaced, replaced);
                    signature = null; // its type arguments were the old superclass's
                } else if (superName != null) {
                    types(mod, "L" + superName + ";", where);
                }
                if (interfaces != null) {
                    for (String i : interfaces) {
                        types(mod, "L" + i + ";", where);
                    }
                }
                types(mod, signature, where);
                super.visit(version, access, name, signature, superName, interfaces);
            }

            @Override
            public AnnotationVisitor visitAnnotation(String desc, boolean visible) {
                AnnotationVisitor av = super.visitAnnotation(desc, visible);
                if (desc.equals(EventBuses.SUBSCRIBER) && av != null && mod.toModBus.contains(self[0])) {
                    if (touched != null) {
                        touched[0] = true;
                    }
                    mod.change("event subscriber put on the mod bus");
                    return new AnnotationVisitor(Opcodes.ASM9, av) {
                        @Override
                        public void visitEnd() {
                            super.visitEnum("bus", "Lnet/neoforged/fml/common/EventBusSubscriber$Bus;", "MOD");
                            super.visitEnd();
                        }
                    };
                }
                if (!desc.equals("Lorg/spongepowered/asm/mixin/Mixin;") || av == null) {
                    return av;
                }
                if (touched != null) {
                    touched[0] = true;
                }
                // @Mixin(targets = "a.b.C") names classes as text, which the class renamer does not touch.
                String moved = mod.movedMixins.get(self[0]);
                return new AnnotationVisitor(Opcodes.ASM9, av) {
                    @Override
                    public AnnotationVisitor visitArray(String name) {
                        if (moved != null && ("value".equals(name) || "targets".equals(name))) {
                            // A mixin moved to another game class (StoodInMixins) names only that one.
                            AnnotationVisitor value = super.visitArray(name);
                            value.visit(null, "value".equals(name) ? Type.getObjectType(inverse.getOrDefault(moved, moved)) : moved.replace('/', '.'));
                            value.visitEnd();
                            return null;
                        }
                        AnnotationVisitor inner = super.visitArray(name);
                        return !"targets".equals(name) || inner == null ? inner : new AnnotationVisitor(Opcodes.ASM9, inner) {
                            @Override
                            public void visit(String n, Object value) {
                                super.visit(n, value instanceof String s ? className(s) : value);
                            }
                        };
                    }

                    @Override
                    public void visit(String name, Object value) {
                        super.visit(name, "targets".equals(name) && value instanceof String s ? className(s) : value);
                    }
                };
            }

            @Override
            public FieldVisitor visitField(int access, String name, String desc, String signature, Object value) {
                if (!mod.shadowTargets.isEmpty() && mod.shadowTargets.containsKey(self[0] + "." + name)) {
                    if (touched != null) {
                        touched[0] = true;
                    }
                    return null;
                }
                if (desc.indexOf('L') >= 0) {
                    types(mod, desc, dottedSelf + "." + name);
                }
                String[] shadow = mod.renamedDecl.isEmpty() ? null : mod.renamedDecl.get(self[0] + "." + name);
                String newName = shadow == null ? name : shadow[0];
                if (shadow != null && touched != null) {
                    touched[0] = true;
                }
                FieldVisitor fv = super.visitField(access, newName, desc, signature, value);
                return fv == null || targets.isEmpty() ? fv : new FieldVisitor(Opcodes.ASM9, fv) {
                    @Override
                    public AnnotationVisitor visitAnnotation(String d, boolean visible) {
                        return mixinMembers.mixinStrings(mod, targets, super.visitAnnotation(d, visible), null);
                    }
                };
            }

            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
                String where = dottedSelf + "." + name;
                if (desc.indexOf('L') >= 0) {
                    types(mod, desc, where);
                }
                String key = self[0] + "." + name + desc;
                if (mod.invokers.containsKey(key)) {
                    if (touched != null) {
                        touched[0] = true;
                    }
                    return null; // nothing to invoke: its callers call the stand-in
                }
                String[] renamed = mod.renamedDecl.isEmpty() ? null : mod.renamedDecl.get(key);
                String newName = name, newDesc = desc;
                if (renamed != null) {
                    newName = renamed[0];
                    newDesc = oldDesc(renamed[1]);
                    if (touched != null) {
                        touched[0] = true;
                    }
                }
                if (!mod.bridges.isEmpty() && !mod.kept.contains(name + desc)) {
                    List<Overrides.Bridge> bl = mod.bridges.get(self[0]);
                    if (bl != null) {
                        for (Overrides.Bridge br : bl) {
                            if (br.via() != null && br.target().equals(name) && br.targetDesc().equals(desc)) {
                                if (touched != null) {
                                    touched[0] = true;
                                }
                                return null; // its body moves to the game method's new signature (visitEnd)
                            }
                        }
                    }
                }
                MixinRetargets.Adapter adapter = mod.adapters.isEmpty() ? null : mod.adapters.get(key);
                String originalSignature = signature;
                if (adapter != null) {
                    if (touched != null) {
                        touched[0] = true;
                    }
                    // The handler keeps its name and annotations with the new parameters; its body moves to name$mmt.
                    newDesc = oldDesc(adapter.desc());
                    signature = null;
                }
                boolean moved = false;
                if (!mod.split.isEmpty()) {
                    List<EventBuses.Listener> sl = mod.split.get(self[0]);
                    if (sl != null) {
                        for (EventBuses.Listener l : sl) {
                            if (l.name().equals(name) && l.desc().equals(desc)) {
                                moved = true;
                                break;
                            }
                        }
                    }
                }
                boolean staticized = !mod.staticized.isEmpty() && mod.staticized.contains(key) && mod.retargets.keySet().stream().anyMatch(r -> r.startsWith(key + " "));
                if (staticized) {
                    access |= Opcodes.ACC_STATIC;
                    if (touched != null) {
                        touched[0] = true;
                    }
                }
                if (moved && touched != null) {
                    touched[0] = true;
                }
                MethodVisitor mv = super.visitMethod(moved ? access & ~Opcodes.ACC_PRIVATE : access, newName, newDesc, signature, exceptions);
                if (moved && mv != null) {
                    mv = new MethodVisitor(Opcodes.ASM9, mv) {
                        @Override
                        public AnnotationVisitor visitAnnotation(String d, boolean visible) {
                            return d.equals(EventBuses.LISTENER) ? null : super.visitAnnotation(d, visible);
                        }
                    };
                }
                if (staticized && adapter == null && mv != null) {
                    mv = new Staticize(mv);
                    mod.change("mixin handler made static, as its target now is");
                }
                if (adapter != null && mv != null) {
                    int body = access & ~(Opcodes.ACC_PUBLIC | Opcodes.ACC_PROTECTED) | Opcodes.ACC_PRIVATE;
                    boolean handed = adapter.selfFrom() >= 0;
                    // A body handed the object it used as its own keeps its code and locals as a static method's.
                    MethodVisitor code = super.visitMethod(handed ? body | Opcodes.ACC_STATIC : body, name + "$mmt", handed ? Split.bodyDesc(adapter, desc) : desc, handed ? null : originalSignature, exceptions);
                    // Where the body's Operation passes on less than it did, the method that does that (Split.visitEnd).
                    MethodVisitor narrowed = adapter.operation() == null && adapter.consumed() == null ? null
                        : super.visitMethod(Split.NARROWED, Split.narrowedName(name, desc), adapter.consumed() == null ? Split.NARROWED_DESC : Split.givenDesc(desc), null, null);
                    mv = new Split(JarPort.this, mv, staticized ? new Staticize(code) : code, narrowed, self[0], name, desc, access, adapter, mod.selfInterface);
                    mod.change("mixin handler re-declared for its target's new parameters");
                }
                String test = mv == null || standIn.narrowed.isEmpty() || name.startsWith("<") || !desc.endsWith(")V") ? null : standIn.narrowed.get(Type.getArgumentTypes(desc).length == 0 ? "" : lastParam(desc));
                if (test != null) {
                    if (touched != null) {
                        touched[0] = true;
                    }
                    mv = new Narrowed(mv, test, (access & Opcodes.ACC_STATIC) != 0, desc);
                    mod.change("listener of an event the old release split runs only for its part");
                }
                if (mv == null) {
                    return null;
                }
                String ownerForLocals = self[0];
                Sites rewritten = new Sites(JarPort.this, mod, mv, () -> mod.maxLocals(ownerForLocals, key), targets, callers, key, where, touched);
                List<KeyFirst.Point> first = keyFirst.isEmpty() ? null : keyFirst.get(name + desc);
                return first == null ? rewritten : new KeyFirst(JarPort.this, mod, rewritten, first);
            }

            @Override
            public void visitEnd() {
                List<FinalOverrides.Copy> cp = mod.copies.isEmpty() ? List.of() : mod.copies.getOrDefault(self[0], List.of());
                if (!cp.isEmpty() && touched != null) {
                    touched[0] = true;
                }
                for (FinalOverrides.Copy copy : cp) {
                    finalOverrides.copyBody(copy, self[0], remap);
                }
                List<Overrides.Reference> refs = mod.references.isEmpty() ? List.of() : mod.references.getOrDefault(self[0], List.of());
                if (!refs.isEmpty() && touched != null) {
                    touched[0] = true;
                }
                for (Overrides.Reference ref : refs) {
                    int open = mod.selfInterface && mod.selfVersion < Opcodes.V9 ? Opcodes.ACC_PUBLIC : Opcodes.ACC_PRIVATE;
                    overrides.referenceCode(super.visitMethod(open | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC, ref.name(), oldDesc(ref.desc()), null, null), ref);
                }
                List<Overrides.Bridge> brs = mod.bridges.isEmpty() ? List.of() : mod.bridges.getOrDefault(self[0], List.of());
                if (!brs.isEmpty() && touched != null) {
                    touched[0] = true;
                }
                for (Overrides.Bridge br : brs) {
                    if (br.via() != null) {
                        overrides.moved(mod, bytes, self[0], br, remap);
                    } else {
                        overrides.bridgeCode(super.visitMethod(br.access(), br.name(), oldDesc(br.desc()), null, null), self[0], mod.selfInterface, br);
                    }
                }
                // An interface's methods are public before Java 9 (fabric-permissions-api's Permissions, nested in many mods).
                int open = mod.selfInterface && mod.selfVersion < Opcodes.V9 ? Opcodes.ACC_PUBLIC : Opcodes.ACC_PRIVATE;
                if (!mod.added.isEmpty() && touched != null) {
                    touched[0] = true;
                }
                for (RuleCode.Added m : mod.added.values()) {
                    MethodVisitor mv = super.visitMethod(open | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC, m.name(), m.desc(), null, null);
                    mv.visitCode();
                    m.code().steps.forEach(step -> step.accept(mv));
                    mv.visitMaxs(m.code().max, m.locals());
                    mv.visitEnd();
                }
                Map<String, String> raisedMap = mod.raised.isEmpty() ? Map.of() : mod.raised.getOrDefault(self[0], Map.of());
                if (!raisedMap.isEmpty() && touched != null) {
                    touched[0] = true;
                }
                for (var e : raisedMap.entrySet()) {
                    raisedOverride(super.visitMethod(Opcodes.ACC_PUBLIC, e.getKey().substring(0, e.getKey().indexOf('(')), oldDesc(e.getKey().substring(e.getKey().indexOf('('))), null, null),
                        inverse.getOrDefault(e.getValue(), e.getValue()), e.getKey());
                }
                super.visitEnd();
            }
        };
        reader.accept(sites, 0);
        return writer.toByteArray();
    }

    /**
     * A mixin's override of a target method the update moved to a superclass (MixinMembers.movedUp): its object and
     * arguments passed to the superclass's method (owner, in the names the class is written in) and its result returned.
     */
    void raisedOverride(MethodVisitor mv, String owner, String nameDesc) {
        String name = nameDesc.substring(0, nameDesc.indexOf('('));
        String desc = oldDesc(nameDesc.substring(nameDesc.indexOf('(')));
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        int slot = 1;
        for (Type t : Type.getArgumentTypes(desc)) {
            mv.visitVarInsn(t.getOpcode(Opcodes.ILOAD), slot);
            slot += t.getSize();
        }
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, owner, name, desc, false);
        Type result = Type.getReturnType(desc);
        mv.visitInsn(result.getOpcode(Opcodes.IRETURN));
        mv.visitMaxs(Math.max(slot, result.getSize()), slot);
        mv.visitEnd();
    }

    /** A class named as text ("a.b.C" or "a/b/C") in the new release's names, in the same spelling. */
    String className(String text) {
        boolean dotted = text.indexOf('/') < 0;
        String renamed = cls(text.replace('.', '/'));
        return dotted ? renamed.replace('/', '.') : renamed;
    }

    /**
     * A mixin handler's @Inject whose target method only took other parameters is moved to the new signature when Mixin
     * will accept the handler there and its injection points are still in the new method: every @At is HEAD, RETURN or
     * TAIL, or names a call or field the new method's code still uses. A handler that takes no target arguments (only
     * its CallbackInfo) keeps its body; one that takes them is re-declared with the new parameters and calls the original
     * with the arguments it had (see convert). One that captures locals, or a target whose result type changed, stays
     * reported. An @At target of an @Inject that only took other parameters is moved when every method injected into
     * still calls the new one: an @Inject's handler takes the target method's arguments, not the call's. Other injectors
     * (@Redirect, @ModifyArg, @WrapOperation...) take the call's arguments and stay reported.
     */
    /**
     * Any other injector (@ModifyExpressionValue, @Redirect, @ModifyArg...) into a method that only took other parameters:
     * its handler takes what the injection point gives, then, optionally, the target method's first arguments (Mixin's
     * argument capture). Its selector moves to the new signature when the arguments it captures, if any, are the same in
     * the new method, its result and staticness are, and its injection points are still in the new method.
     */
    static final boolean WHY = Boolean.getBoolean("jarport.why");
    static final ThreadLocal<Mod> PLANNING = new ThreadLocal<>(); // the mod plan is reading on this thread, whose refusals why records

    /** Why a mixin handler did not follow its target's new signature, for -Djarport.why (the type's design work). */
    static void why(String key, String reason) {
        Mod planning = PLANNING.get();
        if (planning != null && !reason.equals("O1")) { // O1: nothing to follow
            planning.refused.add(reason.split(" ", 2)[0] + " | " + key);
        }
        if (WHY) {
            System.err.println("WHY " + reason + " | " + key);
        }
    }

    volatile GameCode newCode, oldCode; // read when an injection point is first checked; tests set them

    String origin; // the release the whole port started from: the data pass judges the mod's data ids against it, and with portTo it decides the nested jars carried
    String dataOrigin; // the release the mod's data was written for when not origin (--data-from)
    DataIds.Step dataStep; // the data pass of this step: made on first use; tests set it
    volatile boolean newCodeTried, oldCodeTried;
    final Object codeLockA = new Object(), codeLockB = new Object();

    GameCode code(GameDiff.Snap s) {
        boolean wantNew = s == b;
        // Read tried BEFORE cached: writer assigns code BEFORE setting tried=true (both volatile), preventing null-publish race.
        boolean tried = wantNew ? newCodeTried : oldCodeTried;
        GameCode cached = wantNew ? newCode : oldCode;
        if (cached != null || tried) {
            return cached;
        }
        if (wantNew) {
            synchronized (codeLockB) {
                if (newCode == null && !newCodeTried) {
                    try {
                        newCode = GameCode.of(b.version);
                    } catch (Exception unreadable) {
                        newCode = null;
                    }
                    newCodeTried = true;
                }
                return newCode;
            }
        }
        synchronized (codeLockA) {
            if (oldCode == null && !oldCodeTried) {
                try {
                    oldCode = GameCode.of(a.version);
                } catch (Exception unreadable) {
                    oldCode = null;
                }
                oldCodeTried = true;
            }
            return oldCode;
        }
    }

    final Retype retype = new Retype(this);

    /**
     * Where each value a method reads from a field goes, as the verifier follows the stack (asm-commons' AnalyzerAdapter).
     * A use is {"R", call, owner, name, desc} for the receiver of the method's call number call, {"A", call, type, i, owner,
     * name, desc, opcode} for its argument i of that type, {"C", type} for a cast, {"N"} for a null test or a pop. Anything else makes the read bad: a
     * store, a return, a jump that carries it, and what a value of another type would answer differently (==, instanceof).
     */
    static final Set<String> OBJECT_METHODS = Set.of("equals(Ljava/lang/Object;)Z", "hashCode()I", "toString()Ljava/lang/String;", "getClass()Ljava/lang/Class;");

    /** Every game class a descriptor or signature names that the new release no longer has (and no rename covers) is reported. */
    void types(Mod mod, String desc, String where) {
        if (desc == null) {
            return;
        }
        int len = desc.length();
        for (int at = desc.indexOf('L'); at >= 0; ) {
            int end = at + 1;
            while (end < len) {
                char ch = desc.charAt(end);
                if (ch == ';' || ch == '<') {
                    break;
                }
                end++;
            }
            if (end >= len) {
                break;
            }
            if (end > at + 1) {
                String t = desc.substring(at + 1, end);
                boolean gone = routesDropped == 0 ? goneInA().contains(t) : (a.classes.containsKey(t) && !b.classes.containsKey(cls(t)));
                if (gone && links.provided(t) == null) {
                    mod.unlinked.add("class gone: " + Exposure.dotted(t) + " (in " + where + ")");
                }
            }
            at = desc.indexOf('L', end + 1);
        }
    }

    // ---- Port rules applied in the class.

    /** A port rule's replacement for game members of one old class ("inClass"): name is a regex, args a descriptor's start or null. */
    /** when: null, or "k:NAME": the rule holds only for a call whose operand $k is its type's constant NAME (GameDiff's per-constant readings). */
    record Fix(String rule, Pattern name, String args, String expr, String when) {

        Fix(String rule, Pattern name, String args, String expr) {
            this(rule, name, args, expr, null);
        }
    }

    final Map<String, List<Fix>> fixes = new HashMap<>(); // old owner (internal) -> replacements its rules give
    /**
     * The stand-ins for old instance methods, which also answer a mod's super call to one (super.handleComponentClicked(
     * style) in a screen): the old method is gone from every class above the mod's, and the stand-in is that old game
     * code written on the new release, which is what the super call ran.
     */
    final Map<String, List<Fix>> superFixes = new HashMap<>();

    static final Pattern DESCRIBED = Pattern.compile("([\\w$<>]+)(\\((?:\\[*(?:[ZBCSIJFD]|L[\\w/$]+;))*\\)\\S*)");

    /**
     * Reads every rule's "inClass" from a rule book (knowledge/fixes.json): "a.b.Owner.name[(args)]" -> expression (FixExpr),
     * or a class the new release dropped -> the class its values become.
     */
    void fixes(Path book) throws IOException {
        for (Object o : Json.array(Json.read(book).get("rules"))) {
            var rule = Json.object(o);
            if (!covers(Json.text(rule, "jump", ""), Json.text(rule, "loader", ""))) {
                continue;
            }
            for (var e : Json.object(rule.getOrDefault("inClass", Map.of())).entrySet()) {
                // A class the new release dropped, and the one its values become (BlockEntityType$Builder -> BlockEntityType).
                String gone = e.getKey().replace('.', '/');
                String now = String.valueOf(e.getValue()).replace('.', '/');
                if (a.classes.containsKey(gone) && !b.classes.containsKey(gone) && b.classes.containsKey(now)) {
                    classMap.putIfAbsent(gone, now);
                    continue;
                }
                int dot = e.getKey().lastIndexOf('.');
                String rest = e.getKey().substring(dot + 1);
                Matcher d = DESCRIBED.matcher(rest);
                boolean described = d.matches();
                Fix fix = new Fix(Json.text(rule, "id", ""), Pattern.compile(described ? Pattern.quote(d.group(1)) : rest), described ? d.group(2) : null, String.valueOf(e.getValue()));
                fixes.computeIfAbsent(e.getKey().substring(0, dot).replace('.', '/'), k -> new ArrayList<>()).add(fix);
            }
        }
        // After the rules: a class a rule moves (InteractionResultHolder -> InteractionResult) is no gone class to stand in for.
        // FROM-TO/ holds stand-ins written on the game alone, for every loader; FROM-TO.LOADER/ those that use a loader's classes.
        Path root = book.resolveSibling("standins");
        List<Path> dirs = new ArrayList<>();
        for (Path d : List.of(root.resolve(a.version + "-" + b.version), root.resolve(a.version + "-" + b.version + "." + loader))) {
            if (Files.isDirectory(d)) {
                dirs.add(d);
            }
        }
        if (!dirs.isEmpty()) {
            standIn.standins(dirs);
        }
        olderJava.jdkStandins = Downgrade.Standins.of(root.resolve("jdk"));
    }

    /**
     * The releases a port along chain (every release from the one ported from to the one ported to) stops at. An update
     * with stand-ins (standins/FROM-TO/, or FROM-TO.LOADER/ for this loader) is a step of its own: its stand-ins answer
     * that update's old members and are written on its new release, and the steps after it port them like the mod's own
     * code. The updates between are one step on their composed route map.
     */
    static List<String> hops(List<String> chain, Path standins, String loader) {
        List<String> stops = new ArrayList<>(List.of(chain.get(0)));
        for (int i = 0; i + 1 < chain.size(); i++) {
            String update = chain.get(i) + "-" + chain.get(i + 1);
            if (Files.isDirectory(standins.resolve(update)) || !loader.isEmpty() && Files.isDirectory(standins.resolve(update + "." + loader))) {
                if (!stops.get(stops.size() - 1).equals(chain.get(i))) {
                    stops.add(chain.get(i));
                }
                stops.add(chain.get(i + 1));
            }
        }
        if (!stops.get(stops.size() - 1).equals(chain.get(chain.size() - 1))) {
            stops.add(chain.get(chain.size() - 1));
        }
        return stops;
    }

    /**
     * Whether a rule written for "A -> B" (and one loader, when it names one) belongs on this port: its update lies
     * between the releases ported from and to, and the loader is the one ported for.
     */
    boolean covers(String jump, String loader) {
        return (loader.isEmpty() || loader.equals(this.loader)) && covers(jump, a.version, b.version);
    }

    /**
     * Whether an update "A -> B" is crossed by a port from from to to, the same way: a port back to an older release
     * crosses the route map's updates back (1.21 -> 1.20.6), and only those; a port forward only forward ones.
     */
    static boolean covers(String jump, String from, String to) {
        String[] range = jump.replaceAll("\\(.*", "").trim().split("\\s*->\\s*");
        if (range.length != 2) {
            return true;
        }
        int step = compareVersions(range[0], range[1]);
        if (compareVersions(from, to) > 0) {
            return step > 0 && compareVersions(from, range[1]) > 0 && compareVersions(to, range[0]) < 0;
        }
        return step <= 0 && compareVersions(from, range[1]) < 0 && compareVersions(to, range[0]) > 0;
    }

    /** Releases in order: 1.21.1 < 1.21.2 < 1.21.10 < 26.1. */
    static int compareVersions(String x, String y) {
        String[] p = x.split("[.-]");
        String[] q = y.split("[.-]");
        for (int i = 0; i < Math.max(p.length, q.length); i++) {
            int a = i < p.length && p[i].matches("\\d+") ? Integer.parseInt(p[i]) : 0;
            int b = i < q.length && q[i].matches("\\d+") ? Integer.parseInt(q[i]) : 0;
            if (a != b) {
                return Integer.compare(a, b);
            }
        }
        return 0;
    }
}

