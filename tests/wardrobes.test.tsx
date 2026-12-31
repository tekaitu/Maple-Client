// @vitest-environment jsdom
import { createRef, useState } from "react";
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { MapleCosmeticItem, OwnedCape } from "../src/api/types";

vi.mock("../src/api/client", async () => {
  const { createApiMock, mockErrorMessage } = await import("./helpers/mockApi");
  return { api: createApiMock(), errorMessage: mockErrorMessage };
});

import { api } from "../src/api/client";
import { ProfileMenu } from "../src/components/ProfileMenu";
import type { AppData } from "../src/hooks/useAppData";
import { I18nProvider } from "../src/i18n";
import { CapesPage } from "../src/pages/Capes";
import { ClosetPage } from "../src/pages/Closet";

const mocked = vi.mocked(api, true);
const UUID = "0123456789abcdef0123456789abcdef";

const item = (id: string, name: string, kind: string, equipped = false) =>
  ({ id, name, kind, equipped, textureUrl: null, modelUrl: null }) as unknown as MapleCosmeticItem;

const maple = (cosmetics: MapleCosmeticItem[] = [], signedIn = true, catalog: MapleCosmeticItem[] | null = null) => ({
  snapshot: { signedIn, username: "Steve", shardsBalance: 1250, cosmetics, entitlement: { maplePlus: false, tier: "free", expiresAt: null } },
  cosmeticCatalog: catalog,
  catalogBusy: false,
  loadCosmeticCatalog: vi.fn(async () => undefined),
  busy: false,
  error: null,
  equipCosmetic: vi.fn(async () => undefined),
  wearCosmetics: vi.fn(async () => undefined),
  refreshCosmetics: vi.fn(async () => undefined),
  restoreAccount: vi.fn(async () => undefined),
});
const account = (signedIn = true) => ({
  state: signedIn ? { phase: "signedIn", profile: { id: UUID, name: "Steve", ownsMinecraft: true }, note: null } : { phase: "signedOut", message: null },
  accounts: signedIn ? [{ id: UUID, name: "Steve" }, { id: "f".repeat(32), name: "Alex" }] : [],
  activeId: signedIn ? UUID : null,
  signIn: vi.fn(),
  signOut: vi.fn(),
  switchAccount: vi.fn(),
});
const page = (m = maple(), a = account()) => ({ maple: m, account: a }) as unknown as AppData;
const playAs = (mode: "microsoft" | "offline", name = "") => {
  window.localStorage.setItem("unlimited.playMode", mode);
  window.localStorage.setItem("unlimited.username", name);
  window.dispatchEvent(new Event("cirrus:play-as"));
};
const show = (node: React.ReactNode) => render(<I18nProvider initialLanguage="en">{node}</I18nProvider>);

beforeEach(() => {
  window.localStorage.clear();
  playAs("microsoft");
  mocked.playerAppearance.mockResolvedValue({ id: UUID, name: "Steve", skin: "data:image/png;base64,AAAA", model: "classic", cape: null, legacy: false } as never);
});
afterEach(() => {
  cleanup();
  vi.resetAllMocks();
});

describe("Maple closet", () => {
  const owned = [item("w", "Ember wings", "wings", true), item("h", "Straw hat", "hats"), item("p", "Fox", "pets"), item("b", "Satchel", "back_items")];

  it("offers only the kinds that are owned and narrows the list to one", () => {
    show(<ClosetPage data={page(maple(owned))} onSignIn={vi.fn()} />);
    const kinds = within(screen.getByRole("group", { name: /kind/i }));
    expect(kinds.getByRole("button", { name: /Wings/ })).toBeTruthy();
    expect(kinds.queryByRole("button", { name: /Cloaks/ })).toBeNull();
    fireEvent.click(kinds.getByRole("button", { name: /Pets/ }));
    expect(screen.getByRole("button", { name: /Try on Fox/ })).toBeTruthy();
    expect(screen.queryByRole("button", { name: /Try on Straw hat/ })).toBeNull();
  });

  it("trying something on changes nothing until it is equipped", () => {
    const m = maple(owned);
    show(<ClosetPage data={page(m)} onSignIn={vi.fn()} />);
    fireEvent.click(screen.getByRole("button", { name: /Try on Straw hat/ }));
    expect(m.equipCosmetic).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "Equip" }));
    expect(m.equipCosmetic).toHaveBeenCalledWith("h", true);
  });

  it("browses unowned catalog items, previews them, and never offers equip", () => {
    const available = { ...item("a", "Aurora Crown", "hats"), owned: false };
    const m = maple(owned, true, [...owned.map((one) => ({ ...one, owned: true })), available]);
    show(<ClosetPage data={page(m)} onSignIn={vi.fn()} />);
    expect(screen.queryByRole("button", { name: /Aurora Crown/ })).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: /Available/ }));
    fireEvent.click(screen.getByRole("button", { name: /Try on Aurora Crown/ }));
    expect(screen.getByText("Trying on")).toBeTruthy();
    expect(screen.getAllByRole("button", { name: "Open the shop" })).toHaveLength(2);
    expect(screen.queryByRole("button", { name: "Equip" })).toBeNull();
    expect(m.equipCosmetic).not.toHaveBeenCalled();
  });

  it("takes off what is worn", () => {
    const m = maple(owned);
    show(<ClosetPage data={page(m)} onSignIn={vi.fn()} />);
    fireEvent.click(within(screen.getByRole("list", { name: "You wear" })).getByRole("button"));
    expect(m.equipCosmetic).toHaveBeenCalledWith("w", false);
  });

  it("saves what is worn as an outfit, wears it again and deletes it", () => {
    const m = maple(owned);
    show(<ClosetPage data={page(m)} onSignIn={vi.fn()} />);
    fireEvent.change(screen.getByLabelText(/Outfit name/i), { target: { value: "Night" } });
    fireEvent.click(screen.getByRole("button", { name: /Save/ }));
    fireEvent.click(screen.getByRole("button", { name: /Wear.*Night/ }));
    expect(m.wearCosmetics).toHaveBeenCalledWith(["w"]);
    // Without anything of it left, it would only take everything off.
    cleanup();
    show(<ClosetPage data={page(maple([item("other", "Something else", "hats")]))} onSignIn={vi.fn()} />);
    expect((screen.getByRole("button", { name: /Wear.*Night/ }) as HTMLButtonElement).disabled).toBe(true);
    fireEvent.click(screen.getByRole("button", { name: /Delete.*Night/ }));
    expect(screen.queryByRole("button", { name: /Wear.*Night/ })).toBeNull();
  });

  it("asks a signed-out player to sign in", () => {
    const signIn = vi.fn();
    show(<ClosetPage data={page(maple([], false), account(false))} onSignIn={signIn} />);
    fireEvent.click(screen.getByRole("button", { name: "Sign in" }));
    expect(signIn).toHaveBeenCalled();
  });
});

