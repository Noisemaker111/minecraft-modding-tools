import assert from "node:assert/strict";
import type { Session } from "./evidence.ts";

// The first state ID depends on the history of the window before recording.
// Preserve the full container, every subsequent change and all slot/cursor bytes.
export function menuSession(item: string, count: number, inputs: Session["inputs"],
  packets: string[][], decode: (response: string) => { window: number; revision: number; slots: string }): Session {
  const events: Session["events"] = [];
  let initial: number | undefined;
  let finalSlots = "";
  for (const [index, [request, response]] of packets.entries()) {
    const step = item + "/" + index;
    const {window, revision, slots} = decode(response);
    initial ??= revision;
    assert(slots.length > 0);
    events.push({step, direction:"serverbound", phase:"play", packet:"window_click", hex:request});
    events.push({step, direction:"clientbound", phase:"play", packet:"window_items", hex:slots,
      fields:{window, revisionDelta:revision - initial}});
    finalSlots = slots;
  }
  return {scenario:"inventory/" + item + "/" + count, version:"1.21.1", protocol:767, inputs, events, state:{finalSlots}};
}
