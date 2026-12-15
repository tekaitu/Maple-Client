import {
  createContext,
  createElement,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from "react";
import { ar } from "./locales/ar";
import { en } from "./locales/en";
import { es } from "./locales/es";
import { fr } from "./locales/fr";
import { pt } from "./locales/pt";
import {
  LANGUAGES,
  SUPPORTED_LANGUAGES,
  type AppLanguage,
  type LanguageMeta,
  type TextDirection,
  type TranslationCatalog,
} from "./types";

export { LANGUAGES, SUPPORTED_LANGUAGES };
export type { AppLanguage, LanguageMeta, TextDirection, TranslationCatalog };

export const LANGUAGE_STORAGE_KEY = "maple.language";

export const CATALOGS: Record<AppLanguage, TranslationCatalog> = {
  en,
  es,
  ar,
  pt,
  fr,
};

type NestedLeafPaths<T, Prefix extends string = ""> = {
  [K in keyof T & string]: T[K] extends string
    ? `${Prefix}${K}`
    : T[K] extends Record<string, unknown>
      ? NestedLeafPaths<T[K], `${Prefix}${K}.`>
      : never;
}[keyof T & string];

export type TranslationKey = NestedLeafPaths<TranslationCatalog>;

export function normalizeLanguage(raw: string | null | undefined): AppLanguage {
  if (!raw || typeof raw !== "string") return "en";
  const clean = raw.trim().toLowerCase().replace("_", "-");
  if (clean === "en" || clean.startsWith("en-")) return "en";
  if (clean === "es" || clean.startsWith("es-")) return "es";
  if (clean === "ar" || clean.startsWith("ar-")) return "ar";
  if (clean === "pt" || clean.startsWith("pt-")) return "pt";
  if (clean === "fr" || clean.startsWith("fr-")) return "fr";
  return "en";
}

export function getLanguageMeta(lang: AppLanguage): LanguageMeta {
  return LANGUAGES.find((l) => l.code === lang) ?? LANGUAGES[0];
}

export function getLanguageDirection(lang: AppLanguage): TextDirection {
  return getLanguageMeta(lang).dir;
}

export function readStoredLanguage(): AppLanguage {
  try {
    return normalizeLanguage(window.localStorage.getItem(LANGUAGE_STORAGE_KEY));
  } catch {
    return "en";
  }
}

export function writeStoredLanguage(lang: AppLanguage): void {
  const normalized = normalizeLanguage(lang);
  try {
    window.localStorage.setItem(LANGUAGE_STORAGE_KEY, normalized);
  } catch {
    /* localStorage unavailable in restricted contexts */
  }
}

export function applyDocumentDirection(lang: AppLanguage): TextDirection {
  const normalized = normalizeLanguage(lang);
  const dir = getLanguageDirection(normalized);
  if (typeof document !== "undefined") {
    document.documentElement.lang = normalized;
    document.documentElement.dir = dir;
    document.documentElement.dataset.dir = dir;
    document.documentElement.dataset.language = normalized;
  }
  return dir;
}

function lookupPath(tree: unknown, path: string): string | undefined {
  let cursor: unknown = tree;
  for (const part of path.split(".")) {
    if (!cursor || typeof cursor !== "object") return undefined;
    cursor = (cursor as Record<string, unknown>)[part];
  }
  return typeof cursor === "string" ? cursor : undefined;
}

export function interpolate(
  template: string,
  vars?: Record<string, string | number | null | undefined>,
): string {
  if (!vars) return template;
  return template.replace(/\{([a-zA-Z0-9_]+)\}/g, (match, name: string) => {
    const value = vars[name];
    return value === undefined || value === null ? match : String(value);
  });
}

/**
 * Resolves a localized string from a catalog object with safe fallback to English
 * when a translation key is absent or empty. Pure and directly testable.
 */
export function translateFromCatalogs(
  lang: AppLanguage,
  key: string,
  vars?: Record<string, string | number | null | undefined>,
  catalogs: Partial<Record<AppLanguage, unknown>> = CATALOGS,
): string {
  const normalized = normalizeLanguage(lang);
  const candidate = lookupPath(catalogs[normalized], key);
  const template =
    typeof candidate === "string" && candidate.trim().length > 0
      ? candidate
      : lookupPath(catalogs.en ?? en, key) ?? key;
  return interpolate(template, vars);
}

export function translate(
  lang: AppLanguage,
  key: TranslationKey,
  vars?: Record<string, string | number | null | undefined>,
): string {
  return translateFromCatalogs(lang, key, vars, CATALOGS);
}

/**
 * Formats an elapsed playtime duration in hours/minutes cleanly across all
 * 5 supported languages without touching technical units unexpectedly.
 */
export function formatPlaytimeLocalized(ms: number | undefined, lang: AppLanguage): string {
  if (!ms || ms <= 0) return translate(lang, "playtime.noneYet");
  const totalMinutes = Math.floor(ms / 60_000);
  if (totalMinutes < 1) return translate(lang, "playtime.justStarted");
  const hours = Math.floor(totalMinutes / 60);
  const minutes = totalMinutes % 60;
  if (hours === 0) return translate(lang, "playtime.minutesUnit", { m: minutes });
  return translate(lang, "playtime.hoursMinutes", { h: hours, m: minutes });
}

export interface I18nContextValue {
  lang: AppLanguage;
  dir: TextDirection;
  isRtl: boolean;
  meta: LanguageMeta;
  setLanguage: (next: AppLanguage) => void;
  t: (
    key: TranslationKey,
    vars?: Record<string, string | number | null | undefined>,
  ) => string;
}

const DEFAULT_CTX: I18nContextValue = {
  lang: "en",
  dir: "ltr",
  isRtl: false,
  meta: LANGUAGES[0],
  setLanguage: () => {},
  t: (key, vars) => translate("en", key, vars),
};

const I18nContext = createContext<I18nContextValue>(DEFAULT_CTX);

export function I18nProvider({
  initialLanguage,
  onLanguageChange,
  children,
}: {
  initialLanguage?: AppLanguage | null;
  onLanguageChange?: (lang: AppLanguage) => void;
  children: ReactNode;
}) {
  const [lang, setLangState] = useState<AppLanguage>(() =>
    initialLanguage ? normalizeLanguage(initialLanguage) : readStoredLanguage(),
  );

  useEffect(() => {
    if (!initialLanguage) return;
    const normalized = normalizeLanguage(initialLanguage);
    setLangState(normalized);
  }, [initialLanguage]);

  const dir = getLanguageDirection(lang);

  useEffect(() => {
    applyDocumentDirection(lang);
    writeStoredLanguage(lang);
  }, [lang]);

  const setLanguage = useCallback(
    (next: AppLanguage) => {
      const normalized = normalizeLanguage(next);
      setLangState(normalized);
      writeStoredLanguage(normalized);
      applyDocumentDirection(normalized);
      onLanguageChange?.(normalized);
    },
    [onLanguageChange],
  );

  const t = useCallback(
    (key: TranslationKey, vars?: Record<string, string | number | null | undefined>) =>
      translate(lang, key, vars),
    [lang],
  );

  const value = useMemo<I18nContextValue>(
    () => ({
      lang,
      dir,
      isRtl: dir === "rtl",
      meta: getLanguageMeta(lang),
      setLanguage,
      t,
    }),
    [lang, dir, setLanguage, t],
  );

  return createElement(I18nContext.Provider, { value }, children);
}

export function useTranslation(): I18nContextValue {
  return useContext(I18nContext);
}
