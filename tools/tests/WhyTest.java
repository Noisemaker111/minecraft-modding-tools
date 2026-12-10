import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * mmt why on the shapes real failed runs printed (each case names its GitHub run): the first real error is picked, never a
 * wrapper (Gradle's task FAILED, ExecutionException, concurrent.futures frames, GitHub's exit-code line) or runner noise
 * (the Node.js 20 warning, post-job cleanup), and where it came from is the project's own line.
 */
public final class WhyTest {

    static int count;

    public static void main(String[] args) throws Exception {
        testFailInsideCheck();
        sslTimeoutThroughThreadPool();
        chainedPythonException();
        firstOfSeveralFailedChecks();
        checkWithNoErrorShape();
        timeoutInsideCheck();
        javacUnderGradleWrapper();
        javaRootCauseUnderWrappers();
        mixinCrash();
        crashReport();
        githubErrorAnnotation();
        lastLineBeforeExit();
        noiseIsNoError();
        jobsAreApart();
        readsFilesFoldersAndStandardInput();
        githubRunThroughGh();
        System.out.println(count + " why checks passed: test FAIL, chained and thread-pool tracebacks, javac under Gradle, Caused by, Mixin, crash report, "
            + "##[error], last line, noise skipped");
    }

    /** A GitHub job log as gh prints it: job, step and a timestamp before each line. */
    static String gh(String job, String step, String body) {
        StringBuilder out = new StringBuilder();
        for (String line : body.split("\n", -1)) out.append(job).append('\t').append(step).append("\t2026-12-08T20:53:45.9146266Z ").append(line).append('\n');
        return out.toString();
    }

