import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * start-check: whether mod jars start on a release, decided without a world or a window.
 *
 * Each side is the loader's own launch (the installed server's; the client's as a launcher writes it) in a new folder,
 * in one cold JVM under tools/nogame/MmtNoGame.java. That agent lets the loader resolve the mods, has Mixin apply every
 * mixin of every config as the game's main begins, and lets the game's own start-up code run (Bootstrap, the mods' start code, and on a server the
 * data packs of a new world), then ends the JVM where the game would open its world or its window. Nothing of an earlier
 * run is read: no kept process, no kept answer. What is kept is what the loader's installer and its first start write
 * for a release (PackLoaders, firstStart), as on any install of it.
 *
 * A run that fails names the jars at fault, read as pack-check reads a failed start (PackChecks.suspects). Those are
 * failed with the loader's, Mixin's or the game's own words and left out, and the rest run again, so every jar ends
 * failed, left out of the server as client-only, or passed, with the checks that passing covers named for each side.
 * A jar Mixin refused is started once more with only the jars it requires: when its mixins apply there, two jars here
 * change the same game code and it is a clash, the pairing's fault and not the jar's own. A jar that was only near a
 * failure nobody was named for is started once more with the jars that start, and passes when that start does.
 */
final class StartCheck {

    private StartCheck() {}

    static final String SERVER_STOP = "the game started its server thread";
    static final String CLIENT_STOP = "the game asked for its window";
    static final String MIXINS_STOP = "the mixins were read";
    /** What the wall's launcher ends with when it could not start its command walled (tools/nogame/MmtWall.java). */
    static final int WALL_DOWN = 113;
    /** The game's own line for the data packs it read (recipes since 1.14, advancements beside them). */
    static final Pattern DATA_READ = Pattern.compile("Loaded \\d+ (?:recipes|advancements)");

    /** What one side's runs decided. */
    static final class Side {

        final String name;
        final Map<String, String> failed = new TreeMap<>();
        final Map<String, String> leftOut = new TreeMap<>();
        /** Jars whose mixins apply with only the jars they require and not next to the others here: the pairing's fault, with what Mixin said. */
        final Map<String, String> clash = new TreeMap<>();
        /** The failed jars that Mixin refused (the others the loader or the game's start refused). */
        final Set<String> byMixin = new LinkedHashSet<>();
        /** The failed jars no one named: only near a failure (atFault). Each is started again with the jars that start. */
        final Set<String> unsure = new LinkedHashSet<>();
        /** Jars a failed start named next to others that no later start could tell from a bystander: no verdict, with why. */
        final Map<String, String> unresolved = new TreeMap<>();
        final List<String> passed = new ArrayList<>();
        final List<Object> runs = new ArrayList<>();
        final Map<String, String> checks = new LinkedHashMap<>();
        /** Why the side has no answer for the jars still in it: a start that failed and named none of them, or a tool fault. */
        String undecided;
        boolean tool;
        /** Set when nothing could be started on the side at all (Setup): the machine's or the install's fault, never a jar's. */
        Map<String, Object> environment;

        Side(String name) {
            this.name = name;
        }
    }

    /** One launch under the agent: its log, the agent's events and how it ended (exit: its exit code, null when it was stopped). */
    record Launch(String log, List<Map<String, Object>> events, Path logFile, double seconds, long wall, boolean timedOut, Integer exit) {
        Launch(String log, List<Map<String, Object>> events, Path logFile, double seconds, long wall, boolean timedOut) {
            this(log, events, logFile, seconds, wall, timedOut, null);
        }

        Map<String, Object> stop() {
            for (var event : events) if ("stop".equals(event.get("event"))) return event;
            return null;
        }

        /** How the launch ended, in words: by its own exit code, or stopped for saying nothing. */
        String ended(PackCheck owner) {
            if (timedOut) return "it said nothing more for " + owner.options.get("timeout", "300") + " s and was stopped";
            return exit == null ? "it was stopped" : "it ended with exit code " + exit;
        }
    }

    /**
     * start-check could start nothing on a side: the loader with no mods did not start (its first start), or the wall
     * did not go up. No jar was in it, so the fault is the machine's or the install's and no jar's: the side has no
     * verdict, and the answer names the cause, where it was read and what was done, apart from any mod's failure.
     */
    static final class Setup extends IOException {

        final String stage, cause;
        final Path log;

        Setup(String stage, String cause, Path log, String message) {
            super(message);
            this.stage = stage;
            this.cause = cause;
            this.log = log;
        }

        Map<String, Object> receipt() {
            return Json.map("stage", stage, "cause", cause, "fix", fix(cause), "log", log == null ? null : log.toString(), "says", getMessage());
        }
    }

    /**
     * Lines that say why a start could not run at all, before any mod was read: the most telling first. A start-check's
     * own refused connections (Mojang's services at 127.0.0.1:9) are no cause: every start makes them.
     */
    static final List<String> SETUP_SIGNS = List.of("can't be written", "AccessDeniedException", "Permission denied", "No space left on device",
        "Could not create the Java Virtual Machine", "OutOfMemoryError", "A fatal error has been detected by the Java Runtime Environment",
        "There is no OpenGL context management API available", "glfwInit failed", "unable to initialize the graphics system", "UnsatisfiedLinkError");

    /**
     * What to do about a cause, where it is known: a sign of the cause line and the fix. A 26.x client loads OpenGL before
     * it asks for a window (NativeLibrariesBootstrap), so a machine with no OpenGL library ends it in seconds (a new GCP
     * Ubuntu 24.04 image, measured); no window or display is needed, only the library.
     */
    static final Map<String, String> SETUP_FIXES = new LinkedHashMap<>(Map.of(
        "There is no OpenGL context management API available", "this machine has no OpenGL library for the client to load; on Linux install Mesa's (libgl1 libegl1 libgl1-mesa-dri, as .github/actions/game/action.yml does)",
        "glfwInit failed", "this machine has no OpenGL library for the client to load; on Linux install Mesa's (libgl1 libegl1 libgl1-mesa-dri, as .github/actions/game/action.yml does)",
        "can't be written", "the start could not write in its own folder"));

    /** The fix for a cause line, or null when none is known. */
    static String fix(String cause) {
        for (var known : SETUP_FIXES.entrySet()) if (cause.contains(known.getKey())) return known.getValue();
        return null;
    }

    /** The one line of a start's log that says why it did not start: a known sign, else the deepest cause of its last exception, else its last line. */
    static String cause(String log) {
        List<String> lines = log.lines().map(String::strip).filter(line -> !line.isEmpty() && !line.contains("127.0.0.1:9")).toList();
        for (String sign : SETUP_SIGNS) for (String line : lines) if (line.contains(sign)) return clipped(line);
        for (int at = lines.size() - 1; at >= 0; at--) if (lines.get(at).startsWith("Caused by: ") && !lines.get(at).contains("ConnectException")) return clipped(lines.get(at));
        for (int at = lines.size() - 1; at >= 0; at--) if (lines.get(at).matches(".*(Exception|Error)\\b.*") && !lines.get(at).startsWith("at ")) return clipped(lines.get(at));
        return lines.isEmpty() ? "it printed nothing" : clipped(lines.get(lines.size() - 1));
    }

    static String clipped(String line) {
        return line.length() > 400 ? line.substring(0, 400) + "..." : line;
    }

    /**
     * --jars: the jars the answer is asked for, when not every jar (a ported mod, beside the libraries it needs). A side
     * ends once each of them is decided: the others are only there for them, and get a verdict only if a run gave one.
     */
    static Set<String> asked(PackCheck owner) {
        Set<String> asked = new LinkedHashSet<>();
        for (String jar : owner.options.get("jars", "").split(",")) if (!jar.isBlank()) asked.add(jar.strip());
        return asked;
    }

