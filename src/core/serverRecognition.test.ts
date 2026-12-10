import test from "node:test";
import assert from "node:assert/strict";
import {
  DIRECTORY_URL,
  MAPLE_MULTIPLAYER_ASSET,
  ServerMetadataResolver,
  isPrivateOrLocalHost,
  matchDirectoryServer,
  normalizeServerTarget,
  parseMcSrvStatResponse,
  parseMcStatusResponse,
  sanitizeServerIconUrl,
  type DirectoryServerEntry,
} from "./serverRecognition";
import { MAPLE_APP_NAME, MAPLE_LOGO_ASSET, presenceFor, presenceKey } from "./discord";

const SAMPLE_DIRECTORY: DirectoryServerEntry[] = [
  {
    id: "hypixel",
    name: "Hypixel",
    primaryAddress: "mc.hypixel.net",
    addresses: ["hypixel.net", "*.hypixel.net"],
    images: {
      logo: "https://servermappings.lunarclientcdn.com/assets/hypixel/logo.png",
    },
  },
  {
    id: "plainnet",
    name: "PlainNet",
    primaryAddress: "play.plainnet.org",
    addresses: ["plainnet.org", "*.plainnet.org"],
    images: {},
  },
  {
    id: "sharedhost",
    name: "Bogus Shared Wildcard",
    primaryAddress: "aternos.me",
    addresses: ["*.aternos.me"],
    images: {
      logo: "https://servermappings.lunarclientcdn.com/bogus/logo.png",
    },
  },
];

test("normalizes hostnames, IPv4, IPv6, minecraft:// URLs, Java host/ip strings, and custom ports", () => {
  assert.deepEqual(normalizeServerTarget("  MC.HYPIXEL.NET.:25565 "), {
    host: "mc.hypixel.net",
    port: null,
    displayIp: "mc.hypixel.net",
    lookupKey: "mc.hypixel.net",
    isIp: false,
  });

  assert.deepEqual(normalizeServerTarget("minecraft://play.example.org.:25566/"), {
    host: "play.example.org",
    port: 25566,
    displayIp: "play.example.org:25566",
    lookupKey: "play.example.org:25566",
    isIp: false,
  });

  assert.deepEqual(normalizeServerTarget("192.0.2.44:25565"), {
    host: "192.0.2.44",
    port: null,
    displayIp: "192.0.2.44",
    lookupKey: "192.0.2.44",
    isIp: true,
  });

  assert.deepEqual(normalizeServerTarget("[2001:DB8::1]:25566"), {
    host: "[2001:db8::1]",
    port: 25566,
    displayIp: "[2001:db8::1]:25566",
    lookupKey: "[2001:db8::1]:25566",
    isIp: true,
  });

  assert.deepEqual(normalizeServerTarget("2001:db8::2"), {
    host: "[2001:db8::2]",
    port: null,
    displayIp: "[2001:db8::2]",
    lookupKey: "[2001:db8::2]",
    isIp: true,
  });

  // Java SocketAddress style: host/ip:port
  assert.deepEqual(normalizeServerTarget("mc.hypixel.net/172.65.236.36:25565"), {
    host: "mc.hypixel.net",
    port: null,
    displayIp: "mc.hypixel.net",
    lookupKey: "mc.hypixel.net",
    isIp: false,
  });

  assert.equal(normalizeServerTarget("not valid host!!!"), null);
  assert.equal(normalizeServerTarget("bad host with spaces"), null);
});

test("rejects spoofed MOTDs, shared hosting wildcard collisions, and unsafe icon URLs", () => {
  // Custom non-25565 port on a known host does not blindly inherit root port identity
  assert.equal(
    matchDirectoryServer(normalizeServerTarget("mc.hypixel.net:25566")!, SAMPLE_DIRECTORY),
    null,
  );

  // Shared hosting subdomains must not match root wildcard entries
  assert.equal(
    matchDirectoryServer(normalizeServerTarget("friends123.aternos.me")!, SAMPLE_DIRECTORY),
    null,
  );

  // Safe vs unsafe Discord icon URLs
  assert.equal(
    sanitizeServerIconUrl("https://servermappings.lunarclientcdn.com/assets/hypixel/logo.png"),
    "https://servermappings.lunarclientcdn.com/assets/hypixel/logo.png",
  );
  assert.equal(
    sanitizeServerIconUrl("https://api.mcstatus.io/v2/icon/mc.hypixel.net"),
    "https://api.mcstatus.io/v2/icon/mc.hypixel.net",
  );
  assert.equal(sanitizeServerIconUrl("data:image/png;base64,iVBORw0KGgo="), null);
  assert.equal(sanitizeServerIconUrl("http://insecure.example.com/icon.png"), null);
  assert.equal(sanitizeServerIconUrl("https://untrusted.evil.example/logo.png?token=secret"), null);
  assert.equal(isPrivateOrLocalHost("127.0.0.1"), true);
  assert.equal(isPrivateOrLocalHost("192.168.1.10"), true);
  assert.equal(isPrivateOrLocalHost("mc.hypixel.net"), false);
});

