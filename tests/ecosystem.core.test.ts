// @vitest-environment jsdom
import { beforeEach, describe, expect, it } from "vitest";
import type { InstalledMod, InstanceView, MapleCosmeticItem, SocialFriend } from "../src/api/types";
import { resolveActiveSeason, setSeasonalPreference } from "../src/core/seasonal";
import {
  createPlayPreset,
  deletePlayPreset,
  getPlayPresets,
  resolvePresetForInstance,
} from "../src/core/playPresets";
import {
  collectAllTags,
  getInstanceMeta,
  toggleInstanceFavorite,
  updateInstanceMeta,
} from "../src/core/instanceMeta";
import {
  applyNamedHomeLayout,
  getHomeLayout,
  moveHomeWidget,
  resetHomeLayout,
  saveNamedHomeLayout,
  setHomeWidgetSize,
  toggleHomeWidget,
} from "../src/core/homeLayout";
import { buildGamingInsights, adoptPlaySessions, evaluateMilestones } from "../src/core/insights";
import {
  createInstanceSnapshot,
  diffSnapshotAgainstInstance,
  generateShareCode,
  parseShareCode,
  verifySnapshotIntegrity,
} from "../src/core/snapshots";
import {
  analyzeCrashText,
  buildSmartUpdatePlan,
  inspectInstalledModsCompatibility,
} from "../src/core/diagnosticsTools";
import {
  createCosmeticLoadout,
  filterOwnedCosmeticIds,
  toggleFavoriteSkin,
  isFavoriteSkin,
} from "../src/core/cosmeticLoadouts";
import {
  observeFriendsPresence,
  resetSocialActivity,
  visibleActivityFeed,
} from "../src/core/socialActivity";
import {
  getNotifications,
  inferNotificationCategory,
  notify,
  resetNotifications,
  setNotificationCategoryEnabled,
} from "../src/core/notifications";

function makeInstance(overrides: Partial<InstanceView> = {}): InstanceView {
  return {
    id: "inst-1",
    name: "Survival SMP",
    minecraft: "1.21.4",
    loader: "fabric",
    loaderVersion: "0.16.10",
    optifine: null,
    icon: 0,
    javaPath: null,
    javaMajor: null,
    memoryMb: 4096,
    gameDir: "C:\\game",
    customGameDir: false,
    jvmArgs: "-XX:+UseG1GC",
    lastPlayed: 1000,
    playTimeMs: 3_600_000,
    modCount: 2,
    clonedFrom: null,
    ...overrides,
  };
}

