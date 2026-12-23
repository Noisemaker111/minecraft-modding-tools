import { describe, expect, test } from "bun:test";
import {
  compareBloodReplayRow,
  isDirectlyReplayableRow,
  parseBloodJvmResult,
  parseCallsTsv,
} from "./blood-replay.ts";

describe("blood-replay", () => {
  test("parses calls.tsv rows and filters directly replayable static calls", () => {
    const tsv = [
      "DispatchFixture\tvirtual\t(I)I\t7\t21\t-",
      "DispatchFixture\twideArguments\t(II)I\t7,-13\t224\t-",
      "StateFixture\tremainder\t(I)I\t0\tthrows:java/lang/ArithmeticException\ttrace:0",
      "Isolated\twriter\t(I)I\t7\t1\tfields:a=18",
    ].join("\n");
    const rows = parseCallsTsv(tsv);
    expect(rows).toHaveLength(4);
    expect(rows[1].inputs).toEqual(["7", "-13"]);
    expect(rows.map(isDirectlyReplayableRow)).toEqual([true, true, true, false]);
  });

  test("parses blood-jvm run-jar outputs and rejects mismatches / wrong exceptions", () => {
    const okInt = parseBloodJvmResult(
      "RESULT DispatchFixture.virtual(I)I => int(21) | aot=off aot_calls=0 interp=1 ops=12 | 0.2 ms",
      "",
      0,
    );
    expect(okInt).toMatchObject({ kind: "int", value: "21" });

    const row = parseCallsTsv("DispatchFixture\tvirtual\t(I)I\t7\t21\t-")[0];
    expect(compareBloodReplayRow(row, okInt).ok).toBe(true);
    expect(compareBloodReplayRow({ ...row, expected: "20" }, okInt).ok).toBe(false);

    const arith = parseBloodJvmResult("RUN_FAIL: Arithmetic(divide by zero)", "", 1);
    const throwRow = parseCallsTsv("StateFixture\tremainder\t(I)I\t0\tthrows:java/lang/ArithmeticException\ttrace:0")[0];
    expect(compareBloodReplayRow(throwRow, arith).ok).toBe(true);
    expect(compareBloodReplayRow({ ...throwRow, expected: "throws:java/lang/IllegalArgumentException" }, arith).ok).toBe(false);

    const uncaught = parseBloodJvmResult("RUN_FAIL: UncaughtException(java/lang/IllegalStateException: boom at pc=4)", "", 1);
    expect(uncaught).toMatchObject({ kind: "throws", value: "java/lang/IllegalStateException" });
  });
});