    /** A jar --jars names that the pack does not hold would get no verdict and no word about it: said before anything starts. */
    static void askedAreThere(PackCheck owner, PackCheck.Pack pack) {
        Set<String> missing = asked(owner);
        for (PackCheck.Mod mod : pack.mods()) missing.remove(mod.file());
        if (!missing.isEmpty()) throw new IllegalArgumentException(
            "--jars names " + String.join(", ", missing) + ", not in the pack; its jars: " + String.join(", ", pack.mods().stream().map(PackCheck.Mod::file).sorted().toList()));
    }

    static boolean decided(Side side, String jar) {
        return side.failed.containsKey(jar) || side.clash.containsKey(jar) || side.leftOut.containsKey(jar);
    }

    static boolean answered(PackCheck owner, Side side) {
        Set<String> asked = asked(owner);
        // A jar failed only for being named next to others is not decided yet: it is started again once the rest starts.
        return !asked.isEmpty() && asked.stream().allMatch(jar -> side.failed.containsKey(jar) && !side.unsure.contains(jar) || side.leftOut.containsKey(jar));
    }

    static Map<String, Object> run(PackCheck owner, PackCheck.Pack pack, PackLoaders.Context context, Path install, Map<String, Object> result) throws Exception {
        String sides = owner.options.get("side", "both");
        if (!List.of("server", "client", "both").contains(sides)) throw new IllegalArgumentException("--side takes server, client or both; got " + sides);
        askedAreThere(owner, pack);
        // Asked before anything starts: where the wall is required and cannot be built, nothing is started.
        StartWall.Wall wall = StartWall.of(owner.harness, owner.cache);
        Path agent = agent(context);
        List<Side> done = new ArrayList<>();
        ExecutorService beside = Executors.newFixedThreadPool(2);
        try {
            // The two sides are two JVMs with nothing in common, so they run side by side.
            Future<Side> server = sides.equals("client") ? null : beside.submit(() -> server(owner, pack, context, install, agent));
            Future<Side> client = sides.equals("server") ? null : beside.submit(() -> client(owner, pack, context, agent));
            Map<String, Future<Side>> started = new LinkedHashMap<>();
            if (server != null) started.put("server", server);
            if (client != null) started.put("client", client);
            for (var side : started.entrySet()) {
                try {
                    done.add(side.getValue().get());
                } catch (ExecutionException failed) {
                    // Nothing could start on this side: it gets no verdict and says why, and the other side keeps its own.
                    if (failed.getCause() instanceof Setup setup) done.add(unstarted(side.getKey(), setup));
                    else throw failed.getCause() instanceof Exception e ? e : failed;
                }
            }
        } finally {
            beside.shutdownNow();
        }
        answer(owner, pack, done, result);
        result.put("wall", wall.receipt());
        // How the starts were kept off the network: appcontainer, userns, or proxy-only where the machine makes no wall.
        result.put("isolation", wall.mode());
        result.put("details", result.get("details") + "\nNetwork and windows: " + wall.says() + ".");
        return result;
    }

    /** A side on which start-check could start nothing (Setup): no verdict for any jar, with the cause. */
    static Side unstarted(String name, Setup setup) {
        Side side = new Side(name);
        side.undecided = setup.getMessage();
        side.tool = true;
        side.environment = setup.receipt();
        return side;
    }

    /** The answer from what each side found: a verdict per jar and side, the findings, and ok only when nothing failed and nothing was left unchecked. */
    static Map<String, Object> answer(PackCheck owner, PackCheck.Pack pack, List<Side> done, Map<String, Object> result) {
        Map<String, Object> mods = new TreeMap<>();
        Map<String, Object> bySide = new LinkedHashMap<>();
        Map<String, Object> environment = new LinkedHashMap<>();
        boolean ok = complete(owner);
        for (Side side : done) {
            for (PackCheck.Mod mod : pack.mods()) {
                String verdict = verdict(side, mod.file());
                if (verdict != null) Json.object(mods.computeIfAbsent(mod.file(), k -> new LinkedHashMap<String, Object>())).put(side.name, verdict);
            }
            for (var entry : side.failed.entrySet()) owner.findings.add(Json.map("kind", "start-check", "severity", "problem", "summary",
                entry.getKey() + " does not start on the " + side.name + ": " + entry.getValue(),
                "suspects", List.of(Json.map("jar", entry.getKey(), "mod", PackCheck.mod(owner.scan, entry.getKey()), "why", List.of(entry.getValue())))));
            for (var entry : side.clash.entrySet()) owner.findings.add(Json.map("kind", "start-check", "severity", "problem", "summary",
                entry.getKey() + " does not start next to the other jars on the " + side.name + ", and its mixins apply without them: " + entry.getValue(),
                "suspects", List.of(Json.map("jar", entry.getKey(), "mod", PackCheck.mod(owner.scan, entry.getKey()), "why", List.of(entry.getValue())))));
            if (side.undecided != null) owner.findings.add(Json.map("kind", side.environment != null ? "start-check-environment" : "start-check", "severity", "problem", "summary",
                "The " + side.name + " start gave no answer for " + (side.runs.isEmpty() ? "any jar" : "the jars still in it") + ": " + side.undecided));
            ok &= side.failed.isEmpty() && side.clash.isEmpty() && side.undecided == null && side.unresolved.isEmpty();
            if (side.environment != null) environment.put(side.name, side.environment);
            bySide.put(side.name, Json.map("failed", side.failed, "clash", side.clash, "leftOut", side.leftOut, "passed", side.passed, "undecided", side.undecided,
                "unresolved", side.unresolved, "tool", side.tool, "environment", side.environment,
                "checks", side.checks, "runs", side.runs));
        }
        result.put("sides", bySide);
        // Each side on which nothing could start, with why: the machine's or the install's fault, told apart from any jar's.
        if (!environment.isEmpty()) result.put("environment", environment);
        result.put("verdicts", mods);
        result.put("findings", owner.findings);
        result.put("ok", ok);
        String missing = complete(owner) ? "" : "\nNot the whole pack: " + owner.unavailable.size() + " file(s) it lists cannot be downloaded any more and were not started: "
            + String.join("; ", owner.unavailable.stream().map(PackCheck.Unavailable::describe).toList());
        result.put("details", text(done, pack) + missing);
        return result;
    }

    /** Whether the pack that was checked is the whole pack: a file its list names and its host no longer serves was never started. */
    static boolean complete(PackCheck owner) {
        return owner.unavailable.isEmpty();
    }

    /** A jar's verdict on a side, in words that say what was and was not run; null for a jar the side never held. */
    static String verdict(Side side, String jar) {
        if (side.unresolved.containsKey(jar)) return "undecided: a start that failed named it next to other jars, and no start of the rest got far enough to start it again: " + side.unresolved.get(jar);
        if (side.failed.containsKey(jar)) return "failed: " + side.failed.get(jar);
        if (side.clash.containsKey(jar)) return "clash: its mixins apply with only the jars it requires, and not next to the other jars here: " + side.clash.get(jar);
        if (side.leftOut.containsKey(jar)) return "left out: " + side.leftOut.get(jar);
        if (side.passed.contains(jar)) return "passed: " + String.join("; ", ran(side)) + " (no world or window was opened)";
        if (side.undecided != null) return "undecided: " + side.undecided;
        return side.runs.isEmpty() ? null : "undecided: the side ended once every jar asked for (--jars) was decided";
    }

    static List<String> ran(Side side) {
        List<String> ran = new ArrayList<>();
        for (var check : side.checks.entrySet()) if (!check.getValue().startsWith("not checked")) ran.add(check.getKey());
        return ran;
    }