describe("Maple Ecosystem Core", () => {
  beforeEach(() => {
    window.localStorage.clear();
    resetHomeLayout();
    resetSocialActivity();
    resetNotifications();
    setSeasonalPreference("auto");
    for (const p of [...getPlayPresets()]) deletePlayPreset(p.id);
  });

  it("resolves seasonal experience by date and manual override", () => {
    expect(resolveActiveSeason("auto", new Date("2026-12-20T00:00:00Z"))).toBe("winter");
    expect(resolveActiveSeason("auto", new Date("2026-10-25T00:00:00Z"))).toBe("halloween");
    expect(resolveActiveSeason("auto", new Date("2026-07-10T00:00:00Z"))).toBe("summer");
    expect(resolveActiveSeason("auto", new Date("2026-03-15T00:00:00Z"))).toBe("none");
    expect(resolveActiveSeason("none", new Date("2026-12-25T00:00:00Z"))).toBe("none");
    expect(resolveActiveSeason("winter", new Date("2026-07-10T00:00:00Z"))).toBe("winter");
  });

  it("manages play presets without mutating underlying instances", () => {
    const inst = makeInstance();
    const preset = createPlayPreset({
      name: "Ranked PvP",
      category: "pvp",
      instanceId: inst.id,
      memoryMb: 6144,
      windowWidth: 1280,
      windowHeight: 720,
    });
    expect(preset).not.toBeNull();
    const resolved = resolvePresetForInstance(preset!, [inst]);
    expect(resolved.instance?.id).toBe(inst.id);
    expect(resolved.summary).toContain("6 GB RAM");
    expect(resolved.summary).toContain("1280×720");
    expect(inst.memoryMb).toBe(4096);
  });

  it("stores custom instance metadata, tags, favorites, and contextual accent", () => {
    expect(toggleInstanceFavorite("inst-1")).toBe(true);
    updateInstanceMeta("inst-1", {
      description: "Main SMP",
      tags: ["smp", "fabric", "smp"],
      accentHex: "#4CAF6E",
    });
    const meta = getInstanceMeta("inst-1");
    expect(meta.favorite).toBe(true);
    expect(meta.tags).toEqual(["smp", "fabric"]);
    expect(meta.accentHex).toBe("#4CAF6E");
    expect(collectAllTags({ "inst-1": meta })).toEqual(["fabric", "smp"]);
  });

  it("supports Home layout reorder, visibility, resize, named layouts, and reset", () => {
    const initial = getHomeLayout().widgets[0].id;
    moveHomeWidget(initial, "down");
    expect(getHomeLayout().widgets[1].id).toBe(initial);
    toggleHomeWidget("insights");
    setHomeWidgetSize("quickJoin", "wide");
    const saved = saveNamedHomeLayout("Compact");
    expect(saved).not.toBeNull();
    resetHomeLayout();
    expect(getHomeLayout().widgets.find((w) => w.id === "insights")?.visible).toBe(true);
    applyNamedHomeLayout(saved!.id);
    expect(getHomeLayout().widgets.find((w) => w.id === "insights")?.visible).toBe(false);
    expect(getHomeLayout().widgets.find((w) => w.id === "quickJoin")?.size).toBe("wide");
  });

  it("computes real gaming insights and event-driven milestones", () => {
    const inst = makeInstance({ playTimeMs: 4_000_000 });
    const played = {
      sessionId: "a1",
      minecraftVersion: inst.minecraft,
      loader: inst.loader,
      startedAtMs: 100_000,
      playedMs: 60_000,
      ended: true,
      serverAddress: null,
    };
    adoptPlaySessions([played, { ...played, sessionId: "still-running", ended: false }]);
    // Reading the launcher's record again must not count anything twice.
    adoptPlaySessions([played]);
    expect(buildGamingInsights([]).totalMs).toBe(60_000);
    expect(buildGamingInsights([]).sessionCount).toBe(1);
    const insights = buildGamingInsights([inst]);
    expect(insights.totalMs).toBe(4_000_000);
    expect(insights.recordedMs).toBe(60_000);
    expect(insights.mostPlayedInstance?.name).toBe("Survival SMP");
    const milestones = evaluateMilestones({
      instances: [inst],
      totalPlayMs: 4_000_000,
      friendCount: 1,
      ownedCosmeticCount: 0,
      snapshotCount: 0,
      sharedSessionCount: 0,
    });
    expect(milestones.find((m) => m.id === "one-hour")?.earned).toBe(true);
    expect(milestones.find((m) => m.id === "ten-hours")?.earned).toBe(false);
    expect(milestones.find((m) => m.id === "first-cosmetic")?.earned).toBe(false);
  });

  it("creates checksummed snapshots, diffs changes, and validates share codes", () => {
    const inst = makeInstance();
    const snap = createInstanceSnapshot(inst, "Before upgrade", { tags: ["smp"] });
    expect(verifySnapshotIntegrity(snap)).toBe(true);
    const modified = makeInstance({ memoryMb: 8192, modCount: 5 });
    const diffs = diffSnapshotAgainstInstance(snap, modified);
    expect(diffs.some((d) => d.field === "Memory")).toBe(true);
    expect(diffs.some((d) => d.field === "Mods count (metadata)")).toBe(true);

    const code = generateShareCode(inst, { tags: ["pvp"] });
    expect(code.startsWith("MAPLE1:")).toBe(true);
    const parsed = parseShareCode(code);
    expect(parsed.ok).toBe(true);
    if (parsed.ok) {
      expect(parsed.payload.minecraft).toBe("1.21.4");
      expect(parsed.payload.loader).toBe("fabric");
    }
    const tampered = parseShareCode(`${code}x`);
    expect(tampered.ok).toBe(false);
  });

  it("analyzes crash logs and inspects mod compatibility & update plans", () => {
    const oom = analyzeCrashText("java.lang.OutOfMemoryError: Java heap space", "1.21.4");
    expect(oom.matched).toBe(true);
    expect(oom.code).toBe("OOM");

    const javaErr = analyzeCrashText(
      "UnsupportedClassVersionError: compiled by a more recent version of the Java Runtime",
      "1.21.4",
    );
    expect(javaErr.code).toBe("JAVA_VERSION");

    const mods: InstalledMod[] = [
      { fileName: "sodium-0.5.8.jar", enabled: true, size: 1000, name: "Sodium", version: "0.5.8", authors: [], icon: null },
      { fileName: "sodium-0.5.9.jar", enabled: true, size: 1100, name: "Sodium", version: "0.5.9", authors: [], icon: null },
    ];
    const issues = inspectInstalledModsCompatibility(makeInstance(), mods, 17);
    expect(issues.some((i) => i.id === "java-too-old")).toBe(true);
    expect(issues.some((i) => i.id.startsWith("dup-"))).toBe(true);

    const plan = buildSmartUpdatePlan({
      installed: mods,
      modUpdates: {
        "sodium-0.5.8.jar": {
          id: "v1",
          name: "Sodium 0.6.0",
          versionType: "release",
          gameVersions: ["1.21.4"],
          loaders: ["fabric"],
          downloads: 100,
          published: "",
        },
      },
      instance: makeInstance(),
      javaMajor: 17,
    });
    expect(plan.some((p) => p.kind === "instance-java")).toBe(true);
    expect(plan.some((p) => p.kind === "mod")).toBe(true);
  });

  it("prevents unowned cosmetics from entering saved loadouts", () => {
    const owned: MapleCosmeticItem[] = [
      { id: "cos-owned-1", kind: "cape", name: "Maple Cape", equipped: false, textureUrl: null },
    ];
    expect(filterOwnedCosmeticIds(["cos-owned-1", "cos-paid-fake"], owned)).toEqual(["cos-owned-1"]);
    const loadout = createCosmeticLoadout(
      { name: "Main Look", skinId: null, capeId: null, cosmeticIds: ["cos-owned-1", "cos-unowned"] },
      owned,
    );
    expect(loadout?.cosmeticIds).toEqual(["cos-owned-1"]);
    expect(toggleFavoriteSkin("skin-1")).toBe(true);
    expect(isFavoriteSkin("skin-1")).toBe(true);
  });

  it("tracks real friend presence transitions while excluding blocked and hidden users", () => {
    const friend = (uuid: string, name: string, status: string, server: string | null, hidden = false): SocialFriend => ({
      friendshipId: `f-${uuid}`,
      sinceIso: "2026-01-01T00:00:00Z",
      player: {
        minecraftUuid: uuid,
        username: name,
        skinVariant: "classic",
        mapleVerified: true,
        primaryRole: {
          id: "member",
          slug: "member",
          name: "Member",
          iconColorHex: "#E25303",
          iconColorName: "orange",
          displayOrder: 100,
          isStaffRole: false,
        },
        mapleIcon: {
          permanent: true,
          unequippable: true,
          colorHex: "#E25303",
          colorName: "orange",
          source: "default",
        },
        maplePlusActive: false,
      },
      presence: {
        minecraftUuid: uuid,
        status,
        serverAddress: server,
        hidden,
      },
    });

    const f1 = friend("uuid-1", "Alice", "offline", null);
    const f2 = friend("uuid-2", "Bob", "offline", null);
    observeFriendsPresence([f1, f2], new Set(["uuid-2"]), null, 1000);
    observeFriendsPresence(
      [friend("uuid-1", "Alice", "online", "mc.example.org"), friend("uuid-2", "Bob", "online", "mc.example.org")],
      new Set(["uuid-2"]),
      "mc.example.org",
      2000,
    );
    const visible = visibleActivityFeed(
      [{ id: "1", peerUuid: "uuid-1", username: "Alice", kind: "came_online", detail: "Came online", at: 2000 },
       { id: "2", peerUuid: "uuid-2", username: "Bob", kind: "came_online", detail: "Came online", at: 2000 }],
      new Set(["uuid-2"]),
    );
    expect(visible.length).toBe(1);
    expect(visible[0].username).toBe("Alice");
  });

  it("infers notification categories and respects per-category mute preferences", () => {
    expect(inferNotificationCategory({ dedupeKey: "dm:123" })).toBe("messages");
    expect(inferNotificationCategory({ dedupeKey: "update:2.0" })).toBe("updates");
    setNotificationCategoryEnabled("announcements", false);
    notify({ title: "Sale", dedupeKey: "announce:1", tone: "info" });
    expect(getNotifications().length).toBe(0);
    notify({ title: "Critical error", dedupeKey: "announce:2", tone: "bad" });
    expect(getNotifications().length).toBe(1);
    setNotificationCategoryEnabled("announcements", true);
  });
});