    static Why.Verdict one(String text) {
        List<Why.Verdict> verdicts = Why.verdicts("log", text);
        check(verdicts.size() == 1, "one job, one verdict: " + verdicts.size());
        return verdicts.get(0);
    }

    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        count++;
    }

    static void says(Why.Verdict v, String message, String where) {
        check(v.first() != null, v.source() + ": an error is found");
        check(v.first().message().contains(message), v.source() + ": the error is \"" + message + "\", not \"" + v.first().message() + "\"");
        check(v.first().where().contains(where), v.source() + ": it came from " + where + ", not \"" + v.first().where() + "\"");
    }

    /** Run 48158878999: run_tests.py's FAIL line for a check, then the test's own FAIL: line that says what broke. */
    static void testFailInsideCheck() {
        String log = gh("linux", "Offline checks", """
            ##[group]Run python bench/run_tests.py
            python bench/run_tests.py
            ##[endgroup]
            14 files changed against HEAD^1: running python, copies; --all runs every check
            ok   python (0 s): /opt/hostedtoolcache/Python/3.12.16/x64/bin/python bench/diorama/test_budget.py
            FAIL python (1 s): /opt/hostedtoolcache/Python/3.12.16/x64/bin/python bench/real-mods/test_leftovers.py
            FAIL: a JVM that ends within the grace is not left over: {'status': 'fail', 'error': 'game pid 2300 (test)'}

            ok   python (1 s): /opt/hostedtoolcache/Python/3.12.16/x64/bin/python bench/test_architecture.py  ok: 94 porter sources
            FAIL python done in 25 s
            ok   copies done in 3 s
            ##[error]Process completed with exit code 1.
            """);
        Why.Verdict v = one(log);
        says(v, "a JVM that ends within the grace is not left over", "bench/real-mods/test_leftovers.py");
        check(v.source().equals("log > linux"), "the job is named: " + v.source());
        check(!v.first().message().startsWith("FAIL python"), "run_tests.py's check line is the wrapper, not the error");
    }

    /** Run 48163711330, attempt 1: the step's own line names the failure, the traceback says where; concurrent.futures is a wrapper. */
    static void sslTimeoutThroughThreadPool() {
        String lib = "/opt/hostedtoolcache/Python/3.12.16/x64/lib/python3.12/";
        String work = "/home/runner/work/minecraft-modding-tools/minecraft-modding-tools/";
        String log = gh("fabric 1.18 -> 1.18.1 (pull request)", "Port and score", """
            [   1.3 s] download done in 1.3 s
            Note: WORKtools/port/jar/Copier.java uses or overrides a deprecated API.
            Note: Recompile with -Xlint:deprecation for details.
            [  27.8 s] reports done in 22.3 s
            [  65.9 s] map failed after 60.4 s: URLError(TimeoutError('_ssl.c:994: The handshake operation timed out'))
            Traceback (most recent call last):
              File "LIBssl.py", line 1332, in do_handshake
                self._sslobj.do_handshake()
            TimeoutError: _ssl.c:994: The handshake operation timed out

            During handling of the above exception, another exception occurred:

            Traceback (most recent call last):
              File "WORKbench/exposure.py", line 257, in <module>
                main()
              File "WORKbench/portboard/board.py", line 158, in jars_with
                mapped.result()
              File "LIBconcurrent/futures/_base.py", line 456, in result
                return self.__get_result()
                       ^^^^^^^^^^^^^^^^^^^
              File "LIBconcurrent/futures/thread.py", line 59, in run
                result = self.fn(*self.args, **self.kwargs)
              File "WORKbench/portboard/cachekeys.py", line 75, in platform_bytes
                with urllib.request.urlopen(urllib.request.Request(url, headers=settings.AGENT), timeout=60) as r:
                     ^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^
              File "LIBurllib/request.py", line 1360, in do_open
                raise URLError(err)
            urllib.error.URLError: <urlopen error _ssl.c:994: The handshake operation timed out>
            ##[warning]Node.js 20 actions are deprecated. The following actions are running on Node.js 20 and may not work as expected.
            ##[error]Process completed with exit code 1.
            Post job cleanup.
            """.replace("LIB", lib).replace("WORK", work));
        Why.Verdict v = one(log);
        says(v, "map failed after 60.4 s: URLError(TimeoutError('_ssl.c:994: The handshake operation timed out'))", "bench/portboard/cachekeys.py:75");
        check(!v.first().where().contains("concurrent"), "a thread pool's frames are never where: " + v.first().where());
        check(v.first().context().stream().anyMatch(c -> c.startsWith("urllib.error.URLError")), "the final exception is shown: " + v.first().context());
        check(v.first().context().stream().noneMatch(c -> c.contains("Node.js 20") || c.contains("deprecated API")), "noise is not context");
    }

    /** Run 45270557017: a chained traceback's last exception and its last own frame; the first exception is what it was handling. */
    static void chainedPythonException() {
        String log = """
            FAIL python (0 s): C:\\hostedtoolcache\\windows\\Python\\3.12.10\\x64\\python.exe bench\\test_smallest_first.py
            Traceback (most recent call last):
              File "D:\\a\\minecraft-modding-tools\\minecraft-modding-tools\\bench\\smallest_first.py", line 43, in load_workflow
                import yaml
            ModuleNotFoundError: No module named 'yaml'

            During handling of the above exception, another exception occurred:

            Traceback (most recent call last):
              File "D:\\a\\minecraft-modding-tools\\minecraft-modding-tools\\bench\\test_smallest_first.py", line 9, in <module>
                jobs = smallest_first.load_workflow(ROOT / ".github/workflows/cloud-ports.yml")
              File "D:\\a\\minecraft-modding-tools\\minecraft-modding-tools\\bench\\smallest_first.py", line 47, in load_workflow
                done = subprocess.run(["yq", "-o=json", "explode(.)", str(path)], capture_output=True, text=True)
              File "C:\\hostedtoolcache\\windows\\Python\\3.12.10\\x64\\Lib\\subprocess.py", line 548, in run
                with Popen(*popenargs, **kwargs) as process:
              File "C:\\hostedtoolcache\\windows\\Python\\3.12.10\\x64\\Lib\\subprocess.py", line 1538, in _execute_child
                hp, ht, pid, tid = _winapi.CreateProcess(executable, args,
            FileNotFoundError: [WinError 2] The system cannot find the file specified

            FAIL python done in 30 s
            """;
        Why.Verdict v = one(log);
        says(v, "FileNotFoundError: [WinError 2]", "bench/smallest_first.py:47");
        check(v.first().context().contains("while handling: ModuleNotFoundError: No module named 'yaml'"), "the handled exception is named: " + v.first().context());
        check(!v.first().where().contains("subprocess"), "the standard library is not where");
    }

    /** Run 45237416665: four checks failed; the first is the error, the others are listed after it. */
    static void firstOfSeveralFailedChecks() {
        String log = gh("windows", "Offline checks", """
            FAIL python (5 s): python bench\\test_generated.py
            coverage/measures.json or coverage/roadmap.json has problems:
              step 87: id used twice
            the site was not built: coverage/ has problems (above)

            FAIL python (0 s): python bench\\test_measures.py
            Traceback (most recent call last):
              File "D:\\a\\minecraft-modding-tools\\minecraft-modding-tools\\bench\\test_measures.py", line 21, in check
                raise AssertionError(what)
            AssertionError: coverage files have problems:
              step 87: id used twice

            FAIL python (0 s): python bench\\test_source_ports.py
            Traceback (most recent call last):
              File "D:\\a\\minecraft-modding-tools\\minecraft-modding-tools\\bench\\source_ports.py", line 57, in <module>
                ROOT = exposure.ROOT
            AttributeError: module 'exposure' has no attribute 'ROOT'

            ##[error]Process completed with exit code 1.
            """);
        Why.Verdict v = one(log);
        says(v, "coverage/measures.json or coverage/roadmap.json has problems:", "bench/test_generated.py");
        check(v.first().context().contains("step 87: id used twice"), "the check's next lines are context: " + v.first().context());
        check(v.also().size() == 2, "the other failed checks are listed: " + v.also());
        check(v.also().get(1).message().startsWith("AttributeError: module 'exposure'"), "in order: " + v.also());
    }

    /** Run 45696592929: a check that prints its reason with no error word; its first line is the error and its script is where. */
    static void checkWithNoErrorShape() {
        String log = """
            ok   fast (12 s): java -jar build/distributions/mmt.jar fast --root .
            FAIL copies (46 s): /usr/bin/python3 bench/copies.py
            8 more copied lines than recorded. Keep the code in one place and call it from the other:
            tools/port/jar/Overrides.java:251-257 is tools/port/jar/Overrides.java:195-200
            ok   zip (3 s): python3 bench/test_zip.py
            """;
        says(one(log), "8 more copied lines than recorded", "bench/copies.py");
    }

    /** Runs 46044515406 and 45869915811: the self-test check timed out; mmt's "self-test: failed" and Receipt: lines are not the cause. */
    static void timeoutInsideCheck() {
        String log = gh("windows", "Offline checks", """
            FAIL self-test (166 s): java -jar build/distributions/mmt.jar self-test --root .
            self-test: failed
            Timed out after 120 seconds; log: .runs\\portable\\2026-11-27T17-58-51.291633600Z-522c97d0\\1-start-check-tests.log
            Receipt: .runs\\portable\\2026-11-27T17-58-51.291633600Z-522c97d0\\receipt.json
            ##[error]Process completed with exit code 1.
            ##[group]Run actions/upload-artifact@v4
            with:
              name: windows-runs
            ##[endgroup]
            """);
        Why.Verdict v = one(log);
        says(v, "Timed out after 120 seconds", "self-test check");
        check(v.first().context().stream().noneMatch(c -> c.startsWith("with:") || c.startsWith("Receipt:")), "the next step's script is not context: " + v.first().context());
    }

    /** A Gradle build: javac's error, not "> Task :compileJava FAILED" or "Execution failed for task". */
    static void javacUnderGradleWrapper() {
        String log = """
            > Task :compileJava FAILED
            /home/runner/work/minecraft-modding-tools/minecraft-modding-tools/.runs/sweep/clones/appleskin/src/main/java/squeek/appleskin/network/SyncHandler.java:5: error: cannot find symbol
            import net.minecraft.network.packet.s2c.play.CustomPayloadS2CPacket;
                                                          ^
              symbol:   class CustomPayloadS2CPacket
            1 error

            FAILURE: Build failed with an exception.

            * What went wrong:
            Execution failed for task ':compileJava' (registered by plugin class 'org.gradle.api.plugins.JavaBasePlugin').
            > Compilation failed; see the compiler output below.

            * Try:
            > Run with --stacktrace option to get the stack trace.

            BUILD FAILED in 14s
            """;
        Why.Verdict v = one(log);
        says(v, "error: cannot find symbol", ".runs/sweep/clones/appleskin/src/main/java/squeek/appleskin/network/SyncHandler.java:5");
        check(v.first().context().contains("import net.minecraft.network.packet.s2c.play.CustomPayloadS2CPacket;"), "the line javac points at is shown");
        check(v.also().stream().noneMatch(f -> f.message().contains("Execution failed")), "Gradle's task wrapper is never named: " + v.also());

        String resolve = """
            * What went wrong:
            Execution failed for task ':compileJava'.
            > Could not resolve all files for configuration ':compileClasspath'.
               > Could not find net.fabricmc.fabric-api:fabric-api:0.999.0+1.21.2.

            * Try:
            """;
        says(one(resolve), "Could not find net.fabricmc.fabric-api:fabric-api:0.999.0+1.21.2.", "");
    }

    /** ExecutionException and RuntimeException wrap the cause: the last Caused by is the error, its first frame of our code is where. */
    static void javaRootCauseUnderWrappers() {
        String log = """
            Exception in thread "main" java.util.concurrent.ExecutionException: java.lang.RuntimeException: port failed
            \tat java.base/java.util.concurrent.FutureTask.report(FutureTask.java:122)
            \tat java.base/java.util.concurrent.FutureTask.get(FutureTask.java:191)
            \tat Mmt.main(Mmt.java:412)
            Caused by: java.lang.RuntimeException: port failed
            \tat JarPort.run(JarPort.java:88)
            \t... 3 more
            Caused by: java.lang.IllegalStateException: no mapping for net/minecraft/class_1542
            \tat java.base/java.util.HashMap.get(HashMap.java:556)
            \tat org.gradle.internal.Something.call(Something.java:9)
            \tat Remapper.owner(Remapper.java:140)
            \tat JarPort.run(JarPort.java:80)
            \t... 3 more
            """;
        says(one(log), "java.lang.IllegalStateException: no mapping for net/minecraft/class_1542", "Remapper.java:140");
    }

    /** Game proof run 45016619480: Mixin's critical injection failure, its mixin and mod named, the loader's frames skipped. */
    static void mixinCrash() {
        String log = """
            [11:25:48] [main/ERROR]: Minecraft has crashed!
            net.fabricmc.loader.impl.FormattedException: java.lang.ExceptionInInitializerError
            \tat net.fabricmc.loader.impl.FormattedException.ofLocalized(FormattedException.java:63) ~[fabric-loader-0.20.1.jar:?]
            \tat net.fabricmc.loader.impl.game.minecraft.MinecraftGameProvider.launch(MinecraftGameProvider.java:519) ~[fabric-loader-0.20.1.jar:?]
            Caused by: java.lang.ExceptionInInitializerError
            \tat net.minecraft.class_5872.<clinit>(class_5872.java:9) ~[server-intermediary.jar:?]
            Caused by: org.spongepowered.asm.mixin.injection.throwables.InjectionError: Critical injection failure: Callback method onAiStepItemPickup(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;Ljava/util/List;Ljava/util/Iterator;Lnet/minecraft/class_1542;)V in openpartiesandclaims.fabric.mixins.json:optifine.breaks.MixinFabricMob from mod openpartiesandclaims failed injection check, (0/1) succeeded.
            \tat org.spongepowered.asm.mixin.injection.struct.InjectionInfo.postInject(InjectionInfo.java:526) ~[sponge-mixin-0.15.jar:?]
            \tat net.fabricmc.loader.impl.launch.knot.KnotClassDelegate.getPostMixinClassByteArray(KnotClassDelegate.java:441) ~[fabric-loader-0.20.1.jar:?]
            \t... 12 more
            """;
        Why.Verdict v = one(log);
        says(v, "Critical injection failure: Callback method onAiStepItemPickup(...) in openpartiesandclaims", "optifine.breaks.MixinFabricMob (mod openpartiesandclaims)");
        check(!v.first().message().contains("Lorg/spongepowered"), "a method descriptor is shortened: " + v.first().message());
    }

    /** A Minecraft crash report: its description and the exception under it. */
    static void crashReport() {
        String log = """
            ---- Minecraft Crash Report ----
            // Who set us up the TNT?

            Time: 2026-12-08 16:10:02
            Description: Ticking entity

            java.lang.NullPointerException: Cannot invoke "net.minecraft.world.entity.Entity.getX()" because "target" is null
            \tat com.example.zombies.ZombieBrain.tick(ZombieBrain.java:57)
            \tat net.minecraft.world.entity.Mob.serverAiStep(Mob.java:812)
            """;
        says(one(log), "Ticking entity: java.lang.NullPointerException: Cannot invoke", "ZombieBrain.java:57");
    }

    /** Run 45270433906: a step's own ##[error] annotation is the error; GitHub's exit-code ##[error] never is. */
    static void githubErrorAnnotation() {
        String log = gh("plan", "Plan the sweep", """
            ##[error]job update step actions/cache/restore@v4, entry fabric:1.16.3:1.16.4: cache key 'x,broken' holds a comma, which GitHub refuses
            ##[error]Process completed with exit code 1.
            """);
        says(one(log), "cache key 'x,broken' holds a comma", "");
    }

    /** Run 45241297625: a script that ends with its reason and no error shape; the line before GitHub's exit-code line is it. */
    static void lastLineBeforeExit() {
        String log = gh("plan", "Plan the sweep", """
            ##[group]Run python bench/cloud_plan.py
            python bench/cloud_plan.py
            ##[endgroup]
            UPDATES: fabric:1.18.1:1.18.2
            MODS: jecharacters,customskinloader
            no update of fabric:1.18.1:1.18.2 pins jecharacters (bench/exposure/mods/LOADER-FROM.json): the proof would start no game for it
            ##[error]Process completed with exit code 1.
            Post job cleanup.
            Cleaning up orphan processes
            """);
        Why.Verdict v = one(log);
        says(v, "no update of fabric:1.18.1:1.18.2 pins jecharacters", "");
        check(v.first().rank() == Why.WEAK, "only where output stopped, so it is the weakest kind of finding");
    }

    /** A log of only runner noise names no error: the Node.js 20 warning, cleanup, deprecation notes and passing checks are not one. */
    static void noiseIsNoError() {
        String log = gh("linux", "Post Run actions/checkout@v4", """
            ##[warning]Node.js 20 actions are deprecated. The following actions are running on Node.js 20 and may not work as expected: actions/checkout@v4.
            Post job cleanup.
            [command]/usr/bin/git version
            (node:2141) [DEP0040] DeprecationWarning: The `punycode` module is deprecated.
            Note: Some input files use unchecked or unsafe operations.
            ok   python (0 s): python bench/test_budgets.py  ok: nothing ignored under knowledge/
            61 of 61 checks passed
            Cleaning up orphan processes
            """);
        check(one(log).first() == null, "noise is no error: " + one(log).first());
        String wrapped = """
            ok   rules (2 s): python bench/rule_test.py  wrapScreenError(...) rule ok
            """;
        check(one(wrapped).first() == null, "a passing check's output that mentions an error is not one");
    }

    /** gh's log of a run with two failed jobs is read job by job. */
    static void jobsAreApart() {
        String log = gh("linux", "Offline checks", "FAIL copies (40 s): python3 bench/copies.py\n8 more copied lines than recorded.\n")
            + gh("windows", "Offline checks", "FAIL self-test (180 s): java -jar build/distributions/mmt.jar self-test --root .\nTimed out after 120 seconds\n");
        List<Why.Verdict> verdicts = Why.verdicts("run", log);
        check(verdicts.size() == 2, "one verdict per job: " + verdicts.size());
        says(verdicts.get(0), "8 more copied lines", "bench/copies.py");
        says(verdicts.get(1), "Timed out after 120 seconds", "self-test check");
    }

    /** A stand-in gh, a real process started as Why starts gh: it records the arguments it was handed, one file per call,
     * and answers the jobs query and a job's log as gh does. */
    static final String FAKE_GH = """
        import java.nio.file.*;
        import java.util.*;
        public class FakeGh {
            public static void main(String[] args) throws Exception {
                Path calls = Path.of(System.getProperty("calls"));
                Files.writeString(calls.resolve(System.nanoTime() + ".args"), String.join("\\u0000", args));
                if (args[0].equals("api")) {
                    System.out.println("111\\t1\\twindows\\tfailure");
                    System.out.println("222\\t1\\tlinux\\tsuccess");
                    System.out.println("333\\t2\\twindows\\ttimed_out");
                    return;
                }
                String job = args[Arrays.asList(args).indexOf("--job") + 1];
                String at = "\\t2026-12-10T00:33:05.9Z ";
                System.out.println("windows\\tOffline checks" + at + "FAIL self-test (181 s): java -jar build/distributions/mmt.jar self-test --root .");
                System.out.println("windows\\tOffline checks" + at + "Timed out after 120 seconds; log: .runs/portable/" + job + "/1-perf-tests.log");
            }
        }
        """;

    /** Run 48439566546 read on Windows: gh got the jobs filter with its double quotes stripped and could not parse it. Every
     * argument now reaches gh as written, the failed jobs (failure, timed_out) are read and the passed one is not, and an
     * argument holding a double quote is refused on every system, so Linux catches what only Windows broke. */
    static void githubRunThroughGh() throws Exception {
        Path folder = Files.createTempDirectory("mmt-why-gh");
        List<String> before = Why.GitHub.program;
        try {
            Path source = folder.resolve("FakeGh.java");
            Files.writeString(source, FAKE_GH);
            Path calls = Files.createDirectories(folder.resolve("calls"));
            String javaExe = ProcessHandle.current().info().command().orElse("java");
            Why.GitHub.program = List.of(javaExe, "-XX:TieredStopAtLevel=1", "-Dcalls=" + calls, source.toString());
            var out = new ByteArrayOutputStream();
            int exit = Why.run(new String[] {"48439566546"}, InputStream.nullInputStream(), new PrintStream(out, true, StandardCharsets.UTF_8));
            String said = out.toString(StandardCharsets.UTF_8);
            check(exit == 0, "a run with a failed job exits 0: " + said);
            check(said.contains("Timed out after 120 seconds") && said.contains("1-perf-tests.log"), "the job's timeout is the root cause: " + said);
            check(said.contains("job 111, attempt 1") && said.contains("job 333, attempt 2"), "failed and timed-out jobs are both read: " + said);
            check(!said.contains("job 222"), "a passed job is not read: " + said);

            List<String> api = null;
            try (var recorded = Files.list(calls)) {
                for (Path call : recorded.sorted().toList()) {
                    List<String> args = List.of(Files.readString(call).split("\u0000", -1));
                    if (args.get(0).equals("api")) api = args;
                }
            }
            List<String> sent = List.of("api", "repos/{owner}/{repo}/actions/runs/48439566546/jobs?filter=all&per_page=100", "--jq", Why.GitHub.JOBS);
            check(sent.equals(api), "gh got the jobs query exactly as written: " + api);

            boolean refused = false;
            try {
                Why.GitHub.gh("api", "x", "--jq", ".jobs[] | select(.conclusion==\"failure\")");
            } catch (IllegalArgumentException quoted) {
                refused = quoted.getMessage().contains("double quote");
            }
            check(refused, "an argument holding a double quote is refused before gh starts");
        } finally {
            Why.GitHub.program = before;
            try (var paths = Files.walk(folder)) {
                for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
            }
        }
    }

    /** The command: a file, a folder of logs, standard input, --json, and exit 0 found, 1 none, 2 unreadable. */
    static void readsFilesFoldersAndStandardInput() throws IOException {
        Path folder = Files.createTempDirectory("mmt-why");
        try {
            Files.writeString(folder.resolve("1-build.log"), "BUILD SUCCESSFUL in 3s\n");
            Files.createDirectories(folder.resolve("logs"));
            Files.writeString(folder.resolve("logs/2-start.log"), "[main/ERROR]: Mod jei requires minecraft 1.21.1\n");
            Files.write(folder.resolve("logs/game.jar"), new byte[] {80, 75, 3, 4, 0, 0});
            var out = new ByteArrayOutputStream();
            int exit = Why.run(new String[] {folder.toString()}, InputStream.nullInputStream(), new PrintStream(out, true, StandardCharsets.UTF_8));
            String said = out.toString(StandardCharsets.UTF_8);
            check(exit == 0 && said.startsWith("logs/2-start.log: [main/ERROR]: Mod jei requires minecraft 1.21.1"), "a folder names the log that failed: " + said);

            out.reset();
            exit = Why.run(new String[] {"-", "--json"}, new ByteArrayInputStream("ok\nE: nothing\nERROR: disk full\n".getBytes()), new PrintStream(out, true, StandardCharsets.UTF_8));
            said = out.toString(StandardCharsets.UTF_8);
            check(exit == 0 && said.contains("\"message\":\"ERROR: disk full\"") && said.startsWith("{\"target\":\"-\""), "--json on standard input: " + said);

            out.reset();
            exit = Why.run(new String[] {folder.resolve("1-build.log").toString()}, InputStream.nullInputStream(), new PrintStream(out, true, StandardCharsets.UTF_8));
            check(exit == 1 && out.toString(StandardCharsets.UTF_8).startsWith("mmt why: no error found"), "a passing log says so and exits 1: " + out);

            out.reset();
            exit = Why.run(new String[] {folder.resolve("missing.log").toString()}, InputStream.nullInputStream(), new PrintStream(out, true, StandardCharsets.UTF_8));
            check(exit == 2, "a missing file exits 2");
        } finally {
            try (var paths = Files.walk(folder)) {
                for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
            }
        }
    }
}