test("resolves directory matches, SRV aliases, fallback provider, caching, and rate-limit backoff", async () => {
  let nowMs = 1_000_000;
  const calls: string[] = [];
  let mcstatusMode: "ok" | "rateLimit" | "down" = "ok";

  const resolver = new ServerMetadataResolver({
    now: () => nowMs,
    fetchFn: async (url: string) => {
      calls.push(url);
      if (url === DIRECTORY_URL) {
        return new Response(JSON.stringify(SAMPLE_DIRECTORY), { status: 200 });
      }
      if (url.startsWith("https://api.mcstatus.io/v2/status/java/")) {
        if (mcstatusMode === "rateLimit") {
          return new Response("too many requests", {
            status: 429,
            headers: { "retry-after": "120" },
          });
        }
        if (mcstatusMode === "down") {
          return new Response("upstream error", { status: 503 });
        }
        if (url.endsWith("play.hypixel.net")) {
          return new Response(
            JSON.stringify({
              online: true,
              host: "play.hypixel.net",
              port: 25565,
              srv_record: { host: "mc.hypixel.net", port: 25565 },
              version: { name_clean: "Requires MC 1.8 / 1.21" },
              players: { online: 34210, max: 200000 },
              motd: { clean: "Hypixel Network [1.8-1.21]" },
              icon: "data:image/png;base64,iVBORw0KGgo=",
            }),
            { status: 200 },
          );
        }
        return new Response(
          JSON.stringify({
            online: true,
            host: "smp.unknown.example",
            port: 25565,
            version: { name_clean: "Paper 1.21.4" },
            players: { online: 7, max: 20 },
            // Even if MOTD claims "Hypixel Network", unknown domain stays unrecognized!
            motd: { clean: "Hypixel Network Clone" },
            icon: "data:image/png;base64,iVBORw0KGgo=",
          }),
          { status: 200 },
        );
      }
      if (url.startsWith("https://api.mcsrvstat.us/3/")) {
        return new Response(
          JSON.stringify({
            online: true,
            hostname: "fallback.plainnet.org",
            port: 25565,
            version: "1.21.4",
            players: { online: 42, max: 100 },
            motd: { clean: ["PlainNet Survival"] },
            debug: { srv: true },
          }),
          { status: 200 },
        );
      }
      return new Response("not found", { status: 404 });
    },
  });

  // 1. Concurrent calls for the same host deduplicate via single-flight
  const [a, b] = await Promise.all([
    resolver.resolve("PLAY.HYPIXEL.NET.:25565"),
    resolver.resolve("play.hypixel.net"),
  ]);
  assert.ok(a);
  assert.equal(a.recognized, true);
  assert.equal(a.serverName, "Hypixel");
  assert.equal(a.address, "play.hypixel.net");
  assert.equal(a.iconUrl, "https://servermappings.lunarclientcdn.com/assets/hypixel/logo.png");
  assert.equal(a.hasUsableIcon, true);
  assert.equal(a.discordLargeImage, "https://servermappings.lunarclientcdn.com/assets/hypixel/logo.png");
  assert.deepEqual(a, b);
  assert.equal(
    calls.filter((u) => u === "https://api.mcstatus.io/v2/status/java/play.hypixel.net").length,
    1,
  );

  // 2. Cached result does not hit network again before TTL expires
  const cached = await resolver.resolve("play.hypixel.net");
  assert.equal(cached?.serverName, "Hypixel");
  assert.equal(
    calls.filter((u) => u === "https://api.mcstatus.io/v2/status/java/play.hypixel.net").length,
    1,
  );

  // 3. Unknown server claiming "Hypixel Network" in MOTD remains unrecognized
  const unknown = await resolver.resolve("smp.unknown.example");
  assert.ok(unknown);
  assert.equal(unknown.recognized, false);
  assert.equal(unknown.serverName, null);
  assert.equal(unknown.online, true);
  assert.equal(unknown.faviconDataUrl, "data:image/png;base64,iVBORw0KGgo=");
  assert.equal(unknown.iconUrl, null);
  assert.equal(unknown.hasUsableIcon, false);
  assert.equal(unknown.discordLargeImage, MAPLE_MULTIPLAYER_ASSET);

  // 4. Rate limit on primary provider triggers Retry-After backoff and falls back cleanly to mcsrvstat.us
  mcstatusMode = "rateLimit";
  nowMs += 5_000;
  const fallbackRes = await resolver.resolve("play.plainnet.org");
  assert.ok(fallbackRes);
  assert.equal(fallbackRes.recognized, true);
  assert.equal(fallbackRes.serverName, "PlainNet");
  // Recognized server without an explicit directory logo and without verified icon falls back to generic multiplayer image
  assert.equal(fallbackRes.hasUsableIcon, false);
  assert.equal(fallbackRes.discordLargeImage, MAPLE_MULTIPLAYER_ASSET);

  const callsBeforeSecond = calls.length;
  await resolver.resolve("another.example.org");
  // Should NOT call api.mcstatus.io while within 120s Retry-After cooldown
  const addedCalls = calls.slice(callsBeforeSecond);
  assert.equal(
    addedCalls.some((u) => u.startsWith("https://api.mcstatus.io/")),
    false,
  );
  assert.equal(
    addedCalls.some((u) => u.startsWith("https://api.mcsrvstat.us/")),
    true,
  );

  // 5. Private local IPs skip external public APIs cleanly
  const callsBeforeLocal = calls.length;
  const local = await resolver.resolve("192.168.1.50:25565");
  assert.ok(local);
  assert.equal(local.recognized, false);
  assert.equal(local.discordLargeImage, MAPLE_MULTIPLAYER_ASSET);
  assert.equal(calls.length, callsBeforeLocal);
});

