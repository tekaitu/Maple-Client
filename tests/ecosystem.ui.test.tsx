// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { HomeLayoutEditor } from "../src/components/HomeLayoutEditor";
import { DownloadCenter } from "../src/components/DownloadCenter";
import { SkinLoadoutsPanel } from "../src/components/SkinLoadoutsPanel";
import { FriendsEcosystemPanel } from "../src/components/FriendsEcosystemPanel";
import { NotificationBell } from "../src/components/NotificationBell";
import { InstanceLibraryTools } from "../src/components/InstanceLibraryTools";
import { recordDownloadJob, clearDownloadHistory } from "../src/core/downloads";
import { notify, resetNotifications } from "../src/core/notifications";
import { I18nProvider } from "../src/i18n";
import { updateInstanceMeta } from "../src/core/instanceMeta";
import type { AppData } from "../src/hooks/useAppData";
import type { InstanceView } from "../src/api/types";

function mockInstance(id: string, name: string, mc = "1.21.11"): InstanceView {
  return {
    id,
    name,
    minecraft: mc,
    loader: "fabric",
    loaderVersion: "0.17.0",
    icon: 0,
    javaPath: null,
    memoryMb: 4096,
    gameDir: `/tmp/${id}`,
    customGameDir: false,
    jvmArgs: "",
    lastPlayed: 0,
    modCount: 2,
    javaMajor: 21,
    clonedFrom: null,
    optifine: null,
    playTimeMs: 0,
  };
}

function minimalAppData(instances: InstanceView[], selected: InstanceView | null): AppData {
  return {
    instances: { status: "ready", data: instances },
    selection: {
      instance: selected,
      version: selected?.minecraft ?? "1.21.11",
      loader: selected?.loader ?? "fabric",
      versions: ["1.21.11"],
      selectInstance: vi.fn(),
      setVersion: vi.fn(),
      setLoader: vi.fn(),
    },
    game: {
      status: { installed: true, minecraft: "1.21.11", loader: "0.17.0" },
      run: { phase: "idle" },
      installer: { phase: "idle" },
      launched: null,
      play: vi.fn(),
      stop: vi.fn(),
      install: vi.fn(),
      cancelInstall: vi.fn(),
      openLog: vi.fn(),
      openCrash: vi.fn(),
      dismissRun: vi.fn(),
    },
    installer: {
      state: { phase: "idle" },
      start: vi.fn(),
      cancel: vi.fn(),
    },
    java: { status: "ready", data: { selected: { major: 21, path: "/java", version: "21" }, found: [], searched: [] } },
    settings: { status: "ready", data: { settings: { version: 2, memoryMb: 4096, gameDir: "/tmp", windowWidth: 1280, windowHeight: 720, jvmArgs: "", reduceMotion: false, msClientId: null, language: "en" }, writable: true, path: "/settings.json" } },
    account: { state: { phase: "signedOut" } },
    maple: { snapshot: null },
    app: { status: "ready", data: { version: "1.0.0" } },
    reloadInstances: vi.fn(),
    reloadJava: vi.fn(),
    applySettings: vi.fn(),
  } as unknown as AppData;
}

beforeEach(() => {
  window.localStorage.clear();
  resetNotifications();
  clearDownloadHistory();
});

afterEach(() => {
  cleanup();
});

