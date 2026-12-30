// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { AppData } from "../src/hooks/useAppData";

vi.mock("../src/api/client", async () => {
  const { createApiMock, mockErrorMessage } = await import("./helpers/mockApi");
  return { api: createApiMock(), errorMessage: mockErrorMessage };
});

import { api } from "../src/api/client";
import type { InstanceView } from "../src/api/types";
import { adoptPlaySessions } from "../src/core/insights";
import { instanceOfVersion } from "../src/core/instances";
import { PlaytimeCard } from "../src/components/PlaytimeCard";

const mocked = vi.mocked(api, { deep: true });
const HOUR = 3_600_000;

const session = {
  sessionId: "s1",
  minecraftVersion: "1.8.9",
  loader: "fabric",
  startedAtMs: Date.UTC(2026, 11, 29, 12),
  playedMs: 2 * HOUR,
  ended: true,
  serverAddress: "play.example.net",
};

const website = {
  playtime: {
    totalSeconds: 5 * 3600,
    last7DaysSeconds: 3 * 3600,
    sessionCount: 7,
    lastPlayedAtIso: "2026-12-29T12:00:00.000Z",
    lastPlayedVersion: "1.8.9",
    lastServerAddress: "play.example.net",
    playingNow: false,
    versions: [{ minecraftVersion: "1.21.11", seconds: 4 * 3600 }],
    // The same session, as the website knew it earlier.
    recentSessions: [
      { sessionId: "s1", minecraftVersion: "1.8.9", loader: "fabric", startedAtIso: "2026-12-29T12:00:00.000Z", seconds: 600, playing: false, serverAddress: null },
    ],
  },
  fetchedAtMs: Date.UTC(2026, 11, 29, 14),
  offline: false,
};

function appData(signedIn: boolean): AppData {
  return {
    instances: { status: "ready", data: [] },
    playtime: { status: "ready", data: { totalMs: 9 * HOUR, totalSessions: 12, activeInstances: 0, playedInstances: 0, archivedMs: 0 } },
    account: { state: signedIn ? { phase: "signedIn", profile: { id: "abc", name: "Player" } } : { phase: "signedOut" } },
  } as unknown as AppData;
}

describe("playtime card", () => {
  beforeEach(() => {
    mocked.playActivity.mockResolvedValue({ share: true, waiting: 1, sessions: [session] });
    mocked.accountPlaytime.mockResolvedValue(website);
  });
  afterEach(() => {
    cleanup();
    vi.clearAllMocks();
  });

  it("keeps this PC and all PCs apart and lists a session once", async () => {
    render(<PlaytimeCard data={appData(true)} />);
    expect(await screen.findByText("5h 0m")).toBeTruthy();
    expect(screen.getByText("9h 0m")).toBeTruthy();
    await waitFor(() => expect(document.querySelectorAll(".playtime-sessions li")).toHaveLength(1));
    expect(document.querySelector(".playtime-sessions li")?.textContent).toContain("2h 0m");
    expect(screen.getByText("1 waiting to be sent")).toBeTruthy();
  });

  it("finds the instance a start by version counts for", () => {
    const list = [{ id: "i-copy" }, { id: "1.8.9" }, { id: "fabric-loader-0.20.1-1.21.11" }] as InstanceView[];
    expect(instanceOfVersion(list, "1.8.9", "vanilla")?.id).toBe("1.8.9");
    expect(instanceOfVersion(list, "1.21.11", "fabric")?.id).toBe("fabric-loader-0.20.1-1.21.11");
    expect(instanceOfVersion(list, "1.21.1", "fabric")).toBeNull();
    expect(instanceOfVersion(list, "1.8.9", "fabric")).toBeNull();
  });

  it("still shows this PC when the website is down", async () => {
    mocked.accountPlaytime.mockRejectedValue("offline");
    render(<PlaytimeCard data={appData(true)} />);
    expect(await screen.findByText(/can't be reached\. Your time/)).toBeTruthy();
    expect(screen.getByText("9h 0m")).toBeTruthy();
    expect(document.querySelectorAll(".playtime-sessions li")).toHaveLength(1);
    expect(screen.queryByText("Delete from my profile")).toBeNull();
  });

  it("switches sending off", async () => {
    mocked.setPlaytimeSharing.mockResolvedValue({ share: false, waiting: 0, sessions: [session] });
    render(<PlaytimeCard data={appData(true)} />);
    const box = await screen.findByRole("checkbox");
    await waitFor(() => expect((box as HTMLInputElement).checked).toBe(true));
    fireEvent.click(box);
    await waitFor(() => expect((box as HTMLInputElement).checked).toBe(false));
    expect(mocked.setPlaytimeSharing).toHaveBeenCalledWith(false);
  });

  it("deletes only after a second click", async () => {
    render(<PlaytimeCard data={appData(true)} />);
    fireEvent.click(await screen.findByText("Delete from my profile"));
    expect(mocked.deleteAccountPlaytime).not.toHaveBeenCalled();
    fireEvent.click(screen.getByText("Delete"));
    await waitFor(() => expect(mocked.deleteAccountPlaytime).toHaveBeenCalledTimes(1));
  });

  it("counts sessions from before the instances kept their own time", async () => {
    adoptPlaySessions([{ ...session, sessionId: "old", playedMs: 11 * HOUR }]);
    render(<PlaytimeCard data={appData(true)} />);
    expect(await screen.findByText("11h 0m")).toBeTruthy();
    expect(screen.queryByText("9h 0m")).toBeNull();
  });
});