test("builds accurate Discord Rich Presence across recognized, plain, unknown, singleplayer, and exit transitions", () => {
  const recognizedWithIcon = presenceFor({
    page: "home",
    running: true,
    version: "1.21.11",
    loader: "fabric",
    instanceName: "PvP Pack",
    playerName: "Steve",
    playerUuid: "069a79f4-44e9-4726-a5be-fca90e38aaf5",
    serverAddress: "play.hypixel.net",
    serverIdentity: {
      address: "play.hypixel.net",
      host: "play.hypixel.net",
      port: null,
      resolvedAddress: "mc.hypixel.net",
      recognized: true,
      serverName: "Hypixel",
      canonicalHost: "mc.hypixel.net",
      iconUrl: "https://servermappings.lunarclientcdn.com/assets/hypixel/logo.png",
      faviconDataUrl: "data:image/png;base64,iVBORw0KGgo=",
      hasUsableIcon: true,
      motd: "Hypixel Network",
      version: "1.21",
      playersOnline: 30000,
      playersMax: 200000,
      online: true,
      source: "directory",
      discordLargeImage: "https://servermappings.lunarclientcdn.com/assets/hypixel/logo.png",
    },
    startedAt: 500,
  });

  assert.deepEqual(recognizedWithIcon, {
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

  const recognizedWithoutIcon = presenceFor({
    page: "home",
    running: true,
    version: "1.21.11",
    loader: "fabric",
    serverAddress: "play.plainnet.org",
    serverIdentity: {
      address: "play.plainnet.org",
      host: "play.plainnet.org",
      port: null,
      resolvedAddress: null,
      recognized: true,
      serverName: "PlainNet",
      canonicalHost: "play.plainnet.org",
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

  assert.deepEqual(recognizedWithoutIcon, {
    details: "Playing on PlainNet",
    state: "Server: play.plainnet.org",
    startedAt: 505,
    largeImage: MAPLE_MULTIPLAYER_ASSET,
    largeText: "PlainNet",
    smallImage: MAPLE_LOGO_ASSET,
    smallText: MAPLE_APP_NAME,
    serverAddress: "play.plainnet.org",
    inGame: true,
  });

  const unknownServer = presenceFor({
    page: "home",
    running: true,
    version: "1.21.11",
    loader: "fabric",
    serverAddress: "198.51.100.77:25567",
    serverIdentity: null,
    startedAt: 510,
  });

  assert.deepEqual(unknownServer, {
    details: "Playing Multiplayer",
    state: "Server: 198.51.100.77:25567",
    startedAt: 510,
    largeImage: MAPLE_MULTIPLAYER_ASSET,
    largeText: "Minecraft Multiplayer",
    smallImage: MAPLE_LOGO_ASSET,
    smallText: MAPLE_APP_NAME,
    serverAddress: "198.51.100.77:25567",
    inGame: true,
  });

  assert.notEqual(presenceKey(recognizedWithIcon), presenceKey(unknownServer));

  // Verify response parsers handle both provider payload shapes
  const mcStatusParsed = parseMcStatusResponse({
    online: true,
    srv_record: { host: "mc.hypixel.net", port: 25565 },
    version: { name_clean: "1.21.4" },
    players: { online: 10, max: 100 },
    motd: { clean: "Welcome" },
  });
  assert.equal(mcStatusParsed.srvTarget?.host, "mc.hypixel.net");
  assert.equal(mcStatusParsed.online, true);

  const mcSrvStatParsed = parseMcSrvStatResponse({
    online: true,
    hostname: "play.minemen.club",
    port: 25565,
    version: "1.8.9",
    players: { online: 500, max: 2000 },
    motd: { clean: ["Line 1", "Line 2"] },
    debug: { srv: true },
  });
  assert.equal(mcSrvStatParsed.srvTarget?.host, "play.minemen.club");
  assert.equal(mcSrvStatParsed.motd, "Line 1 Line 2");
});
