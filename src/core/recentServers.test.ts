import test from "node:test";
import assert from "node:assert/strict";
import {
  MAX_RECENT_SERVERS,
  MAX_PINNED_RECENT_SERVERS,
  PINNED_RECENT_SERVERS_STORAGE_KEY,
  RECENT_SERVERS_STORAGE_KEY,
  cleanServerMotd,
  clearRecentServers,
  markRecentServerClosed,
  mergeSavedProxies,
  normalizeServerAddress,
  parseMinecraftMotd,
  preserveColoredServerMotd,
  readRecentServers,
  readPinnedRecentServers,
  recordRecentServer,
  removeRecentServer,
  setRecentServerPinned,
  stripDiscordPromos,
  updateRecentServerMetadata,
} from "./servers";

function memoryStorage() {
  const map = new Map<string, string>();
  return {
    getItem: (key: string) => map.get(key) ?? null,
    setItem: (key: string, value: string) => {
      map.set(key, value);
    },
  };
}

test("normalizeServerAddress canonicalizes default port and whitespace", () => {
  assert.equal(normalizeServerAddress("  PLAY.HYPIXEL.NET:25565/ "), "play.hypixel.net");
  assert.equal(normalizeServerAddress("mc.example.org:25566"), "mc.example.org:25566");
  assert.equal(normalizeServerAddress("   "), null);
});

test("recordRecentServer deduplicates and markRecentServerClosed preserves last active server order", () => {
  const store = memoryStorage();
  recordRecentServer(
    { address: "play.hypixel.net:25565", instanceId: "a", instanceName: "PvP", minecraft: "1.21.11", at: 1000 },
    store,
  );
  recordRecentServer(
    { address: "play.minemen.club", instanceId: "a", instanceName: "PvP", minecraft: "1.21.11", at: 2000 },
    store,
  );
  // Simulate disconnecting and closing game after playing hypixel again
  markRecentServerClosed(
    "play.hypixel.net",
    { instanceId: "a", instanceName: "PvP", minecraft: "1.21.11", at: 5000 },
    store,
  );

  const list = readRecentServers(store);
  assert.equal(list.length, 2);
  assert.equal(list[0]?.address, "play.hypixel.net");
  assert.equal(list[0]?.lastLeftAt, 5000);
  assert.equal(list[1]?.address, "play.minemen.club");
});

test("removeRecentServer and clearRecentServers clean history accurately", () => {
  const store = memoryStorage();
  recordRecentServer({ address: "play.hypixel.net", at: 100 }, store);
  recordRecentServer({ address: "eu.minemen.club", at: 200 }, store);

  const afterRemove = removeRecentServer("play.hypixel.net:25565", store);
  assert.deepEqual(
    afterRemove.map((s) => s.address),
    ["eu.minemen.club"],
  );

  const afterClear = clearRecentServers(store);
  assert.equal(afterClear.length, 0);
  assert.equal(readRecentServers(store).length, 0);
});

test("cleanServerMotd strips section codes and updateRecentServerMetadata caches server info", () => {
  assert.equal(cleanServerMotd("§aHypixel Network §c[1.8-1.21]\n§eSkyBlock"), "Hypixel Network [1.8-1.21] SkyBlock");
  assert.equal(cleanServerMotd("   "), null);

  const store = memoryStorage();
  recordRecentServer({ address: "play.hypixel.net", at: 100 }, store);
  const updated = updateRecentServerMetadata(
    "play.hypixel.net:25565",
    {
      serverName: "Hypixel",
      motd: "§bHypixel Network §7[1.8-1.21]",
      motdFormatted: "§bHypixel Network §7[1.8-1.21] §8| §9discord.gg/hypixel",
      icon: "data:image/png;base64,AAAA",
    },
    store,
  );
  assert.equal(updated[0]?.serverName, "Hypixel");
  assert.equal(updated[0]?.motd, "Hypixel Network [1.8-1.21]");
  assert.equal(updated[0]?.motdFormatted, "§bHypixel Network §7[1.8-1.21]");
  assert.equal(updated[0]?.icon, "data:image/png;base64,AAAA");
});

test("stripDiscordPromos and parseMinecraftMotd remove invites while keeping Minecraft colors", () => {
  const raw = "§6§lMaple SMP §7— Autumn Season §8| §9Join our Discord: discord.gg/maple";
  assert.equal(stripDiscordPromos(raw), "§6§lMaple SMP §7— Autumn Season");
  assert.equal(preserveColoredServerMotd("§bSkyblock §8| §ehttps://discord.com/invite/abc123"), "§bSkyblock");
  assert.equal(cleanServerMotd("§aPvP Arena · .gg/arena"), "PvP Arena");

  const segs = parseMinecraftMotd("§6§lMaple §x§1§2§A§B§3§4Network §r§7- §ndiscord.gg/maple");
  assert.deepEqual(segs, [
    { text: "Maple ", color: "#FFAA00", bold: true, italic: false, underline: false, strikethrough: false },
    { text: "Network", color: "#12AB34", bold: false, italic: false, underline: false, strikethrough: false },
  ]);

  const hexSegs = parseMinecraftMotd("&#12AB34Emerald §oRealm §7[1.8.9]");
  assert.deepEqual(hexSegs, [
    { text: "Emerald ", color: "#12AB34", bold: false, italic: false, underline: false, strikethrough: false },
    { text: "Realm ", color: "#12AB34", bold: false, italic: true, underline: false, strikethrough: false },
    { text: "[1.8.9]", color: "#AAAAAA", bold: false, italic: false, underline: false, strikethrough: false },
  ]);
});

