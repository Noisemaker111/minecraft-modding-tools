/**
 * Two observation streams from the same rewritten classes, compared in order until the first difference that matters.
 *
 * Lines are `mmt KIND I<site> VALUE` (anything before `mmt` is ignored). Differences that are not Blood bugs are
 * tolerated and counted: clocks, identity hashes and the like (their values), hashCode/equals callbacks a different
 * collection makes (skipped), and a whole frame one side ran that the other did not at that point (class
 * initialization order, callbacks).
 */
export interface Site {
  kind: "m" | "r" | "c";
  where: string;
  what: string;
  line: number;
}

export interface Event {
  kind: "e" | "x" | "v" | "r" | "c";
  site: number;
  value: string;
  depth: number;
}

export function parseSites(text: string): Map<number, Site> {
  const sites = new Map<number, Site>();
  for (const line of text.split("\n")) {
    if (!line) continue;
    const [id, kind, where, what, at] = line.split("\t");
    sites.set(Number(id), { kind: kind as Site["kind"], where, what, line: Number(at) });
  }
  return sites;
}

const CALLBACK = /\.(hashCode\(\)I|equals\(Ljava\/lang\/Object;\)Z)$/;

/** Frames are tracked so a callback's own events can be dropped and a skipped frame skipped whole. */
export function* events(lines: Iterable<string>, sites: Map<number, Site>): Generator<Event> {
  const frames: number[] = [];
  let muted = 0; // depth of the outermost hashCode/equals frame, 0 when not inside one
  const methodOf = new Map<string, number>();
  for (const [id, site] of sites) if (site.kind === "m") methodOf.set(site.where, id);
  for (const raw of lines) {
    const at = raw.indexOf("mmt ");
    if (at < 0) continue;
    const m = raw.slice(at + 4).match(/^([exvrc])\S* I(\d+) ?(.*)$/s);
    if (!m) continue;
    const kind = m[1] as Event["kind"];
    const site = Number(m[2]);
    let depth = frames.length;
    if (kind === "e") {
      frames.push(site);
      depth = frames.length;
      if (!muted && CALLBACK.test(sites.get(site)?.where ?? "")) muted = depth;
    } else if (kind === "x") {
      const i = frames.lastIndexOf(site);
      if (i >= 0) frames.length = i;
      depth = i + 1;
    } else if (kind === "c") {
      // An exception unwound to this method without the frames between returning.
      const method = methodOf.get(sites.get(site)?.where ?? "");
      const i = method === undefined ? -1 : frames.lastIndexOf(method);
      if (i >= 0) frames.length = i + 1;
      depth = frames.length;
    }
    const inside = muted > 0 && depth >= muted;
    if (muted > 0 && frames.length < muted) muted = 0;
    if (!inside) yield { kind, site, value: m[3], depth };
  }
}

