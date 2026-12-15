import type { MapleAccountSnapshot } from "../api/types";
import { WEBSITE_URL } from "./brand";

export type SupportCategoryId =
  | "bug_report"
  | "crash_help"
  | "connection_issue"
  | "account_access"
  | "purchases_maple_plus"
  | "safety_appeal";

export interface SupportCategoryMeta {
  id: SupportCategoryId;
  anonymousAllowed: boolean;
}

export const SUPPORT_CATEGORIES: readonly SupportCategoryMeta[] = [
  { id: "bug_report", anonymousAllowed: true },
  { id: "crash_help", anonymousAllowed: true },
  { id: "connection_issue", anonymousAllowed: true },
  { id: "account_access", anonymousAllowed: false },
  { id: "purchases_maple_plus", anonymousAllowed: false },
  { id: "safety_appeal", anonymousAllowed: false },
] as const;

export const SUPPORT_PORTAL_URL = `${WEBSITE_URL}/support`;
const SUPPORT_DRAFT_KEY = "maple.support.draft.v1";

export interface SupportDraft {
  category: SupportCategoryId;
  subject: string;
  details: string;
  contactName: string;
  contactHandle: string;
}

export const DEFAULT_SUPPORT_DRAFT: SupportDraft = {
  category: "bug_report",
  subject: "",
  details: "",
  contactName: "",
  contactHandle: "",
};

export function getSupportCategoryMeta(id: SupportCategoryId): SupportCategoryMeta {
  return SUPPORT_CATEGORIES.find((c) => c.id === id) ?? SUPPORT_CATEGORIES[0];
}

export function isMapleAccountComplete(snapshot: MapleAccountSnapshot | null | undefined): boolean {
  return Boolean(snapshot?.signedIn && snapshot?.minecraftVerified);
}

export function categoryAllowsAnonymous(id: SupportCategoryId): boolean {
  return getSupportCategoryMeta(id).anonymousAllowed;
}

export function readSupportDraft(): SupportDraft {
  try {
    const raw = window.localStorage.getItem(SUPPORT_DRAFT_KEY);
    if (!raw) return DEFAULT_SUPPORT_DRAFT;
    const parsed = JSON.parse(raw) as Partial<SupportDraft>;
    const category = SUPPORT_CATEGORIES.some((c) => c.id === parsed.category)
      ? (parsed.category as SupportCategoryId)
      : DEFAULT_SUPPORT_DRAFT.category;
    return {
      category,
      subject: typeof parsed.subject === "string" ? parsed.subject : "",
      details: typeof parsed.details === "string" ? parsed.details : "",
      contactName: typeof parsed.contactName === "string" ? parsed.contactName : "",
      contactHandle: typeof parsed.contactHandle === "string" ? parsed.contactHandle : "",
    };
  } catch {
    return DEFAULT_SUPPORT_DRAFT;
  }
}

export function writeSupportDraft(draft: SupportDraft): void {
  try {
    window.localStorage.setItem(SUPPORT_DRAFT_KEY, JSON.stringify(draft));
  } catch {
    /* draft preservation is best-effort */
  }
}

export function clearSupportDraft(): void {
  try {
    window.localStorage.removeItem(SUPPORT_DRAFT_KEY);
  } catch {
    /* ignore */
  }
}

export type SupportValidationField = "category" | "subject" | "details" | "contactName" | "contactHandle";

export type SupportValidationErrorKey =
  | "support.validation.categoryRequiresSignIn"
  | "support.validation.subjectRequired"
  | "support.validation.detailsRequired"
  | "support.validation.contactNameRequired"
  | "support.validation.contactEmailInvalid";

export interface SupportValidationResult {
  valid: boolean;
  errors: Partial<Record<SupportValidationField, SupportValidationErrorKey>>;
}

const EMAIL_LIKE_RE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const DISCORD_HANDLE_RE = /^[a-z0-9._]{2,32}(#[0-9]{4})?$/i;

export function isValidSupportContact(raw: string): boolean {
  const clean = raw.trim();
  if (!clean) return false;
  if (clean.includes("@")) return EMAIL_LIKE_RE.test(clean);
  return DISCORD_HANDLE_RE.test(clean);
}

/**
 * Enforces Maple Website anonymous vs authenticated support submission rules.
 * Anonymous categories require contact name + valid contact channel when signed out;
 * authenticated categories are blocked unless the player has a completed Maple account.
 */
export function validateSupportDraft(
  draft: SupportDraft,
  context: { accountCompleted: boolean },
): SupportValidationResult {
  const errors: Partial<Record<SupportValidationField, SupportValidationErrorKey>> = {};
  const meta = getSupportCategoryMeta(draft.category);

  if (!meta.anonymousAllowed && !context.accountCompleted) {
    errors.category = "support.validation.categoryRequiresSignIn";
  }
  if (draft.subject.trim().length < 4) {
    errors.subject = "support.validation.subjectRequired";
  }
  if (draft.details.trim().length < 15) {
    errors.details = "support.validation.detailsRequired";
  }
  if (!context.accountCompleted) {
    if (draft.contactName.trim().length < 2) {
      errors.contactName = "support.validation.contactNameRequired";
    }
    if (!isValidSupportContact(draft.contactHandle)) {
      errors.contactHandle = "support.validation.contactEmailInvalid";
    }
  }

  return {
    valid: Object.keys(errors).length === 0,
    errors,
  };
}

export function buildSupportReferenceCode(nowMs = Date.now()): string {
  const timePart = nowMs.toString(36).toUpperCase().slice(-5);
  const randPart = Math.random().toString(36).toUpperCase().slice(2, 6).padEnd(4, "0");
  return `MC-${timePart}-${randPart}`;
}

export function formatSupportClipboardSummary(
  draft: SupportDraft,
  opts: {
    referenceCode: string;
    accountName?: string | null;
    minecraftUuid?: string | null;
    appVersion?: string | null;
  },
): string {
  const lines = [
    `Reference: ${opts.referenceCode}`,
    `Category: ${draft.category}`,
    `Subject: ${draft.subject.trim()}`,
    opts.accountName
      ? `Account: ${opts.accountName}${opts.minecraftUuid ? ` (${opts.minecraftUuid})` : ""}`
      : `Contact: ${draft.contactName.trim()} (${draft.contactHandle.trim()})`,
    opts.appVersion ? `Client: Maple Client v${opts.appVersion}` : null,
    "",
    draft.details.trim(),
  ].filter((x): x is string => x !== null);
  return lines.join("\n");
}
