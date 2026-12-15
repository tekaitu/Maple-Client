// @vitest-environment jsdom
import { afterEach, describe, expect, it } from "vitest";
import {
  CATALOGS,
  LANGUAGE_STORAGE_KEY,
  LANGUAGES,
  SUPPORTED_LANGUAGES,
  applyDocumentDirection,
  formatPlaytimeLocalized,
  getLanguageDirection,
  normalizeLanguage,
  readStoredLanguage,
  translate,
  translateFromCatalogs,
  writeStoredLanguage,
  type AppLanguage,
} from "../src/i18n";

function collectLeafEntries(node: unknown, prefix = ""): Array<[string, string]> {
  if (!node || typeof node !== "object") return [];
  const entries: Array<[string, string]> = [];
  for (const [k, v] of Object.entries(node as Record<string, unknown>)) {
    const path = prefix ? `${prefix}.${k}` : k;
    if (typeof v === "string") {
      entries.push([path, v]);
    } else if (v && typeof v === "object") {
      entries.push(...collectLeafEntries(v, path));
    }
  }
  return entries;
}

afterEach(() => {
  window.localStorage.clear();
  document.documentElement.dir = "ltr";
  document.documentElement.lang = "en";
});

describe("i18n catalogs, fallback, RTL, and brand preservation", () => {
  it("supports the five documented languages with full key parity", () => {
    expect(SUPPORTED_LANGUAGES).toEqual(["en", "es", "ar", "pt", "fr"]);
    expect(LANGUAGES.map((l) => l.code)).toEqual(["en", "es", "ar", "pt", "fr"]);

    const enLeaves = collectLeafEntries(CATALOGS.en);
    expect(enLeaves.length).toBeGreaterThan(150);

    for (const lang of SUPPORTED_LANGUAGES) {
      const langMap = new Map(collectLeafEntries(CATALOGS[lang]));
      for (const [key] of enLeaves) {
        const translated = langMap.get(key);
        expect(translated, `Missing key "${key}" in locale "${lang}"`).toBeTypeOf("string");
        expect(translated!.trim().length, `Empty value for "${key}" in locale "${lang}"`).toBeGreaterThan(0);
      }
      expect(langMap.size).toBe(enLeaves.length);
    }
  });

  it("normalizes region codes and safely falls back to English", () => {
    expect(normalizeLanguage(null)).toBe("en");
    expect(normalizeLanguage("")).toBe("en");
    expect(normalizeLanguage("de-DE")).toBe("en");
    expect(normalizeLanguage("es-MX")).toBe("es");
    expect(normalizeLanguage("AR_SA")).toBe("ar");
    expect(normalizeLanguage("pt_BR")).toBe("pt");
    expect(normalizeLanguage("fr-CA")).toBe("fr");

    const partialEs = {
      common: { close: "Cerrar", cancel: "   " },
    };
    expect(translateFromCatalogs("es", "common.close", undefined, { es: partialEs })).toBe("Cerrar");
    expect(translateFromCatalogs("es", "common.cancel", undefined, { es: partialEs })).toBe("Cancel");
    expect(translateFromCatalogs("es", "settings.title", undefined, { es: partialEs })).toBe("Settings");
  });

  it("applies RTL direction for Arabic and LTR for all other languages", () => {
    expect(getLanguageDirection("ar")).toBe("rtl");
    expect(getLanguageDirection("en")).toBe("ltr");
    expect(getLanguageDirection("es")).toBe("ltr");
    expect(getLanguageDirection("pt")).toBe("ltr");
    expect(getLanguageDirection("fr")).toBe("ltr");

    expect(applyDocumentDirection("ar")).toBe("rtl");
    expect(document.documentElement.dir).toBe("rtl");
    expect(document.documentElement.lang).toBe("ar");

    expect(applyDocumentDirection("fr")).toBe("ltr");
    expect(document.documentElement.dir).toBe("ltr");
    expect(document.documentElement.lang).toBe("fr");

    writeStoredLanguage("pt");
    expect(window.localStorage.getItem(LANGUAGE_STORAGE_KEY)).toBe("pt");
    expect(readStoredLanguage()).toBe("pt");
  });

  it("preserves brand names untranslated across all locales", () => {
    const brandTokens: Array<[Parameters<typeof translate>[1], string]> = [
      ["nav.homeBrandAria", "Maple Client"],
      ["settings.general.languageDescription", "Maple Client"],
      ["friends.limit.upgradeCta", "Maple+"],
      ["header.microsoft", "Microsoft"],
      ["settings.general.joinDiscord", "Discord"],
    ];

    for (const lang of SUPPORTED_LANGUAGES) {
      for (const [key, expectedToken] of brandTokens) {
        expect(translate(lang, key)).toContain(expectedToken);
      }
    }
  });

  it("formats localized playtime cleanly in every language", () => {
    for (const lang of SUPPORTED_LANGUAGES as readonly AppLanguage[]) {
      expect(formatPlaytimeLocalized(0, lang)).toBe(translate(lang, "playtime.noneYet"));
      expect(formatPlaytimeLocalized(20_000, lang)).toBe(translate(lang, "playtime.justStarted"));
      expect(formatPlaytimeLocalized(12 * 60_000, lang)).toContain("12");
      const twoHoursFive = formatPlaytimeLocalized(2 * 3_600_000 + 5 * 60_000, lang);
      expect(twoHoursFive).toContain("2");
      expect(twoHoursFive).toContain("5");
    }
  });
});
