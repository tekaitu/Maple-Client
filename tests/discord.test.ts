import { describe, expect, it } from "vitest";
import {
  MAPLE_APP_NAME,
  MAPLE_LOGO_ASSET,
  cleanPlayerUuid,
  matchWellKnownServer,
  normalizeServerAddress,
  presenceFor,
  presenceKey,
  skinAvatarUrl,
} from "../src/core/discord";

describe("Discord Rich Presence", () => {
  const STEVE_UUID = "069a79f4-44e9-4726-a5be-fca90e38aaf5";
  const STEVE_HEX = "069a79f444e94726a5befca90e38aaf5";

  it("uses actual Maple branding instead of legacy cirrus_logo", () => {
    expect(MAPLE_LOGO_ASSET).not.toBe("cirrus_logo");
    expect(MAPLE_LOGO_ASSET).toBe("https://mapleclient.net/apple-touch-icon.png");
  });

  it("assigns Maple Client logo as large image and dynamic skin head with IGN tooltip as small image", () => {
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
      largeImage: MAPLE_LOGO_ASSET,
      largeText: MAPLE_APP_NAME,
      smallImage: `https://crafthead.net/helm/${STEVE_HEX}/256.png?v=abc123def456`,
      smallText: "Steve",
      inGame: true,
    });
  });

  it("updates smallImage when the player's skin changes while keeping Maple logo as largeImage", () => {
    const first = presenceFor({
      page: "home",
      running: true,
      version: "1.21.11",
      loader: "fabric",
      instanceName: "Survival SMP",
      playerName: "Steve",
      playerUuid: STEVE_UUID,
      skinHash: "1111aaaa2222bbbb",
      startedAt: 100,
    });
    const second = presenceFor({
      page: "home",
      running: true,
      version: "1.21.11",
      loader: "fabric",
      instanceName: "Survival SMP",
      playerName: "Steve",
      playerUuid: STEVE_UUID,
      skinHash: "9999ffff0000eeee",
      startedAt: 100,
    });
    expect(first.largeImage).toBe(MAPLE_LOGO_ASSET);
    expect(second.largeImage).toBe(MAPLE_LOGO_ASSET);
    expect(first.smallImage).toBe(`https://crafthead.net/helm/${STEVE_HEX}/256.png?v=1111aaaa2222`);
    expect(second.smallImage).toBe(`https://crafthead.net/helm/${STEVE_HEX}/256.png?v=9999ffff0000`);
    expect(presenceKey(first)).not.toBe(presenceKey(second));
    expect(first.smallImage).not.toContain("token");
    expect(skinAvatarUrl(STEVE_UUID, "bad&access_token=secret")).toBe(
      `https://crafthead.net/helm/${STEVE_HEX}/256.png`,
    );
  });

  it("keeps Maple logo as large image and omits small image cleanly when skin is unavailable", () => {
    const offline = presenceFor({
      page: "versions",
      running: true,
      version: "1.21.11",
      loader: "vanilla",
      playerName: "OfflineBuilder",
      playerUuid: null,
      startedAt: 5,
    });
    expect(offline).toEqual({
      details: "Playing as OfflineBuilder",
      state: "Instance: Minecraft 1.21.11 (Vanilla)",
      startedAt: 5,
      largeImage: MAPLE_LOGO_ASSET,
      largeText: MAPLE_APP_NAME,
      inGame: true,
    });
    expect(offline.smallImage).toBeUndefined();
    expect(offline.smallText).toBeUndefined();

    const invalidUuid = presenceFor({
      page: "home",
      running: true,
      version: "1.21.11",
      loader: "fabric",
      instanceName: "My SMP",
      playerName: "Alex",
      playerUuid: "invalid-uuid",
      startedAt: 12,
    });
    expect(invalidUuid.largeImage).toBe(MAPLE_LOGO_ASSET);
    expect(invalidUuid.smallImage).toBeUndefined();
    expect(invalidUuid.smallText).toBeUndefined();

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
    expect(b.largeImage).toBe(MAPLE_LOGO_ASSET);
    expect(b.smallImage).toBe(`https://crafthead.net/helm/${STEVE_HEX}/256.png`);
    expect(b.smallText).toBe("Steve");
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

  it("swaps to server logo (large) + Maple logo (small) + server IP when on a well-known server", () => {
    expect(normalizeServerAddress("  MC.HYPIXEL.NET.:25565 ")).toEqual({
      host: "mc.hypixel.net",
      displayIp: "mc.hypixel.net",
    });
    expect(normalizeServerAddress("2b2t.org:25566")).toEqual({
      host: "2b2t.org",
      displayIp: "2b2t.org:25566",
    });
    expect(matchWellKnownServer("na.minemen.club.")).toEqual({
      name: "Minemen Club",
      canonicalHost: "minemen.club",
      displayIp: "na.minemen.club",
      logoUrl: "https://api.mcstatus.io/v2/icon/minemen.club",
    });
    expect(matchWellKnownServer("myprivate.smp.example")).toBeNull();

    const onHypixel = presenceFor({
      page: "home",
      running: true,
      version: "1.21.11",
      loader: "fabric",
      instanceName: "PvP Pack",
      playerName: "Steve",
      playerUuid: STEVE_UUID,
      skinHash: "abc123def456",
      serverAddress: "play.hypixel.net:25565",
      startedAt: 500,
    });
    expect(onHypixel).toEqual({
      details: "Playing as Steve",
      state: "Server: play.hypixel.net",
      startedAt: 500,
      largeImage: "https://api.mcstatus.io/v2/icon/mc.hypixel.net",
      largeText: "Hypixel",
      smallImage: MAPLE_LOGO_ASSET,
      smallText: MAPLE_APP_NAME,
      serverAddress: "play.hypixel.net",
      inGame: true,
    });

    // Non-well-known private servers keep Maple logo large + skin head small + Instance state.
    const onPrivateServer = presenceFor({
      page: "home",
      running: true,
      version: "1.21.11",
      loader: "fabric",
      instanceName: "Friends SMP",
      playerName: "Steve",
      playerUuid: STEVE_UUID,
      skinHash: "abc123def456",
      serverAddress: "friends.private-mc.org",
      startedAt: 500,
    });
    expect(onPrivateServer.largeImage).toBe(MAPLE_LOGO_ASSET);
    expect(onPrivateServer.smallImage).toBe(`https://crafthead.net/helm/${STEVE_HEX}/256.png?v=abc123def456`);
    expect(onPrivateServer.state).toBe("Instance: Friends SMP");
  });
});
