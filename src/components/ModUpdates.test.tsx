// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import type { NoVersion, UpdateCheck, UpdateInfo } from "../api";

const checkUpdates = vi.fn<(id: string) => Promise<UpdateCheck>>();
const applyUpdates = vi.fn(async (_id: string, _u: UpdateInfo[]) => ({ updated: 2, problems: [] as { title: string; message: string }[] }));
const toggleContent = vi.fn(async () => "x.disabled");
const toast = vi.fn();

vi.mock("../api", () => ({
  api: {
    checkUpdates: (id: string) => checkUpdates(id),
    applyUpdates: (id: string, u: UpdateInfo[]) => applyUpdates(id, u),
    toggleContent: (...a: unknown[]) => toggleContent(...(a as [])),
  },
}));
vi.mock("../store", () => ({ useStore: () => ({ toast }) }));

const { NoVersionNotice, VersionChangeDialog, targetLabel } = await import("./ModUpdates");

const upd = (title: string): UpdateInfo => ({ kind: "mods", fileName: `${title}.jar`, title, projectId: title, currentVersion: "1.0", newVersion: "2.0", newVersionId: "v2", source: "modrinth" });
const miss = (title: string, source: "modrinth" | "curseforge" = "modrinth"): NoVersion => ({ kind: "mods", fileName: `${title}.jar`, title, projectId: title, currentVersion: "1.0", source });

describe("mod updates", () => {
  afterEach(() => { cleanup(); vi.clearAllMocks(); });

  it("names the target", () => {
    expect(targetLabel("1.21.5", "fabric")).toBe("Minecraft 1.21.5 with Fabric");
    expect(targetLabel("1.21.5", "vanilla")).toBe("Minecraft 1.21.5");
  });

  it("lists mods without a version and disables them on request", async () => {
    const onDisabled = vi.fn();
    render(<NoVersionNotice instanceId="i" target="Minecraft 1.21.5 with Fabric" mods={[miss("Sodium"), miss("JEI", "curseforge")]} onDisabled={onDisabled} />);
    expect(screen.getByText("2 mods have no version for Minecraft 1.21.5 with Fabric")).toBeTruthy();
    expect(screen.getByText("Sodium")).toBeTruthy();
    expect(screen.getByText(/CurseForge/)).toBeTruthy();
    fireEvent.click(screen.getByText("Disable them"));
    await waitFor(() => expect(onDisabled).toHaveBeenCalled());
    expect(toggleContent).toHaveBeenCalledTimes(2);
    expect(toggleContent).toHaveBeenCalledWith("i", "mods", "Sodium.jar");
  });

  it("after a version change, updates what it can and keeps listing what has no version", async () => {
    checkUpdates.mockResolvedValue({ updates: [upd("Lithium"), upd("Iris")], noVersion: [miss("OldMod")] });
    const onChanged = vi.fn();
    render(<VersionChangeDialog instanceId="i" name="Survival" mcVersion="1.21.5" loader="fabric" onClose={() => {}} onChanged={onChanged} />);
    expect(await screen.findByText("1 mod has no version for Minecraft 1.21.5 with Fabric")).toBeTruthy();
    fireEvent.click(screen.getByText("Update 2 files"));
    await waitFor(() => expect(applyUpdates).toHaveBeenCalledWith("i", [upd("Lithium"), upd("Iris")]));
    expect(await screen.findByText("Updated 2 files")).toBeTruthy();
    expect(screen.getByText("OldMod")).toBeTruthy();
    expect(onChanged).toHaveBeenCalled();
    expect(screen.getByText("Done")).toBeTruthy();
  });

  it("says so when everything already fits", async () => {
    checkUpdates.mockResolvedValue({ updates: [], noVersion: [] });
    render(<VersionChangeDialog instanceId="i" name="Survival" mcVersion="1.21.5" loader="fabric" onClose={() => {}} onChanged={() => {}} />);
    expect(await screen.findByText("Everything in Survival already works with Minecraft 1.21.5 with Fabric.")).toBeTruthy();
  });
});
