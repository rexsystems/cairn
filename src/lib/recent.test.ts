import { describe, expect, it } from "vitest";
import { hideRecent, isHidden, pruneHiddenRecent, recentInstances } from "./recent";

const inst = (id: string, lastPlayed: number | null, created = 1) => ({ id, lastPlayed, created });

describe("recent instances", () => {
  const all = [inst("a", 50), inst("b", 40), inst("c", null, 30), inst("d", 20), inst("e", 10), inst("f", 5), inst("g", 1)];

  it("shows the five newest when nothing is hidden", () => {
    const { shown, hiddenCount } = recentInstances(all, {});
    expect(shown.map((i) => i.id)).toEqual(["a", "b", "c", "d", "e"]);
    expect(hiddenCount).toBe(0);
  });

  it("fills the gap with the next instance when one is hidden", () => {
    const hidden = hideRecent({}, all[1]);
    const { shown, hiddenCount } = recentInstances(all, hidden);
    expect(shown.map((i) => i.id)).toEqual(["a", "c", "d", "e", "f"]);
    expect(hiddenCount).toBe(1);
  });

  it("brings a hidden instance back once it is played again", () => {
    const hidden = hideRecent({}, all[0]);
    expect(isHidden(all[0], hidden)).toBe(true);
    expect(isHidden(inst("a", 99), hidden)).toBe(false);
  });

  it("prunes deleted and replayed instances", () => {
    const hidden = { a: 50, gone: 3, b: 10 };
    expect(pruneHiddenRecent(all, hidden)).toEqual({ a: 50 });
  });
});
