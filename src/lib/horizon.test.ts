import { describe, expect, it } from "vitest";
import { horizonSupported } from "./horizon";

describe("horizonSupported", () => {
  it("allows only vanilla on the version Horizon plays", () => {
    expect(horizonSupported("vanilla", "26.4.1", "26.4.1")).toBe(true);
    expect(horizonSupported("vanilla", "26.3", "26.4.1")).toBe(false);
    expect(horizonSupported("fabric", "26.4.1", "26.4.1")).toBe(false);
  });
});
