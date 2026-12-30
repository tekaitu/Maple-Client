// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import type { InstalledMod, LibraryEntry, ModDetails, ModHit, ModVersion } from "../src/api/types";

vi.mock("../src/api/client", async () => {
  const { createApiMock, mockErrorMessage } = await import("./helpers/mockApi");
  return { api: createApiMock(), errorMessage: mockErrorMessage };
});
vi.mock("../src/core/notifications", () => ({ notify: vi.fn() }));

import { api } from "../src/api/client";
import { Markdown } from "../src/components/library/Markdown";
import { LibraryBrowser } from "../src/components/library/LibraryBrowser";
import { installSummary, matchInstalled, parseMarkdown, sideText, timeAgo } from "../src/core/library";
import { installedFor } from "../src/core/mods";
import { useModJobs } from "../src/hooks/useModJobs";
import { useModLibrary } from "../src/hooks/useModLibrary";

const mocked = vi.mocked(api);
const MC = "1.21.11";

const hit = (id: string, title: string, over: Partial<ModHit> = {}): ModHit => ({
  provider: "modrinth",
  id,
  title,
  description: `${title} does things`,
  author: "ana",
  downloads: 1_200_000,
  iconUrl: null,
  pageUrl: `https://modrinth.com/mod/${title.toLowerCase().replace(/ /g, "-")}`,
  followers: 3400,
  updated: "2026-12-01T00:00:00Z",
  ...over,
});
const version = (id: string, over: Partial<ModVersion> = {}): ModVersion => ({
  id,
  name: id,
  versionType: "release",
  downloads: 1,
  published: "2026-12-01T00:00:00Z",
  gameVersions: [MC],
  loaders: ["fabric"],
  ...over,
});
const entry = (fileName: string, over: Partial<LibraryEntry> = {}): LibraryEntry => ({
  fileName,
  projectId: null,
  versionId: null,
  versionName: null,
  update: null,
  neededBy: [],
  problems: [],
  ...over,
});
const details = (over: Partial<ModDetails> = {}): ModDetails => ({
  id: "sod",
  title: "Sodium",
  description: "Fast",
  body: "# About\n\nIt is **fast**.",
  author: "ana",
  downloads: 1,
  followers: 1,
  iconUrl: null,
  pageUrl: null,
  updated: null,
  published: null,
  license: "MIT",
  categories: ["optimization"],
  clientSide: "required",
  serverSide: "unsupported",
  gallery: [],
  gameVersions: [MC],
  loaders: ["fabric"],
  latest: version("v1"),
  fileName: "sodium.jar",
  fileSize: 1024 * 1024,
  dependencies: [],
  ...over,
});

function Harness({ blocked = null, profileId = "a", need = () => undefined }: { blocked?: string | null; profileId?: string; need?: (l: string) => void }) {
  const library = useModLibrary(MC, profileId || undefined, !blocked);
  const jobs = useModJobs(MC, profileId || undefined, library);
  return (
    <LibraryBrowser
      kind="mod"
      version={MC}
      profileId={profileId || undefined}
      compat={{ minecraft: MC, loader: "fabric", instanceName: "PvP" }}
      library={library}
      jobs={jobs}
      blocked={blocked}
      onNeedInstance={need}
    />
  );
}
const installed = (mods: InstalledMod[], entries: LibraryEntry[]) => {
  mocked.listMods.mockResolvedValue(mods);
  mocked.modLibraryState.mockResolvedValue({ online: true, message: null, checked: true, mods: entries });
};

afterEach(cleanup);
beforeEach(() => {
  vi.resetAllMocks();
  installed([], []);
  mocked.searchMods.mockResolvedValue({ hits: [hit("sod", "Sodium"), hit("lit", "Lithium")], total: 2 });
  mocked.modDetails.mockResolvedValue(details());
  mocked.modInstallPlan.mockResolvedValue({ items: [], present: [], enable: [], conflicts: [] });
});

