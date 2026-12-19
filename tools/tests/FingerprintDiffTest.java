import java.nio.file.*;
import java.util.*;

/**
 * fingerprint-diff leaves: unordered game facts (tags) stay sets, while lists under the explicit keys packets and
 * events are ordered sequences — a swap, a repeated packet and a nested plain string list all change the leaves,
 * in the plain comparison, in the fingerprint hash, across versions, and in perf-optimize's paired gate.
 */
public final class FingerprintDiffTest {

    static int checks;

    static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }

    static FingerprintDiff.Normaliser exact() {
        return new FingerprintDiff.Normaliser("exact", Set.of());
    }

    static boolean same(Map<String, Object> a, Map<String, Object> b) {
        return Boolean.TRUE.equals(FingerprintDiff.compare(a, b, exact()).get("same"));
    }

    /** One check whose failure is a behaviour change this file exists to catch, stated the way the diff would. */
    static void run() throws Exception {
        unorderedTagsStaySets();
        packetSwapAndRepeatDiffer();
        nestedPacketPairsAreOrdered();
        tickPacketsDoNotOverwriteEachOther();
        metadataNeverDropsOrderedPackets();
        acrossVersionsKeepsOrderedPackets();
        pairedGateComparesPacketOrder();
        System.out.println(checks + " fingerprint-diff checks passed (tags as sets; packets/events ordered, duplicates kept, never suppressed)");
    }

    public static void main(String[] args) throws Exception {
        run();
    }

    static void unorderedTagsStaySets() {
        Map<String, Object> tags = Json.map("registries", Json.map("tags", Json.map("minecraft:item", List.of("demo:a", "demo:b", "demo:c"))));
        Map<String, Object> reordered = Json.map("registries", Json.map("tags", Json.map("minecraft:item", List.of("demo:c", "demo:a", "demo:b"))));
        check(same(tags, reordered), "a tag list reordered is the same set of members");
        Map<String, Object> duplicated = Json.map("registries", Json.map("tags", Json.map("minecraft:item", List.of("demo:a", "demo:a", "demo:b", "demo:c"))));
        check(same(tags, duplicated), "a tag member listed twice is still the same set");
        check(FingerprintDiff.hash(tags).equals(FingerprintDiff.hash(reordered)), "reordering a tag set leaves the hash alone");
        Map<String, Object> memberDropped = Json.map("registries", Json.map("tags", Json.map("minecraft:item", List.of("demo:a", "demo:b"))));
        check(!same(tags, memberDropped), "a tag member dropped still differs: the set lost a member");
    }

    static void packetSwapAndRepeatDiffer() {
        Map<String, Object> packets = Json.map("packets", List.of("login", "keepalive", "login"));
        check(same(packets, Json.map("packets", List.of("login", "keepalive", "login"))), "the same packet sequence is the same behaviour");
        check(!same(packets, Json.map("packets", List.of("keepalive", "login", "login"))), "swapping two packets differs: order is behaviour");
        check(!same(packets, Json.map("packets", List.of("login", "keepalive"))), "a repeated packet dropped differs: duplicates are counted");
        check(!same(packets, Json.map("packets", List.of("login", "login", "keepalive"))), "moving the repeated packet differs");
        check(!FingerprintDiff.hash(packets).equals(FingerprintDiff.hash(Json.map("packets", List.of("keepalive", "login", "login")))),
            "the fingerprint hash sees a packet swap");
        Map<String, Object> events = Json.map("checkpoints", Json.map("100", Json.map("events", List.of("spawn", "tick", "spawn"))));
        check(same(events, Json.map("checkpoints", Json.map("100", Json.map("events", List.of("spawn", "tick", "spawn"))))),
            "the same nested event sequence is the same behaviour");
        check(!same(events, Json.map("checkpoints", Json.map("100", Json.map("events", List.of("tick", "spawn", "spawn"))))),
            "swapping nested events differs");
        // A packet field that is itself a plain string list stays ordered below the packets key.
        Map<String, Object> framed = Json.map("packets", List.of(Json.map("name", "window", "args", List.of("open", "data"))));
        Map<String, Object> framedSwapped = Json.map("packets", List.of(Json.map("name", "window", "args", List.of("data", "open"))));
        check(!same(framed, framedSwapped), "a plain string list nested inside a packet keeps its order");
    }

    /** The menu capture shape: cases, each with packets as pairs of plain strings (direction, payload). */
    static void nestedPacketPairsAreOrdered() {
        Map<String, Object> capture = Json.map("cases", List.of(Json.map("item", "oak_log", "packets",
            List.of(List.of("00ff", "0004"), List.of("00ff", "0006")))));
        Map<String, Object> swappedInside = Json.map("cases", List.of(Json.map("item", "oak_log", "packets",
            List.of(List.of("0004", "00ff"), List.of("00ff", "0006")))));
        check(same(capture, Json.map("cases", List.of(Json.map("item", "oak_log", "packets",
            List.of(List.of("00ff", "0004"), List.of("00ff", "0006")))))), "the same nested packet pairs are the same behaviour");
        check(!same(capture, swappedInside), "swapping the two strings inside one packet pair differs");
        Map<String, Object> pairsSwapped = Json.map("cases", List.of(Json.map("item", "oak_log", "packets",
            List.of(List.of("00ff", "0006"), List.of("00ff", "0004")))));
        check(!same(capture, pairsSwapped), "swapping two whole packets differs");
        Map<String, Object> pairRepeated = Json.map("cases", List.of(Json.map("item", "oak_log", "packets",
            List.of(List.of("00ff", "0004"), List.of("00ff", "0004")))));
        check(!same(capture, pairRepeated), "repeating one packet pair in place of another differs");
    }

    static void tickPacketsDoNotOverwriteEachOther() {
        Map<String, Object> ticked = Json.map("packets", List.of(
            Json.map("tick", 5, "name", "first"), Json.map("tick", 5, "name", "second")));
        Map<String, String> leaves = FingerprintDiff.flatten(ticked);
        check("first".equals(leaves.get("packets/0/name")) && "second".equals(leaves.get("packets/1/name")),
            "two packets at one tick keep separate leaves: " + leaves);
        check("5".equals(leaves.get("packets/0/tick")) && "5".equals(leaves.get("packets/1/tick")), "each ticked packet keeps its tick as a leaf");
        Map<String, Object> tickedSwapped = Json.map("packets", List.of(
            Json.map("tick", 5, "name", "second"), Json.map("tick", 5, "name", "first")));
        check(!same(ticked, tickedSwapped), "reordering two packets in one tick differs");
        // Outside an ordered key a repeated tick is disambiguated instead of overwritten, too.
        Map<String, Object> checkpoints = Json.map("checkpoints", List.of(
            Json.map("tick", 100, "state", "a"), Json.map("tick", 100, "state", "b")));
        Map<String, String> checkpointLeaves = FingerprintDiff.flatten(checkpoints);
        check(checkpointLeaves.values().contains("a") && checkpointLeaves.values().contains("b"),
            "two entries at one tick both survive flattening: " + checkpointLeaves);
    }

    static void metadataNeverDropsOrderedPackets() {
        Map<String, Object> a = Json.map("mode", "survival", "target", Json.map("packets", List.of("a", "b")));
        Map<String, Object> b = Json.map("mode", "creative", "target", Json.map("packets", List.of("b", "a")));
        Map<String, String> leaves = FingerprintDiff.flatten(a);
        check(leaves.containsKey("target/packets/0") && !leaves.containsKey("mode"),
            "metadata leaves are removed but the packet sequence inside them is kept: " + leaves);
        check(!same(a, b), "a packet swap inside metadata still differs");
        check(same(Json.map("mode", "survival", "packets", List.of("a")), Json.map("mode", "creative", "packets", List.of("a"))),
            "differing metadata alone is still not behaviour");
    }

    static void acrossVersionsKeepsOrderedPackets() {
        Map<String, Object> rules = Json.map("acrossVersions", Json.map("keep", List.of(), "renames", Json.map()));
        FingerprintDiff.Normaliser across = FingerprintDiff.Normaliser.across(rules, Set.of("demo"), "1 -> 2");
        Map<String, Object> a = Json.map("packets", List.of("demo:login", "demo:ping"));
        Map<String, Object> b = Json.map("packets", List.of("demo:ping", "demo:login"));
        check(!Boolean.TRUE.equals(FingerprintDiff.compare(a, b, across).get("same")),
            "across versions, no keep pattern naming packets does not drop a packet swap");
        check(Boolean.TRUE.equals(FingerprintDiff.compare(a, Json.map("packets", List.of("demo:login", "demo:ping")), across).get("same")),
            "across versions, the same packet sequence is the same behaviour");
    }

    static void pairedGateComparesPacketOrder() throws Exception {
        Path dir = Files.createTempDirectory("fingerprint-diff-gate-");
        Path base1 = dir.resolve("base1.json"), base2 = dir.resolve("base2.json"), cand = dir.resolve("cand.json");
        Map<String, Object> baseline = Json.map("packets", List.of("login", "keepalive", "login"), "note", "same");
        Json.save(base1, baseline);
        Json.save(base2, baseline);
        Json.save(cand, Json.map("packets", List.of("login", "keepalive", "login"), "note", "same"));
        check(Boolean.TRUE.equals(FingerprintDiff.gate(List.of(base1, base2), List.of(cand)).get("passed")),
            "a candidate with the paired baseline's packet order passes the gate");
        Json.save(cand, Json.map("packets", List.of("keepalive", "login", "login"), "note", "same"));
        Map<String, Object> swapped = FingerprintDiff.gate(List.of(base1, base2), List.of(cand));
        check(Boolean.FALSE.equals(swapped.get("passed")), "a candidate with swapped packets fails its paired gate: " + swapped.get("failures"));
        Json.save(cand, Json.map("packets", List.of("login", "keepalive"), "note", "same"));
        check(Boolean.FALSE.equals(FingerprintDiff.gate(List.of(base1, base2), List.of(cand)).get("passed")),
            "a candidate that drops a repeated packet fails its paired gate");
        // Baselines disagreeing on one packet position do not excuse a difference at another position.
        Json.save(base2, Json.map("packets", List.of("other", "keepalive", "login"), "note", "same"));
        Json.save(cand, Json.map("packets", List.of("login", "changed", "login"), "note", "same"));
        check(Boolean.FALSE.equals(FingerprintDiff.gate(List.of(base1, base2), List.of(cand)).get("passed")),
            "an unstable packet position never suppresses a different packet difference in the gate");
    }
}
