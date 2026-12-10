// @vitest-environment jsdom
import { describe, expect, it } from "vitest";
import { formatPlaytime, summarizePlaytime } from "../src/core/instances";
import type { InstanceView } from "../src/api/types";

function makeInstance(over: Partial<InstanceView> = {}): InstanceView {
  return {
    id: "inst-1",
    minecraft: "1.21.11",
    loader: "fabric",
    loaderVersion: "0.17.0",
    name: "Fabric 1.21.11",
    icon: 0,
    javaPath: null,
    memoryMb: null,
    gameDir: "~/.maple-client/instances/inst-1",
    customGameDir: false,
    jvmArgs: "",
    lastPlayed: 0,
    modCount: 0,
    javaMajor: 21,
    clonedFrom: null,
    optifine: null,
    ...over,
  };
}

describe("playtime formatting and aggregation", () => {
  it("formats zero, sub-minute, minute, and hour durations clearly", () => {
    expect(formatPlaytime(0)).toBe("0m");
    expect(formatPlaytime(15_000)).toBe("< 1m");
    expect(formatPlaytime(12 * 60_000)).toBe("12m");
    expect(formatPlaytime(2 * 3_600_000)).toBe("2h");
    expect(formatPlaytime(2 * 3_600_000 + 25 * 60_000)).toBe("2h 25m");
  });

  it("sums playtime across all active instances plus archived deleted instances", () => {
    const instances = [
      makeInstance({ id: "a", playTimeMs: 45 * 60_000, launchCount: 2, lastPlayed: 100 }),
      makeInstance({ id: "b", playTimeMs: 30 * 60_000, launchCount: 1, lastPlayed: 200 }),
      makeInstance({ id: "c", playTimeMs: 0, launchCount: 0, lastPlayed: 0 }),
    ];

    const localOnly = summarizePlaytime(instances);
    expect(localOnly.totalMs).toBe(75 * 60_000);
    expect(localOnly.totalSessions).toBe(3);
    expect(localOnly.activeInstances).toBe(3);
    expect(localOnly.playedInstances).toBe(2);

    const withBackend = summarizePlaytime(instances, {
      totalMs: 120 * 60_000,
      totalSessions: 5,
      activeInstances: 3,
      playedInstances: 2,
      archivedMs: 45 * 60_000,
    });
    expect(withBackend.totalMs).toBe(120 * 60_000);
    expect(withBackend.totalSessions).toBe(5);
    expect(withBackend.archivedMs).toBe(45 * 60_000);
    expect(formatPlaytime(withBackend.totalMs)).toBe("2h");
  });
});