test("keeps a bounded recent history when recording and reading storage", () => {
  assert.equal(MAX_RECENT_SERVERS, 8);
  const store = memoryStorage();
  for (let index = 0; index < 10; index += 1) {
    recordRecentServer({ address: `server-${index}.example.net`, at: index + 100 }, store);
  }

  assert.deepEqual(
    readRecentServers(store).map((s) => s.address),
    Array.from({ length: 8 }, (_, index) => `server-${9 - index}.example.net`),
  );

  store.setItem(
    RECENT_SERVERS_STORAGE_KEY,
    JSON.stringify([
      { address: "old.example.net", lastJoinedAt: 100 },
      { address: "second.example.net", lastJoinedAt: 200 },
      { address: "first.example.net", lastJoinedAt: 300 },
    ]),
  );
  assert.deepEqual(
    readRecentServers(store).map((s) => s.address),
    ["first.example.net", "second.example.net", "old.example.net"],
  );
});

test("pins at most two recent servers ahead of newer history and clears pins on removal", () => {
  assert.equal(MAX_PINNED_RECENT_SERVERS, 2);
  const store = memoryStorage();
  recordRecentServer({ address: "pinned-a.example.net", at: 100 }, store);
  recordRecentServer({ address: "pinned-b.example.net", at: 200 }, store);
  recordRecentServer({ address: "newer.example.net", at: 300 }, store);

  assert.equal(setRecentServerPinned("pinned-a.example.net", true, store), true);
  assert.equal(setRecentServerPinned("pinned-b.example.net", true, store), true);
  assert.equal(setRecentServerPinned("newer.example.net", true, store), false);
  assert.deepEqual(readPinnedRecentServers(store), ["pinned-a.example.net", "pinned-b.example.net"]);

  recordRecentServer({ address: "newer-2.example.net", at: 400 }, store);
  assert.deepEqual(readRecentServers(store).slice(0, 2).map((server) => server.address), [
    "pinned-a.example.net",
    "pinned-b.example.net",
  ]);

  removeRecentServer("pinned-a.example.net", store);
  assert.deepEqual(readPinnedRecentServers(store), ["pinned-b.example.net"]);
  assert.equal(store.getItem(PINNED_RECENT_SERVERS_STORAGE_KEY), '["pinned-b.example.net"]');
});


test("proxies that older versions saved go back into the server the player picked", () => {
  const store = memoryStorage();
  const icon = "data:image/png;base64,AAAA";
  const add = (address: string, at: number, own = icon) => recordRecentServer({ address, at, icon: own }, store);
  add("network.example", 100);
  add("play.md-es.network.example", 400); // in the log
  add("play.lim-de.network.example", 300); // only looks like one
  add("eu.network.example", 200); // in the player's own list
  add("na.network.example", 150, "data:image/png;base64,BBBB"); // another server of the same network
  add("othernetwork.example", 120);
  const merged = mergeSavedProxies(
    { transfers: [["play.md-es.network.example", "network.example"]], listed: ["eu.network.example"] },
    store,
    450,
  );
  assert.deepEqual(merged.map((s) => s.address).sort(), [
    "eu.network.example",
    "na.network.example",
    "network.example",
    "othernetwork.example",
  ]);
  assert.equal(readRecentServers(store).find((s) => s.address === "network.example")?.lastJoinedAt, 400);

  // A regional address the player joins from now on is a choice and stays.
  add("play.md-es.network.example", 500);
  const evidence = { transfers: [["play.md-es.network.example", "network.example"]] as [string, string][], listed: [] };
  assert.equal(mergeSavedProxies(evidence, store, 600).length, 5);
});

test("a saved proxy is still cleaned up when the proof turns up after the first start", () => {
  const store = memoryStorage();
  recordRecentServer({ address: "play.md-es.network.example", at: 100 }, store);
  assert.equal(mergeSavedProxies({ transfers: [], listed: [] }, store, 200).length, 1);
  recordRecentServer({ address: "network.example", at: 300 }, store);
  const merged = mergeSavedProxies({ transfers: [["play.md-es.network.example", "network.example"]], listed: [] }, store, 400);
  assert.deepEqual(merged.map((s) => [s.address, s.lastJoinedAt]), [["network.example", 300]]);
});

test("a saved proxy takes the picked address when that is not saved itself", () => {
  const store = memoryStorage();
  recordRecentServer({ address: "play.lon-uk.network.example", at: 100 }, store);
  recordRecentServer({ address: "play.md-es.network.example", at: 200 }, store);
  const merged = mergeSavedProxies(
    {
      transfers: [
        ["play.lon-uk.network.example", "network.example"],
        ["play.md-es.network.example", "network.example"],
      ],
      listed: [],
    },
    store,
  );
  assert.deepEqual(merged.map((s) => [s.address, s.lastJoinedAt]), [["network.example", 200]]);
});
