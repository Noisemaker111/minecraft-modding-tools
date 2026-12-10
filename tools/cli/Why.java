import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/**
 * mmt why: the first real error of a failed run, where it came from and the lines around it, decided by rules, no AI.
 * Reads a log, a folder of logs (.runs/..., .runs/cloud/RUN), standard input (-) or a GitHub Actions run (id or URL, through
 * gh). It uses only the JDK, so tools/cloud-run.ts runs it as `java tools/cli/Why.java` without building the rest of mmt.
 * A rule is a shape of failure, never one project's message: tests in tools/tests/WhyTest.java hold real logs' shapes.
 */
public final class Why {

    static final String USAGE = "Print the first real error of a failed run, where it came from and the lines around it: mmt why LOG|FOLDER|RUN_ID|RUN_URL|- [--all] [--json] [--repo OWNER/NAME]\n" +
        "LOG is any log (a run_tests.py, Gradle, game or GitHub job log); FOLDER is read file by file (.runs/..., .runs/cloud/RUN);\n" +
        "- reads standard input; RUN_ID or a run's URL fetches that GitHub Actions run's failed jobs (every attempt) with gh.\n" +
        "Six failed logs are shown, --all shows every one; --json prints the same as JSON.\n" +
        "It skips wrappers (Gradle's task FAILED, ExecutionException, concurrent.futures frames, the exit-code line, runner noise)\n" +
        "and names the root cause: a javac error, a test's FAIL, the last Caused by and its first own frame, a Python exception and\n" +
        "its last own frame, a Mixin or crash-report cause, a GitHub ##[error], or the last line a step printed before it exited.\n" +
        "Exit 0 when an error was found, 1 when none was, 2 when the input could not be read.";

    /** How sure a finding is the cause: an error shape, a sign of one (a timeout, an ERROR log line), or only where output stopped. */
    static final int STRONG = 3;
    static final int MEDIUM = 2;
    static final int WEAK = 1;
    static final int SHOWN = 6;

    record Line(String text, String job, int number) {}

    record Finding(int rank, int index, String kind, String message, String where, List<String> context) {}

    /** One log's verdict: the first error and the other distinct errors after it. */
    record Verdict(String source, Finding first, List<Finding> also, int lines) {}