    static String text(List<Side> sides, PackCheck.Pack pack) {
        StringBuilder out = new StringBuilder();
        for (Side side : sides) {
            out.append(side.name).append(": ").append(side.passed.size()).append(" passed, ").append(side.failed.size()).append(" failed");
            if (!side.clash.isEmpty()) out.append(", ").append(side.clash.size()).append(" clash with another jar");
            if (!side.leftOut.isEmpty()) out.append(", ").append(side.leftOut.size()).append(" left out");
            out.append(" of ").append(side.passed.size() + side.failed.size() + side.clash.size() + side.leftOut.size()).append(" jar(s), in ").append(side.runs.size()).append(" run(s)\n");
            for (var entry : side.failed.entrySet()) out.append("  failed  ").append(entry.getKey()).append(": ").append(entry.getValue().lines().findFirst().orElse("")).append('\n');
            for (var entry : side.clash.entrySet()) {
                out.append("  clash  ").append(entry.getKey()).append(": its mixins apply with only the jars it requires; next to the other jars: ");
                out.append(entry.getValue().lines().findFirst().orElse("")).append('\n');
            }
            for (var entry : side.leftOut.entrySet()) out.append("  left out  ").append(entry.getKey()).append(": ").append(entry.getValue()).append('\n');
            for (var entry : side.unresolved.entrySet()) out.append("  no answer  ").append(entry.getKey()).append(": named next to other jars by a start that failed, and not started again: ")
                .append(entry.getValue().lines().findFirst().orElse("")).append('\n');
            if (side.undecided != null) out.append("  no answer: ").append(side.undecided).append('\n');
            for (var check : side.checks.entrySet()) out.append("  ").append(check.getKey()).append(": ").append(check.getValue()).append('\n');
        }
        out.append("Passing means the checks named above found no fault. No world or window was opened, so nothing in a world is covered.");
        return out.toString();
    }

    // ------------------------------------------------------------------ the server
    static Side server(PackCheck owner, PackCheck.Pack pack, PackLoaders.Context context, Path install, Path agent) throws Exception {
        Side side = new Side("server");
        Path first = firstStart(owner, context, pack, install, agent, "server");
        Set<String> clientOnly = new LinkedHashSet<>();
        List<PackCheck.Mod> ours = PackCheck.forSide(pack.mods(), "server");
        Holding holding = () -> {
            PackCheck.ServerMods chosen = PackCheck.serverMods(ours, owner.scan, clientOnly, side.failed.keySet());
            side.leftOut.clear();
            side.leftOut.putAll(chosen.leftOut());
            return ours.stream().filter(m -> chosen.kept().contains(m.file())).toList();
        };
        // A start that failed and named no jar: the loader's own client-only words name a mod a server cannot run, left out as pack-check leaves it.
        Unnamed unnamed = (run, mods) -> {
            Set<String> named = new LinkedHashSet<>();
            for (String id : PackChecks.clientOnly(ofThisSide(run), owner.loader, owner.scan, owner.game()::clientOnly)) {
                for (PackMods.Provider p : owner.scan.providers.getOrDefault(id, List.of())) if (!p.bundled() && mods.stream().anyMatch(m -> m.file().equals(p.jar()))) named.add(p.jar());
            }
            if (clientOnly.addAll(named)) return true;
            side.undecided = "the start failed on client-only code and named none of the jars; its log: " + run.logFile();
            return false;
        };
        Launch last = rounds(owner, pack, side, first, install, (instance, asked) -> serverCommand(owner, context, pack, install, agent, instance, asked), holding, unnamed);
        boolean reached = started(owner, side, last);
        if (reached) pass(owner, ours, side);
        boolean data = reached && DATA_READ.matcher(last.log()).find();
        side.checks.put("dependencies", dependencies(owner, last));
        side.checks.put("mixins", mixins(last));
        side.checks.put("start code", reached ? "the game's Bootstrap and the mods' own start code ran, as the dedicated server's main runs them"
            : "not checked: no run reached the game's server thread");
        side.checks.put("data", data ? "the game read the data packs of a new world (recipes, tags, registries) before it would open one"
            : reached ? "not checked: this release reads its data packs only once a world is open (its log names none before the server thread)"
            : "not checked: no run reached the game's server thread");
        return side;
    }

    /**
     * A side's start reached its end: every jar it held that no start failed passed the checks that ran, but for a jar
     * the loader loads no mod from. A jar written for another loader, or with no loader metadata at all, was in the
     * folder and is no part of what started, so it is left out with that said, never passed.
     */
    static void pass(PackCheck owner, List<PackCheck.Mod> mods, Side side) {
        for (PackCheck.Mod mod : mods) {
            if (decided(side, mod.file())) continue;
            List<String> written = owner.scan.foreign.get(mod.file());
            String loader = owner.loader == null ? "this loader" : owner.loader.id();
            if (written != null) side.leftOut.put(mod.file(), "not loaded: it is written for another loader (it has " + String.join(", ", written) + "), and " + loader + " loads no mod from it");
            else if (owner.scan.notMods.contains(mod.file())) side.leftOut.put(mod.file(), "not loaded: it has no loader metadata, so " + loader + " loads no mod from it");
            else side.passed.add(mod.file());
        }
    }

    /**
     * What a run says: null when it ends the side (it reached the stop with nothing refused, or failed naming no jar),
     * else the jars it fails with why; empty when it failed and names none directly (the caller asks for client-only code).
     */
    static Map<String, String> judge(PackCheck owner, Side side, Launch run, Path instance, List<PackCheck.Mod> mods, int round) {
        Set<String> present = new LinkedHashSet<>();
        for (PackCheck.Mod mod : mods) present.add(mod.file());
        Map<String, Object> stop = run.stop();
        Map<String, String> refused = refusedByMixin(owner, run, present);
        boolean reached = stop != null && reached(side, stop);
        side.runs.add(Json.map("round", round, "jars", mods.size(), "seconds", run.seconds(), "log", run.logFile().toString(),
            "ended", stop == null ? "by itself" : stop.get("reason"), "at", stop == null ? null : stop.get("seconds"), "failed", new ArrayList<>(refused.keySet())));
        if (reached && refusedInLog(owner, run)) Json.object(side.runs.get(side.runs.size() - 1)).put("loaderRefused", true);
        side.byMixin.addAll(refused.keySet());
        if (!refused.isEmpty()) return refused;
        if (run.timedOut()) {
            side.undecided = "the start said nothing more for " + owner.options.get("timeout", "300") + " s and was stopped; its log: " + run.logFile();
            side.tool = true;
            return null;
        }
        if (started(owner, side, run)) return null;
        if (stop != null && !reached) {
            side.undecided = "the check ended early (" + stop.get("reason") + ") and named none of the jars; its log: " + run.logFile();
            side.tool = true;
            return null;
        }
        Map<String, String> blamed = new LinkedHashMap<>();
        String log = ofThisSide(run);
        // A mod that reaches client-only code stops a server and is left out of it, not failed: asked first, as pack-check's own start asks.
        if (side.name.equals("server") && !PackChecks.clientOnly(log, owner.loader, owner.scan, owner.game()::clientOnly).isEmpty()) return blamed;
        List<String> reports = PackChecks.crashReports(instance, run.wall());
        String failure = PackChecks.failure(log + "\n" + String.join("\n", reports), owner.loader.failed());
        blamed.putAll(atFault(PackChecks.suspects(log, reports, owner.scan, owner.loader, owner.game()::clientOnly), present, side.unsure));
        // A jar the loader refuses for a mod an earlier run failed says why that one failed too: its own port may be sound.
        for (var entry : blamed.entrySet()) {
            for (var d : owner.scan.dependencies) {
                if (!d.kind().equals("required") || !PackCheck.top(d.owner()).equals(entry.getKey())) continue;
                List<String> gives = owner.scan.providers.getOrDefault(d.id(), List.of()).stream().map(p -> PackCheck.top(p.jar())).toList();
                String gone = gives.stream().filter(side.failed::containsKey).findFirst().orElse(null);
                if (gone == null || gives.stream().anyMatch(present::contains)) continue;
                entry.setValue(entry.getValue() + "; it needs " + gone + ", which failed: " + side.failed.get(gone));
                break;
            }
        }
        if (!blamed.isEmpty()) return blamed;
        side.undecided = "the start failed and named none of the jars: " + (failure == null ? "the loader's resolver refused jars; its log: " + run.logFile() : failure);
        return null;
    }

