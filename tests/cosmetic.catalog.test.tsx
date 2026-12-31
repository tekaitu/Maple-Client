// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, cleanup, renderHook, waitFor } from "@testing-library/react";
import { api } from "../src/api/client";
import type { MapleAccountSnapshot, MapleCosmeticCatalogResponse } from "../src/api/types";
import { useMapleAccount } from "../src/hooks/useMapleAccount";

vi.mock("../src/api/client", async () => {
  const { createApiMock, mockErrorMessage } = await import("./helpers/mockApi");
  return { api: createApiMock(), errorMessage: mockErrorMessage };
});

const mocked = vi.mocked(api);
const FIRST_UUID = "0123456789abcdef0123456789abcdef";
const SECOND_UUID = "fedcba9876543210fedcba9876543210";

function snapshot(minecraftUuid: string): MapleAccountSnapshot {
  return {
    signedIn: true,
    websiteUrl: "https://mapleclient.net",
    accountId: "maple-account",
    username: "Steve",
    minecraftUuid,
    minecraftVerified: true,
    verifiedBadge: true,
    role: null,
    badges: [],
    badgeDetails: [],
    discord: { linked: false, discordId: null, username: null, linkedAt: null },
    entitlement: { maplePlus: false, tier: "free", expiresAt: null, badge: "none" },
    shardsBalance: 0,
    pendingShardsBalance: 0,
    cosmetics: [],
    syncedSettings: null,
    syncedAt: null,
    message: null,
  };
}

const result: MapleCosmeticCatalogResponse = { catalog: [], ownedCosmetics: [] };

describe("shared cosmetic catalog", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  afterEach(cleanup);

  it("caches refreshes briefly and clears catalog state when the Minecraft identity changes", async () => {
    mocked.mapleRestoreAccount.mockResolvedValue(snapshot(FIRST_UUID));
    mocked.mapleSyncAccount.mockResolvedValue(snapshot(SECOND_UUID));
    mocked.mapleCosmeticCatalog.mockResolvedValue(result);

    const { result: hook } = renderHook(() => useMapleAccount(true));
    await waitFor(() => expect(hook.current.snapshot?.minecraftUuid).toBe(FIRST_UUID));

    await act(async () => hook.current.loadCosmeticCatalog());
    await act(async () => hook.current.loadCosmeticCatalog());
    expect(mocked.mapleCosmeticCatalog).toHaveBeenCalledTimes(1);

    await act(async () => hook.current.loadCosmeticCatalog(true));
    expect(mocked.mapleCosmeticCatalog).toHaveBeenCalledTimes(2);

    await act(async () => hook.current.refresh());
    expect(hook.current.snapshot?.minecraftUuid).toBe(SECOND_UUID);
    expect(hook.current.cosmeticCatalog).toBeNull();

    await act(async () => hook.current.loadCosmeticCatalog());
    expect(mocked.mapleCosmeticCatalog).toHaveBeenCalledTimes(3);
  });
});