    static final Pattern JOB_COLUMNS = Pattern.compile("^([^\\t]{1,300})\\t([^\\t]{1,300})\\t(.*)$");
    static final Pattern STAMP = Pattern.compile("^\\uFEFF?\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d:\\d\\d(?:\\.\\d+)?Z ?");
    static final Pattern ANSI = Pattern.compile("\\u001B\\[[0-9;?]*[A-Za-z]");
    static final Pattern WORKSPACE = Pattern.compile(
        "(?:/home/runner/work/[^/\\s]+/[^/\\s]+/|[A-Za-z]:\\\\a\\\\[^\\\\]+\\\\[^\\\\]+\\\\(?:portable workspace\\\\)?)"
    );
    static final Pattern NOISE = Pattern.compile(
        "^(?:##\\[(?:group|endgroup|warning|debug|notice)\\].*|\\[command\\].*|Post job cleanup\\.|Cleaning up orphan processes.*|" +
        "Terminate orphan process.*|\\(node:\\d+\\) \\[DEP\\d+\\].*|\\(Use `node --trace-deprecation.*|Note: .*(?:deprecated|unchecked|-Xlint).*|" +
        "> Task :\\S+(?: [A-Z-]+)?|FAILURE: Build failed with an exception\\.|BUILD FAILED in .*|BUILD SUCCESSFUL in .*|\\* Try:|" +
        "> Run with --(?:stacktrace|info|debug|scan).*|> Get more help at .*|\\* Get more help at .*|Deprecated Gradle features were used.*|" +
        "You can use '--warning-mode all'.*|For more on this, please refer to .*|(?:ok|FAIL)\\s+\\S+ done in \\d+(?:\\.\\d+)? s|\\d+ of \\d+ checks passed.*|" +
        "ok\\s+\\S+ \\(\\d+(?:\\.\\d+)? s\\):.*|\\S+: failed|Receipt: .*|##\\[error\\]Process completed with exit code \\d+\\.?|Error: Process completed with exit code \\d+\\.?|" +
        "\\d+ actionable tasks?: .*|Run with --scan.*|shell: .*|env:)$"
    );
    static final Pattern CHECK = Pattern.compile("^FAIL\\s+(\\S+) \\(\\d+(?:\\.\\d+)? s\\): (.*)$");
    static final Pattern NEXT_CHECK = Pattern.compile("^(?:ok|FAIL)\\s+\\S+ (?:\\(\\d+(?:\\.\\d+)? s\\):|done in)");
    static final Pattern EXIT = Pattern.compile("^(?:##\\[error\\])?(?:Error: )?Process completed with exit code (\\d+)\\.?$");
    static final Pattern GH_ERROR = Pattern.compile("^##\\[error\\](.+)$");
    static final Pattern TRACEBACK = Pattern.compile("^Traceback \\(most recent call last\\):$");
    static final Pattern PY_FRAME = Pattern.compile("^\\s+File \"(.+)\", line (\\d+), in (.+)$");
    static final Pattern PY_CHAIN = Pattern.compile(
        "^(?:During handling of the above exception, another exception occurred:|The above exception was the direct cause of the following exception:)$"
    );
    static final Pattern PY_LIBRARY = Pattern.compile("(?i)[/\\\\](?:lib[/\\\\]python\\d[^/\\\\]*|Lib|site-packages|dist-packages)[/\\\\]|^<frozen ");
    static final Pattern JAVA_THROWN = Pattern.compile(
        "^(?:Exception in thread \"[^\"]*\" )?((?:[a-z_$][\\w$]*\\.)+[A-Z][\\w$]*(?:Exception|Error|Throwable))(?:: (.*))?$"
    );
    static final Pattern JAVA_AT = Pattern.compile("^\\s+at (?:[\\w.$@-]*/{1,2})?([\\w$.<>-]+)\\.([\\w$<>-]+)\\(([^)]*)\\)");
    static final Pattern JAVA_CAUSE = Pattern.compile("^\\s*Caused by: (.*)$");
    static final Pattern JAVA_MORE = Pattern.compile("^\\s*(?:\\.\\.\\. \\d+ (?:more|common frames omitted)|Suppressed: .*|\\|.*)$");
    static final Pattern JAVA_LIBRARY = Pattern.compile(
        "^(?:java|javax|jdk|sun|com\\.sun|org\\.gradle|worker\\.org\\.gradle|kotlin|groovy|org\\.codehaus\\.groovy|org\\.junit|junit|" +
        "cpw\\.mods|net\\.fabricmc\\.loader|org\\.spongepowered\\.asm|net\\.minecraftforge\\.fml|net\\.neoforged\\.fml|com\\.mojang\\.serialization|" +
        "com\\.mojang\\.datafixers|com\\.google|org\\.apache)\\."
    );
    static final Pattern COMPILE = Pattern.compile("^(.+?\\.(?:java|kt|kts|groovy|scala)):(\\d+)(?::\\d+)?: error: (.*)$");
    static final Pattern KOTLIN = Pattern.compile("^e: (?:file://)?(.+?\\.kts?):(\\d+):\\d+ (.*)$");
    static final Pattern TEST_FAIL = Pattern.compile("^(?:FAIL(?:ED)?:?|\\[FAIL\\]|✗|not ok \\d+)\\s+(.+)$");
    static final Pattern REPR_ERROR = Pattern.compile("\\b[A-Z]\\w*(?:Error|Exception)\\(");
    static final Pattern NAMED_ERROR = Pattern.compile("\\b[A-Z]\\w*(?:Error|Exception): ");
    static final Pattern FAILED_WORD = Pattern.compile("(?i)\\bfail(?:ed|s|ure)?\\b");
    static final Pattern MIXIN = Pattern.compile(
        "(Mixin apply(?: for mod \\S+)? failed.*|Critical injection failure.*|(?:InvalidInjection|InvalidMixin|MixinApply|MixinTransformer)(?:Exception|Error)\\b.*)"
    );
    /** Mixin names the mixin that failed and its mod: "in MOD.mixins.json:pkg.SomeMixin from mod MOD". */
    static final Pattern MIXIN_SOURCE = Pattern.compile("\\bin ([\\w.-]+\\.json):([\\w.$]+)(?: from mod ([\\w.-]+))?");
    /** A JVM method descriptor, (Lnet/minecraft/class_1542;Ljava/util/List;)V: long and no help in a one-line reason. */
    static final Pattern DESCRIPTOR = Pattern.compile("\\((?:\\[*(?:L[\\w/$]+;|[ZBCSIJFD]))+\\)(?:\\[*(?:L[\\w/$]+;|[ZBCSIJFDV]))");
    static final Pattern CRASH = Pattern.compile("^---- Minecraft Crash Report ----$");
    static final Pattern DESCRIPTION = Pattern.compile("^Description: (.+)$");
    static final Pattern GRADLE_WRONG = Pattern.compile("^\\* What went wrong:$");
    static final Pattern GRADLE_WRAPPERS = Pattern.compile(
        "^(?:> )?(?:Execution failed for task .*|Compilation failed; see the compiler .*|" +
        "A failure occurred while executing .*|Could not resolve all .*)$"
    );
    static final Pattern LOG_ERROR = Pattern.compile("(?:\\[[^\\]]*/(?:ERROR|FATAL)\\]|^(?:ERROR|FATAL|error|fatal)(?::|\\s+-|\\s*\\]))\\s*(.*)$");
    static final Pattern TIMED_OUT = Pattern.compile("(?i)\\btimed out\\b|\\btimeout after\\b|\\bdid not (?:finish|start) (?:in|within)\\b");