    /** The evidence that puts a jar only near a failure: its code, a mixin handler or a mixin config of it in a stack that may only pass through it. */
    static final List<String> NEAR = List.of("its code (", "a mixin handler of this mod", "its mixin config ", "the crash report suspects it");

    /**
     * The jars a failed start's suspects put at fault, with why. A jar the loader or the game names in its own words is
     * at fault, and with one named, a jar only near the failure is a bystander: a data pack the release refuses failed
     * with another mod's mixin handler in its stack, and that mod loads. With nobody named, the jars near the failure are
     * failed. Jars failed only for being near, and jars one start names together, are noted in unsure: each is started
     * again once the rest starts. Several named at once may be one fault and the mods it surfaced in: the loader names the
     * mod whose class was the first to load when another mod's mixin could not be prepared.
     */
    static Map<String, String> atFault(List<Map<String, Object>> suspects, Set<String> present, Set<String> unsure) {
        Map<String, String> named = new LinkedHashMap<>(), near = new LinkedHashMap<>();
        for (var suspect : suspects) {
            String jar = PackCheck.top(Json.text(suspect, "jar", ""));
            if (!present.contains(jar)) continue;
            List<String> why = Json.array(suspect.get("why")).stream().map(String::valueOf).toList();
            boolean onlyNear = why.stream().allMatch(w -> NEAR.stream().anyMatch(w::startsWith));
            (onlyNear ? near : named).putIfAbsent(jar, String.join("; ", why));
        }
        Map<String, String> fault = named.isEmpty() ? near : named;
        if (named.isEmpty() || named.size() > 1) unsure.addAll(fault.keySet());
        return fault;
    }

    /** What a side does with a start that failed and named no jar (run, the jars it held): true to go on to another round. */
    interface Unnamed {
        boolean goOn(Launch run, List<PackCheck.Mod> mods) throws Exception;
    }

    /**
     * A side's rounds: the jars it holds are started, the ones a failed start puts at fault are taken out, and the rest
     * start again, until a start reaches the side's end or names nobody. Then the jars that were only near a failure
     * are started again (again) and the ones Mixin refused are started alone (alone). Returns the last start.
     */
    static Launch rounds(PackCheck owner, PackCheck.Pack pack, Side side, Path first, Path install, Starter starter, Holding holding, Unnamed unnamed) throws Exception {
        Launch last = null;
        boolean emptied = false, surveyed = false;
        // Every round that does not end the side takes at least one jar out, so the rounds end.
        for (int round = 1;; round++) {
            List<PackCheck.Mod> mods = holding.mods();
            // With every jar taken out, the loader alone still starts once when a jar waits to be started again beside what starts.
            boolean nothingLeft = mods.isEmpty() && round > 1 && (emptied || side.unsure.stream().noneMatch(side.failed::containsKey));
            if (nothingLeft || answered(owner, side)) break;
            emptied |= mods.isEmpty();
            String name = side.name + "-" + round;
            Path instance = instance(owner, pack, mods, name, side.name, first, install);
            last = launch(owner, starter.command(instance, side.name), instance, name);
            Map<String, String> blamed = judge(owner, side, last, instance, mods, round);
            tidy(instance);
            if (blamed == null) break;
            Json.object(side.runs.get(side.runs.size() - 1)).put("failed", new ArrayList<>(blamed.keySet()));
            if (blamed.isEmpty() && !unnamed.goOn(last, mods)) break;
            side.failed.putAll(blamed);
            // The game stops at the first mixin Mixin refuses: once that is what stops it, one start that goes on past each
            // names the rest together, where a round each would take a start per jar.
            if (!surveyed && !side.byMixin.isEmpty() && holding.mods().size() >= SURVEY_FROM) {
                surveyed = true;
                survey(owner, pack, side, first, install, starter, holding);
            }
        }
        last = again(owner, pack, side, first, install, starter, holding, last);
        alone(owner, pack, side, first, install, starter);
        return last;
    }

    /** With fewer jars than this a round each costs no more than a survey. */
    static final int SURVEY_FROM = 8;

    /**
     * One start in which Mixin goes on past what it refuses, asked only about the mixins: the jars it names are failed.
     * A class one refused mixin left half made can trip another jar's, so jars refused on a class they share are unsure,
     * and started again like any jar only near a failure.
     */
    static void survey(PackCheck owner, PackCheck.Pack pack, Side side, Path first, Path install, Starter starter, Holding holding) throws Exception {
        List<PackCheck.Mod> mods = holding.mods();
        String name = side.name + "-survey";
        Path instance = instance(owner, pack, mods, name, side.name, first, install);
        Launch launch = launch(owner, starter.command(instance, side.name + ",mixins,survey"), instance, name);
        tidy(instance);
        Set<String> present = new LinkedHashSet<>();
        for (PackCheck.Mod mod : mods) present.add(mod.file());
        Map<String, String> refused = refusedByMixin(owner, launch, present);
        side.runs.add(Json.map("survey", mods.size(), "seconds", launch.seconds(), "log", launch.logFile().toString(), "failed", new ArrayList<>(refused.keySet())));
        Map<String, Set<String>> classes = new TreeMap<>();
        for (String jar : refused.keySet()) {
            for (var event : launch.events()) {
                Object target = event.get("target");
                if (target != null && refusedByMixin(owner, new Launch("", List.of(event), launch.logFile(), 0, 0, false), Set.of(jar)).containsKey(jar))
                    classes.computeIfAbsent(jar, k -> new LinkedHashSet<>()).add(String.valueOf(target).replace('/', '.'));
            }
        }
        for (var one : classes.entrySet()) {
            if (classes.entrySet().stream().anyMatch(other -> !other.getKey().equals(one.getKey()) && other.getValue().stream().anyMatch(one.getValue()::contains)))
                side.unsure.add(one.getKey());
        }
        side.byMixin.addAll(refused.keySet());
        side.failed.putAll(refused);
    }

    /** Starts that do not depend on each other run side by side, on half the machine's cores (each is a JVM of its own). */
    static final ExecutorService STARTS = Executors.newFixedThreadPool(Math.max(2, Runtime.getRuntime().availableProcessors() / 2), task -> {
        Thread thread = new Thread(task, "start-check");
        thread.setDaemon(true);
        return thread;
    });

    /** Each of these jar lists started, side by side; the launches in the order given. */
    static List<Launch> together(PackCheck owner, PackCheck.Pack pack, Side side, Path first, Path install, Starter starter,
        List<List<PackCheck.Mod>> packs, String name, String asked) throws Exception {
        List<Future<Launch>> started = new ArrayList<>();
        for (int i = 0; i < packs.size(); i++) {
            List<PackCheck.Mod> mods = packs.get(i);
            String run = side.name + "-" + name + "-" + (i + 1);
            started.add(STARTS.submit(() -> {
                Path instance = instance(owner, pack, mods, run, side.name, first, install);
                Launch launch = launch(owner, starter.command(instance, asked), instance, run);
                tidy(instance);
                return launch;
            }));
        }
        List<Launch> done = new ArrayList<>();
        for (Future<Launch> one : started) {
            try {
                done.add(one.get());
            } catch (ExecutionException failed) {
                throw failed.getCause() instanceof Exception e ? e : failed;
            }
        }
        return done;
    }

    /** The jars a side holds now: every jar of the pack it runs, less the ones failed so far. */
    interface Holding {
        List<PackCheck.Mod> mods() throws Exception;
    }

