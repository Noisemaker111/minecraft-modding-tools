import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

/**
 * Exposure - what the game's own code did about each game part a ported mod still references and the new release lacks.
 *
 * A port's report lists the references that do not link. For each, says() reads what the game's own code shows, from
 * the two releases the port's step holds and what the route map's hop found (GameDriver's "evidence"): "replaced"
 * (its uses line up with what the new release uses instead), "template" or "split" (a member read became a chain),
 * "linked" (the map follows it to a new signature), "redesigned" (every use was rewritten beyond lining up) or "unused"
 * (the game never used it). The first kinds are the ones a porter can learn from the game; that is what makes the list
 * a to-do list. JarPort writes each answer beside the reference in its report.
 *
 *   java Exposure --fabric-api 1.16,1.16.5      the Fabric API jar of each release (FabricApi)
 *
 * Also the shared lookups of the port: one release's snapshot with its loader, where a member is declared, and the
 * route map read for lookups.
 */
public final class Exposure {

    public static void main(String[] args) throws Exception {
        String fabricApis = null;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--cache" -> VersionMap.cache = Path.of(args[++i]).toAbsolutePath();
                case "--fabric-api" -> fabricApis = args[++i];
                default -> throw new IllegalArgumentException("unknown argument " + args[i]);
            }
        }
        if (fabricApis == null) {
            System.err.println("usage: Exposure --fabric-api V[,V...]");
            System.exit(2);
        }
        // The Fabric API jar of each release, one "VERSION<tab>PATH" line each (no path: none), for the bench's packs.
        for (String v : fabricApis.split(",")) {
            Path api;
            try {
                api = FabricApi.of(v);
            } catch (Exception failed) {
                System.err.println("no Fabric API answer for Minecraft " + v + ": " + failed);
                System.exit(1);
                return;
            }
            System.out.println(v + "\t" + (api == null ? "" : api.toAbsolutePath()));
        }
    }

    /**
     * What a route map's hop found about each member of its old release it has no link for (GameDriver's "evidence"
     * list, keyed as key() keys them), and the removed methods whose bodies could go with a mod (HopRewrites.portable).
     */
    record Unlinked(Map<String, HopChains.Evidence> evidence, Set<String> portable) {

        static Unlinked of(Map<String, Object> map) {
            Map<String, HopChains.Evidence> evidence = new HashMap<>();
            Set<String> portable = new HashSet<>();
            for (Object o : Json.array(map.getOrDefault("evidence", List.of()))) {
                Map<String, Object> e = Json.object(o);
                String key = Json.text(e, "key", "");
                evidence.put(key, new HopChains.Evidence(count(e, "sites"), count(e, "kept"), count(e, "aligned"), (String) e.get("best"), count(e, "votes"),
                    (String) e.get("template"), count(e, "templateVotes"), count(e, "templateSites")));
                if (Boolean.TRUE.equals(e.get("portable"))) {
                    portable.add(key);
                }
            }
            return new Unlinked(evidence, portable);
        }

        static int count(Map<String, Object> e, String name) {
            return e.get(name) instanceof Number n ? n.intValue() : 0;
        }
    }

    /**
     * What the game's own code did about one reference a port could not link from a to b (a line of its report, without
     * where it is): {game, gameDetail, portable, part}, or null for a line that names nothing of a the game can be asked
     * about (a member of another mod, a mod's own problem).
     */
    static Map<String, Object> says(GameDiff.Snap a, GameDiff.Snap b, Unlinked hop, String member) {
        if (member.startsWith(POINT_GONE)) {
            String[] read = pointSays(a, b, member.substring(POINT_GONE.length()).replaceAll(" \\(in [^)]*\\)$", ""));
            return row(read[0], read[1], false, read[2]);
        }
        String key = key(a, member);
        if (key == null) {
            String[] added = member.startsWith("abstract method not written: ") ? added(a, b, member) : null;
            return added == null ? null : row(added[0], added[1], false, part(b, added[2]));
        }
        String[] game = gameSays(hop.evidence().get(key));
        return row(game[0], game[1], hop.portable().contains(key), part(a, key));
    }

    static Map<String, Object> row(String game, String detail, boolean portable, String part) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("game", game);
        row.put("gameDetail", detail);
        row.put("portable", portable);
        row.put("part", part);
        return row;
    }

    static final String POINT_GONE = "mixin injection point gone: ";

    /**
     * What the game's new code has where a mixin's injection point was (JarPort's "POINT in METHOD", the method in new
     * names): {game, detail, part}. game is JarPort.GameCode.slot's reading of the old and new method ("dropped",
     * "helper", "overload", "accessor", "renamed", "ordinal"), "fewer" where the instruction is still there fewer times
     * than the injector's ordinal needs, "local" for a @ModifyVariable's local, or "not read".
     */
    static String[] pointSays(GameDiff.Snap a, GameDiff.Snap b, String line) {
        int in = line.lastIndexOf(" in ");
        Matcher method = in < 0 ? null : METHOD.matcher(line.substring(in + 4));
        if (method == null || !method.matches()) {
            return new String[] { "not read", null, "game" };
        }
        String owner = method.group(1).replace('.', '/'), name = method.group(2), desc = method.group(3), point = line.substring(0, in);
        if (point.startsWith("LOAD ") || point.startsWith("STORE ")) {
            return new String[] { "local", null, "game" };
        }
        // The point: a call (owner.name(desc)) or a field (owner.nameDESC, its name read from the old class's fields).
        Matcher call = METHOD.matcher(point);
        String[] p = null;
        if (call.matches()) {
            p = new String[] { "m", call.group(1).replace('.', '/'), call.group(2), call.group(3) };
        } else if (point.lastIndexOf('.') > 0) {
            String pOwner = point.substring(0, point.lastIndexOf('.')).replace('.', '/'), rest = point.substring(point.lastIndexOf('.') + 1);
            GameDiff.Cls c = a.classes.get(pOwner);
            for (String f : c == null ? Set.<String>of() : c.fields.keySet()) {
                if (rest.startsWith(f) && rest.length() > f.length() && c.fields.get(f).desc.equals(rest.substring(f.length()))) {
                    p = new String[] { "f", pOwner, f, rest.substring(f.length()) };
                }
            }
        }
        String part = p == null ? "game" : part(a, dotted(p[1]));
        GameDiff.Cls was = a.classes.get(owner);
        List<GameDiff.Meth> named = was == null ? List.of() : was.methods.values().stream().filter(x -> x.name.equals(name)).toList();
        String oldDesc = was != null && was.methods.containsKey(name + desc) ? desc : named.size() == 1 ? named.get(0).desc : null;
        if (p == null || oldDesc == null) {
            return new String[] { "not read", null, part };
        }
        GameCode before, after;
        try {
            before = GameCode.of(a.version);
            after = GameCode.of(b.version);
        } catch (Exception unreadable) {
            return new String[] { "not read", null, part };
        }
        List<String[]> now = after.steps(owner, name, desc), then = before.steps(owner, name, oldDesc);
        String[] q = p;
        java.util.function.Predicate<String[]> same = x -> (q[0].equals("m") ? x[0].equals("m") : x[0].equals("f") || x[0].equals("p")) && x[2].equals(q[2]) && x[3].equals(q[3]);
        long has = now == null ? -1 : now.stream().filter(same).count(), had = then == null ? -1 : then.stream().filter(same).count();
        if (has > 0) {
            return new String[] { "fewer", "the method makes it " + has + " times, the old one " + had, part };
        }
        GameCode.Slot slot = GameCode.slot(before, after, x -> x, new String[] { owner, name, oldDesc }, new String[] { owner, name, desc },
            p[0].charAt(0), p[1], p[2], p[3], -1);
        return new String[] { slot.game(), slot.detail(), part };
    }

    static final Pattern METHOD = Pattern.compile("^([\\w.$]+)\\.([\\w$<>]+)(\\(.*)$");

    /** What a key (a class, or owner.member) names: the game's, the loader's API, or one of the libraries the release ships (DataFixerUpper, Brigadier...). */
    static String part(GameDiff.Snap a, String key) {
        String k = key.contains("(") ? key.substring(0, key.indexOf('(')) : key;
        GameDiff.Cls c = a.classes.get(k.replace('.', '/'));
        if (c == null && k.lastIndexOf('.') > 0) {
            c = a.classes.get(k.substring(0, k.lastIndexOf('.')).replace('.', '/'));
        }
        return c == null ? "game" : c.library ? "library" : c.loader ? "loader" : "game";
    }

    static final Pattern REFERENCE = Pattern.compile("^[^:]+: ([\\w.$]+?)(?:\\.([\\w$<>]+)(\\(.*)?)?$");

    /**
     * The GameDiff key of what a JarPort line names ("call: a.b.C.m(desc)", "field: a.b.C.f", "class gone: a.b.C"), at
     * the class of the old release that declares it; null for what the old release does not have (a new abstract
     * method, a member of another mod).
     */
    static String key(GameDiff.Snap a, String line) {
        Matcher m = REFERENCE.matcher(line.replaceAll(" \\(in [^)]*\\)$", ""));
        if (!m.matches()) {
            return null;
        }
        String owner = m.group(1).replace('.', '/'), name = m.group(2), desc = m.group(3);
        if (name == null) {
            return a.classes.containsKey(owner) ? dotted(owner) : null;
        }
        if (!a.classes.containsKey(owner)) {
            // a class splits at its last dot too ("class gone: a.b.C")
            String whole = owner + "/" + name;
            return desc == null && a.classes.containsKey(whole) ? dotted(whole) : null;
        }
        GameDiff.Cls decl = declaring(a, owner, desc == null ? 'f' : 'm', name, desc);
        if (decl == null) {
            return null;
        }
        return dotted(decl.name) + "." + name + (desc == null ? "" : desc);
    }

    /**
     * One release of the game in Mojang names with the loader a mod runs on, as the mod sees it at run time. NeoForge:
     * its own classes and every library of net.neoforged its build depends on (the mod loader FML, the event bus), opened
     * by its access transformer. Fabric: Fabric Loader and Fabric API, with the interfaces Fabric API adds to game classes
     * and the game opened by its transitive access wideners. A mod's references to the loader are linked like its
     * references to the game, so a loader API change is porting work, not a surprise at load time.
     */
    static GameDiff.Snap snap(String version, String loader) throws Exception {
        return snap(version, loader, true);
    }

    /**
     * code false: for a port, which names the game's members and reads little of its code: the release's declarations,
     * each class's code read when the port asks for it (GameDiff.read). Declaration-only snapshots are persisted in a
     * compact binary form under ~/.mmt/exposure/snaps/<key>.snap (invalidated by content hash + schema version).
     */
    static GameDiff.Snap snap(String version, String loader, boolean code) throws Exception {
        String vj = GameDiff.versionJson(version);
        Path snapFile = null;
        if (!code) {
            snapFile = SnapCache.fileFor(version, loader, vj);
            GameDiff.Snap cached = SnapCache.read(snapFile, version, loader);
            if (cached != null) {
                long ofLoader = cached.classes.own().stream().filter(c -> c.loader).count();
                int own = cached.classes.own().size();
                System.out.printf("  read %s with %s: %,d classes (%,d of the loader)%n", version, loader == null ? "no loader" : loader + " " + cached.loaderVersion,
                    cached.classes.size(), ofLoader + cached.classes.size() - own);
                return cached;
            }
        }
        Platform p = platform(loader, version);
        GameDiff.Client client = GameDiff.client(version);
        VersionMap.Proguard pg = client.names();
        List<byte[]> game = client.classes();
        if (!p.injected().isEmpty()) {
            game = injected(game, pg, p.injected());
        }
        GameDiff.Snap s = GameDiff.read(version, game, pg, p.classes(), code);
        s.loaderVersion = p.version();
        s.java = GameDiff.javaOf(vj);
        loaderAccess(s, p.access());
        long ofLoader = s.classes.values().stream().filter(c -> c.loader).count();
        int own = s.classes.size();
        // The game's own libraries (JOML, DataFixerUpper, Brigadier, fastutil...) and loader-shipped API libraries
        // (NeoForge's NightConfig) are linked against too: a mod's use of one that changed or moved breaks at run time
        // like a game member does (1.19.3 moved the game's math to JOML; NeoForge configs expose NightConfig types).
        List<GameDiff.Library> libs = new ArrayList<>(GameDiff.libraries(vj));
        libs.addAll(p.libraries());
        s.classes.libraries(libs);
        if (!code && snapFile != null) {
            SnapCache.write(snapFile, s);
        }
        System.out.printf("  read %s with %s: %,d classes (%,d of the loader)%n", version, loader == null ? "no loader" : loader + " " + p.version(),
            s.classes.size(), ofLoader + s.classes.size() - own);
        return s;
    }

    private static final int REFS_MAGIC = 0x4D524546; // "MREF"
    private static final int REFS_SCHEMA = 2;
    private static final GameDiff.Ref[] EMPTY_REFS = new GameDiff.Ref[0];

    private static String poolAt(String[] pool, int idx) {
        return idx < 0 ? null : pool[idx];
    }

    /** Populates bytecode Origins, ops and refs onto a declaration-only Snap loaded from SnapCache. */
    static void hydrateOrigins(GameDiff.Snap target, String loader, Path snapFile) {
        Path refsFile = snapFile == null ? null : snapFile.resolveSibling(snapFile.getFileName().toString().replace(".snap", ".refs"));
        if (tryLoadRefs(refsFile, target)) {
            return;
        }
        try {
            Platform p = platform(loader, target.version);
            GameDiff.Client client = GameDiff.client(target.version);
            VersionMap.Proguard pg = client.names();
            List<byte[]> game = client.classes();
            if (!p.injected().isEmpty()) {
                game = injected(game, pg, p.injected());
            }
            GameDiff.Snap full = GameDiff.read(target.version, game, pg, p.classes(), false);
            full.coded();
            for (GameDiff.Cls c : target.classes.own()) {
                GameDiff.Cls fc = full.classes.get(c.name);
                GameDiff.Origin o = full.origins.get(c.name);
                if (o != null) {
                    c.origin = o;
                    target.origins.put(c.name, o);
                }
                if (fc != null) {
                    for (var me : c.methods.entrySet()) {
                        GameDiff.Meth fm = fc.methods.get(me.getKey());
                        if (fm != null && fm.refs != null) {
                            me.getValue().ops = fm.ops;
                            me.getValue().refs = fm.refs;
                        }
                    }
                }
            }
            if (refsFile != null) {
                writeRefs(refsFile, target);
            }
        } catch (Exception failed) {
            throw new RuntimeException("failed to hydrate release origins for " + target.version + " (" + loader + ")", failed);
        }
    }

    private static boolean tryLoadRefs(Path refsFile, GameDiff.Snap target) {
        if (refsFile == null || !Files.isRegularFile(refsFile)) {
            return false;
        }
        try (java.io.DataInputStream in = new java.io.DataInputStream(new java.io.BufferedInputStream(Files.newInputStream(refsFile), 65536))) {
            if (in.readInt() != REFS_MAGIC || in.readInt() != REFS_SCHEMA) {
                return false;
            }
            String[] pool = VersionMap.SnapIO.readPool(in);
            int clsCount = in.readInt();
            for (int i = 0; i < clsCount; i++) {
                String clsName = poolAt(pool, in.readInt());
                GameDiff.Cls c = clsName == null ? null : target.classes.get(clsName);
                int mCount = in.readInt();
                for (int j = 0; j < mCount; j++) {
                    String mKey = poolAt(pool, in.readInt());
                    int opsIdx = in.readInt();
                    String ops;
                    if (opsIdx == -2) {
                        int len = in.readInt();
                        ops = new String(in.readNBytes(len), StandardCharsets.UTF_8);
                    } else {
                        ops = poolAt(pool, opsIdx);
                    }
                    int rCount = in.readInt();
                    GameDiff.Ref[] refs = rCount == 0 ? EMPTY_REFS : new GameDiff.Ref[rCount];
                    for (int k = 0; k < rCount; k++) {
                        char kind = (char) in.readUnsignedByte();
                        refs[k] = new GameDiff.Ref(kind, poolAt(pool, in.readInt()), poolAt(pool, in.readInt()), poolAt(pool, in.readInt()));
                    }
                    if (c != null && mKey != null) {
                        GameDiff.Meth m = c.methods.get(mKey);
                        if (m != null) {
                            m.ops = ops;
                            m.refs = refs;
                        }
                    }
                }
            }
            for (GameDiff.Cls c : target.classes.own()) {
                for (GameDiff.Meth m : c.methods.values()) {
                    if (m.refs == null) {
                        m.ops = "";
                        m.refs = EMPTY_REFS;
                    }
                }
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void writeRefs(Path refsFile, GameDiff.Snap target) {
        try {
            List<GameDiff.Cls> own = target.classes.own();
            VersionMap.SnapIO.Pool pool = new VersionMap.SnapIO.Pool(own.size() * 8);
            for (GameDiff.Cls c : own) {
                pool.id(c.name);
                for (var me : c.methods.entrySet()) {
                    GameDiff.Meth m = me.getValue();
                    if (m.refs == null) {
                        continue;
                    }
                    pool.id(me.getKey());
                    if (m.ops != null && m.ops.length() <= 16384) {
                        pool.id(m.ops);
                    }
                    for (GameDiff.Ref r : m.refs) {
                        pool.id(r.owner());
                        pool.id(r.name());
                        pool.id(r.desc());
                    }
                }
            }
            VersionMap.SnapIO.writeAtomic(refsFile, out -> {
                out.writeInt(REFS_MAGIC);
                out.writeInt(REFS_SCHEMA);
                pool.write(out);
                out.writeInt(own.size());
                for (GameDiff.Cls c : own) {
                    out.writeInt(pool.id(c.name));
                    int mCount = 0;
                    for (GameDiff.Meth m : c.methods.values()) {
                        if (m.refs != null) {
                            mCount++;
                        }
                    }
                    out.writeInt(mCount);
                    for (var me : c.methods.entrySet()) {
                        GameDiff.Meth m = me.getValue();
                        if (m.refs == null) {
                            continue;
                        }
                        out.writeInt(pool.id(me.getKey()));
                        if (m.ops != null && m.ops.length() > 16384) {
                            byte[] raw = m.ops.getBytes(StandardCharsets.UTF_8);
                            out.writeInt(-2);
                            out.writeInt(raw.length);
                            out.write(raw);
                        } else {
                            out.writeInt(pool.id(m.ops));
                        }
                        out.writeInt(m.refs.length);
                        for (GameDiff.Ref r : m.refs) {
                            out.writeByte(r.kind());
                            out.writeInt(pool.id(r.owner()));
                            out.writeInt(pool.id(r.name()));
                            out.writeInt(pool.id(r.desc()));
                        }
                    }
                }
            });
        } catch (Exception ignored) {
            // Non-fatal: next run will recompute in memory.
        }
    }

    /** Compact binary persistence for declaration-only release snapshots (data-shape redesign for fast startup). */
    static final class SnapCache {
        static final int MAGIC = 0x4D4D5453; // "MMTS"
        static final int SCHEMA = 2;

        static Path fileFor(String version, String loader, String vj) throws Exception {
            java.security.MessageDigest sha = java.security.MessageDigest.getInstance("SHA-256");
            sha.update(("snap-v" + SCHEMA + "\0" + version + "\0" + (loader == null ? "" : loader) + "\0" + VersionMap.cache.toAbsolutePath() + "\0").getBytes(StandardCharsets.UTF_8));
            sha.update(vj.getBytes(StandardCharsets.UTF_8));
            if ("fabric".equals(loader)) {
                String loaderMeta = VersionMap.fetchText(FABRIC_MAVEN + "fabric-loader/maven-metadata.xml", "fabric-loader-maven-metadata.xml");
                String loaderVersion = tag(loaderMeta, "release");
                if (loaderVersion != null) {
                    Path loaderJar = VersionMap.fetch(FABRIC_MAVEN + "fabric-loader/" + loaderVersion + "/fabric-loader-" + loaderVersion + ".jar", "fabric-loader-" + loaderVersion + ".jar");
                    VersionMap.SnapIO.updateFileMeta(sha, loaderJar);
                }
                Path api = FabricApi.of(version);
                if (api != null) {
                    VersionMap.SnapIO.updateFileMeta(sha, api);
                }
                if (compare(version, "26.1") < 0) {
                    VersionMap.SnapIO.updateFileMeta(sha, VersionMap.intermediary(version));
                }
            } else if ("neoforge".equals(loader)) {
                String lv = neoforgeVersion(version);
                sha.update(("\0nf:" + (lv == null ? "" : lv)).getBytes(StandardCharsets.UTF_8));
                if (lv != null) {
                    Path universal = VersionMap.fetch(GameDiff.NEOFORGE + lv + "/neoforge-" + lv + "-universal.jar", "neoforge-" + lv + "-universal.jar");
                    VersionMap.SnapIO.updateFileMeta(sha, universal);
                    sha.update(neoforgePom(lv).getBytes(StandardCharsets.UTF_8));
                }
            }
            String hex = java.util.HexFormat.of().formatHex(sha.digest()).substring(0, 24);
            return HOME.resolve("snaps").resolve(version + "-" + (loader == null ? "none" : loader) + "-" + hex + ".snap");
        }

        static GameDiff.Snap read(Path file, String version, String loader) {
            if (file == null || !Files.isRegularFile(file)) {
                return null;
            }
            try (java.io.DataInputStream in = new java.io.DataInputStream(new java.io.BufferedInputStream(Files.newInputStream(file), 65536))) {
                if (in.readInt() != MAGIC || in.readInt() != SCHEMA) {
                    return null;
                }
                String[] pool = VersionMap.SnapIO.readPool(in);
                GameDiff.Snap s = new GameDiff.Snap(version);
                s.code = false;
                int lvIdx = in.readInt();
                s.loaderVersion = lvIdx < 0 ? null : pool[lvIdx];
                s.java = in.readInt();
                int clsCount = in.readInt();
                List<GameDiff.Cls> own = new ArrayList<>(clsCount);
                for (int i = 0; i < clsCount; i++) {
                    String name = pool[in.readInt()];
                    int flags = in.readInt();
                    int supIdx = in.readInt();
                    String sup = supIdx < 0 ? null : pool[supIdx];
                    int ifaceCount = in.readInt();
                    List<String> ifaces = ifaceCount == 0 ? List.of() : new ArrayList<>(ifaceCount);
                    for (int j = 0; j < ifaceCount; j++) {
                        ifaces.add(pool[in.readInt()]);
                    }
                    boolean isLoader = in.readBoolean();
                    GameDiff.Cls c = new GameDiff.Cls(name, flags, sup, ifaces, isLoader);
                    c.releaseClass = true;
                    c.snap = s;
                    int mCount = in.readInt();
                    for (int j = 0; j < mCount; j++) {
                        String mn = pool[in.readInt()];
                        String md = pool[in.readInt()];
                        int mf = in.readInt();
                        boolean hasCode = in.readBoolean();
                        GameDiff.Meth m = new GameDiff.Meth(c, mn, md, mf);
                        m.hasCode = hasCode;
                        m.ops = null;
                        m.refs = null;
                        c.methods.put(mn + md, m);
                    }
                    int fCount = in.readInt();
                    for (int j = 0; j < fCount; j++) {
                        String fn = pool[in.readInt()];
                        String fd = pool[in.readInt()];
                        int ff = in.readInt();
                        int constIdx = in.readInt();
                        GameDiff.Fld fld = new GameDiff.Fld(c, fn, fd, ff);
                        fld.constant = constIdx < 0 ? null : pool[constIdx];
                        int idIdx = in.readInt();
                        fld.regId = idIdx < 0 ? null : pool[idIdx];
                        c.fields.put(fn, fld);
                    }
                    s.classes.put(name, c);
                    own.add(c);
                }
                for (GameDiff.Cls c : own) {
                    if (c.sup != null) {
                        GameDiff.Cls p = s.classes.get(c.sup);
                        if (p != null) {
                            p.children.add(c);
                        }
                    }
                    for (String iface : c.ifaces) {
                        GameDiff.Cls p = s.classes.get(iface);
                        if (p != null) {
                            p.children.add(c);
                        }
                    }
                }
                int libCount = in.readInt();
                List<GameDiff.Classes.LibraryEntries> libs = new ArrayList<>(libCount);
                for (int i = 0; i < libCount; i++) {
                    String artifact = pool[in.readInt()];
                    Path jarPath = Path.of(pool[in.readInt()]);
                    if (!Files.isRegularFile(jarPath)) {
                        return null;
                    }
                    int eCount = in.readInt();
                    List<String> entries = new ArrayList<>(eCount);
                    for (int j = 0; j < eCount; j++) {
                        entries.add(in.readUTF());
                    }
                    libs.add(new GameDiff.Classes.LibraryEntries(new GameDiff.Library(artifact, jarPath), entries));
                }
                s.classes.librariesFromIndex(libs);
                s.originHydrator = () -> hydrateOrigins(s, loader, file);
                return s;
            } catch (Throwable ignored) {
                return null;
            }
        }

        static void write(Path file, GameDiff.Snap s) {
            List<GameDiff.Cls> own = s.classes.own();
            List<GameDiff.Classes.LibraryEntries> libs = s.classes.libraryIndex();
            VersionMap.SnapIO.Pool pool = new VersionMap.SnapIO.Pool(own.size() * 6);
            pool.id(s.loaderVersion);
            for (GameDiff.Cls c : own) {
                pool.id(c.name);
                pool.id(c.sup);
                for (String iface : c.ifaces) {
                    pool.id(iface);
                }
                for (GameDiff.Meth m : c.methods.values()) {
                    pool.id(m.name);
                    pool.id(m.desc);
                }
                for (GameDiff.Fld f : c.fields.values()) {
                    pool.id(f.name);
                    pool.id(f.desc);
                    pool.id(f.constant);
                    pool.id(f.regId);
                }
            }
            for (GameDiff.Classes.LibraryEntries le : libs) {
                pool.id(le.library().artifact());
                pool.id(le.library().jar().toAbsolutePath().toString());
            }
            VersionMap.SnapIO.writeAtomic(file, out -> {
                out.writeInt(MAGIC);
                out.writeInt(SCHEMA);
                pool.write(out);
                out.writeInt(pool.id(s.loaderVersion));
                out.writeInt(s.java);
                out.writeInt(own.size());
                for (GameDiff.Cls c : own) {
                    out.writeInt(pool.id(c.name));
                    out.writeInt(c.flags);
                    out.writeInt(pool.id(c.sup));
                    out.writeInt(c.ifaces.size());
                    for (String iface : c.ifaces) {
                        out.writeInt(pool.id(iface));
                    }
                    out.writeBoolean(c.loader);
                    out.writeInt(c.methods.size());
                    for (GameDiff.Meth m : c.methods.values()) {
                        out.writeInt(pool.id(m.name));
                        out.writeInt(pool.id(m.desc));
                        out.writeInt(m.flags);
                        out.writeBoolean(m.hasCode);
                    }
                    out.writeInt(c.fields.size());
                    for (GameDiff.Fld f : c.fields.values()) {
                        out.writeInt(pool.id(f.name));
                        out.writeInt(pool.id(f.desc));
                        out.writeInt(f.flags);
                        out.writeInt(pool.id(f.constant));
                        out.writeInt(pool.id(f.regId));
                    }
                }
                out.writeInt(libs.size());
                for (GameDiff.Classes.LibraryEntries le : libs) {
                    out.writeInt(pool.id(le.library().artifact()));
                    out.writeInt(pool.id(le.library().jar().toAbsolutePath().toString()));
                    out.writeInt(le.entries().size());
                    for (String e : le.entries()) {
                        out.writeUTF(e);
                    }
                }
            });
        }
    }

    /**
     * What a loader adds to one release: its version (NeoForge's; null for Fabric, whose loader is not tied to a release),
     * its classes in Mojang names, its access transformer, interfaces it adds to game classes (Mojang names), and which of
     * its builds were read (the NeoForge build, or Fabric API's file), which the route map records.
     */
    record Platform(String version, List<byte[]> classes, String access, Map<String, List<String>> injected, String read, List<GameDiff.Library> libraries) {}

    /**
     * A release's platform, read once per process: a long port reads each release at two of its steps (as the new release
     * of one and the old of the next), and reading Fabric API into Mojang names was half of reading a release.
     */
    static Platform platform(String loader, String version) throws Exception {
        String key = loader + " " + version;
        Platform p = PLATFORMS.get(key);
        if (p == null) {
            p = "neoforge".equals(loader) ? neoforge(version) : "fabric".equals(loader) ? fabric(version) : new Platform(null, List.of(), "", Map.of(), null, List.of());
            Platform first = PLATFORMS.putIfAbsent(key, p);
            p = first == null ? p : first;
        }
        return p;
    }

    static final Map<String, Platform> PLATFORMS = new java.util.concurrent.ConcurrentHashMap<>();

    /** Lets go of what was read once for a release a long port has gone past. */
    static void forget(String version) {
        PLATFORMS.keySet().removeIf(k -> k.endsWith(" " + version));
        Intermediary.FABRIC.remove(version);
        GameDiff.CLIENTS.remove(version);
        VersionMap.Proguard.forget(version);
        VersionMap.Table.MOJMAP.remove(version);
    }

    static final String NEOFORGED = "https://maven.neoforged.net/releases/";
    static final String MAVEN_CENTRAL = "https://repo1.maven.org/maven2/";

    /**
     * NeoForge's build for a release (the newest, as GameDiff picks it), the libraries it publishes as dependencies in
     * net.neoforged's groups (FML, the event bus, ...), and the NightConfig jars its config API exposes in signatures
     * (com.electronwill.night-config core and toml), read from its own pom. Before 1.20.5 NeoForge ran on SRG member
     * names, so its classes are read in Mojang names through its NeoForm mappings, as its mods are.
     */
    static Platform neoforge(String version) throws Exception {
        String lv = neoforgeVersion(version);
        if (lv == null) {
            // 1.20.2 is NeoForge's first release under this name. From there on, no build means a port would link against a
            // game without NeoForge and call every use of it broken.
            if (compare(version, "1.20.2") >= 0) {
                throw new java.io.IOException("NeoForge has published no build for Minecraft " + version + " yet (" + GameDiff.NEOFORGE + "maven-metadata.xml).");
            }
            return new Platform(null, List.of(), "", Map.of(), null, List.of());
        }
        Path universal = VersionMap.fetch(GameDiff.NEOFORGE + lv + "/neoforge-" + lv + "-universal.jar", "neoforge-" + lv + "-universal.jar");
        byte[] bytes = Files.readAllBytes(universal);
        if (srgNames(version)) {
            bytes = new ModNames(Intermediary.neoform(version)).jar(bytes, new ModNames.Counts());
        }
        List<byte[]> classes = new ArrayList<>(classes(bytes, "net/neoforged/"));
        List<GameDiff.Library> libraries = new ArrayList<>();
        String pom = neoforgePom(lv);
        for (String[] d : dependencies(pom)) {
            if (!d[0].startsWith("net.neoforged") || d[1].equals("neoform") || d[1].equals("neoforge")) {
                continue;
            }
            String file = d[1] + "-" + d[2] + (d[3] == null ? "" : "-" + d[3]) + ".jar";
            String path = d[0].replace('.', '/') + "/" + d[1] + "/" + d[2] + "/" + file;
            try {
                classes.addAll(classes(Files.readAllBytes(VersionMap.fetch(NEOFORGED + path, d[0] + "-" + file)), "net/neoforged/"));
            } catch (VersionMap.NotPublished notPublished) {
                System.out.println("  " + path + ": " + notPublished.getMessage()); // a build-time library with no plain jar
            }
        }
        for (String[] lib : neoforgeLibraries(pom)) {
            Path jar;
            try {
                jar = VersionMap.fetch(MAVEN_CENTRAL + lib[1], lib[2]);
            } catch (VersionMap.NotPublished notCentral) {
                jar = VersionMap.fetch(NEOFORGED + lib[1], lib[2]);
            }
            libraries.add(new GameDiff.Library(lib[0], jar));
        }
        String at = "";
        try (ZipFile zip = new ZipFile(universal.toFile())) {
            ZipEntry e = zip.getEntry("META-INF/accesstransformer.cfg");
            if (e != null) {
                at = new String(zip.getInputStream(e).readAllBytes(), StandardCharsets.UTF_8);
            }
        }
        return new Platform(lv, classes, srgNames(version) ? Intermediary.neoform(version).rename(at) : at, Map.of(), lv, libraries);
    }

    /**
     * {artifact, mavenPath, cacheName} for loader-shipped third-party API libraries listed in a NeoForge pom that appear
     * in NeoForge's own public signatures (NightConfig core and toml, exposed by ModConfig, IConfigSpec and ModConfigSpec).
     */
    static List<String[]> neoforgeLibraries(String pom) {
        List<String[]> out = new ArrayList<>();
        for (String[] d : dependencies(pom)) {
            if (!d[0].equals("com.electronwill.night-config")) {
                continue;
            }
            String file = d[1] + "-" + d[2] + (d[3] == null ? "" : "-" + d[3]) + ".jar";
            String artifact = d[0].replace('.', '/') + "/" + d[1];
            String path = artifact + "/" + d[2] + "/" + file;
            out.add(new String[] { artifact, path, d[0] + "-" + file });
        }
        return out;
    }

    static String neoforgeVersion(String version) throws Exception {
        return GameDiff.neoforgeFor(version, VersionMap.fetchText(GameDiff.NEOFORGE + "maven-metadata.xml", "neoforge-maven-metadata.xml"));
    }

    /** NeoForge ran on SRG member names (m_N_, f_N_) before 1.20.5, its mods too. */
    static boolean srgNames(String version) {
        return compare(version, "1.20.5") < 0;
    }

    /**
     * The NeoForm build a NeoForge build was made from, as its own jar's manifest names it (the section
     * net/neoforged/neoforge/versions/neoform/); every build from 1.20.2 on writes it, while its pom does only sometimes.
     */
    static String neoformVersion(String lv) throws Exception {
        Path universal = VersionMap.fetch(GameDiff.NEOFORGE + lv + "/neoforge-" + lv + "-universal.jar", "neoforge-" + lv + "-universal.jar");
        return manifestVersion(VersionMap.zipEntry(universal, "META-INF/MANIFEST.MF"), "net/neoforged/neoforge/versions/neoform/");
    }

    /** Implementation-Version of one named section of a jar manifest, or null. */
    static String manifestVersion(String manifest, String section) {
        boolean inside = false;
        for (String line : manifest.split("\r?\n")) {
            if (line.startsWith("Name:")) {
                inside = line.substring(5).trim().equals(section);
            } else if (inside && line.startsWith("Implementation-Version:")) {
                return line.substring("Implementation-Version:".length()).trim();
            }
        }
        return null;
    }

    static String neoforgePom(String lv) throws Exception {
        return VersionMap.fetchText(GameDiff.NEOFORGE + lv + "/neoforge-" + lv + ".pom", "neoforge-" + lv + ".pom");
    }

    /**
     * {group, artifact, version, classifier or null} of each jar dependency a pom lists. A classifier names another jar of
     * the artifact that the loader runs with: NeoForge's Dist and OnlyIn are in mergetool's "api" jar, nowhere else.
     */
    static List<String[]> dependencies(String pom) {
        List<String[]> out = new ArrayList<>();
        Matcher d = Pattern.compile("<dependency>(.*?)</dependency>", Pattern.DOTALL).matcher(pom);
        while (d.find()) {
            String body = d.group(1); // its own coordinates come before any exclusion it lists
            String g = tag(body, "groupId"), a = tag(body, "artifactId"), v = tag(body, "version"), type = tag(body, "type");
            if (g != null && a != null && v != null && (type == null || type.equals("jar"))) {
                out.add(new String[] {g, a, v, tag(body, "classifier")});
            }
        }
        return out;
    }

    static String tag(String xml, String name) {
        Matcher m = Pattern.compile("<" + name + ">([^<]*)</" + name + ">").matcher(xml);
        return m.find() ? m.group(1).trim() : null;
    }

    static final String FABRIC_MAVEN = "https://maven.fabricmc.net/net/fabricmc/";

    /**
     * Fabric Loader (its newest stable release, from Fabric's maven: players run the newest loader on every release) and
     * the Fabric API players install on the release (FabricApi), in Mojang names. Fabric API's modules name game classes they
     * add an interface to ("loom:injected_interfaces"); a mod built with Loom calls those methods on the game class.
     */
    static Platform fabric(String version) throws Exception {
        List<byte[]> classes = new ArrayList<>();
        String loaderMeta = VersionMap.fetchText(FABRIC_MAVEN + "fabric-loader/maven-metadata.xml", "fabric-loader-maven-metadata.xml");
        String loaderVersion = tag(loaderMeta, "release");
        if (loaderVersion != null) {
            Path jar = VersionMap.fetch(FABRIC_MAVEN + "fabric-loader/" + loaderVersion + "/fabric-loader-" + loaderVersion + ".jar", "fabric-loader-" + loaderVersion + ".jar");
            classes.addAll(classes(Files.readAllBytes(jar), "net/fabricmc/"));
        }
        Path api = FabricApi.of(version);
        StringBuilder access = new StringBuilder();
        Map<String, List<String>> injected = new HashMap<>();
        if (api != null) {
            byte[] bytes = Files.readAllBytes(api);
            Intermediary names = compare(version, "26.1") < 0 ? Intermediary.of(version) : null;
            // Fabric API's modules open game members to every mod with "transitive-" widener lines (BlockEntityRenderers.
            // register, MenuScreens.register), as NeoForge does with its access transformer.
            for (String text : wideners(bytes)) {
                StringBuilder lines = new StringBuilder();
                boolean intermediary = false;
                for (String line : text.split("\r?\n")) {
                    String body = line.replaceAll("#.*", "").trim();
                    if (body.startsWith("accessWidener") || body.startsWith("classTweaker")) {
                        intermediary = body.endsWith("intermediary");
                    } else if (body.startsWith("transitive-")) {
                        lines.append(body.substring("transitive-".length())).append('\n');
                    }
                }
                access.append(transformer(intermediary && names != null ? names.rename(lines.toString()) : lines.toString()));
            }
            for (String fmj : modJsons(bytes)) {
                Matcher block = Pattern.compile("\"loom:injected_interfaces\"\\s*:\\s*\\{([^}]*)\\}").matcher(fmj);
                while (block.find()) {
                    Matcher e = Pattern.compile("\"([^\"]+)\"\\s*:\\s*\\[([^\\]]*)\\]").matcher(block.group(1));
                    while (e.find()) {
                        String target = names == null ? e.group(1) : names.rename(e.group(1));
                        Matcher i = Pattern.compile("\"([^\"]+)\"").matcher(e.group(2));
                        while (i.find()) {
                            injected.computeIfAbsent(target, k -> new ArrayList<>()).add(i.group(1).replaceAll("<.*", ""));
                        }
                    }
                }
            }
            if (names != null) {
                classes.addAll(new ModNames(names).remappedClasses(bytes, "net/fabricmc/"));
            } else {
                classes.addAll(classes(bytes, "net/fabricmc/"));
            }
        }
        classes.removeIf(Exposure::isMixin);
        return new Platform(null, classes, access.toString(), injected, api == null ? null : api.getFileName().toString(), List.of());
    }

    /** Releases in order: 1.20.4 before 1.20.5 before 26.1. */
    static int compare(String a, String b) {
        String[] x = a.split("\\D+"), y = b.split("\\D+");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length && !x[i].isEmpty() ? Integer.parseInt(x[i]) : 0, q = i < y.length && !y[i].isEmpty() ? Integer.parseInt(y[i]) : 0;
            if (p != q) {
                return Integer.compare(p, q);
            }
        }
        return 0;
    }

    /**
     * The Fabric API a release runs, as players have it (every module nested in one jar): the newest build whose own
     * fabric.mod.json accepts the release and whose code names no game class the release lacks. Builds come from Fabric's
     * maven, read by the family of the release each is named for (+1.16, +build.373-1.16, +26.1.2), since a name gives a
     * family and not the releases a build runs on (0.42.0+1.16 needs 1.16.2; 0.155.3+26.1.2 runs on 26.1 and 26.1.1).
     * A declared range is not enough alone: 0.14.2+build.373-1.16 declares 1.16 and fails to start on it, needing
     * 1.16.1's class_5414. Nor are Modrinth's release tags: they give 1.15 the early 0.4.24, while 0.28.5+1.15 starts on
     * 1.15. From 1.19.2 the maven jar is the released jar; before it, it is an empty parent (each module a separate
     * artifact), so the released file is Fabric's own Modrinth file of that build. The link check, the route map, the
     * port and the game a port is started in all read this one jar.
     *
     * Finding a build reads up to two jars per release of the family and, before 26.1, the release's own mappings: about
     * 107 downloads for the releases from 1.20.1 to 26.3, any of which failing stopped a cloud port job. The answer is
     * kept in the shared cache the cloud jobs restore (maps/fabric-api/), keyed by the content of Fabric's release list
     * and of this class's code, so a new build or a changed search is a new key; with it, a release needs only its jar.
     */
    static final class FabricApi {
        static final Map<String, Path> KNOWN = new java.util.concurrent.ConcurrentHashMap<>();
        static final String MAVEN = "https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/";
        static final String MODRINTH = "https://api.modrinth.com/v2/project/fabric-api/version";

        /** The release's Fabric API jar (in ~/.mmt/mappings/), or null when no build runs on it. */
        static Path of(String version) throws Exception {
            Path have = KNOWN.get(version);
            if (have != null) {
                return have;
            }
            String list = VersionMap.fetchText(MAVEN + "maven-metadata.xml", "fabric-api-maven-metadata.xml");
            Path kept = HOME.resolve("maps").resolve("fabric-api").resolve(key(list, version));
            String build;
            if (Files.isRegularFile(kept)) {
                build = Files.readString(kept, StandardCharsets.UTF_8).trim();
            } else {
                build = search(version, list);
                keep(kept, build == null ? "" : build);
            }
            Path jar = build == null || build.isEmpty() ? null : jarOf(build);
            if (jar != null) {
                KNOWN.put(version, jar);
            }
            return jar;
        }

        /** The answer's name: Fabric's release list, the release, and the code that searches it (without line numbers). */
        static String key(String list, String version) throws Exception {
            java.security.MessageDigest sha = java.security.MessageDigest.getInstance("SHA-256");
            for (Class<?> c : List.of(FabricApi.class, Versions.class)) {
                sha.update(code(c));
            }
            sha.update(("\0" + version + "\0" + list).getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(sha.digest()).substring(0, 24);
        }

        /** A class's code without its debug information, which an edit elsewhere in the file changes. */
        static byte[] code(Class<?> c) throws java.io.IOException {
            try (var in = c.getResourceAsStream("/" + c.getName().replace('.', '/') + ".class")) {
                org.objectweb.asm.ClassWriter w = new org.objectweb.asm.ClassWriter(0);
                new org.objectweb.asm.ClassReader(in.readAllBytes()).accept(w, org.objectweb.asm.ClassReader.SKIP_DEBUG);
                return w.toByteArray();
            }
        }

        /** Writes an answer whole under a name of its own, then moves it into place; a run beside this one wrote the same. */
        static void keep(Path kept, String build) throws java.io.IOException {
            Files.createDirectories(kept.getParent());
            Path part = Files.createTempFile(kept.getParent(), kept.getFileName().toString(), ".part");
            Files.writeString(part, build, StandardCharsets.UTF_8);
            try {
                Files.move(part, kept, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            } catch (java.io.IOException another) {
                Files.deleteIfExists(part);
                if (!Files.isRegularFile(kept)) {
                    throw another;
                }
            }
        }

        /** The build players install on the release, read from Fabric's release list and the builds' jars, or null. */
        static String search(String version, String list) throws Exception {
            Map<String, List<String>> byRelease = new HashMap<>();
            Matcher m = Pattern.compile("<version>([^<]+\\+(?:build\\.\\d+-)?(\\d+(?:\\.\\d+)+))</version>").matcher(list);
            while (m.find()) {
                if (family(m.group(2)).equals(family(version))) {
                    byRelease.computeIfAbsent(m.group(2), k -> new ArrayList<>()).add(m.group(1));
                }
            }
            // Within one release's builds the releases they accept only move forward, so the ones that accept a release are a
            // run of builds; the newest is found by halving. Releases are taken newest build first, and once a release's
            // newest build is older than an accepting one found, no build of it or of the releases after it can be newer.
            List<List<String>> releases = new ArrayList<>(byRelease.values());
            releases.forEach(builds -> builds.sort(Comparator.comparing(FabricApi::apiNumber, Versions::compare)));
            releases.sort(Comparator.comparing((List<String> builds) -> apiNumber(builds.get(builds.size() - 1)), Versions::compare).reversed());
            List<String> accepting = new ArrayList<>();
            String best = null;
            for (List<String> builds : releases) {
                int top = builds.size() - 1;
                if (best != null && Versions.compare(apiNumber(builds.get(top)), apiNumber(best)) < 0) {
                    break;
                }
                if (!runsOn(builds.get(top), version)) {
                    if (!runsOn(builds.get(0), version)) {
                        continue;
                    }
                    int lo = 0; // builds[lo] accepts the release, builds[top] does not
                    while (top - lo > 1) {
                        int mid = (lo + top) >>> 1;
                        if (runsOn(builds.get(mid), version)) {
                            lo = mid;
                        } else {
                            top = mid;
                        }
                    }
                    top = lo;
                }
                accepting.addAll(builds.subList(0, top + 1));
                if (best == null || Versions.compare(apiNumber(builds.get(top)), apiNumber(best)) > 0) {
                    best = builds.get(top);
                }
            }
            accepting.sort(Comparator.comparing(FabricApi::apiNumber, Versions::compare).reversed());
            Set<String> gameClasses = compare(version, "26.1") < 0 ? VersionMap.Tiny.classes(version) : null;
            for (String build : accepting) {
                Path jar = jarOf(build);
                if (jar != null && (gameClasses == null || missingGameClass(Files.readAllBytes(jar), gameClasses) == null)) {
                    return build;
                }
            }
            return null;
        }

        /** The jar players have of a build: the maven jar, or before 1.19.2 (an empty parent there) its Modrinth file. */
        static Path jarOf(String build) throws Exception {
            Path jar = mavenJar(build);
            return modJsons(Files.readAllBytes(jar)).size() <= 1 ? released(build) : jar;
        }

        /** The family a release belongs to, its first two parts: 1.21 of 1.21.11, 26.1 of 26.1.2. */
        static String family(String release) {
            return release.replaceFirst("^(\\d+\\.\\d+).*", "$1");
        }

        /** A build's own version, before its "+": 0.14.2 of 0.14.2+build.373-1.16. */
        static String apiNumber(String build) {
            return build.replaceFirst("\\+.*", "");
        }

        /** Whether a Fabric API build's own fabric.mod.json accepts the release ("minecraft" in depends; a list is any of). */
        static boolean runsOn(String build, String version) throws Exception {
            String fmj;
            Path jar = mavenJar(build);
            try (ZipFile zip = new ZipFile(jar.toFile())) {
                ZipEntry entry = zip.getEntry("fabric.mod.json");
                if (entry == null) {
                    throw new java.io.IOException(jar + " has no fabric.mod.json");
                }
                fmj = new String(zip.getInputStream(entry).readAllBytes(), StandardCharsets.UTF_8);
            } catch (java.util.zip.ZipException broken) {
                throw new java.io.IOException(jar + " is not a whole jar (" + broken.getMessage() + ")", broken);
            }
            Object wanted = Json.object(Json.object(Json.parse(fmj)).get("depends")).get("minecraft");
            if (wanted == null) {
                return true;
            }
            for (Object range : wanted instanceof List<?> l ? l : List.of(wanted)) {
                if (Versions.matches(String.valueOf(range), version)) {
                    return true;
                }
            }
            return false;
        }

        /** The first intermediary game class a jar's classes (and its nested jars') name that the release has not, or null. */
        static String missingGameClass(byte[] jar, Set<String> gameClasses) throws java.io.IOException {
            try (ZipInputStream zip = new ZipInputStream(new java.io.ByteArrayInputStream(jar))) {
                for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                    String n = e.getName();
                    if (n.endsWith(".class")) {
                        Matcher c = Intermediary.CLASS.matcher(new String(zip.readAllBytes(), StandardCharsets.ISO_8859_1));
                        while (c.find()) {
                            if (!gameClasses.contains(c.group().replace('.', '/'))) {
                                return c.group();
                            }
                        }
                    } else if (n.endsWith(".jar") && n.startsWith("META-INF/jars/")) {
                        String inner = missingGameClass(zip.readAllBytes(), gameClasses);
                        if (inner != null) {
                            return inner;
                        }
                    }
                }
            }
            return null;
        }

        static Path mavenJar(String build) throws Exception {
            return VersionMap.fetch(MAVEN + build + "/fabric-api-" + build + ".jar", "fabric-api-" + build + ".jar");
        }

        /** The jar Fabric released a build as, from its own Modrinth project, or null when it has none there. */
        static Path released(String build) throws Exception {
            String url = MODRINTH + "/" + java.net.URLEncoder.encode(build, StandardCharsets.UTF_8);
            java.net.http.HttpResponse<String> response;
            try {
                response = VersionMap.Http.CLIENT.send(
                    java.net.http.HttpRequest.newBuilder(java.net.URI.create(url)).header("User-Agent", AGENT).build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString()
                );
            } catch (java.io.IOException failed) {
                throw new java.io.IOException("network failure downloading " + url + ": " + failed, failed);
            }
            if (response.statusCode() == 404) {
                return null;
            }
            if (response.statusCode() != 200) {
                throw new java.io.IOException("the server answered HTTP " + response.statusCode() + " for " + url);
            }
            // A release with one file need not mark it primary (Fabric API for 1.18 does not).
            List<Object> files = Json.array(Json.object(Json.parse(response.body())).get("files"));
            for (Object f : files) {
                Map<String, Object> file = Json.object(f);
                if (Boolean.TRUE.equals(file.get("primary")) || files.size() == 1) {
                    return VersionMap.fetch(Json.text(file, "url", ""), "fabric-api-" + build + "-released.jar");
                }
            }
            return null;
        }
    }

    /** The cache every run on this machine shares (bench/exposure.py's HOME); the cloud jobs restore parts of it. */
    static final Path HOME = System.getenv("MMT_EXPOSURE_HOME") != null ? Path.of(System.getenv("MMT_EXPOSURE_HOME"))
        : Path.of(System.getProperty("user.home"), ".mmt", "exposure");
    static final String AGENT = "minecraft-modding-tools-exposure/1.0";

    /** A Fabric API class in a mixin package: Mixin applies it to the game, no mod links against it. */
    static boolean isMixin(byte[] c) {
        String name = new org.objectweb.asm.ClassReader(c).getClassName();
        return name.contains("/mixin/");
    }

    /** The classes of a jar and the jars nested in it (by fabric.mod.json or NeoForge's jarjar list), under a package. */
    static List<byte[]> classes(byte[] jar, String prefix) throws java.io.IOException {
        List<byte[]> out = new ArrayList<>();
        Map<String, byte[]> entries = new HashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new java.io.ByteArrayInputStream(jar))) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                if (!e.isDirectory()) {
                    entries.put(e.getName(), zip.readAllBytes());
                }
            }
        }
        for (var e : entries.entrySet()) {
            String n = e.getKey();
            if (n.endsWith(".class") && n.startsWith(prefix) && !n.endsWith("package-info.class")) {
                out.add(e.getValue());
            } else if (n.endsWith(".jar") && (n.startsWith("META-INF/jars/") || n.startsWith("META-INF/jarjar/"))) {
                out.addAll(classes(e.getValue(), prefix));
            }
        }
        return out;
    }

    /** Every fabric.mod.json in a jar and the jars nested in it. */
    static List<String> modJsons(byte[] jar) throws java.io.IOException {
        List<String> out = new ArrayList<>();
        try (ZipInputStream zip = new ZipInputStream(new java.io.ByteArrayInputStream(jar))) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                if (e.getName().equals("fabric.mod.json")) {
                    out.add(new String(zip.readAllBytes(), StandardCharsets.UTF_8));
                } else if (e.getName().startsWith("META-INF/jars/") && e.getName().endsWith(".jar")) {
                    out.addAll(modJsons(zip.readAllBytes()));
                }
            }
        }
        return out;
    }

    /**
     * The game's class files with the interfaces a loader adds to them, as Fabric API's mixins do at run time. Classes are
     * named in Mojang names; the game jar names them obfuscated before 26.1, so each is found through Mojang's mappings.
     */
    static List<byte[]> injected(List<byte[]> game, VersionMap.Proguard pg, Map<String, List<String>> add) {
        Map<String, List<String>> byJarName = new HashMap<>();
        if (pg == null) {
            byJarName.putAll(add);
        } else {
            pg.classes.forEach((obf, named) -> {
                if (add.containsKey(named)) {
                    byJarName.put(obf, add.get(named));
                }
            });
        }
        List<byte[]> out = new ArrayList<>(game.size());
        for (byte[] c : game) {
            org.objectweb.asm.ClassReader r = new org.objectweb.asm.ClassReader(c);
            List<String> more = byJarName.get(r.getClassName());
            if (more == null) {
                out.add(c);
                continue;
            }
            org.objectweb.asm.ClassWriter w = new org.objectweb.asm.ClassWriter(0);
            r.accept(new org.objectweb.asm.ClassVisitor(org.objectweb.asm.Opcodes.ASM9, w) {
                @Override
                public void visit(int v, int access, String name, String signature, String sup, String[] ifaces) {
                    // The interfaces are Fabric's own classes: Mojang's mappings do not name them, so they stay as written.
                    Set<String> all = new LinkedHashSet<>(Arrays.asList(ifaces == null ? new String[0] : ifaces));
                    all.addAll(more);
                    String generic = signature;
                    if (generic != null) {
                        for (String i : more) {
                            generic += "L" + i + ";";
                        }
                    }
                    super.visit(v, access, name, generic, sup, all.toArray(new String[0]));
                }
            }, 0);
            out.add(w.toByteArray());
        }
        return out;
    }

    /**
     * The loader opens game classes and members with its own access transformer (NeoForge makes BlockEntityType's
     * constructor public), and every mod sees the game that way at run time, so the snapshot is widened to match.
     */
    static void loaderAccess(GameDiff.Snap s, String text) {
        for (String line : text.split("\n")) {
            String[] p = line.replaceAll("#.*", "").trim().split("\\s+");
            int open = p[0].startsWith("public") ? 0x0001 : p[0].startsWith("protected") ? 0x0004 : 0;
            GameDiff.Cls c = p.length < 2 || open == 0 ? null : s.classes.get(p[1].replace('.', '/'));
            if (c == null) {
                continue;
            }
            if (p.length == 2) {
                c.flags = opened(c.flags, open);
            } else if (p[2].contains("(")) {
                GameDiff.Meth m = c.methods.get(p[2]);
                if (m != null) {
                    m.flags = opened(m.flags, open);
                }
            } else {
                GameDiff.Fld f = c.fields.get(p[2]);
                if (f != null) {
                    f.flags = opened(f.flags, open);
                }
            }
        }
    }

    /** Every access widener in a Fabric jar and the jars nested in it. */
    static List<String> wideners(byte[] jar) throws java.io.IOException {
        List<String> out = new ArrayList<>();
        Map<String, byte[]> entries = new HashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new java.io.ByteArrayInputStream(jar))) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                if (!e.isDirectory()) {
                    entries.put(e.getName(), zip.readAllBytes());
                }
            }
        }
        for (var e : entries.entrySet()) {
            if (e.getKey().endsWith(".accesswidener") || e.getKey().endsWith(".classtweaker")) {
                out.add(new String(e.getValue(), StandardCharsets.UTF_8));
            } else if (e.getKey().startsWith("META-INF/jars/") && e.getKey().endsWith(".jar")) {
                out.addAll(wideners(e.getValue()));
            }
        }
        return out;
    }

    /**
     * Access widener lines as access transformer lines, which is what the port reads for what is opened and checks for
     * members that are gone: accessible -> public, extendable -> public-f (a class) or protected-f (a method),
     * mutable -> protected-f (only final is dropped; the port counts no grant for it).
     */
    static String transformer(String widener) {
        StringBuilder out = new StringBuilder("# from an access widener\n");
        for (String line : widener.split("\n")) {
            String[] p = line.replaceAll("#.*", "").trim().split("\\s+");
            if (p.length < 3 || p[0].equals("accessWidener") || p[0].equals("classTweaker")) {
                continue;
            }
            String modifier = switch (p[0].replaceFirst("^transitive-", "")) {
                case "accessible" -> "public";
                case "extendable" -> p[1].equals("class") ? "public-f" : "protected-f";
                case "mutable" -> "protected-f";
                default -> null;
            };
            if (modifier == null) {
                continue;
            }
            String owner = p[2].replace('/', '.');
            if (p[1].equals("class")) {
                out.append(modifier).append(' ').append(owner).append('\n');
            } else if (p[1].equals("method") && p.length >= 5) {
                out.append(modifier).append(' ').append(owner).append(' ').append(p[3]).append(p[4]).append('\n');
            } else if (p[1].equals("field") && p.length >= 4) {
                out.append(modifier).append(' ').append(owner).append(' ').append(p[3]).append('\n');
            }
        }
        return out.toString();
    }

    /**
     * Fabric's intermediary names of one release in Mojang's. Intermediary and Mojang's own mappings both name the
     * obfuscated game, so joined through it (VersionMap.Table) each intermediary class and member has its Mojang name;
     * method_N, field_N and comp_N (a record component's field and accessor) each name one member in the whole game.
     */
    static final class Intermediary {
        static final Pattern CLASS = Pattern.compile("net([/.])minecraft\\1class_\\d+(?:\\$class_\\d+)*");
        // Fabric's intermediary members, and NeoForm's SRG ids (m_N_, f_N_) NeoForge ran on before 1.20.5.
        static final Pattern MEMBER = Pattern.compile("\\b(?:(?:method|field|comp)_\\d+|[mf]_\\d+_)\\b");
        static final Pattern DESC = Pattern.compile("\\([^)]*\\)\\[*(?:[ZBCSIJFDV]|L[^;]+;)");

        final Map<String, String> classes = new HashMap<>(); // slash form
        final Map<String, String> members = new HashMap<>();
        // method_N + intermediary descriptor -> name, for an id intermediary gave to unrelated methods of different classes
        // (method_14452 is PlacementModifier.getPositions and RepeatingPlacement.count in 1.20.1).
        final Map<String, String> shared = new HashMap<>();

        Intermediary(Map<String, String> classes, Map<String, String> members) {
            this.classes.putAll(classes);
            this.members.putAll(members);
        }

        Intermediary(String version) throws Exception {
            VersionMap.Table t = VersionMap.Table.mojmap(version);
            classes.putAll(t.classes);
            Map<String, Set<String>> names = new HashMap<>();
            for (var e : t.methods.entrySet()) {
                String rest = e.getKey().substring(e.getKey().indexOf('.') + 1);
                if (rest.startsWith("method_")) {
                    names.computeIfAbsent(rest, k -> new HashSet<>()).add(e.getValue().name());
                }
            }
            for (var e : t.methods.entrySet()) {
                String rest = e.getKey().substring(e.getKey().indexOf('.') + 1);
                if (names.getOrDefault(rest, Set.of()).size() > 1) {
                    shared.put(rest + e.getValue().interDesc(), e.getValue().name());
                    shared.put(rest + e.getValue().desc(), e.getValue().name()); // as a text written in Mojang's class names reads
                }
            }
            for (Map<String, VersionMap.Member> kind : List.of(t.methods, t.fields)) {
                for (var e : kind.entrySet()) {
                    // Keyed owner.method_N, owner.field_N, or owner + name + intermediary descriptor for every other name.
                    String rest = e.getKey().substring(e.getKey().indexOf('.') + 1);
                    if (rest.startsWith("method_") || rest.startsWith("field_")) {
                        members.putIfAbsent(rest, e.getValue().name());
                    } else if (rest.startsWith("comp_") && rest.endsWith(e.getValue().interDesc())) {
                        members.putIfAbsent(rest.substring(0, rest.length() - e.getValue().interDesc().length()), e.getValue().name());
                    }
                }
            }
        }

        /** Fabric's intermediary names of a release, read once per process: every step of a long port before 26.1 asks again. */
        static Intermediary of(String version) throws Exception {
            Intermediary cached = FABRIC.get(version);
            if (cached == null) {
                FABRIC.putIfAbsent(version, new Intermediary(version));
                cached = FABRIC.get(version);
            }
            return cached;
        }

        static final Map<String, Intermediary> FABRIC = new java.util.concurrent.ConcurrentHashMap<>();

        /**
         * NeoForge's SRG names of one release in Mojang's. NeoForge's pom names the NeoForm build it was made from; NeoForm's
         * joined mappings name each obfuscated class (in Mojang's name already) and member with an SRG id, unique in the
         * whole game, and Mojang's own mappings name the same obfuscated members, so the two join through them.
         */
        static Intermediary neoform(String version) throws Exception {
            Intermediary cached = NEOFORM.get(version);
            if (cached != null) {
                return cached;
            }
            String lv = neoforgeVersion(version);
            String nf = lv == null ? null : neoformVersion(lv);
            if (nf == null) {
                throw new java.io.IOException("no NeoForge build with NeoForm mappings for " + version);
            }
            Path zip = VersionMap.fetch(NEOFORGED + "net/neoforged/neoform/" + nf + "/neoform-" + nf + ".zip", "neoform-" + nf + ".zip");
            Matcher at = Pattern.compile("\"mappings\"\\s*:\\s*\"([^\"]+)\"").matcher(VersionMap.zipEntry(zip, "config.json"));
            String tsrg = VersionMap.zipEntry(zip, at.find() ? at.group(1) : "config/joined.tsrg");
            String vj = GameDiff.versionJson(version);
            VersionMap.Proguard pg = new VersionMap.Proguard();
            pg.merge(VersionMap.Proguard.read(GameDiff.verified(GameDiff.download(vj, "client_mappings"), "client-" + version + ".txt")));
            String[] server = GameDiff.download(vj, "server_mappings");
            if (server != null) {
                pg.merge(VersionMap.Proguard.read(GameDiff.verified(server, "server-" + version + ".txt")));
            }
            Intermediary out = new Intermediary(Map.of(), srg(tsrg, pg));
            NEOFORM.put(version, out);
            return out;
        }

        static final Map<String, Intermediary> NEOFORM = new java.util.concurrent.ConcurrentHashMap<>();

        /**
         * SRG id -> Mojang name from NeoForm's tsrg2 ("tsrg2 obf srg id"; a class line "obf name", a method line
         * "\tobf (desc) m_N_ N", a field line "\tobf f_N_ N", from 1.20.2 "\tobf (desc) obf N" and "\tobf obf N"; deeper
         * lines are parameters) and Mojang's mappings.
         */
        static Map<String, String> srg(String tsrg, VersionMap.Proguard pg) {
            Map<String, String> members = new HashMap<>();
            String owner = null;
            for (String line : tsrg.split("\r?\n")) {
                if (line.startsWith("tsrg") || line.isBlank() || line.startsWith("\t\t")) {
                    continue;
                }
                String[] p = line.trim().split("\\s+");
                if (!line.startsWith("\t")) {
                    owner = p[0];
                    continue;
                }
                if (owner == null || p.length < 2) {
                    continue;
                }
                boolean method = p.length >= 3 && p[1].startsWith("(");
                String id = method ? p[2] : p[1];
                // From 1.20.2 NeoForm's srg column is the obfuscated name again, and the SRG id is only its number (a field
                // "\tP P 99767" is f_99767_), which mods' access transformers still name.
                int number = method ? 3 : 2;
                if (!id.matches("[mf]_\\d+_") && p.length > number && p[number].matches("\\d+")) {
                    id = (method ? "m_" : "f_") + p[number] + "_";
                }
                String named = method ? pg.methods.get(owner + "." + p[0] + p[1]) : pg.fields.get(owner + "." + p[0]);
                if (named != null && id.matches("[mf]_\\d+_")) {
                    members.putIfAbsent(id, named);
                }
            }
            return members;
        }

        /** Intermediary class and member names inside a text, in Mojang names (classes keep the text's separator). */
        String rename(String s) {
            if (!s.contains("class_") && !s.contains("method_") && !s.contains("field_") && !s.contains("comp_") && !s.contains("m_") && !s.contains("f_")) {
                return s;
            }
            Matcher c = CLASS.matcher(s);
            StringBuilder sb = new StringBuilder();
            while (c.find()) {
                String slash = c.group().replace('.', '/');
                String named = classes.getOrDefault(slash, slash);
                c.appendReplacement(sb, Matcher.quoteReplacement(c.group(1).equals(".") ? named.replace('/', '.') : named));
            }
            String classed = c.appendTail(sb).toString();
            Matcher m = MEMBER.matcher(classed);
            sb = new StringBuilder();
            while (m.find()) {
                Matcher desc = DESC.matcher(classed).region(m.end(), classed.length());
                String exact = desc.lookingAt() ? shared.get(m.group() + desc.group()) : null;
                m.appendReplacement(sb, Matcher.quoteReplacement(exact != null ? exact : members.getOrDefault(m.group(), m.group())));
            }
            return m.appendTail(sb).toString();
        }
    }

    /** Access flags after an access transformer's public (1) or protected (4); it never narrows. */
    static int opened(int flags, int open) {
        if ((flags & 0x0001) != 0) {
            return flags;
        }
        return open == 0x0001 ? (flags & ~0x0006) | 0x0001 : (flags & ~0x0002) | 0x0004;
    }

    /** The member a reference names, where the release declares it (the owner or one of its supertypes). */
    static GameDiff.Cls declaring(GameDiff.Snap s, String owner, char kind, String name, String desc) {
        GameDiff.Cls first = s.classes.get(owner);
        if (first == null) {
            return null;
        }
        boolean field = kind == 'f';
        String mkey = field ? null : name + desc;
        if (field ? first.fields.containsKey(name) : first.methods.containsKey(mkey)) {
            return first;
        }
        if (!field && !name.isEmpty() && name.charAt(0) == '<') {
            return null; // a constructor is the class's own: a super's with the same parameters does not make it
        }
        // Zero-allocation linear walk along single-inheritance chains before falling back to BFS for interfaces.
        GameDiff.Cls cur = first;
        while (cur.ifaces.isEmpty()) {
            if (cur.sup == null) {
                return null;
            }
            cur = s.classes.get(cur.sup);
            if (cur == null) {
                return null;
            }
            if (field ? cur.fields.containsKey(name) : cur.methods.containsKey(mkey)) {
                return cur;
            }
        }
        Deque<String> queue = new ArrayDeque<>();
        Set<String> seen = new HashSet<>();
        seen.add(cur.name);
        if (cur.sup != null) {
            queue.add(cur.sup);
        }
        queue.addAll(cur.ifaces);
        while (!queue.isEmpty()) {
            GameDiff.Cls c = s.classes.get(queue.poll());
            if (c == null || !seen.add(c.name)) {
                continue;
            }
            if (field ? c.fields.containsKey(name) : c.methods.containsKey(mkey)) {
                return c;
            }
            if (c.sup != null) {
                queue.add(c.sup);
            }
            queue.addAll(c.ifaces);
        }
        return null;
    }

    /** from can be passed where to is asked, through the new release's hierarchy and then the JDK's. */
    static boolean assignable(GameDiff.Snap b, String from, String to) {
        if (from.equals(to) || to.equals("java.lang.Object") && !from.matches("[ZBCSIJFD]")) {
            return true;
        }
        Deque<String> todo = new ArrayDeque<>(List.of(from));
        Set<String> seen = new HashSet<>();
        while (!todo.isEmpty()) {
            String c = todo.pop();
            if (!seen.add(c)) {
                continue;
            }
            if (c.equals(to)) {
                return true;
            }
            GameDiff.Cls k = b.classes.get(c.replace('.', '/'));
            if (k != null) {
                if (k.sup != null) {
                    todo.push(k.sup.replace('/', '.'));
                }
                k.ifaces.forEach(i -> todo.push(i.replace('/', '.')));
            } else if (c.startsWith("java.")) {
                try {
                    return Class.forName(to, false, null).isAssignableFrom(Class.forName(c, false, null));
                } catch (ClassNotFoundException | LinkageError notJdk) {
                    // to is the game's: a JDK class never extends it
                }
            }
        }
        return false;
    }

    /**
     * What the game's own code says about a member a port cannot carry yet: "linked" (the map follows it to a new
     * signature), "unused" (the game never used it), "redesigned" (every place that used it was rewritten beyond lining
     * up), or "replaced" (places line up with what b uses instead: the miner's threshold or kind kept it out).
     */
    static String[] gameSays(HopChains.Evidence e) {
        if (e == null) {
            return new String[] {"linked", "the map follows it; the new signature differs"};
        }
        if (e.sites() == 0) {
            return new String[] {"unused", "the game never uses it"};
        }
        if (e.templateVotes() >= 2 && e.templateVotes() * 10 >= e.templateSites() * 6) {
            return new String[] {"template", e.template() + " at " + e.templateVotes() + " of " + e.templateSites() + " rewritten uses (" + e.sites() + " uses)"};
        }
        if (e.templateVotes() > 0) {
            return new String[] {"split", e.template() + " at " + e.templateVotes() + " of " + e.templateSites() + " rewritten uses (" + e.sites() + " uses)"};
        }
        if (e.aligned() == 0) {
            return new String[] {"redesigned", e.sites() + " uses, " + e.kept() + " in methods b kept, none line up"};
        }
        return new String[] {"replaced", e.best() + " at " + e.votes() + " of " + e.aligned() + " aligned uses (" + e.sites() + " uses)"};
    }

    /**
     * What the game's own code shows of an abstract method a mod class does not write that the old release did not have,
     * which key() gives no GameDiff key: "retyped" where the old class declared a method of that name and as many
     * parameters with other types; "moved" where the game's own subclasses that write it stopped writing one old method,
     * most of them the same (the porter moves a mod's override of that one into it); else "added", a method the game
     * asks of its subclasses beside what they wrote before (the porter writes it as most of them do, or empty where it
     * gives nothing back and takes over no work). {game, detail, the declaring class}; null for a line of another kind.
     */
    static String[] added(GameDiff.Snap a, GameDiff.Snap b, String line) {
        Matcher m = REFERENCE.matcher(line.replaceAll(" \\(in [^)]*\\)$", ""));
        if (!m.matches() || m.group(2) == null || m.group(3) == null) {
            return null;
        }
        String k = m.group(1).replace('.', '/'), name = m.group(2), desc = m.group(3);
        GameDiff.Cls now = b.classes.get(k), before = a.classes.get(k);
        if (now == null || now.methods.get(name + desc) == null) {
            return null;
        }
        int params = org.objectweb.asm.Type.getArgumentTypes(desc).length;
        for (GameDiff.Meth om : before == null ? List.<GameDiff.Meth>of() : before.methods.values()) {
            if (om.name.equals(name) && !now.methods.containsKey(om.name + om.desc) && org.objectweb.asm.Type.getArgumentTypes(om.desc).length == params) {
                return new String[] {"retyped", "the old release's " + name + om.desc + " has other types", dotted(k)};
            }
        }
        int had = 0;
        Map<String, Integer> dropped = new HashMap<>();
        // Only a class that can extend k: the release's own ones under its own k, with no library read.
        for (GameDiff.Cls c : b.classes.under(k)) {
            GameDiff.Meth w = c.methods.get(name + desc);
            GameDiff.Cls old = a.classes.get(c.name);
            if (w == null || (w.flags & 0x0400) != 0 || c.name.equals(k) || old == null || !Linking.subtype(b, c.name, k)) {
                continue;
            }
            had++;
            for (GameDiff.Meth om : old.methods.values()) {
                if (!om.name.startsWith("<") && !om.isStatic() && (om.flags & 0x0002) == 0 && !c.methods.containsKey(om.name + om.desc)) {
                    dropped.merge(om.name + om.desc, 1, Integer::sum);
                }
            }
        }
        int writers = had;
        Map.Entry<String, Integer> most = dropped.entrySet().stream().max(Map.Entry.<String, Integer>comparingByValue().thenComparing(Map.Entry.comparingByKey())).orElse(null);
        if (most != null && most.getValue() >= 2 && most.getValue() * 10 >= writers * 8) {
            return new String[] {"moved", most.getKey() + " at " + most.getValue() + " of " + writers + " game subclasses that write it", dotted(k)};
        }
        return new String[] {"added", writers == 0 ? "no game class of the old release writes it" : writers + " game subclasses write it beside what they wrote before", dotted(k)};
    }

    static String dotted(String internal) {
        return internal.replace('/', '.');
    }

    /**
     * A descriptor or signature with each class it names (L...; and, with generics, L...< too) passed through rename, as
     * a find-and-replace of L([^;]+); (or L([^;<]+)([;<])) gives it. Read by hand: the port maps descriptors millions of
     * times, and compiling and running the pattern each time was a tenth of a port.
     */
    static String renameClasses(String d, boolean generics, java.util.function.UnaryOperator<String> rename) {
        StringBuilder out = null;
        int from = 0;
        for (int at = d.indexOf('L'); at >= 0; ) {
            int end = at + 1;
            while (end < d.length() && d.charAt(end) != ';' && !(generics && d.charAt(end) == '<')) {
                end++;
            }
            if (end == d.length()) {
                break;
            }
            if (end == at + 1) {
                at = d.indexOf('L', at + 1);
                continue;
            }
            String name = d.substring(at + 1, end), renamed = rename.apply(name);
            if (!renamed.equals(name)) {
                if (out == null) {
                    out = new StringBuilder(d.length() + 16);
                }
                out.append(d, from, at + 1).append(renamed);
                from = end;
            }
            at = d.indexOf('L', end + 1);
        }
        return out == null ? d : out.append(d, from, d.length()).toString();
    }

    /**
     * What the JVM's verifier says of one class when it loads it, with no game running: the JDK's own copy of HotSpot's
     * verifier (java.lang.classfile), given the class hierarchy a release and a mod's classes make. It checks what a link
     * check cannot: that each value on the stack is of a type the instruction using it accepts (a mod's TranslatableComponent
     * passed where 1.19 wants a MutableComponent, after the route moved the class to TranslatableContents, which is none),
     * and that no class declares a method twice. A class that names a type neither knows (another mod's) is taken to accept
     * it, as a check that cannot load that class cannot say otherwise. Each line is "reason in Class::method(...) ...".
     */
    private static java.lang.classfile.ClassHierarchyResolver.ClassHierarchyInfo hierarchyInfo(GameDiff.Cls c) {
        return (c.flags & 0x0200) != 0 ? java.lang.classfile.ClassHierarchyResolver.ClassHierarchyInfo.ofInterface()
            : java.lang.classfile.ClassHierarchyResolver.ClassHierarchyInfo.ofClass(c.sup == null ? null : java.lang.constant.ClassDesc.ofInternalName(c.sup));
    }

    /** Shared immutable ClassHierarchyResolver for a release's classes, libraries, and JDK classes (reused across all jars of a step). */
    static java.lang.classfile.ClassHierarchyResolver releaseResolver(GameDiff.Snap release) {
        java.lang.classfile.ClassHierarchyResolver rel = desc -> {
            String name = desc.descriptorString().substring(1, desc.descriptorString().length() - 1);
            GameDiff.Cls c = release.classes.get(name);
            c = c != null ? c : release.libraries.get(name);
            return c == null ? null : hierarchyInfo(c);
        };
        return rel.orElse(JDK_CLASSES)
            .orElse(desc -> java.lang.classfile.ClassHierarchyResolver.ClassHierarchyInfo.ofClass(null))
            .cached(java.util.concurrent.ConcurrentHashMap::new);
    }

    /** Builds a reusable, thread-safe ClassFile verifier overlaying mod-own classes onto a shared release ClassHierarchyResolver. */
    static java.lang.classfile.ClassFile verifier(Map<String, GameDiff.Cls> own, java.lang.classfile.ClassHierarchyResolver baseResolver) {
        Map<String, java.lang.classfile.ClassHierarchyResolver.ClassHierarchyInfo> ownCache = new java.util.concurrent.ConcurrentHashMap<>(Math.max(16, own.size()));
        java.lang.classfile.ClassHierarchyResolver ownResolver = desc -> {
            String name = desc.descriptorString().substring(1, desc.descriptorString().length() - 1);
            GameDiff.Cls c = own.get(name);
            if (c == null) {
                return null;
            }
            return ownCache.computeIfAbsent(name, k -> hierarchyInfo(c));
        };
        return java.lang.classfile.ClassFile.of(java.lang.classfile.ClassFile.ClassHierarchyResolverOption.of(ownResolver.orElse(baseResolver)));
    }

    /** Builds a reusable, thread-safe ClassFile verifier with a cached ClassHierarchyResolver for one release+mod view. */
    static java.lang.classfile.ClassFile verifier(java.util.function.Function<String, GameDiff.Cls> known) {
        java.lang.classfile.ClassHierarchyResolver resolver = desc -> {
            String name = desc.descriptorString().substring(1, desc.descriptorString().length() - 1);
            GameDiff.Cls c = known.apply(name);
            return c == null ? null : hierarchyInfo(c);
        };
        var all = resolver.orElse(JDK_CLASSES)
            .orElse(desc -> java.lang.classfile.ClassHierarchyResolver.ClassHierarchyInfo.ofClass(null))
            .cached(java.util.concurrent.ConcurrentHashMap::new);
        return java.lang.classfile.ClassFile.of(java.lang.classfile.ClassFile.ClassHierarchyResolverOption.of(all));
    }

    static List<String> verify(java.lang.classfile.ClassFile cf, byte[] bytes) {
        List<String> out = new ArrayList<>();
        try {
            for (VerifyError e : cf.verify(bytes)) {
                out.add(String.valueOf(e.getMessage()));
            }
        } catch (RuntimeException unreadable) {
            out.add("unreadable by the verifier: " + unreadable.getMessage());
        }
        return out;
    }

    static List<String> verify(byte[] bytes, java.util.function.Function<String, GameDiff.Cls> known) {
        return verify(verifier(known), bytes);
    }

    // The JDK's own cache is a plain HashMap, and JarPort verifies on several threads at once.
    static final java.lang.classfile.ClassHierarchyResolver JDK_CLASSES =
        java.lang.classfile.ClassHierarchyResolver.ofResourceParsing(ClassLoader.getPlatformClassLoader()).cached(() -> Collections.synchronizedMap(new HashMap<>()));

    static final Pattern VERIFIED_METHOD = Pattern.compile(" in ([\\w/$]+)::([^(\\s]+)\\(");

    /** A GameDiff route map read for lookups: classes, members (by old owner, name, descriptor) and rewrites. */
    static final class Route {

        final Map<String, String> classes = new HashMap<>(); // internal -> internal
        final Map<String, String[]> methods = new HashMap<>(); // owner.name+desc -> {owner, name, desc}
        final Map<String, String[]> fields = new HashMap<>(); // owner.name -> {owner, name}
        final Set<String> rewrites = new HashSet<>(); // owner.name+desc
        final Map<String, String> classRewrites = new HashMap<>();

        static Route read(Path file) throws java.io.IOException {
            return of(Json.read(file));
        }

        static Route of(Map<String, Object> map) {
            Route r = new Route();
            for (Object o : Json.array(map.getOrDefault("classes", List.of()))) {
                var c = Json.object(o);
                r.classes.put(internal(Json.text(c, "from", "")), internal(Json.text(c, "to", "")));
            }
            for (String list : List.of("methods", "methodsMoved", "signatures")) {
                for (Object o : Json.array(map.getOrDefault(list, List.of()))) {
                    var m = Json.object(o);
                    String owner = internal(Json.text(m, "owner", ""));
                    String newOwner = m.get("newOwner") == null ? null : internal(Json.text(m, "newOwner", ""));
                    r.methods.put(
                        owner + "." + Json.text(m, "from", "") + Json.text(m, "desc", ""),
                        new String[] { newOwner, Json.text(m, "to", ""), Json.text(m, "newDesc", "") }
                    );
                }
            }
            for (Object o : Json.array(map.getOrDefault("fields", List.of()))) {
                var f = Json.object(o);
                String owner = internal(Json.text(f, "owner", ""));
                String newOwner = f.get("newOwner") == null ? null : internal(Json.text(f, "newOwner", ""));
                r.fields.put(owner + "." + Json.text(f, "from", ""), new String[] { newOwner, Json.text(f, "to", "") });
            }
            for (Object o : Json.array(map.getOrDefault("rewrites", List.of()))) {
                var w = Json.object(o);
                r.rewrites.add(internal(Json.text(w, "owner", "")) + "." + Json.text(w, "from", "") + Json.text(w, "desc", ""));
            }
            for (Object o : Json.array(map.getOrDefault("chains", List.of()))) {
                var w = Json.object(o);
                r.rewrites.add(internal(Json.text(w, "owner", "")) + "." + Json.text(w, "from", "") + Json.text(w, "desc", ""));
            }
            for (Object o : Json.array(map.getOrDefault("classRewrites", List.of()))) {
                var w = Json.object(o);
                r.classRewrites.put(internal(Json.text(w, "from", "")), internal(Json.text(w, "to", "")));
            }
            return r;
        }

        Route copy() {
            Route r = new Route();
            r.classes.putAll(classes);
            r.methods.putAll(methods);
            r.fields.putAll(fields);
            r.rewrites.addAll(rewrites);
            r.classRewrites.putAll(classRewrites);
            return r;
        }

        static String internal(String dotted) {
            // Map names are dotted with $ for nested classes: a.b.C$D -> a/b/C$D.
            return dotted.replace('.', '/');
        }

        String cls(String internal) {
            return classes.getOrDefault(internal, internal);
        }

        String desc(String d) {
            return renameClasses(d, false, this::cls);
        }

        /** {owner, name, desc} of a method in the new release, by the map or else unchanged (classes renamed). */
        String[] method(String owner, String name, String desc) {
            String[] e = methods.get(owner + "." + name + desc);
            if (e == null) {
                return new String[] { cls(owner), name, desc(desc) };
            }
            return new String[] { e[0] != null ? e[0] : cls(owner), e[1].isEmpty() ? name : e[1], e[2].isEmpty() ? desc(desc) : e[2] };
        }

        String[] field(String owner, String name) {
            String[] e = fields.get(owner + "." + name);
            if (e == null) {
                return new String[] { cls(owner), name };
            }
            return new String[] { e[0] != null ? e[0] : cls(owner), e[1].isEmpty() ? name : e[1] };
        }
    }
}