    public static void main(String[] args) {
        System.exit(run(args, System.in, System.out));
    }

    /** mmt why's whole command: the exit code it ends with. */
    static int run(String[] args, InputStream in, PrintStream out) {
        String target = null;
        String repo = null;
        boolean json = false;
        int shown = SHOWN;
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (arg.equals("--json")) json = true;
            else if (arg.equals("--all")) shown = Integer.MAX_VALUE;
            else if (arg.equals("--repo") && i + 1 < args.length) repo = args[++i];
            else if (arg.equals("--help") || arg.equals("-h")) {
                out.println(USAGE);
                return 0;
            } else if (target == null && (!arg.startsWith("--"))) target = arg;
            else {
                out.println("mmt why: unexpected " + arg + "\n" + USAGE);
                return 2;
            }
        }
        if (target == null) {
            out.println(USAGE);
            return 2;
        }
        List<Verdict> verdicts;
        try {
            verdicts = read(target, repo, in);
        } catch (IOException | IllegalArgumentException unreadable) {
            out.println("mmt why: " + unreadable.getMessage());
            return 2;
        }
        out.println(json ? toJson(target, verdicts) : text(target, verdicts, shown));
        return verdicts.stream().anyMatch(v -> v.first() != null) ? 0 : 1;
    }

    /** The verdicts for whatever the target names: standard input, a file, a folder, or a GitHub Actions run. */
    static List<Verdict> read(String target, String repo, InputStream in) throws IOException {
        if (target.equals("-")) return verdicts("stdin", new String(in.readAllBytes(), StandardCharsets.UTF_8));
        Path path = Path.of(target);
        if (Files.isRegularFile(path)) return verdicts(path.getFileName().toString(), readTail(path));
        if (Files.isDirectory(path)) return folder(path, repo);
        Matcher url = Pattern.compile("github\\.com/([^/]+/[^/]+)/actions/runs/(\\d+)").matcher(target);
        if (url.find()) return GitHub.run(url.group(2), url.group(1));
        if (target.matches("\\d{6,}")) return GitHub.run(target, repo);
        throw new IllegalArgumentException("no file, folder or GitHub run id " + target);
    }

    /** Each log in a folder, in name order; a folder with none that names its GitHub run (cloud-run's run.json) reads that run. */
    static List<Verdict> folder(Path folder, String repo) throws IOException {
        List<Path> logs;
        try (var walk = Files.walk(folder)) {
            logs = walk
                .filter(Files::isRegularFile)
                .filter(p -> p.getFileName().toString().matches("(?i).+\\.(?:log|err|out|txt|md)|[^.]+"))
                .filter(p -> !p.toString().contains(File.separator + ".git" + File.separator))
                .sorted(Comparator.comparing(p -> folder.relativize(p).toString()))
                .toList();
        }
        List<Verdict> found = new ArrayList<>();
        for (Path log : logs) {
            String label = folder.relativize(log).toString().replace('\\', '/');
            for (Verdict verdict : verdicts(label, readTail(log))) if (verdict.first() != null) found.add(verdict);
        }
        Path run = folder.resolve("run.json");
        if (found.isEmpty() && Files.isRegularFile(run)) {
            Matcher url = Pattern.compile("github\\.com/([^/]+/[^/]+)/actions/runs/(\\d+)").matcher(Files.readString(run));
            if (url.find() && !Files.readString(run).contains("\"conclusion\": \"success\"")) return GitHub.run(url.group(2), url.group(1));
        }
        if (found.isEmpty()) found.add(new Verdict(folder.toString() + " (" + logs.size() + " logs)", null, List.of(), 0));
        return found;
    }

    /** The last 16 MB of a file: a failure is at its end, and a game log can be gigabytes. A binary file reads as empty. */
    static String readTail(Path file) throws IOException {
        long size = Files.size(file);
        int keep = (int) Math.min(size, 16L << 20);
        byte[] bytes = new byte[keep];
        try (var reader = new RandomAccessFile(file.toFile(), "r")) {
            reader.seek(size - keep);
            reader.readFully(bytes);
        }
        for (int i = 0; i < Math.min(bytes.length, 8000); i++) {
            if (bytes[i] == 0) return "";
        }
        return new String(bytes, StandardCharsets.UTF_8);
    }

    /** A text's verdicts: one per job when it is gh's job-tab-step-tab-line log of several jobs, else one. */
    static List<Verdict> verdicts(String source, String text) {
        List<Line> lines = lines(text);
        Map<String, List<Line>> jobs = new LinkedHashMap<>();
        for (Line line : lines) jobs.computeIfAbsent(line.job(), k -> new ArrayList<>()).add(line);
        List<Verdict> out = new ArrayList<>();
        for (var job : jobs.entrySet()) {
            String label = job.getKey().isEmpty() ? source : source + " > " + job.getKey();
            out.add(verdict(label, job.getValue()));
        }
        if (out.isEmpty()) out.add(new Verdict(source, null, List.of(), 0));
        return out;
    }

    /** Lines without the runner's timestamps, colours and workspace path; a gh log's job column is kept apart. */
    static List<Line> lines(String text) {
        List<Line> out = new ArrayList<>();
        String[] raw = text.split("\\r?\\n|\\r", -1);
        for (int i = 0; i < raw.length; i++) {
            String line = raw[i];
            String job = "";
            Matcher columns = JOB_COLUMNS.matcher(line);
            if (columns.matches() && STAMP.matcher(columns.group(3)).find()) {
                job = columns.group(1);
                line = columns.group(3);
            } else if (line.isBlank() && !out.isEmpty()) {
                // The blank line that ends gh's output belongs to the job before it, not to a job of its own.
                job = out.get(out.size() - 1).job();
            }
            line = ANSI.matcher(line).replaceAll("");
            line = STAMP.matcher(line).replaceFirst("");
            line = WORKSPACE.matcher(line).replaceAll("");
            line = line.replace("\uFEFF", "");
            out.add(new Line(line.stripTrailing(), job, i + 1));
        }
        return out;
    }

    static boolean noise(String text) {
        String t = text.strip();
        return t.isEmpty() || NOISE.matcher(t).matches();
    }

    /** One log's first real error. */
    static Verdict verdict(String source, List<Line> lines) {
        List<Finding> findings = findings(lines).stream()
            .map(f -> new Finding(f.rank(), lines.get(f.index()).number() - 1, f.kind(), f.message(), f.where(), f.context()))
            .toList();
        if (findings.isEmpty()) return new Verdict(source, null, List.of(), lines.size());
        int best = findings.stream().mapToInt(Finding::rank).max().orElse(WEAK);
        Finding first = findings.stream().filter(f -> f.rank() == best).findFirst().orElseThrow();
        List<Finding> also = new ArrayList<>();
        Set<String> said = new HashSet<>(Set.of(first.message()));
        for (Finding f : findings) {
            if (f == first || f.rank() < Math.max(MEDIUM, best) || !said.add(f.message())) continue;
            if (also.size() < 3) also.add(f);
        }
        return new Verdict(source, first, also, lines.size());
    }

    /** Every error found in order, wrappers left out, each a few lines of context long. */
    static List<Finding> findings(List<Line> lines) {
        List<Finding> found = new ArrayList<>();
        boolean[] used = new boolean[lines.size()];
        boolean scriptEcho = false;
        int blockStart = -1;
        String blockWhere = null;
        int blockFound = 0;
        for (int i = 0; i < lines.size(); i++) {
            String raw = lines.get(i).text();
            String t = raw.strip();
            // A step's own script, echoed by the runner between ##[group]Run and ##[endgroup], is code, not output.
            if (t.startsWith("##[group]Run ")) scriptEcho = true;
            if (t.startsWith("##[endgroup]")) scriptEcho = false;
            if (scriptEcho || used[i]) continue;
            Matcher check = CHECK.matcher(t);
            boolean blockEnds = NEXT_CHECK.matcher(t).find() || t.isEmpty() || t.startsWith("##[group]") || EXIT.matcher(t).matches();
            if (check.matches() || (blockStart >= 0 && blockEnds)) {
                if (blockStart >= 0 && blockFound == found.size()) found.addAll(checkBlock(lines, blockStart, i, blockWhere));
                blockStart = -1;
                if (check.matches()) {
                    blockStart = i + 1;
                    blockWhere = script(check.group(2), check.group(1));
                    blockFound = found.size();
                }
                if (!EXIT.matcher(t).matches()) continue;
            }
            if (noise(t) && !EXIT.matcher(t).matches()) continue;
            Finding f = at(lines, i, used);
            if (f == null) continue;
            if (blockStart >= 0 && f.rank() >= MEDIUM) f = new Finding(STRONG, f.index(), f.kind(), f.message(), f.where().isEmpty() ? blockWhere : f.where(), f.context());
            found.add(f);
        }
        if (blockStart >= 0 && blockFound == found.size()) found.addAll(checkBlock(lines, blockStart, lines.size(), blockWhere));
        return merged(found);
    }

    /** A run_tests.py check that failed with no error shape: its first own line, with the next few. */
    static List<Finding> checkBlock(List<Line> lines, int start, int end, String where) {
        List<String> said = new ArrayList<>();
        for (int i = start; i < end && said.size() < 5; i++) if (!noise(lines.get(i).text())) said.add(clip(lines.get(i).text().strip()));
        if (said.isEmpty()) return List.of(new Finding(MEDIUM, start - 1, "check", "check failed with no output: " + where, where, List.of()));
        return List.of(new Finding(STRONG, start, "check", said.get(0), where, said));
    }

    /** The test or script a run_tests.py check line runs: its last .py/.java/.ts argument, else the check's name. */
    static String script(String command, String check) {
        String found = null;
        for (String word : command.split("\\s+")) if (word.matches(".+\\.(?:py|java|ts|sh)")) found = word;
        return found == null ? check + " check" : found.replace('\\', '/');
    }

    /** The finding that starts at line i, or null; the lines it covers are marked used. */
    static Finding at(List<Line> lines, int i, boolean[] used) {
        String t = lines.get(i).text().strip();
        if (TRACEBACK.matcher(t).matches()) return python(lines, i, used);
        if (CRASH.matcher(t).matches()) return crash(lines, i, used);
        Matcher thrown = JAVA_THROWN.matcher(t);
        if (thrown.matches()) return java(lines, i, used);
        Matcher compile = COMPILE.matcher(t);
        if (compile.matches()) return line(lines, i, STRONG, "compile", "error: " + compile.group(3), where(compile.group(1), compile.group(2)), 0, 2);
        Matcher kotlin = KOTLIN.matcher(t);
        if (kotlin.matches()) return line(lines, i, STRONG, "compile", "error: " + kotlin.group(3), where(kotlin.group(1), kotlin.group(2)), 0, 2);
        Matcher ghError = GH_ERROR.matcher(t);
        if (ghError.matches() && !EXIT.matcher(t).matches()) return line(lines, i, STRONG, "github", ghError.group(1), "", 1, 1);
        if (EXIT.matcher(t).matches()) return lastWords(lines, i);
        Matcher fail = TEST_FAIL.matcher(t);
        if (fail.matches() && !CHECK.matcher(t).matches() && !NOISE.matcher(t).matches()) return line(lines, i, STRONG, "test", t, "", 1, 2);
        Matcher mixin = MIXIN.matcher(t);
        if (mixin.find()) return line(lines, i, STRONG, "mixin", mixin.group(1), "", 1, 2);
        if (t.startsWith("ok ")) return null;
        if (REPR_ERROR.matcher(t).find() || (FAILED_WORD.matcher(t).find() && NAMED_ERROR.matcher(t).find())) {
            return line(lines, i, STRONG, "error", t, "", 2, 2);
        }
        if (GRADLE_WRONG.matcher(t).matches()) return gradle(lines, i, used);
        Matcher log = LOG_ERROR.matcher(t);
        if (log.find() && !log.group(1).isBlank()) return line(lines, i, MEDIUM, "log", t, "", 1, 3);
        if (TIMED_OUT.matcher(t).find() && !noise(t)) return line(lines, i, MEDIUM, "timeout", t, "", 2, 2);
        return null;
    }

    /** A line and the lines around it that are not noise. */
    static Finding line(List<Line> lines, int i, int rank, String kind, String message, String where, int before, int after) {
        List<String> context = new ArrayList<>();
        for (int j = i - 1, n = 0; j >= 0 && n < before; j--) {
            if (lines.get(j).text().startsWith("##[endgroup]") || lines.get(j).text().startsWith("##[group]")) break;
            if (noise(lines.get(j).text())) continue;
            context.add(0, clip(lines.get(j).text().strip()));
            n++;
        }
        context.add(clip(lines.get(i).text().strip()));
        for (int j = i + 1, n = 0; j < lines.size() && n < after; j++) {
            String t = lines.get(j).text();
            if (t.startsWith("##[group]")) break;
            if (noise(t)) continue;
            if (CHECK.matcher(t.strip()).matches() || TRACEBACK.matcher(t.strip()).matches()) break;
            context.add(clip(t.strip()));
            n++;
        }
        return new Finding(rank, i, kind, clip(message), where, context);
    }

    /** What a step printed last before GitHub's exit-code line: the reason our scripts put on their last line. */
    static Finding lastWords(List<Line> lines, int exit) {
        for (int j = exit - 1; j >= 0 && j >= exit - 60; j--) {
            String t = lines.get(j).text().strip();
            // Going up, ##[endgroup] closes the step's echoed script: what is above it is code, not what the step printed.
            if (t.startsWith("##[group]") || t.startsWith("##[endgroup]")) break;
            if (noise(t) || t.startsWith("##[")) continue;
            return line(lines, j, WEAK, "last line", t, "", 2, 0);
        }
        return null;
    }

    /** A Python traceback, chained ones followed: the last exception, its last own frame, and the exception it was handling. */
    static Finding python(List<Line> lines, int start, boolean[] used) {
        List<String[]> frames = new ArrayList<>();
        List<String> exceptions = new ArrayList<>();
        int i = start;
        while (i < lines.size() && TRACEBACK.matcher(lines.get(i).text().strip()).matches()) {
            used[i] = true;
            i++;
            List<String[]> these = new ArrayList<>();
            while (i < lines.size()) {
                String raw = lines.get(i).text();
                Matcher frame = PY_FRAME.matcher(raw);
                if (frame.matches()) {
                    String code = i + 1 < lines.size() && !PY_FRAME.matcher(lines.get(i + 1).text()).matches() ? lines.get(i + 1).text().strip() : "";
                    these.add(new String[] {frame.group(1), frame.group(2), frame.group(3), code, raw.strip()});
                } else if (!raw.startsWith(" ") && !raw.isBlank()) break;
                used[i] = true;
                i++;
            }
            if (i >= lines.size()) break;
            StringBuilder exception = new StringBuilder(lines.get(i).text().strip());
            used[i] = true;
            i++;
            // An exception message on several lines (AssertionError: problems:\n  step 87: id used twice) keeps its next lines.
            for (int n = 0; i < lines.size() && n < 3 && lines.get(i).text().startsWith("  ") && !PY_FRAME.matcher(lines.get(i).text()).matches(); n++) {
                exception.append("\n").append(lines.get(i).text().strip());
                used[i] = true;
                i++;
            }
            exceptions.add(exception.toString());
            frames.addAll(these);
            frames.add(null);
            int next = i;
            while (next < lines.size() && lines.get(next).text().isBlank()) next++;
            if (next < lines.size() && PY_CHAIN.matcher(lines.get(next).text().strip()).matches()) {
                used[next] = true;
                i = next + 1;
                while (i < lines.size() && lines.get(i).text().isBlank()) i++;
            } else break;
        }
        if (exceptions.isEmpty()) return null;
        // The last traceback's frames: the one that ended the program. Its last own frame (not the standard library's) is where.
        int lastStart = 0;
        for (int k = frames.size() - 2; k >= 0; k--) {
            if (frames.get(k) == null) {
                lastStart = k + 1;
                break;
            }
        }
        String[] own = null;
        for (int k = frames.size() - 1; k >= lastStart; k--) {
            if (frames.get(k) != null && !PY_LIBRARY.matcher(frames.get(k)[0]).find()) {
                own = frames.get(k);
                break;
            }
        }
        if (own == null) {
            for (int k = frames.size() - 1; k >= 0 && own == null; k--) if (frames.get(k) != null && !PY_LIBRARY.matcher(frames.get(k)[0]).find()) own = frames.get(k);
        }
        String last = exceptions.get(exceptions.size() - 1);
        List<String> context = new ArrayList<>();
        if (own != null) {
            context.add(clip(own[4]));
            if (!own[3].isEmpty()) context.add(clip(own[3]));
        }
        if (exceptions.size() > 1) context.add("while handling: " + clip(exceptions.get(0).lines().findFirst().orElse("")));
        for (String part : last.split("\n")) context.add(clip(part));
        String where = own == null ? "" : where(own[0], own[1]) + " in " + own[2];
        return new Finding(STRONG, start, "python", clip(last.lines().findFirst().orElse(last)), where, context);
    }

    /** A Java exception: the last Caused by is the cause, and its first frame outside the JDK, Gradle and loaders is where. */
    static Finding java(List<Line> lines, int start, boolean[] used) {
        String head = lines.get(start).text().strip();
        String cause = head;
        String where = "";
        String firstFrame = "";
        boolean causeFramed = false;
        used[start] = true;
        int i = start + 1;
        for (; i < lines.size(); i++) {
            String raw = lines.get(i).text();
            Matcher caused = JAVA_CAUSE.matcher(raw);
            Matcher frame = JAVA_AT.matcher(raw);
            if (caused.matches()) {
                cause = caused.group(1).strip();
                where = "";
                firstFrame = "";
                causeFramed = false;
            } else if (frame.find()) {
                String owner = frame.group(1);
                String place = frame.group(3);
                String at = (place.contains(":") ? place.replaceAll("^.*?([\\w$-]+\\.\\w+:\\d+)$", "$1") : place) + " (" + owner + "." + frame.group(2) + ")";
                if (firstFrame.isEmpty()) firstFrame = at;
                if (!causeFramed && !JAVA_LIBRARY.matcher(owner).find()) {
                    where = at;
                    causeFramed = true;
                }
            } else if (!JAVA_MORE.matcher(raw).matches()) break;
            used[i] = true;
        }
        if (where.isEmpty()) where = firstFrame;
        cause = DESCRIPTOR.matcher(cause).replaceAll("(...)");
        Matcher mixin = MIXIN_SOURCE.matcher(cause);
        if (mixin.find()) where = mixin.group(1) + " " + mixin.group(2) + (mixin.group(3) == null ? "" : " (mod " + mixin.group(3) + ")");
        List<String> context = new ArrayList<>();
        if (start > 0 && !noise(lines.get(start - 1).text())) context.add(clip(lines.get(start - 1).text().strip()));
        context.add(clip(head));
        if (!cause.equals(head)) context.add("Caused by: " + clip(cause));
        if (!where.isEmpty()) context.add("at " + where);
        return new Finding(STRONG, start, "java", clip(cause), where, context);
    }

    /** A Minecraft crash report: its description and the exception under it. */
    static Finding crash(List<Line> lines, int start, boolean[] used) {
        String description = "";
        for (int i = start + 1; i < Math.min(lines.size(), start + 40); i++) {
            Matcher d = DESCRIPTION.matcher(lines.get(i).text().strip());
            if (d.matches()) description = d.group(1);
            Matcher thrown = JAVA_THROWN.matcher(lines.get(i).text().strip());
            if (thrown.matches()) {
                Finding cause = java(lines, i, used);
                List<String> context = new ArrayList<>(List.of("Description: " + description));
                context.addAll(cause.context());
                return new Finding(STRONG, start, "crash", clip(description + ": " + cause.message()), cause.where(), context);
            }
        }
        return line(lines, start, STRONG, "crash", "Minecraft crashed: " + description, "", 0, 4);
    }

    /** Gradle's "What went wrong": the innermost reason that is not a wrapper (Execution failed for task, Compilation failed). */
    static Finding gradle(List<Line> lines, int start, boolean[] used) {
        List<String> said = new ArrayList<>();
        for (int i = start + 1; i < lines.size(); i++) {
            String t = lines.get(i).text().strip();
            if (t.isEmpty() || t.startsWith("* ")) break;
            used[i] = true;
            said.add(t);
        }
        String reason = said.stream().filter(s -> !GRADLE_WRAPPERS.matcher(s).matches()).reduce((a, b) -> b).orElse(null);
        // Only wrappers (Execution failed for task, Compilation failed): the compiler's own error above is the reason.
        if (reason == null) return null;
        reason = reason.replaceFirst("^(?:> )+", "");
        return new Finding(MEDIUM, start, "gradle", clip(reason), "", said.stream().limit(5).map(Why::clip).toList());
    }

    /** A line that only says it failed, right before the error that says why (a traceback, an exception), gets that error's where. */
    static List<Finding> merged(List<Finding> found) {
        List<Finding> out = new ArrayList<>();
        for (Finding f : found) {
            Finding before = out.isEmpty() ? null : out.get(out.size() - 1);
            boolean follows = before != null && f.index() - before.index() <= 3 && f.index() > before.index();
            if (follows && before.kind().equals("error") && Set.of("python", "java").contains(f.kind())) {
                List<String> context = new ArrayList<>(List.of(before.message()));
                context.addAll(f.context());
                out.set(out.size() - 1, new Finding(before.rank(), before.index(), before.kind(), before.message(), f.where(), context));
                continue;
            }
            out.add(f);
        }
        return out;
    }

    static String where(String file, String line) {
        return WORKSPACE.matcher(file).replaceAll("").replace('\\', '/') + ":" + line;
    }

    static String clip(String text) {
        return text.length() <= 300 ? text : text.substring(0, 297) + "...";
    }

    static String text(String target, List<Verdict> verdicts, int shown) {
        List<Verdict> found = verdicts.stream().filter(v -> v.first() != null).toList();
        if (found.isEmpty()) {
            int read = verdicts.stream().mapToInt(Verdict::lines).sum();
            return "mmt why: no error found in " + target + (read > 0 ? " (" + read + " lines read)" : "") +
                (verdicts.size() == 1 && verdicts.get(0).first() == null && !verdicts.get(0).source().equals(target) ? ": " + verdicts.get(0).source() : "");
        }
        StringBuilder out = new StringBuilder();
        if (found.size() > 1) out.append(found.size()).append(" failed logs; the first error of each:\n");
        for (Verdict v : found.subList(0, Math.min(shown, found.size()))) {
            Finding f = v.first();
            out.append(v.source()).append(": ").append(f.message().lines().findFirst().orElse("")).append("\n");
            out.append("  ").append(f.kind()).append(f.where().isEmpty() ? "" : " at " + f.where()).append(", log line ");
            out.append(f.index() + 1).append("\n");
            for (String c : f.context()) out.append("  | ").append(c).append("\n");
            for (Finding a : v.also()) {
                out.append("  also: ").append(a.message().lines().findFirst().orElse(""));
                out.append(a.where().isEmpty() ? "" : " (" + a.where() + ")").append("\n");
            }
        }
        if (found.size() > shown) {
            out.append("and ").append(found.size() - shown).append(" more (--all shows them): ");
            out.append(String.join(", ", found.subList(shown, found.size()).stream().map(Verdict::source).toList())).append("\n");
        }
        return out.toString().stripTrailing();
    }

    static String toJson(String target, List<Verdict> verdicts) {
        StringBuilder out = new StringBuilder("{\"target\":").append(quote(target)).append(",\"logs\":[");
        boolean comma = false;
        for (Verdict v : verdicts) {
            if (comma) out.append(",");
            comma = true;
            out.append("{\"source\":").append(quote(v.source())).append(",\"lines\":").append(v.lines());
            if (v.first() != null) {
                out.append(",\"first\":").append(finding(v.first())).append(",\"also\":[");
                for (int i = 0; i < v.also().size(); i++) out.append(i > 0 ? "," : "").append(finding(v.also().get(i)));
                out.append("]");
            }
            out.append("}");
        }
        return out.append("]}").toString();
    }

    static String finding(Finding f) {
        StringBuilder out = new StringBuilder("{\"kind\":").append(quote(f.kind())).append(",\"message\":").append(quote(f.message()));
        out.append(",\"where\":").append(quote(f.where())).append(",\"line\":").append(f.index() + 1).append(",\"context\":[");
        for (int i = 0; i < f.context().size(); i++) out.append(i > 0 ? "," : "").append(quote(f.context().get(i)));
        return out.append("]}").toString();
    }

    static String quote(String s) {
        StringBuilder out = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') out.append('\\').append(c);
            else if (c == '\n') out.append("\\n");
            else if (c < 0x20) out.append(String.format("\\u%04x", (int) c));
            else out.append(c);
        }
        return out.append('"').toString();
    }

    /** A GitHub Actions run's failed jobs, from every attempt (a re-run that passed keeps the failure that made it), through gh. */
    static final class GitHub {

        /** Every job as id, attempt, name and conclusion, tab-separated. It holds no double quote: Windows' command line
         * strips one inside an argument, and gh then failed to parse the filter (run 48439566546, read on Windows). */
        static final String JOBS = ".jobs[] | [.id, .run_attempt, .name, .conclusion] | @tsv";
        static final Set<String> FAILED = Set.of("failure", "timed_out", "startup_failure");
        /** The gh to start: GH, else gh on the PATH; a test puts its own stand-in here. */
        static List<String> program = List.of(System.getenv().getOrDefault("GH", "gh"));

        static List<Verdict> run(String id, String repo) throws IOException {
            String base = "repos/" + (repo == null ? "{owner}/{repo}" : repo) + "/actions/runs/" + id;
            String jobs = gh("api", base + "/jobs?filter=all&per_page=100", "--jq", JOBS);
            List<Verdict> out = new ArrayList<>();
            for (String[] cells : failedJobs(jobs)) {
                String label = cells[2] + " (job " + cells[0] + ", attempt " + cells[1] + ")";
                String log;
                try {
                    log = repo == null ? gh("run", "view", "--job", cells[0], "--log") : gh("run", "view", "--job", cells[0], "--log", "--repo", repo);
                } catch (IOException gone) {
                    out.add(new Verdict(label + ": GitHub no longer has its log (" + gone.getMessage() + ")", null, List.of(), 0));
                    continue;
                }
                for (Verdict v : verdicts(label, log)) out.add(new Verdict(label, v.first(), v.also(), v.lines()));
            }
            if (out.isEmpty()) out.add(new Verdict("run " + id + " has no failed job", null, List.of(), 0));
            return out;
        }

        /** The failed jobs of JOBS' rows, each id, attempt and name. */
        static List<String[]> failedJobs(String tsv) {
            List<String[]> out = new ArrayList<>();
            for (String row : tsv.split("\\R")) {
                String[] cells = row.split("\t", -1);
                if (cells.length != 4) continue;
                if (!FAILED.contains(cells[3].strip())) continue;
                String name = cells[2].replace("\\t", " ").replace("\\n", " ").replace("\\r", " ").replace("\\\\", "\\");
                out.add(new String[] {cells[0], cells[1], name});
            }
            return out;
        }

        static String gh(String... args) throws IOException {
            for (String arg : args) {
                if (arg.indexOf('"') >= 0) {
                    throw new IllegalArgumentException("gh argument " + arg + " holds a double quote, which Windows' command line strips; write it without one");
                }
            }
            List<String> command = new ArrayList<>(program);
            command.addAll(List.of(args));
            Process process = new ProcessBuilder(command).redirectErrorStream(false).start();
            byte[] stdout;
            byte[] stderr;
            try (var errors = process.getErrorStream()) {
                var drained = new java.util.concurrent.CompletableFuture<byte[]>();
                Thread reader = new Thread(() -> {
                    try {
                        drained.complete(errors.readAllBytes());
                    } catch (IOException e) {
                        drained.complete(new byte[0]);
                    }
                });
                reader.start();
                stdout = process.getInputStream().readAllBytes();
                stderr = drained.join();
            }
            int exit;
            try {
                exit = process.waitFor();
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                throw new IOException("stopped while gh ran");
            }
            if (exit != 0) throw new IOException("gh " + String.join(" ", args).replaceAll("\\s+", " ").substring(0, Math.min(60, String.join(" ", args).length())) +
                " failed: " + new String(stderr, StandardCharsets.UTF_8).strip());
            return new String(stdout, StandardCharsets.UTF_8);
        }
    }
}