    /**
     * Each unsure jar, started again with the jars that start: when that start reaches the side's end, the jar was a
     * bystander of a failure another jar caused, and it passes. Returns the last start that reached the end (else last).
     */
    static Launch again(PackCheck owner, PackCheck.Pack pack, Side side, Path first, Path install, Starter starter, Holding holding, Launch last) throws Exception {
        if (!started(owner, side, last)) {
            unresolved(side);
            return last;
        }
        Map<String, String> waiting = new LinkedHashMap<>();
        List<List<PackCheck.Mod>> packs = new ArrayList<>();
        for (String jar : new ArrayList<>(side.unsure)) {
            String why = side.failed.remove(jar);
            if (why == null) continue;
            packs.add(holding.mods());
            side.failed.put(jar, why);
            waiting.put(jar, why);
        }
        if (waiting.isEmpty()) return last;
        List<Launch> launches = together(owner, pack, side, first, install, starter, packs, "again", side.name);
        Map<String, Launch> passed = new LinkedHashMap<>();
        int at = 0;
        for (String jar : waiting.keySet()) {
            boolean starts = startedAgain(owner, side, jar, launches.get(at), packs.get(at));
            if (starts) passed.put(jar, launches.get(at));
            at++;
        }
        passed.keySet().forEach(side.failed::remove);
        if (passed.size() < 2) return passed.isEmpty() ? last : passed.values().iterator().next();
        // Each started beside the rest, not beside each other: one start of them all, else they are added one by one.
        List<PackCheck.Mod> mods = holding.mods();
        Launch all = together(owner, pack, side, first, install, starter, List.of(mods), "together", side.name).get(0);
        if (startedAgain(owner, side, String.join(", ", passed.keySet()), all, mods)) return all;
        for (String jar : passed.keySet()) side.failed.put(jar, waiting.get(jar));
        for (String jar : passed.keySet()) {
            side.failed.remove(jar);
            mods = holding.mods();
            Launch one = together(owner, pack, side, first, install, starter, List.of(mods), "onto-" + side.runs.size(), side.name).get(0);
            if (startedAgain(owner, side, jar, one, mods)) last = one;
            else side.failed.put(jar, waiting.get(jar));
        }
        return last;
    }

    /** Whether a jar's start beside others ran to the side's end with Mixin refusing nothing, kept in the receipt. */
    static boolean startedAgain(PackCheck owner, Side side, String jar, Launch launch, List<PackCheck.Mod> mods) {
        Set<String> present = new LinkedHashSet<>();
        for (PackCheck.Mod mod : mods) present.add(mod.file());
        boolean starts = started(owner, side, launch) && refusedByMixin(owner, launch, present).isEmpty();
        side.runs.add(Json.map("again", jar, "jars", mods.size(), "seconds", launch.seconds(), "log", launch.logFile().toString(),
            "ended", launch.stop() == null ? "by itself" : launch.stop().get("reason"), "starts", starts));
        return starts;
    }

    /**
     * With no start of the rest to start them beside, the jars failed only for being near a failure or named next to
     * others stay without a verdict: failing them would keep a sound jar from ever being started.
     */
    static void unresolved(Side side) {
        for (String jar : side.unsure) {
            String why = side.failed.remove(jar);
            if (why != null) side.unresolved.put(jar, why);
        }
    }

    /** Whether a run ended where its side's check ends: the server thread, or the window (the window library, where its one call could not be replaced). */
    static boolean reached(Side side, Map<String, Object> stop) {
        String reason = String.valueOf(stop.get("reason"));
        return side.name.equals("server") ? reason.equals(SERVER_STOP) : reason.equals(CLIENT_STOP) || reason.equals("the game loaded its window library");
    }

    /**
     * Whether the loader's resolver refused jars of a run in its log (pack-loaders.json, refusedInLog). NeoForge's client
     * logs what its resolver refuses and goes on to its window, where it shows that on an error screen and loads no mod:
     * a run that got to the window with such a line is a failed start.
     */
    static boolean refusedInLog(PackCheck owner, Launch run) {
        List<Object> said = Json.array(((PackLoaders.Style) owner.loader).spec.getOrDefault("refusedInLog", List.of()));
        return said.stream().anyMatch(sentence -> run.log().contains(String.valueOf(sentence)));
    }

    /** Whether a run started: it ended where its side's check ends, and the loader's resolver refused none of its jars on the way. */
    static boolean started(PackCheck owner, Side side, Launch run) {
        return run != null && run.stop() != null && reached(side, run.stop()) && !refusedInLog(owner, run);
    }

    /**
     * A run's log without what Mixin logged of the other side's code (the agent's otherSide targets): the check loaded
     * those classes, no start of this side does, so the lines are no part of what the game says. A log record goes with
     * the lines under it (its exception and stack) when any of them names such a class.
     */
    static String ofThisSide(Launch run) {
        Set<String> names = new LinkedHashSet<>();
        for (var event : run.events()) if ("target".equals(event.get("event")) && event.get("otherSide") != null) {
            names.add(Json.text(event, "target", ""));
            names.add(Json.text(event, "target", "").replace('.', '/'));
        }
        if (names.isEmpty()) return run.log();
        List<String> kept = new ArrayList<>(), record = new ArrayList<>();
        boolean named = false;
        List<String> lines = new ArrayList<>(run.log().lines().toList());
        lines.add("[");
        for (String line : lines) {
            if (line.startsWith("[")) {
                if (!named) kept.addAll(record);
                record.clear();
                named = false;
            }
            record.add(line);
            named |= names.stream().anyMatch(line::contains);
        }
        return String.join("\n", kept);
    }

    static final Pattern CONFIG_NAMED = Pattern.compile("([\\w.\\-]+\\.json)");
    static final Pattern MOD_NAMED = Pattern.compile("from mod ([a-z0-9_.\\-]+)");

    /**
     * The jars Mixin refused in a run. An error Mixin reports names the config of the mixin at fault. A game class that
     * does not load with its mixins is the fault of the mixin its error names (its config, else "from mod ID"): several
     * mods mix into one class, so the class's own configs say nothing. One whose error names none is left to the caller.
     * A class of a jar that is the other side's code (the agent's otherSide: a client screen, on a server) is loaded by
     * no start of this side: what Mixin says of it refuses nobody here.
     */
    static Map<String, String> refusedByMixin(PackCheck owner, Launch run, Set<String> present) {
        Map<String, String> refused = new LinkedHashMap<>();
        Set<String> otherSide = new LinkedHashSet<>();
        for (var event : run.events()) if ("target".equals(event.get("event")) && event.get("otherSide") != null) otherSide.add(Json.text(event, "target", ""));
        for (var event : run.events()) {
            boolean error = "error".equals(event.get("event")) && "ERROR".equals(event.get("action"));
            boolean unloadable = "target".equals(event.get("event")) && Boolean.FALSE.equals(event.get("loaded")) && !Boolean.FALSE.equals(event.get("stops"))
                && !"java.lang.ClassNotFoundException".equals(event.get("exception"));
            if (!error && !unloadable || otherSide.contains(Json.text(event, "target", "").replace('/', '.'))) continue;
            String message = Json.text(event, "message", "");
            Set<String> jars = new LinkedHashSet<>();
            if (error) jars.add(PackCheck.top(owner.scan.mixins.getOrDefault(Json.text(event, "config", ""), "")));
            else {
                Matcher config = CONFIG_NAMED.matcher(message);
                while (config.find()) jars.add(PackCheck.top(owner.scan.mixins.getOrDefault(config.group(1), "")));
                Matcher mod = MOD_NAMED.matcher(message);
                while (jars.stream().noneMatch(present::contains) && mod.find()) {
                    for (PackMods.Provider p : owner.scan.providers.getOrDefault(mod.group(1), List.of())) jars.add(PackCheck.top(p.jar()));
                }
            }
            String said = message.replace("\n  caused by ", "; caused by ");
            String why = error
                ? "Mixin refuses its mixin " + event.get("config") + ":" + Json.text(event, "mixin", "?") + (event.get("target") == null ? "" : " on " + event.get("target")) + ": " + said
                : "the game's class " + event.get("target") + " does not load with its mixin: " + said;
            for (String jar : jars) if (present.contains(jar)) refused.putIfAbsent(jar, why.length() > 900 ? why.substring(0, 900) : why);
        }
        return refused;
    }

