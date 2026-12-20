import { describe, expect, it, vi } from "vitest";

vi.mock("../store", () => ({ useStore: () => ({}) }));

import { wantsCustomBar } from "./WindowBar";

describe("wantsCustomBar", () => {
  it("draws Cairn's bar for a frameless window on Windows and Linux", () => {
    expect(wantsCustomBar("linux", false)).toBe(true);
    expect(wantsCustomBar("windows", false)).toBe(true);
  });

  it("never adds a second bar when the system draws one", () => {
    expect(wantsCustomBar("linux", true)).toBe(false);
    expect(wantsCustomBar("windows", true)).toBe(false);
  });

  it("leaves macOS and unknown platforms alone", () => {
    expect(wantsCustomBar("osx", false)).toBe(false);
    expect(wantsCustomBar(undefined, false)).toBe(false);
  });
});