describe("mod library", () => {
  it("never lets a slow answer replace a newer one", async () => {
    let slow: (v: { hits: ModHit[]; total: number }) => void = () => undefined;
    render(<Harness />);
    await screen.findByRole("heading", { name: "Sodium" });
    mocked.searchMods.mockImplementation((_p, query) =>
      query === "a" ? new Promise((done) => (slow = done)) : Promise.resolve({ hits: [hit("new", "Newer")], total: 1 }),
    );
    const box = screen.getByLabelText("Search mods");
    fireEvent.change(box, { target: { value: "a" } });
    fireEvent.submit(screen.getByRole("search"));
    fireEvent.change(box, { target: { value: "ab" } });
    fireEvent.submit(screen.getByRole("search"));
    expect(await screen.findByRole("heading", { name: "Newer" })).toBeTruthy();
    slow({ hits: [hit("old", "Older")], total: 1 });
    await new Promise((done) => setTimeout(done, 20));
    expect(screen.queryByRole("heading", { name: "Older" })).toBeNull();
    expect(screen.queryByRole("status", { name: "Searching" })).toBeNull();
  });

  it("asks once for quick typing and not again for a page it already has", async () => {
    render(<Harness />);
    await screen.findByRole("heading", { name: "Sodium" });
    const box = screen.getByLabelText("Search mods");
    for (const value of ["s", "so", "sod", "sodi"]) fireEvent.change(box, { target: { value } });
    await waitFor(() => expect(mocked.searchMods).toHaveBeenLastCalledWith("modrinth", "sodi", MC, 0));
    expect(mocked.searchMods).toHaveBeenCalledTimes(2);
    fireEvent.click(await screen.findByRole("button", { name: "Clear filters" }));
    await new Promise((done) => setTimeout(done, 300));
    expect(mocked.searchMods).toHaveBeenCalledTimes(2);
  });

  it("knows installed mods by their file, not by a similar name, and offers the update", async () => {
    installed(
      [
        { fileName: "my speed mod.jar", size: 1, name: "Something", id: "x" },
        { fileName: "sodium-extra.jar", size: 1, name: "Sodium Extra", id: "sodium-extra" },
      ],
      [
        entry("my speed mod.jar", { projectId: "lit", versionId: "l1", versionName: "1.0", update: version("l2") }),
        entry("sodium-extra.jar", { projectId: "extra" }),
      ],
    );
    mocked.installModVersion.mockResolvedValue({ installed: ["lithium.jar"], present: [], removed: ["my speed mod.jar"] });
    render(<Harness />);
    fireEvent.click(await screen.findByRole("button", { name: "Update Lithium" }));
    await waitFor(() => expect(mocked.installModVersion).toHaveBeenCalledWith("lit", "l2", MC, "a", ["my speed mod.jar"]));
    // Sodium Extra is installed, Sodium is not.
    expect(screen.getByRole("button", { name: "Install Sodium" })).toBeTruthy();
  });

  it("shows a failed install at its own card while others go on", async () => {
    mocked.installMod.mockImplementation((_p, id) =>
      id === "sod" ? Promise.reject(new Error("Sodium does not work together with OptiFabric.")) : Promise.resolve({ installed: ["l.jar"], present: [] }),
    );
    render(<Harness />);
    fireEvent.click(await screen.findByRole("button", { name: "Install Sodium" }));
    fireEvent.click(screen.getByRole("button", { name: "Install Lithium" }));
    const alert = await screen.findByRole("alert");
    expect(alert.textContent).toContain("OptiFabric");
    expect(alert.closest("li")?.querySelector("h3")?.textContent).toBe("Sodium");
    await waitFor(() => expect(mocked.installMod).toHaveBeenCalledWith("modrinth", "lit", MC, "a"));
  });

  it("cannot install when mods cannot run, and asks for an instance when there is none", async () => {
    const { unmount } = render(<Harness blocked="Mods need Fabric." />);
    const button = (await screen.findByRole("button", { name: "Install Sodium" })) as HTMLButtonElement;
    expect(button.disabled).toBe(true);
    expect(button.title).toBe("Mods need Fabric.");
    unmount();
    const need = vi.fn();
    render(<Harness profileId="" need={need} />);
    fireEvent.click(await screen.findByRole("button", { name: "Install Sodium" }));
    expect(need).toHaveBeenCalledWith("Sodium");
    expect(mocked.installMod).not.toHaveBeenCalled();
  });

  it("says in the details what comes along, and refuses what does not fit", async () => {
    mocked.modInstallPlan.mockResolvedValue({
      items: [
        { projectId: "sod", title: "Sodium", versionName: "1", size: 1, required: false, replaces: [] },
        { projectId: "api", title: "Fabric API", versionName: "1", size: 2 * 1024 * 1024, required: true, replaces: [] },
      ],
      present: [],
      enable: [],
      conflicts: [],
    });
    render(<Harness />);
    fireEvent.click(await screen.findByRole("button", { name: "Sodium" }));
    let dialog = await screen.findByRole("dialog", { name: "Sodium" });
    expect(await within(dialog).findByText("Also installs")).toBeTruthy();
    expect(within(dialog).getByText("Fabric API")).toBeTruthy();
    expect(within(dialog).getByText("Works on every server")).toBeTruthy();
    expect((within(dialog).getByRole("button", { name: "Install" }) as HTMLButtonElement).disabled).toBe(false);
    fireEvent.keyDown(window, { key: "Escape" });
    expect(screen.queryByRole("dialog")).toBeNull();

    mocked.modDetails.mockResolvedValue(details({ id: "lit", title: "Lithium", latest: null }));
    fireEvent.click(screen.getByRole("button", { name: "Lithium" }));
    dialog = await screen.findByRole("dialog", { name: "Lithium" });
    expect(await within(dialog).findByText(`There is no version for Minecraft ${MC} with Fabric.`)).toBeTruthy();
    expect((within(dialog).getByRole("button", { name: "Install" }) as HTMLButtonElement).disabled).toBe(true);
  });

  it("names a known conflict before anything is downloaded", async () => {
    mocked.modInstallPlan.mockResolvedValue({ items: [], present: [], enable: [], conflicts: ["Sodium does not work together with X."] });
    render(<Harness />);
    fireEvent.click(await screen.findByRole("button", { name: "Sodium" }));
    const dialog = await screen.findByRole("dialog", { name: "Sodium" });
    expect(await within(dialog).findByText("Sodium does not work together with X.")).toBeTruthy();
    expect((within(dialog).getByRole("button", { name: "Install" }) as HTMLButtonElement).disabled).toBe(true);
  });

  it("asks again before removing a mod that others need", async () => {
    installed([{ fileName: "sodium.jar", size: 1, name: "Sodium" }], [entry("sodium.jar", { projectId: "sod", neededBy: ["Iris"] })]);
    render(<Harness />);
    fireEvent.click(await screen.findByRole("button", { name: "Sodium is installed" }));
    const dialog = await screen.findByRole("dialog", { name: "Sodium" });
    fireEvent.click(within(dialog).getByRole("button", { name: "Remove" }));
    expect(within(dialog).getByRole("alert").textContent).toContain("Iris needs this mod");
    expect(mocked.removeMod).not.toHaveBeenCalled();
    fireEvent.click(within(dialog).getByRole("button", { name: "Remove anyway" }));
    await waitFor(() => expect(mocked.removeMod).toHaveBeenCalledWith(MC, "sodium.jar", "a"));
  });

  it("offers another try when the site cannot be reached", async () => {
    mocked.searchMods.mockRejectedValueOnce(new Error("Could not connect."));
    render(<Harness />);
    expect((await screen.findByRole("alert")).textContent).toContain("Could not connect.");
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));
    expect(await screen.findByRole("heading", { name: "Sodium" })).toBeTruthy();
  });
});

