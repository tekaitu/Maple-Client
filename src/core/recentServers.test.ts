import test from "node:test";
import assert from "node:assert/strict";
import {
  cleanServerMotd,
  clearRecentServers,
  markRecentServerClosed,
  normalizeServerAddress,
  readRecentServers,
  recordRecentServer,
  removeRecentServer,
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
      icon: "data:image/png;base64,AAAA",
    },
    store,
  );
  assert.equal(updated[0]?.serverName, "Hypixel");
  assert.equal(updated[0]?.motd, "Hypixel Network [1.8-1.21]");
  assert.equal(updated[0]?.icon, "data:image/png;base64,AAAA");
});
