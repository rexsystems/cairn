/** Recent instances in the sidebar, with the ones the user hid taken out. */

const KEY = "cairn.hiddenRecent";

export interface RecentLike { id: string; lastPlayed?: number | null; created: number }

/** Instance id -> its last-played time when it was hidden. */
export type HiddenRecent = Record<string, number>;

const stamp = (i: RecentLike) => i.lastPlayed ?? i.created;

export function loadHiddenRecent(): HiddenRecent {
  try {
    const v = JSON.parse(localStorage.getItem(KEY) ?? "{}");
    return v && typeof v === "object" && !Array.isArray(v) ? v : {};
  } catch { return {}; }
}

export function saveHiddenRecent(h: HiddenRecent) {
  try { localStorage.setItem(KEY, JSON.stringify(h)); } catch { /* Session only */ }
}

/** Hidden until it is played again: a newer last-played time brings it back. */
export function isHidden(i: RecentLike, hidden: HiddenRecent): boolean {
  const at = hidden[i.id];
  return at !== undefined && stamp(i) <= at;
}

export function hideRecent(hidden: HiddenRecent, i: RecentLike): HiddenRecent {
  return { ...hidden, [i.id]: stamp(i) };
}

/** The newest `n` instances that are not hidden, plus how many existing ones are hidden. */
export function recentInstances<T extends RecentLike>(all: T[], hidden: HiddenRecent, n = 5): { shown: T[]; hiddenCount: number } {
  const sorted = [...all].sort((a, b) => stamp(b) - stamp(a));
  const shown = sorted.filter((i) => !isHidden(i, hidden)).slice(0, n);
  return { shown, hiddenCount: sorted.filter((i) => isHidden(i, hidden)).length };
}

/** Drops entries for deleted instances and ones played since, so the store stays small. */
export function pruneHiddenRecent(all: RecentLike[], hidden: HiddenRecent): HiddenRecent {
  const out: HiddenRecent = {};
  for (const i of all) if (isHidden(i, hidden)) out[i.id] = hidden[i.id];
  return out;
}