describe("library helpers", () => {
  it("does not take one mod for another with a longer name", () => {
    const mods = [{ fileName: "sodium-extra-0.6.jar", size: 1, name: "Sodium Extra", id: "sodium-extra" }];
    expect(installedFor(hit("sod", "Sodium"), mods)).toBeNull();
    expect(installedFor(hit("ex", "Sodium Extra"), mods)).toBe(mods[0]);
    const bare = [{ fileName: "sodium-fabric-0.6.jar", size: 1 }, { fileName: "sodium-0.6.jar", size: 1 }];
    expect(installedFor(hit("sod", "Sodium"), bare)).toBe(bare[1]);
    // A file the site knows as something else is never guessed.
    const known = new Map([["sodium-0.6.jar", entry("sodium-0.6.jar", { projectId: "fork" })]]);
    expect(matchInstalled(hit("sod", "Sodium"), bare, known)).toBeNull();
  });

  it("keeps the words of a project page and none of its markup", () => {
    const blocks = parseMarkdown(
      '<h1 align="center">Hi</h1>\n<script>alert(1)</script>\n![logo](https://x/y.png)\nSee [the wiki](https://x) &amp; **more**\n\n- one\n- two\n\n| a | b |\n|---|---|\n\n```\n<b>\n```',
    );
    expect(blocks).toEqual([
      { kind: "heading", level: 1, text: "Hi" },
      { kind: "text", text: "See the wiki & **more**" },
      { kind: "list", ordered: false, items: ["one", "two"] },
      { kind: "code", text: "<b>" },
    ]);
  });

  it("writes times, sides and results in plain words", () => {
    const now = Date.parse("2026-12-29T12:00:00Z");
    expect(timeAgo("2026-12-29T11:59:50Z", now)).toBe("just now");
    expect(timeAgo("2026-12-29T09:00:00Z", now)).toBe("3 hours ago");
    expect(timeAgo("2026-12-28T10:00:00Z", now)).toBe("1 day ago");
    expect(timeAgo("2026-08-29T10:00:00Z", now)).toBe("4 months ago");
    expect(timeAgo("2024-06-29T10:00:00Z", now)).toBe("2 years ago");
    expect(timeAgo("nonsense", now)).toBe("");
    expect(sideText("required", "required")).toBe("The server needs it too");
    expect(sideText(null, "required")).toBeNull();
    expect(installSummary("A", { installed: ["a", "b"], present: [], enabled: ["c"] })).toBe(
      "A is installed, with 1 other mod it needs. One mod it needs was switched on.",
    );
  });
});

describe("a mod's description", () => {
  it("shows words between underscores in italics, and leaves names with underscores alone", () => {
    const { container } = render(<Markdown source={"Put it into your _mods folder_, not my_old_mods."} />);
    expect(container.querySelector("em")?.textContent).toBe("mods folder");
    expect(container.textContent).toBe("Put it into your mods folder, not my_old_mods.");
  });
});
