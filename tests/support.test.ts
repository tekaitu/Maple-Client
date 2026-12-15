// @vitest-environment jsdom
import { afterEach, describe, expect, it } from "vitest";
import {
  DEFAULT_SUPPORT_DRAFT,
  SUPPORT_CATEGORIES,
  buildSupportReferenceCode,
  categoryAllowsAnonymous,
  clearSupportDraft,
  formatSupportClipboardSummary,
  isMapleAccountComplete,
  isValidSupportContact,
  readSupportDraft,
  validateSupportDraft,
  writeSupportDraft,
} from "../src/core/support";
import type { MapleAccountSnapshot } from "../src/api/types";

function makeSnapshot(over: Partial<MapleAccountSnapshot> = {}): MapleAccountSnapshot {
  return {
    signedIn: false,
    websiteUrl: "https://mapleclient.net",
    accountId: null,
    username: null,
    minecraftUuid: null,
    minecraftVerified: false,
    verifiedBadge: false,
    role: "member",
    badges: [],
    discord: { linked: false, discordId: null, username: null, linkedAt: null },
    entitlement: { maplePlus: false, tier: "free", expiresAt: null, badge: "none" },
    shardsBalance: 0,
    cosmetics: [],
    syncedSettings: null,
    syncedAt: "2026-12-13T10:00:00Z",
    message: null,
    ...over,
  };
}

afterEach(() => {
  window.localStorage.clear();
});

describe("support rules, validation, and local draft persistence", () => {
  it("distinguishes anonymous-allowed categories from sign-in-required categories", () => {
    expect(SUPPORT_CATEGORIES.map((c) => c.id)).toEqual([
      "bug_report",
      "crash_help",
      "connection_issue",
      "account_access",
      "purchases_maple_plus",
      "safety_appeal",
    ]);

    expect(categoryAllowsAnonymous("bug_report")).toBe(true);
    expect(categoryAllowsAnonymous("crash_help")).toBe(true);
    expect(categoryAllowsAnonymous("connection_issue")).toBe(true);
    expect(categoryAllowsAnonymous("account_access")).toBe(false);
    expect(categoryAllowsAnonymous("purchases_maple_plus")).toBe(false);
    expect(categoryAllowsAnonymous("safety_appeal")).toBe(false);
  });

  it("checks whether Maple account identity is complete", () => {
    expect(isMapleAccountComplete(null)).toBe(false);
    expect(isMapleAccountComplete(makeSnapshot({ signedIn: true, minecraftVerified: false }))).toBe(false);
    expect(isMapleAccountComplete(makeSnapshot({ signedIn: true, minecraftVerified: true }))).toBe(true);
  });

  it("validates email and Discord handle contacts accurately", () => {
    expect(isValidSupportContact("player@example.com")).toBe(true);
    expect(isValidSupportContact("maple_user")).toBe(true);
    expect(isValidSupportContact("legacyuser#1234")).toBe(true);
    expect(isValidSupportContact("")).toBe(false);
    expect(isValidSupportContact("not-an-email@")).toBe(false);
    expect(isValidSupportContact("a")).toBe(false);
  });

  it("enforces anonymous contact details when signed out and gates account categories", () => {
    const missingContact = validateSupportDraft(
      {
        category: "bug_report",
        subject: "Hud overlap in 1.21.11",
        details: "When I open inventory, keystrokes overlaps chat.",
        contactName: "",
        contactHandle: "bad@",
      },
      { accountCompleted: false },
    );
    expect(missingContact.valid).toBe(false);
    expect(missingContact.errors.contactName).toBe("support.validation.contactNameRequired");
    expect(missingContact.errors.contactHandle).toBe("support.validation.contactEmailInvalid");

    const validAnonymous = validateSupportDraft(
      {
        category: "crash_help",
        subject: "Crash on launch",
        details: "Exit code 1 immediately after Java 21 starts Fabric.",
        contactName: "Alex",
        contactHandle: "alex@example.com",
      },
      { accountCompleted: false },
    );
    expect(validAnonymous.valid).toBe(true);

    const gatedSignedOut = validateSupportDraft(
      {
        category: "purchases_maple_plus",
        subject: "Missing Maple+ badge",
        details: "Subscribed an hour ago and badge is not visible yet.",
        contactName: "Alex",
        contactHandle: "alex@example.com",
      },
      { accountCompleted: false },
    );
    expect(gatedSignedOut.valid).toBe(false);
    expect(gatedSignedOut.errors.category).toBe("support.validation.categoryRequiresSignIn");

    const validAuthenticated = validateSupportDraft(
      {
        category: "purchases_maple_plus",
        subject: "Missing Maple+ badge",
        details: "Subscribed an hour ago and badge is not visible yet.",
        contactName: "",
        contactHandle: "",
      },
      { accountCompleted: true },
    );
    expect(validAuthenticated.valid).toBe(true);
  });

  it("persists and clears local drafts and builds copyable summaries", () => {
    expect(readSupportDraft()).toEqual(DEFAULT_SUPPORT_DRAFT);

    const draft = {
      category: "connection_issue" as const,
      subject: "Relay timeout",
      details: "Social panel fails to reach website after waking from sleep.",
      contactName: "Steve",
      contactHandle: "steve_mc",
    };
    writeSupportDraft(draft);
    expect(readSupportDraft()).toEqual(draft);

    const ref = buildSupportReferenceCode(1_700_000_000_000);
    expect(ref).toMatch(/^MC-[A-Z0-9]+-[A-Z0-9]{4}$/);
    const summary = formatSupportClipboardSummary(draft, {
      referenceCode: ref,
      appVersion: "0.3.4",
    });
    expect(summary).toContain(ref);
    expect(summary).toContain("Steve (steve_mc)");
    expect(summary).toContain("Maple Client v0.3.4");

    clearSupportDraft();
    expect(readSupportDraft()).toEqual(DEFAULT_SUPPORT_DRAFT);
  });
});