    /** The loader has resolved the jars once Mixin reads its configs (the agent's first event): it starts nothing it refuses. */
    static String dependencies(PackCheck owner, Launch last) {
        boolean resolved = last != null && !last.events().isEmpty() && !refusedInLog(owner, last);
        return resolved ? "the loader's own resolver accepted the jars of the last run: their dependencies, game version and Java"
            : "not checked: no run got past the loader";
    }

    static String mixins(Launch last) {
        if (last == null) return "not checked: nothing was started";
        int targets = 0, applied = 0, mixins = 0;
        boolean read = false;
        for (var event : last.events()) {
            if ("done".equals(event.get("event"))) read = true;
            if ("target".equals(event.get("event"))) targets++;
            if ("mixin".equals(event.get("event"))) {
                mixins++;
                if (Boolean.TRUE.equals(event.get("applied"))) applied++;
            }
        }
        if (!read) return "not checked: the start ended before the game's entry class loaded, where Mixin has read its configs";
        if (last.stop() != null && String.valueOf(last.stop().get("reason")).startsWith("Mixin refused")) return "not checked for the jars left: the last run ended on a mixin Mixin refused";
        return "Mixin applied the mixins of every config to all " + targets + " game classes they target on this side (" + applied + " of " + mixins + " mixins took part)";
    }

    // ------------------------------------------------------------------ the client
    static Side client(PackCheck owner, PackCheck.Pack pack, PackLoaders.Context context, Path agent) throws Exception {
        Side side = new Side("client");
        Path install = PackClient.install(context, owner.loader, pack.minecraft(), pack.loaderVersion());
        if (install == null) {
            side.undecided = "start-check cannot start " + owner.loader.id() + "'s client: knowledge/pack-loaders.json gives it no client installer";
            side.tool = true;
            return side;
        }
        PackClient.libraries(install, pack.minecraft());
        Path first = firstStart(owner, context, pack, install, agent, "client");
        List<PackCheck.Mod> ours = PackCheck.forSide(pack.mods(), "client");
        for (PackCheck.Mod mod : ours) if ("server".equals(mod.side())) side.leftOut.put(mod.file(), "server-only (" + mod.source() + ")");
        Holding holding = () -> ours.stream().filter(m -> !"server".equals(m.side()) && !side.failed.containsKey(m.file())).toList();
        Launch last = rounds(owner, pack, side, first, install, (instance, asked) -> clientCommand(owner, context, pack, install, agent, instance, asked), holding, (run, mods) -> false);
        boolean reached = started(owner, side, last);
        if (reached) pass(owner, ours, side);
        side.checks.put("dependencies", dependencies(owner, last));
        side.checks.put("mixins", mixins(last));
        boolean window = reached && String.valueOf(last.stop().get("reason")).equals(CLIENT_STOP);
        side.checks.put("start code", !reached ? "not checked: no run reached the point where the game asks for its window"
            : !window ? "not checked: the check ended as the game loaded its window library, before its start code"
            : startsModsBeforeWindow(owner) ? "the game's client Bootstrap and the mods' own client start code ran, up to where the game asks for its window"
            : "the game's client Bootstrap ran, up to where the game asks for its window; not checked: the mods' own start code, which this loader runs once the window is there");
        side.checks.put("resources", "not checked: the game reads models, textures and language files once it has a window");
        return side;
    }

    /** Whether the loader runs the mods' client start code before the game makes its window (pack-loaders.json, startsModsBeforeWindow). */
    static boolean startsModsBeforeWindow(PackCheck owner) {
        return Boolean.TRUE.equals(((PackLoaders.Style) owner.loader).spec.get("startsModsBeforeWindow"));
    }