describe("Minecraft capes", () => {
  const cape = (id: string, alias: string, active = false): OwnedCape => ({ id, alias, active, cape: "data:image/png;base64,AAAA" }) as OwnedCape;

  it("changes the account's cape only when asked, and says what happened", async () => {
    mocked.accountCapes.mockResolvedValue([cape("a", "Migrator", true), cape("b", "Vanilla")]);
    mocked.showCape.mockResolvedValue([cape("a", "Migrator"), cape("b", "Vanilla", true)]);
    show(<CapesPage data={page()} onNavigate={vi.fn()} onSignIn={vi.fn()} />);
    fireEvent.click(await screen.findByRole("button", { name: /Vanilla/ }));
    expect(mocked.showCape).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: /^Wear/ }));
    await waitFor(() => expect(mocked.showCape).toHaveBeenCalledWith("b"));
    expect(await screen.findByText("You wear Vanilla now.")).toBeTruthy();
  });

  it("can take the cape off", async () => {
    mocked.accountCapes.mockResolvedValue([cape("a", "Migrator", true)]);
    mocked.showCape.mockResolvedValue([cape("a", "Migrator")]);
    show(<CapesPage data={page()} onNavigate={vi.fn()} onSignIn={vi.fn()} />);
    await screen.findByRole("button", { name: /Migrator/ });
    fireEvent.click(screen.getByRole("button", { name: /No cape/ }));
    fireEvent.click(screen.getAllByRole("button", { name: /cape/i }).find((one) => one.className.includes("ui-btn-primary"))!);
    await waitFor(() => expect(mocked.showCape).toHaveBeenCalledWith(null));
  });

  it("keeps Maple cloaks out and links to the closet when one covers the cape", async () => {
    mocked.accountCapes.mockResolvedValue([cape("a", "Migrator", true)]);
    const go = vi.fn();
    show(<CapesPage data={page(maple([item("c", "Hu Tao", "cloaks", true)]))} onNavigate={go} onSignIn={vi.fn()} />);
    await screen.findByRole("button", { name: /Migrator/ });
    fireEvent.click(screen.getByRole("button", { name: /Hu Tao/ }));
    expect(go).toHaveBeenCalledWith("closet");
  });

  it("says why the capes are missing and tries again", async () => {
    mocked.accountCapes.mockRejectedValueOnce("Minecraft did not answer.").mockResolvedValue([]);
    show(<CapesPage data={page()} onNavigate={vi.fn()} onSignIn={vi.fn()} />);
    expect(await screen.findByText("Minecraft did not answer.")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));
    await waitFor(() => expect(screen.queryByText("Minecraft did not answer.")).toBeNull());
  });
});

describe("Profile menu", () => {
  function Menu({ a, go }: { a: ReturnType<typeof account>; go: (page: string) => void }) {
    const [open, setOpen] = useState(true);
    return <ProfileMenu open={open} account={a as never} maple={maple() as never} anchorRef={createRef()} onClose={() => setOpen(false)} onNavigate={go} />;
  }

  it("switches accounts, opens the wardrobes and closes with Escape", async () => {
    const a = account();
    const go = vi.fn();
    show(<Menu a={a} go={go} />);
    const menu = within(await screen.findByRole("dialog", { name: "Account" }));
    fireEvent.click(menu.getByRole("button", { name: /Alex/ }));
    expect(a.switchAccount).toHaveBeenCalledWith("f".repeat(32));
    expect(screen.queryByRole("dialog", { name: "Account" })).toBeNull();
    cleanup();
    show(<Menu a={a} go={go} />);
    fireEvent.click(await screen.findByRole("button", { name: /Change skin/ }));
    expect(go).toHaveBeenCalledWith("skins");
    cleanup();
    show(<Menu a={a} go={go} />);
    await screen.findByRole("dialog", { name: "Account" });
    fireEvent.keyDown(window, { key: "Escape" });
    expect(screen.queryByRole("dialog", { name: "Account" })).toBeNull();
  });

  it("shows the offline player without the account's details", async () => {
    playAs("offline", "Notch_2");
    show(<Menu a={account()} go={vi.fn()} />);
    const menu = within(await screen.findByRole("dialog", { name: "Account" }));
    expect(menu.getAllByText("Notch_2").length).toBeGreaterThan(0);
    expect(menu.queryByText(/Shards/)).toBeNull();
  });
});
