import { describe, expect, it } from "vitest";
import {
  MAPLE_APP_NAME,
  MAPLE_LOGO_ASSET,
  MAPLE_MULTIPLAYER_ASSET,
  cleanPlayerUuid,
  normalizeServerAddress,
  presenceFor,
  presenceKey,
  skinAvatarUrl,
} from "../src/core/discord";
import {
  initialCanonicalServerState,
  matchDirectoryServer,
  normalizeServerTarget,
  resolveCanonicalServerTransition,
  type DirectoryServerEntry,
} from "../src/core/serverRecognition";

describe("Discord Rich Presence", () => {
  const STEVE_UUID = "069a79f4-44e9-4726-a5be-fca90e38aaf5";
  const STEVE_HEX = "069a79f444e94726a5befca90e38aaf5";

  const DIRECTORY: DirectoryServerEntry[] = [
    {
      id: "hypixel",
      name: "Hypixel",
      primaryAddress: "mc.hypixel.net",
      addresses: ["hypixel.net", "*.hypixel.net"],
      images: { logo: "https://servermappings.lunarclientcdn.com/assets/hypixel/logo.png" },
    },
    {
      id: "minemen",
      name: "Minemen Club",
      primaryAddress: "minemen.club",
      addresses: ["*.minemen.club"],
      images: { logo: "https://servermappings.lunarclientcdn.com/assets/minemen/logo.png" },
    },
    {
      id: "plain",
      name: "Plain SMP",
      primaryAddress: "plain.example.org",
      addresses: ["plain.example.org"],
      images: {},
    },
  ];

  it("uses actual Maple branding instead of legacy cirrus_logo", () => {
    expect(MAPLE_LOGO_ASSET).not.toBe("cirrus_logo");
    expect(MAPLE_LOGO_ASSET).toBe("https://mapleclient.net/apple-touch-icon.png");
    expect(MAPLE_MULTIPLAYER_ASSET).toBe("https://api.mcstatus.io/v2/icon?format=png");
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

  it("uses recognized server icon or generic multiplayer image dynamically without hardcoded allowlists", () => {
    expect(normalizeServerAddress("  MC.HYPIXEL.NET.:25565 ")).toEqual({
      host: "mc.hypixel.net",
      displayIp: "mc.hypixel.net",
    });
    expect(normalizeServerAddress("2b2t.org:25566")).toEqual({
      host: "2b2t.org",
      displayIp: "2b2t.org:25566",
    });

    const minemenMatch = matchDirectoryServer(normalizeServerTarget("na.minemen.club.")!, DIRECTORY);
    expect(minemenMatch?.entry.name).toBe("Minemen Club");
    expect(minemenMatch?.logoUrl).toBe("https://servermappings.lunarclientcdn.com/assets/minemen/logo.png");
    expect(matchDirectoryServer(normalizeServerTarget("myprivate.smp.example")!, DIRECTORY)).toBeNull();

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
      serverIdentity: {
        address: "play.hypixel.net",
        host: "play.hypixel.net",
        port: null,
        resolvedAddress: "mc.hypixel.net",
        recognized: true,
        serverName: "Hypixel",
        canonicalHost: "mc.hypixel.net",
        iconUrl: "https://servermappings.lunarclientcdn.com/assets/hypixel/logo.png",
        faviconDataUrl: null,
        hasUsableIcon: true,
        motd: "Hypixel Network",
        version: "1.21",
        playersOnline: 20000,
        playersMax: 200000,
        online: true,
        source: "directory",
        discordLargeImage: "https://servermappings.lunarclientcdn.com/assets/hypixel/logo.png",
      },
      startedAt: 500,
    });
    expect(onHypixel).toEqual({
      details: "Playing on Hypixel",
      state: "Server: play.hypixel.net",
      startedAt: 500,
      largeImage: "https://servermappings.lunarclientcdn.com/assets/hypixel/logo.png",
      largeText: "Hypixel",
      smallImage: MAPLE_LOGO_ASSET,
      smallText: MAPLE_APP_NAME,
      serverAddress: "play.hypixel.net",
      inGame: true,
    });

    // Recognized server with no usable icon falls back to generic multiplayer image
    const onPlainRecognized = presenceFor({
      page: "home",
      running: true,
      version: "1.21.11",
      loader: "fabric",
      serverAddress: "plain.example.org",
      serverIdentity: {
        address: "plain.example.org",
        host: "plain.example.org",
        port: null,
        resolvedAddress: null,
        recognized: true,
        serverName: "Plain SMP",
        canonicalHost: "plain.example.org",
        iconUrl: null,
        faviconDataUrl: null,
        hasUsableIcon: false,
        motd: null,
        version: null,
        playersOnline: null,
        playersMax: null,
        online: true,
        source: "directory",
        discordLargeImage: MAPLE_MULTIPLAYER_ASSET,
      },
      startedAt: 505,
    });
    expect(onPlainRecognized.details).toBe("Playing on Plain SMP");
    expect(onPlainRecognized.largeImage).toBe(MAPLE_MULTIPLAYER_ASSET);
    expect(onPlainRecognized.smallImage).toBe(MAPLE_LOGO_ASSET);

    // Unknown private servers show Playing Multiplayer + generic multiplayer image + Maple Client small icon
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
      startedAt: 510,
    });
    expect(onPrivateServer).toEqual({
      details: "Playing Multiplayer",
      state: "Server: friends.private-mc.org",
      startedAt: 510,
      largeImage: MAPLE_MULTIPLAYER_ASSET,
      largeText: "Minecraft Multiplayer",
      smallImage: MAPLE_LOGO_ASSET,
      smallText: MAPLE_APP_NAME,
      serverAddress: "friends.private-mc.org",
      inGame: true,
    });
  });

  it("preserves canonical network identity across internal proxy sub-node hops and clears on disconnect/menu", () => {
    const hypixelIdentity = {
      address: "play.hypixel.net",
      host: "play.hypixel.net",
      port: null,
      resolvedAddress: "mc.hypixel.net",
      recognized: true,
      serverName: "Hypixel",
      canonicalHost: "mc.hypixel.net",
      iconUrl: "https://servermappings.lunarclientcdn.com/assets/hypixel/logo.png",
      faviconDataUrl: null,
      hasUsableIcon: true,
      motd: null,
      version: null,
      playersOnline: null,
      playersMax: null,
      online: true,
      source: "directory",
      discordLargeImage: "https://servermappings.lunarclientcdn.com/assets/hypixel/logo.png",
    };

    const s1 = resolveCanonicalServerTransition(initialCanonicalServerState(), "play.hypixel.net", true, hypixelIdentity);
    expect(s1.canonicalAddress).toBe("play.hypixel.net");
    expect(s1.canonicalIdentity?.serverName).toBe("Hypixel");

    // Proxy / internal backend hop (private IP or sub-node) preserves Hypixel without downgrading.
    const s2 = resolveCanonicalServerTransition(s1, "10.0.14.22:25566", true, null);
    expect(s2.canonicalAddress).toBe("play.hypixel.net");
    expect(s2.canonicalIdentity?.serverName).toBe("Hypixel");

    const s3 = resolveCanonicalServerTransition(s2, "mini120a.hypixel.net", true, null);
    expect(s3.canonicalAddress).toBe("play.hypixel.net");
    expect(s3.canonicalIdentity?.serverName).toBe("Hypixel");

    // Joining a genuinely different standalone public server switches cleanly.
    const s4 = resolveCanonicalServerTransition(s3, "friends.private-mc.org", true, null);
    expect(s4.canonicalAddress).toBe("friends.private-mc.org");
    expect(s4.canonicalIdentity).toBeNull();

    // Returning to main menu / closing game resets cleanly.
    const s5 = resolveCanonicalServerTransition(s4, null, true, null);
    expect(s5.canonicalAddress).toBeNull();
    expect(s5.inServer).toBe(false);
  });
});