    /**
     * A loader that opens a window of its own before the game's (NeoForge's loading window, made before it has read a
     * mod) is told not to, in its own settings file in the run's folder (pack-loaders.json, ownWindow): the check then
     * ends where the game asks for its window, with the mods read and their mixins applied.
     */
    static void noOwnWindow(PackCheck owner, Path instance) throws IOException {
        var setting = Json.object(((PackLoaders.Style) owner.loader).spec.getOrDefault("ownWindow", Map.of()));
        if (setting.isEmpty()) return;
        Path file = instance.resolve(Json.text(setting, "file", ""));
        List<String> lines = new ArrayList<>();
        // The pack's own copy of the file keeps its other settings.
        if (Files.isRegularFile(file)) for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) if (!line.strip().startsWith(Json.text(setting, "key", ""))) lines.add(line);
        lines.add(Json.text(setting, "off", ""));
        Files.createDirectories(file.getParent());
        Files.write(file, lines, StandardCharsets.UTF_8);
    }

    /** One start of the loader's server, in a folder made for it. asked: what the agent is asked for ("server", or "server,mixins"). */
    static List<String> serverCommand(PackCheck owner, PackLoaders.Context context, PackCheck.Pack pack, Path install, Path agent, Path instance, String asked) throws Exception {
        writeServerFiles(instance);
        List<String> command = new ArrayList<>(jvm(owner, context, agent, asked, instance));
        command.addAll(owner.loader.launch(install, instance, pack.minecraft(), pack.loaderVersion()));
        command.add("nogui");
        return command;
    }

    /** How a side starts a folder: (the folder, what the agent is asked for) -> the command. */
    interface Starter {
        List<String> command(Path instance, String asked) throws Exception;
    }

    /** The jar and every jar it requires, and those in turn, of the pack's own files; null when one of them failed (its start alone would fail for that). */
    static List<PackCheck.Mod> withRequired(PackCheck owner, PackCheck.Pack pack, Side side, String jar) {
        Set<String> wanted = new LinkedHashSet<>(List.of(jar));
        List<String> todo = new ArrayList<>(List.of(jar));
        while (!todo.isEmpty()) {
            String next = todo.remove(todo.size() - 1);
            List<PackMods.Dependency> required = new ArrayList<>(owner.scan.dependencies);
            // What a mod requires on the client only is part of its start there, and of no server's.
            if (side.name.equals("client")) required.addAll(owner.scan.clientDependencies);
            for (var d : required) {
                if (!d.kind().equals("required") || !PackCheck.top(d.owner()).equals(next)) continue;
                for (PackMods.Provider p : owner.scan.providers.getOrDefault(d.id(), List.of())) if (wanted.add(PackCheck.top(p.jar()))) todo.add(PackCheck.top(p.jar()));
            }
        }
        wanted.remove(jar);
        if (wanted.stream().anyMatch(side.failed::containsKey)) return null;
        wanted.add(jar);
        return pack.mods().stream().filter(m -> wanted.contains(m.file())).toList();
    }

    /**
     * Each jar Mixin refused, started once more with only the jars it requires and asked only whether its mixins apply.
     * When they do, the jar is not at fault alone: another jar here changes the same game code (two mods redirect one
     * call), which fails on any release, ported or not. It moves from failed to clash, with what Mixin said.
     */
    static void alone(PackCheck owner, PackCheck.Pack pack, Side side, Path first, Path install, Starter starter) throws Exception {
        List<String> jars = new ArrayList<>();
        List<List<PackCheck.Mod>> packs = new ArrayList<>();
        for (String jar : side.byMixin) {
            List<PackCheck.Mod> mods = side.failed.containsKey(jar) ? withRequired(owner, pack, side, jar) : null;
            if (mods == null || mods.size() == pack.mods().size()) continue;
            jars.add(jar);
            packs.add(mods);
        }
        List<Launch> launches = together(owner, pack, side, first, install, starter, packs, "alone", side.name + ",mixins");
        for (int i = 0; i < jars.size(); i++) {
            String jar = jars.get(i);
            Launch launch = launches.get(i);
            Set<String> present = new LinkedHashSet<>();
            for (PackCheck.Mod mod : packs.get(i)) present.add(mod.file());
            boolean applied = mixinsApplied(owner, launch, jar, present);
            side.runs.add(Json.map("alone", jar, "jars", packs.get(i).size(), "seconds", launch.seconds(), "log", launch.logFile().toString(),
                "ended", launch.stop() == null ? "by itself" : launch.stop().get("reason"), "mixinsApply", applied));
            if (applied) side.clash.put(jar, side.failed.remove(jar));
        }
    }

    /**
     * Whether a start alone shows a jar's mixins applying: it ended once the mixins were read, Mixin refused none, the
     * loader's resolver refused no jar (NeoForge's client reads the mixins of what is left and goes on), and Mixin read
     * a config of this jar: a start the jar was no part of says nothing about its mixins.
     */
    static boolean mixinsApplied(PackCheck owner, Launch launch, String jar, Set<String> present) {
        boolean read = launch.stop() != null && MIXINS_STOP.equals(launch.stop().get("reason"));
        boolean its = launch.events().stream().anyMatch(event -> "config".equals(event.get("event")) && jar.equals(PackCheck.top(owner.scan.mixins.getOrDefault(Json.text(event, "name", ""), ""))));
        return read && its && !refusedInLog(owner, launch) && refusedByMixin(owner, launch, present).isEmpty();
    }

    static List<String> clientCommand(PackCheck owner, PackLoaders.Context context, PackCheck.Pack pack, Path install, Path agent, Path instance, String asked) throws Exception {
        // The native code old releases ask for by folder; nothing draws, but a mod's start code may load LWJGL's classes.
        PackClient.natives(install, pack.minecraft(), Files.createDirectories(instance.resolve("natives")));
        noOwnWindow(owner, instance);
        List<String> options = new ArrayList<>(jvm(owner, context, agent, asked, instance));
        options.remove(0);
        // The assets folder is only named: the game reads it once it has a window. Its option parser refuses a folder that
        // is not there (joptsimple: Directory does not exist), as on a machine no client pack-check has downloaded them on.
        Path assets = Files.createDirectories(context.cache().resolve("assets"));
        return PackClient.command(install, assets, pack.minecraft(), context.java().java(), instance, options);
    }

    // ------------------------------------------------------------------ one launch
    /**
     * java and the options every start-check launch has: little memory, the quick compiler only (a start is all it runs),
     * the agent (asked for a side) and its file, and no network. The game asks Mojang's services who the player is as it
     * starts (by each service's own address before 26.1, through one discovery address since), and a mod's start code may
     * look for an update: a check has no player and asks nothing outside this machine, so those addresses and every
     * proxy Java connects through point at a port of this machine nothing listens on, which refuses at once.
     */
    static List<String> jvm(PackCheck owner, PackLoaders.Context context, Path agent, String asked, Path instance) {
        List<String> command = new ArrayList<>(List.of(context.java().java().toString(), "-Xmx" + owner.options.get("memory", "2G"), "-XX:TieredStopAtLevel=1",
            "-javaagent:" + agent + "=" + asked, "-Dmmt.mixincheck.out=" + instance.resolve("mmt-start-check.jsonl"), "-Djava.awt.headless=true"));
        for (String host : List.of("auth", "account", "session", "services", "profiles", "discovery")) command.add("-Dminecraft.api." + host + ".host=http://127.0.0.1:9");
        for (String proxy : List.of("http.proxy", "https.proxy", "socksProxy")) {
            command.add("-D" + proxy + "Host=127.0.0.1");
            command.add("-D" + proxy + "Port=9");
        }
        return command;
    }

    static void writeServerFiles(Path instance) throws IOException {
        // Accepted by mmt only so the game's main goes on to read its data: the server it would then start is never run.
        Files.writeString(instance.resolve("eula.txt"), "# Accepted by mmt start-check: the game's main runs up to where it would start its server thread, and no further.\neula=true\n");
        Files.writeString(instance.resolve("server.properties"), "server-ip=127.0.0.1\nserver-port=0\nonline-mode=false\nlevel-name=world\nmotd=mmt start-check\n");
    }

    /** A new folder for one launch, in the run's receipt: the jars linked into mods/, the pack's own settings, and the loader's first-start files. */
    static Path instance(PackCheck owner, PackCheck.Pack pack, List<PackCheck.Mod> mods, String name, String side, Path first, Path install) throws IOException {
        Path instance = owner.report.directory.resolve(name);
        PackCheck.deleteTree(instance);
        Files.createDirectories(instance.resolve("mods"));
        for (String folder : List.of("config", "defaultconfigs", "kubejs", "scripts")) {
            for (Path layer : pack.layers(side)) if (Files.isDirectory(layer.resolve(folder))) PackCheck.copyTree(layer.resolve(folder), instance.resolve(folder));
        }
        for (PackCheck.Mod mod : mods) PackCheck.link(mod.jar(), instance.resolve("mods").resolve(mod.file()));
        if (first != null) linkTree(first, instance);
        return instance;
    }

    /**
     * What a run's folder keeps for its receipt is what the start itself wrote (its logs, crash reports and the agent's
     * events): the jars, the loader's files and the native code a client unpacks are links and copies of what is elsewhere.
     */
    static void tidy(Path instance) {
        for (String folder : List.of("mods", "libraries", "versions", ".fabric", "natives", "world", "tmp")) {
            try {
                PackCheck.deleteTree(instance.resolve(folder));
            } catch (IOException held) {
                // Windows can hold a library a moment after its JVM ended; a leftover copy harms nothing.
            }
        }
    }

    static void linkTree(Path from, Path to) throws IOException {
        try (var walk = Files.walk(from)) {
            for (Path file : walk.filter(Files::isRegularFile).toList()) {
                Path target = to.resolve(from.relativize(file).toString());
                if (file.getFileName().toString().equals("mmt-installed")) continue;
                Files.createDirectories(target.getParent());
                PackCheck.link(file, target);
            }
        }
    }

    static Launch launch(PackCheck owner, List<String> command, Path instance, String name) throws Exception {
        Path log = owner.report.log(name);
        Path events = instance.resolve("mmt-start-check.jsonl");
        long clock = System.currentTimeMillis(), began = System.nanoTime();
        StartWall.Wall wall = StartWall.of(owner.harness, owner.cache);
        ProcessBuilder start = PackChecks.windowless(new ProcessBuilder(StartWall.behind(wall, owner.harness, owner.cache, command, instance)));
        StartWall.surroundings(wall, start, instance);
        Process process = start.directory(instance.toFile()).redirectErrorStream(true).redirectOutput(log.toFile()).start();
        process.getOutputStream().close();
        long quiet = TimeUnit.SECONDS.toNanos(Integer.parseInt(owner.options.get("timeout", "300")));
        long size = 0, grew = System.nanoTime(), failedAt = 0;
        boolean timedOut = false;
        List<String> failed = owner.loader.failed();
        while (!process.waitFor(100, TimeUnit.MILLISECONDS)) {
            long now = Files.size(log);
            if (now > size) {
                size = now;
                grew = System.nanoTime();
                // A start that failed can leave threads that keep its JVM alive; once it has said so it gets a moment to end.
                if (failedAt == 0) {
                    String text = Files.readString(log, StandardCharsets.ISO_8859_1);
                    if (failed.stream().anyMatch(text::contains)) {
                        failedAt = System.nanoTime();
                    }
                }
            }
            boolean over = failedAt != 0 && System.nanoTime() - failedAt > TimeUnit.SECONDS.toNanos(5);
            timedOut = !over && System.nanoTime() - grew > quiet;
            if (over || timedOut) {
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                process.destroyForcibly();
                process.waitFor(10, TimeUnit.SECONDS);
                break;
            }
        }
        double seconds = (System.nanoTime() - began) / 1e9;
        synchronized (owner.report.stages) {
            owner.report.stages.add(Json.map("name", name, "seconds", seconds, "log", log.toString()));
        }
        List<Map<String, Object>> read = new ArrayList<>();
        if (Files.isRegularFile(events)) for (String line : Files.readAllLines(events, StandardCharsets.UTF_8)) if (line.startsWith("{")) read.add(Json.object(Json.parse(line)));
        // Mods log in the system code page as well as UTF-8; a strict read would fail on the first such byte.
        String text = Files.isRegularFile(log) ? new String(Files.readAllBytes(log), StandardCharsets.UTF_8) : "";
        Integer exit = process.isAlive() || timedOut ? null : process.exitValue();
        // A start whose wall did not go up never ran: that is no verdict about any jar.
        if (exit != null && exit == WALL_DOWN && text.contains("mmt-wall: ")) throw new Setup("wall", clipped(text.strip()), log,
            "start-check starts nothing it cannot keep off the network, and the wall did not go up: " + text.strip() + " (log: " + log + ")");
        return new Launch(text, read, log, seconds, clock, timedOut, exit);
    }

    // ------------------------------------------------------------------ what is made once
    /**
     * The files a loader writes into a new folder the first time it starts there, the same for every pack (Fabric's
     * game jar in the names it runs, the server's own libraries unpacked): made once per installed loader and side by one
     * start with no mods, as installOnce makes the install, and linked into each run's folder. null for a loader whose
     * installer leaves nothing for its first start to do (pack-loaders.json names the files, firstStart).
     */
    static Path firstStart(PackCheck owner, PackLoaders.Context context, PackCheck.Pack pack, Path install, Path agent, String side) throws Exception {
        List<Object> files = Json.array(Json.object(((PackLoaders.Style) owner.loader).spec.getOrDefault("firstStart", Map.of())).getOrDefault(side, List.of()));
        if (files.isEmpty()) return null;
        Path dir = context.cache().resolve("loaders").resolve(owner.loader.id() + "-first-" + side + "-" + pack.minecraft() + "-" + pack.loaderVersion());
        return PackLoaders.Style.installOnce(dir, folder -> {
            // Started in the run's own receipt folder: what it leaves beside the files asked for (logs, native code Windows
            // still holds for a moment) is no part of an install.
            Path instance = owner.report.directory.resolve("first-" + side);
            PackCheck.deleteTree(instance);
            Files.createDirectories(instance.resolve("mods"));
            List<String> command;
            if (side.equals("server")) command = serverCommand(owner, context, pack, install, agent, instance, side);
            else command = clientCommand(owner, context, pack, install, agent, instance, side);
            Launch made = launch(owner, command, instance, owner.loader.id() + "-first-" + side);
            if (made.stop() == null) {
                String cause = cause(made.log());
                String fix = fix(cause);
                throw new Setup("first start", cause, made.logFile(), "start-check could not start the " + owner.loader.id() + " " + side + " with no mods in it, so no jar was judged"
                    + " and its first-start files were not made: this machine or the loader's install is at fault, not a mod. Cause: " + cause + " (" + made.ended(owner)
                    + " after " + Math.round(made.seconds()) + " s; log: " + made.logFile() + ")" + (fix == null ? "" : ". Fix: " + fix));
            }
            for (Object file : files) {
                Path source = instance.resolve(String.valueOf(file));
                // A release writes the ones it has: a server from before 1.18 is one jar with no libraries of its own to
                // unpack, and a game that ships in its own names (26.1 on) is not rewritten into others.
                if (!Files.exists(source)) continue;
                // Copied, not moved: Windows refuses to move a folder while anything (a virus scanner reading the new jar) has a file of it open.
                PackCheck.copyTree(source, folder.resolve(String.valueOf(file)));
            }
            tidy(instance);
        });
    }

    /** The agent's sources: its own class, the mixin check it runs as the game's main begins, and the class-file reading it shares with MmtNeoForgeTarget. */
    static final List<String> AGENT_SOURCES = List.of("tools/nogame/MmtNoGame.java", "tools/mixincheck/MmtMixinCheck.java", "tools/mixincheck/MmtMixinErrors.java",
        "tools/mixincheck/MmtNeoForgeTarget.java");

    /** The agent's jar from its compiled classes. */
    static void agentJar(Path classes, Path jar) throws IOException {
        jarOf(classes, jar, "MmtNoGame");
    }

    /** A jar of compiled classes; premain: the agent class its manifest names, or null for a jar that is no agent. */
    static void jarOf(Path classes, Path jar, String premain) throws IOException {
        java.util.jar.Manifest manifest = new java.util.jar.Manifest();
        manifest.getMainAttributes().putValue("Manifest-Version", "1.0");
        if (premain != null) manifest.getMainAttributes().putValue("Premain-Class", premain);
        try (var out = new java.util.jar.JarOutputStream(Files.newOutputStream(jar), manifest); var walk = Files.walk(classes)) {
            for (Path file : walk.filter(Files::isRegularFile).sorted().toList()) {
                out.putNextEntry(new java.util.zip.ZipEntry(classes.relativize(file).toString().replace('\\', '/')));
                Files.copy(file, out);
                out.closeEntry();
            }
        }
    }

    /** The agent's jar, built once per content of its sources (as PackLoaders.spawnAgent builds its own). */
    static Path agent(PackLoaders.Context context) throws Exception {
        Path harness = context.harness();
        List<Path> sources = AGENT_SOURCES.stream().map(harness::resolve).toList();
        List<Path> stubs = new ArrayList<>();
        for (String stub : MixinCheck.STUBS) stubs.add(harness.resolve(stub));
        MessageDigest hash = MessageDigest.getInstance("SHA-256");
        for (Path p : sources) hash.update(Files.readAllBytes(p));
        for (Path p : stubs) hash.update(Files.readAllBytes(p));
        Path dir = context.cache().resolve("agents").resolve("no-game-" + HexFormat.of().formatHex(hash.digest()).substring(0, 16));
        Path jar = dir.resolve("mmt-nogame.jar");
        if (Files.isRegularFile(jar)) return jar;
        // Built in a folder of this run's own: start-checks run side by side on one machine.
        Files.createDirectories(dir);
        Path work = Files.createTempDirectory(dir, "classes-");
        try {
            Runtimes.Jdk jdk = Runtimes.ensureAtLeast(harness, 17);
            Path stubClasses = Files.createDirectories(work.resolve("stubs")), classes = Files.createDirectories(work.resolve("classes"));
            List<String> first = jdk.javac("--release", "8", "-Xlint:-options", "-nowarn", "-encoding", "UTF-8", "-d", stubClasses.toString());
            stubs.forEach(p -> first.add(p.toString()));
            List<String> second = jdk.javac("--release", "8", "-Xlint:-options", "-nowarn", "-encoding", "UTF-8", "-cp", stubClasses.toString(), "-d", classes.toString());
            sources.forEach(p -> second.add(p.toString()));
            for (List<String> command : List.of(first, second)) {
                var result = Run.command(command, dir, Map.of(), context.report().log("no-game-agent-compile"), 120);
                context.report().stage("no-game-agent-compile", result, Map.of());
                if (result.exit() != 0) throw new IOException("Could not build the start-check agent: " + Run.tail(result.log()));
            }
            Path temporary = work.resolve("mmt-nogame.jar");
            agentJar(classes, temporary);
            try {
                Files.move(temporary, jar, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException taken) {
                if (!Files.isRegularFile(jar)) throw taken;
            }
        } finally {
            PackCheck.deleteTree(work);
        }
        return jar;
    }
}