/** Results that legitimately differ between two runs or two VMs. */
export function unstable(what: string): boolean {
  if (what.endsWith(".hashCode()I")) return !what.startsWith("java/lang/String.");
  return /^java\/lang\/System\.(nanoTime|currentTimeMillis|identityHashCode|getenv|getProperty)|^java\/util\/(Random|SplittableRandom|concurrent\/ThreadLocalRandom)\.next|^java\/util\/UUID\.randomUUID|^java\/lang\/Runtime\.(availableProcessors|freeMemory|totalMemory|maxMemory)|^java\/lang\/Thread\.(getId|threadId)\(|^java\/time\/[A-Za-z]+\.now\(|\.(getMeasuringTimeNano|getNanos|getMillis)\(\)J$/.test(what);
}

const JDK = /^o(java|javax|jdk|sun|com\/sun)\//;

/** `o` alone is an object whose class only the other VM knows (a Blood shim, a platform class, a lambda). */
function canonical(value: string): string {
  if (value.startsWith("o")) return JDK.test(value) || value.includes("$$Lambda") || value.includes("/0x") ? "o" : value;
  if (value.startsWith("s")) return value.slice(0, 160).replace(/@[0-9a-f]{4,}|\$\$Lambda[^ ,\]]*/g, "@?");
  return value;
}

export function sameValue(a: string, b: string): boolean {
  const x = canonical(a);
  const y = canonical(b);
  if (x === y) return true;
  return (x === "o" && /^[ob]/.test(y)) || (y === "o" && /^[ob]/.test(x));
}

export function same(a: Event, b: Event, sites: Map<number, Site>): boolean {
  if (a.kind !== b.kind || a.site !== b.site) return false;
  if (a.kind === "r" && unstable(sites.get(a.site)?.what ?? "")) return true;
  // Which exception was caught matters even when it is the platform's own class.
  if (a.kind === "c" && a.value !== "o" && b.value !== "o") return a.value === b.value;
  return sameValue(a.value, b.value);
}

class Peekable {
  private ahead: Event[] = [];
  constructor(private source: Iterator<Event>) {}
  peek(n = 0): Event | undefined {
    while (this.ahead.length <= n) {
      const next = this.source.next();
      if (next.done) return undefined;
      this.ahead.push(next.value);
    }
    return this.ahead[n];
  }
  take(): Event | undefined {
    const e = this.peek();
    this.ahead.shift();
    return e;
  }
}

export interface Divergence {
  /** value: same call, different result. path: different next step. stopped: Blood's stream ended first. */
  kind: "value" | "path" | "stopped";
  hotspot: Event | null;
  blood: Event | null;
  /** The call Blood was making when the streams parted, with HotSpot's result for it. */
  call: Event | null;
}

export interface Comparison {
  divergence: Divergence | null;
  agreed: number;
  last: Event[];
  skew: string[];
  skewCount: number;
  /** HotSpot's stream ran out first: its trace was cut too short to judge the rest. */
  hotspotShort: boolean;
}

/** How many events of a frame one side ran alone may be skipped to find the other side's next event again. */
const SKIP = 2_000_000;

export function compare(hotspot: Iterable<string>, blood: Iterable<string>, sites: Map<number, Site>): Comparison {
  const a = new Peekable(events(hotspot, sites));
  const b = new Peekable(events(blood, sites));
  const last: Event[] = [];
  const skew: string[] = [];
  let agreed = 0;
  let skewCount = 0;
  const done = (divergence: Divergence | null, hotspotShort = false): Comparison => ({ divergence, agreed, last, skew, skewCount, hotspotShort });

  /** `side` entered a frame the other has not: drop it if the streams meet again right after it. */
  const skip = (side: Peekable, other: Event, name: string): boolean => {
    const first = side.peek();
    if (!first || first.kind !== "e") return false;
    let n = 1;
    for (; n < SKIP; n++) {
      const e = side.peek(n);
      if (!e) return false;
      if (e.depth < first.depth || (e.kind === "x" && e.depth === first.depth)) {
        if (e.kind === "x") n++;
        break;
      }
    }
    const after = side.peek(n);
    if (!after || !same(after, other, sites)) return false;
    skewCount++;
    if (skew.length < 20) skew.push(`${name} alone ran ${sites.get(first.site)?.where} (${n} events) after ${agreed} agreed`);
    for (let i = 0; i < n; i++) side.take();
    return true;
  };

  /** HotSpot's next result at or above the depth where the streams last agreed: the call still running there. */
  const running = (): Event | null => {
    const depth = last.at(-1)?.depth ?? 0;
    for (let n = 0; n < SKIP; n++) {
      const e = a.peek(n);
      if (!e) return null;
      if ((e.kind === "r" || e.kind === "v") && e.depth <= depth) return e;
    }
    return null;
  };

  for (;;) {
    const x = a.peek();
    const y = b.peek();
    if (!y) return done(x ? { kind: "stopped", hotspot: x, blood: null, call: running() } : null);
    if (!x) return done(null, true);
    if (same(x, y, sites)) {
      a.take();
      b.take();
      agreed++;
      last.push(x);
      if (last.length > 12) last.shift();
      continue;
    }
    if (x.kind === y.kind && x.site === y.site) return done({ kind: "value", hotspot: x, blood: y, call: x.kind === "r" ? x : null });
    if (skip(a, y, "HotSpot") || skip(b, x, "Blood")) continue;
    return done({ kind: "path", hotspot: x, blood: y, call: running() });
  }
}

export function describe(e: Event | null, sites: Map<number, Site>): string {
  if (!e) return "nothing more (the run ended)";
  const s = sites.get(e.site);
  const at = s ? `${s.where.replace(/\(.*/, "")}${s.line ? ":" + s.line : ""}` : `site ${e.site}`;
  const value = e.value ? ` = ${e.value.slice(0, 160)}` : "";
  if (e.kind === "e") return `enters ${s?.where ?? at}`;
  if (e.kind === "x") return `returns from ${s?.where ?? at}`;
  if (e.kind === "c") return `catches${value} in ${at}`;
  return `${at} calls ${s?.what ?? "?"}${e.kind === "v" ? " and it returns" : value}`;
}