describe("Ecosystem UI polish, keyboard UX, confirmations, and localization", () => {
  it("HomeLayoutEditor closes on Escape, saves on Enter, and requires two-step confirm for reset/delete", () => {
    const onClose = vi.fn();
    render(
      <I18nProvider initialLanguage="en">
        <HomeLayoutEditor open onClose={onClose} />
      </I18nProvider>,
    );

    const nameInput = screen.getByPlaceholderText(/Layout name/i);
    fireEvent.change(nameInput, { target: { value: "PvP Minimal" } });
    fireEvent.submit(nameInput.closest("form")!);
    expect(screen.getByText(/Saved layout “PvP Minimal”/i)).toBeTruthy();
    expect(screen.getByText("PvP Minimal")).toBeTruthy();

    // Two-step delete
    fireEvent.click(screen.getByRole("button", { name: /^Delete$/i }));
    expect(screen.getByRole("button", { name: /Confirm delete/i })).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: /Confirm delete/i }));
    expect(screen.queryByText("PvP Minimal")).toBeNull();

    // Two-step reset
    fireEvent.click(screen.getByRole("button", { name: /Restore default/i }));
    expect(screen.getByRole("button", { name: /Confirm reset/i })).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: /Confirm reset/i }));
    expect(screen.getByText(/Default Home layout restored/i)).toBeTruthy();

    // Escape closes
    fireEvent.keyDown(window, { key: "Escape" });
    expect(onClose).toHaveBeenCalledTimes(1);
  });

  it("DownloadCenter closes on Escape and confirms before clearing history", () => {
    recordDownloadJob({
      kind: "game",
      title: "Minecraft 1.21.11",
      detail: "Verified",
      status: "done",
      percent: 100,
      startedAt: Date.now() - 5000,
      finishedAt: Date.now(),
    });
    const onClose = vi.fn();
    const data = minimalAppData([], null);

    render(
      <I18nProvider initialLanguage="en">
        <DownloadCenter open onClose={onClose} data={data} />
      </I18nProvider>,
    );

    expect(screen.getByText("Minecraft 1.21.11")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: /Clear history/i }));
    expect(screen.getByRole("button", { name: /Confirm clear/i })).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: /Confirm clear/i }));
    expect(screen.queryByText("Minecraft 1.21.11")).toBeNull();

    fireEvent.keyDown(window, { key: "Escape" });
    expect(onClose).toHaveBeenCalledTimes(1);
  });

  it("SkinLoadoutsPanel saves on Enter with feedback and requires two-step confirm to delete", () => {
    render(
      <I18nProvider initialLanguage="en">
        <SkinLoadoutsPanel skins={[]} selectedSkin={null} ownedCosmetics={[]} onSelectSkin={vi.fn()} />
      </I18nProvider>,
    );

    const input = screen.getByPlaceholderText(/Loadout name/i);
    fireEvent.change(input, { target: { value: "Tournament Fit" } });
    fireEvent.submit(input.closest("form")!);
    expect(screen.getByText(/Saved loadout “Tournament Fit”/i)).toBeTruthy();
    expect(screen.getByText("Tournament Fit")).toBeTruthy();

    fireEvent.click(screen.getByRole("button", { name: /^Delete$/i }));
    expect(screen.getByRole("button", { name: /Confirm delete/i })).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: /Confirm delete/i }));
    expect(screen.queryByText("Tournament Fit")).toBeNull();
  });

  it("InstanceLibraryTools syncs metadata drafts when switching instances", async () => {
    const instA = mockInstance("a", "Survival A");
    const instB = mockInstance("b", "PvP B");
    updateInstanceMeta("a", { description: "Base survival world", tags: ["survival"], notes: "note A" });
    updateInstanceMeta("b", { description: "Competitive kit", tags: ["pvp"], notes: "note B" });

    const { rerender } = render(
      <I18nProvider initialLanguage="en">
        <InstanceLibraryTools data={minimalAppData([instA, instB], instA)} onEditInstance={vi.fn()} />
      </I18nProvider>,
    );

    fireEvent.click(screen.getByRole("tab", { name: /Profile & Theme/i }));
    const descInput = screen.getByLabelText(/Description for “Survival A”/i) as HTMLInputElement;
    expect(descInput.value).toBe("Base survival world");

    rerender(
      <I18nProvider initialLanguage="en">
        <InstanceLibraryTools data={minimalAppData([instA, instB], instB)} onEditInstance={vi.fn()} />
      </I18nProvider>,
    );

    await waitFor(() => {
      const updated = screen.getByLabelText(/Description for “PvP B”/i) as HTMLInputElement;
      expect(updated.value).toBe("Competitive kit");
    });
  });

  it("NotificationBell offers clear-category-filter button when category hides all items", () => {
    notify({ title: "New Update", category: "updates", tone: "info" });

    render(
      <I18nProvider initialLanguage="en">
        <NotificationBell />
      </I18nProvider>,
    );

    fireEvent.click(screen.getByRole("button", { name: /Notifications/i }));
    expect(screen.getByText("New Update")).toBeTruthy();

    fireEvent.click(screen.getByRole("button", { name: /^Friends$/i }));
    expect(screen.queryByText("New Update")).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: /Show all categories/i }));
    expect(screen.getByText("New Update")).toBeTruthy();
  });

  it("renders Arabic RTL text in ecosystem components cleanly", () => {
    render(
      <I18nProvider initialLanguage="ar">
        <FriendsEcosystemPanel friends={[]} blocked={[]} />
      </I18nProvider>,
    );
    expect(screen.getByText("سجل النشاط والجلسات المشتركة")).toBeTruthy();
  });
});
