import { describe, expect, it } from "vitest";
import {
  MAPLE_APP_NAME,
  MAPLE_LOGO_ASSET,
  cleanPlayerUuid,
  presenceFor,
  presenceKey,
  skinAvatarUrl,
} from "../src/core/discord";

describe("Discord Rich Presence", () => {
  const STEVE_UUID = "069a79f4-44e9-4726-a5be-fca90e38aaf5";
  const STEVE_HEX = "069a79f444e94726a5befca90e38aaf5";

  it("formats dynamic IGN, custom instance name, rendered skin head, and small Maple logo while playing", () => {
    const p = presenceFor({
      page: "home",
      running: true,
      version: "1.21.11",
      loader: "fabric",
      instanceName: "Survival SMP",
      playerName: "Steve",
      playerUuid: STEVE_UUID,
      skinHash: "abc123def4567890",
      startedAt: 100,
    });

    expect(p).toEqual({
      details: "Playing as Steve",
      state: "Instance: Survival SMP",
      startedAt: 100,
      largeImage: `https://crafthead.net/helm/${STEVE_HEX}/256.png?v=abc123def456`,
      largeText: "Playing as Steve",
      smallImage: MAPLE_LOGO_ASSET,
      smallText: MAPLE_APP_NAME,
      inGame: true,
    });
  });

  it("updates the skin head URL when the player's skin changes and never embeds credentials", () => {
    const first = skinAvatarUrl(STEVE_UUID, "1111aaaa2222bbbb");
    const second = skinAvatarUrl(STEVE_UUID, "9999ffff0000eeee");
    expect(first).toBe(`https://crafthead.net/helm/${STEVE_HEX}/256.png?v=1111aaaa2222`);
    expect(second).toBe(`https://crafthead.net/helm/${STEVE_HEX}/256.png?v=9999ffff0000`);
    expect(first).not.toBe(second);
    expect(first).not.toContain("token");
    expect(skinAvatarUrl(STEVE_UUID, "bad&access_token=secret")).toBe(
      `https://crafthead.net/helm/${STEVE_HEX}/256.png`,
    );
  });

  it("falls back cleanly to default instance label and Maple logo when custom instance or skin UUID is missing", () => {
    const rawVanilla = presenceFor({
      page: "versions",
      running: true,
      version: "1.21.11",
      loader: "vanilla",
      playerName: "OfflineBuilder",
      playerUuid: null,
      startedAt: 5,
    });
    expect(rawVanilla).toEqual({
      details: "Playing as OfflineBuilder",
      state: "Instance: Minecraft 1.21.11 (Vanilla)",
      startedAt: 5,
      largeImage: MAPLE_LOGO_ASSET,
      largeText: "Playing as OfflineBuilder",
      smallImage: MAPLE_LOGO_ASSET,
      smallText: MAPLE_APP_NAME,
      inGame: true,
    });

    expect(cleanPlayerUuid("not-a-uuid")).toBeNull();
    expect(skinAvatarUrl("invalid-uuid")).toBeNull();
  });

  it("updates cleanly when switching instances and resets back to launcher state when Minecraft closes", () => {
    const a = presenceFor({
      page: "home",
      running: true,
      version: "1.21.11",
      loader: "fabric",
      instanceName: "SMP World",
      playerName: "Steve",
      playerUuid: STEVE_UUID,
      startedAt: 100,
    });
    const b = presenceFor({
      page: "home",
      running: true,
      version: "1.20.4",
      loader: "fabric",
      instanceName: "PvP Practice",
      playerName: "Steve",
      playerUuid: STEVE_UUID,
      startedAt: 200,
    });
    expect(b.state).toBe("Instance: PvP Practice");
    expect(presenceKey(a)).not.toBe(presenceKey(b));

    const closed = presenceFor({
      page: "browse",
      running: false,
      version: "1.21.11",
      loader: "fabric",
      startedAt: 300,
    });
    expect(closed).toEqual({
      details: "Browsing mods",
      state: "Maple Client launcher",
      startedAt: 300,
      largeImage: MAPLE_LOGO_ASSET,
      largeText: MAPLE_APP_NAME,
      inGame: false,
    });
  });
});
