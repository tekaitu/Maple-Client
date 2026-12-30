import { Slider } from "../components/Slider";
import { useEffect, useRef, useState, type ReactNode } from "react";
import { createPortal } from "react-dom";
import { api, errorMessage } from "../api/client";
import { copyText } from "../core/clipboard";
import {
  notify,
  setNotificationCategoryEnabled,
  useNotificationPreferences,
  type NotificationCategory,
} from "../core/notifications";
import { useSeasonalExperience, type SeasonalPreference } from "../core/seasonal";
import type { CoreStatus, CoreUpdateOutcome, PerfPackChoice, PerfPackStatus, SaveOutcome, SettingsState, UpdateCheck } from "../api/types";
import { BrandIcon } from "../components/BrandIcon";
import { Icon } from "../components/Icon";
import type { PageId } from "../components/Navigation";
import { PAGE_SHORTCUTS } from "../core/shortcuts";
import { usernameError, type LoaderId } from "../core/game";
import { JavaStatusBadge, javaTitle } from "../components/JavaStatus";
import { JavaInstallPanel } from "../components/JavaInstallPanel";
import { NO_MAPLE_BUILD, requiredJava, supportsFabric } from "../core/instances";
import { Select } from "../components/Select";
import { Badge, Banner, Card, Skeleton, type Tone } from "../components/ui";
import { SkinHead } from "../components/SkinHead";
import { formatMemory } from "../core/format";
import { analyzeJava, fitsJavaForVersion, type JavaAnalysis } from "../core/java";
import {
  MEMORY_STEP_MB,
  clampMemory,
  hasErrors,
  normalizeDraft,
  settingsEqual,
  validateDraft,
  type Settings,
  type SettingsErrors,
} from "../core/settings";
import { THEMES, getTheme, setTheme } from "../core/theme";
import { readAutoUpdateCheck, writeAutoUpdateCheck } from "../core/updates";
import { insideTauri, setNativeFrame, useNativeFrame } from "../core/windowFrame";
import type { AppData } from "../hooks/useAppData";
import { SupportPanel } from "../components/SupportPanel";
import { LANGUAGES, normalizeLanguage, useTranslation, type AppLanguage, type TranslationKey } from "../i18n";

type JavaTest = { status: "idle" } | { status: "running" } | { status: "done"; result: JavaAnalysis } | { status: "error"; message: string };

function Field({
  id,
  label,
  hint,
  error,
  children,
}: {
  id: string;
  label: string;
  hint?: string;
  error?: string;
  children: ReactNode;
}) {
  return (
    <div className="field">
      <label htmlFor={id}>{label}</label>
      {children}
      {hint && !error && (
        <p id={`${id}-hint`} className="muted small">
          {hint}
        </p>
      )}
      {error && (
        <p id={`${id}-error`} className="error-text" role="alert">
          {error}
        </p>
      )}
    </div>
  );
}

export type SettingsTab =
  | "general"
  | "appearance"
  | "performance"
  | "minecraft"
  | "memory"
  | "folder"
  | "launch"
  | "account"
  | "keybinds"
  | "discord"
  | "support"
  | "updates"
  | "info";

/**
 * The sections, grouped the way people think about them.
 */
const TABS: Array<{
  id: SettingsTab;
  labelKey:
    | "settings.tabs.general"
    | "settings.tabs.keybinds"
    | "settings.tabs.minecraft"
    | "settings.tabs.folder"
    | "settings.tabs.launch"
    | "settings.tabs.performance"
    | "settings.tabs.memory"
    | "settings.tabs.appearance"
    | "settings.tabs.updates"
    | "settings.tabs.account"
    | "settings.tabs.discord"
    | "settings.tabs.support"
    | "settings.tabs.info";
  icon: ReactNode;
  groupKey:
    | "settings.groups.general"
    | "settings.groups.minecraft"
    | "settings.groups.account"
    | "settings.groups.support";
}> = [
  { id: "general", labelKey: "settings.tabs.general", icon: <Icon name="settings" />, groupKey: "settings.groups.general" },
  { id: "keybinds", labelKey: "settings.tabs.keybinds", icon: <Icon name="keyboard" />, groupKey: "settings.groups.general" },
  { id: "appearance", labelKey: "settings.tabs.appearance", icon: <Icon name="palette" />, groupKey: "settings.groups.general" },
  { id: "updates", labelKey: "settings.tabs.updates", icon: <Icon name="download" />, groupKey: "settings.groups.general" },
  { id: "minecraft", labelKey: "settings.tabs.minecraft", icon: <Icon name="cube" />, groupKey: "settings.groups.minecraft" },
  { id: "folder", labelKey: "settings.tabs.folder", icon: <Icon name="folder" />, groupKey: "settings.groups.minecraft" },
  { id: "launch", labelKey: "settings.tabs.launch", icon: <Icon name="rocket" />, groupKey: "settings.groups.minecraft" },
  { id: "performance", labelKey: "settings.tabs.performance", icon: <Icon name="chip" />, groupKey: "settings.groups.minecraft" },
  { id: "memory", labelKey: "settings.tabs.memory", icon: <Icon name="memory" />, groupKey: "settings.groups.minecraft" },
  { id: "account", labelKey: "settings.tabs.account", icon: <Icon name="singleplayer" />, groupKey: "settings.groups.account" },
  { id: "discord", labelKey: "settings.tabs.discord", icon: <BrandIcon name="discord" />, groupKey: "settings.groups.account" },
  { id: "support", labelKey: "settings.tabs.support", icon: <Icon name="shield" />, groupKey: "settings.groups.support" },
  { id: "info", labelKey: "settings.tabs.info", icon: <Icon name="info" />, groupKey: "settings.groups.support" },
];

const TAB_GROUPS = TABS.reduce<Array<{ groupKey: (typeof TABS)[number]["groupKey"]; tabs: typeof TABS }>>((groups, tab) => {
  const last = groups[groups.length - 1];
  if (last && last.groupKey === tab.groupKey) last.tabs.push(tab);
  else groups.push({ groupKey: tab.groupKey, tabs: [tab] });
  return groups;
}, []);

export function isSettingsTab(value: string | undefined): value is SettingsTab {
  return TABS.some((t) => t.id === value);
}

function readLocal(key: string): string | null {
  try {
    return window.localStorage.getItem(key);
  } catch {
    return null;
  }
}
function writeLocal(key: string, value: string) {
  try {
    window.localStorage.setItem(key, value);
  } catch {
    /* a remembered choice is a convenience only */
  }
}

function SettingsForm({
  state,
  data,
  initialTab,
  onNavigate,
  onClose,
  onOpenSetup,
  discord,
}: {
  state: SettingsState;
  data: AppData;
  initialTab: SettingsTab;
  onNavigate: (page: PageId, section?: string) => void;
  onClose?: () => void;
  onOpenSetup?: () => void;
  discord?: { enabled: boolean; onToggle: () => void };
}) {
  const { t, lang, isRtl, setLanguage } = useTranslation();
  const [tab, setTab] = useState<SettingsTab>(initialTab);
  // Follows a link to another section while open. Not an effect: one also ran right after opening and undid a quick first click.
  const [linkedTab, setLinkedTab] = useState<SettingsTab>(initialTab);
  if (linkedTab !== initialTab) {
    setLinkedTab(initialTab);
    setTab(initialTab);
  }
  const [navFilter, setNavFilter] = useState("");
  const [pathCopied, setPathCopied] = useState(false);
  const [playMode, setPlayMode] = useState<"microsoft" | "offline">(() =>
    readLocal("unlimited.playMode") === "offline" ? "offline" : "microsoft",
  );
  const [playerName, setPlayerName] = useState(() => readLocal("unlimited.username") ?? "");
  const nameProblem = playerName.trim() === "" ? null : usernameError(playerName);
  const saved = state.settings;
  const limits = { min: state.minMemoryMb, max: state.maxMemoryMb };

  const [draft, setDraft] = useState<Settings>(saved);
  const [errors, setErrors] = useState<SettingsErrors>({});
  const [saving, setSaving] = useState(false);
  const [saveStatus, setSaveStatus] = useState<"idle" | "saving" | "saved" | "invalid">("idle");
  const [notice, setNotice] = useState<{ tone: Tone; text: string } | null>(null);
  const [confirmReset, setConfirmReset] = useState(false);
  const [javaTest, setJavaTest] = useState<JavaTest>({ status: "idle" });
  const [look, setLook] = useState(() => ({ theme: getTheme() }));
  const [autoUpdates, setAutoUpdates] = useState(readAutoUpdateCheck);
  // Whether a Discord client is actually reachable, so the panel never claims a
  // connection that is not there.
  const [discordAvailable, setDiscordAvailable] = useState<boolean | null>(null);
  const [coreStatus, setCoreStatus] = useState<CoreStatus | null>(null);
  const [coreUpdate, setCoreUpdate] = useState<CoreUpdateOutcome | null>(null);
  const [coreBusy, setCoreBusy] = useState(false);
  const [perfStatus, setPerfStatus] = useState<PerfPackStatus | null>(null);
  const [perfBusy, setPerfBusy] = useState(false);
  const [perfNotice, setPerfNotice] = useState<{ tone: Tone; text: string } | null>(null);

  const draftRef = useRef<Settings>(saved);
  draftRef.current = draft;
  const savedRef = useRef<Settings>(saved);
  savedRef.current = saved;
  const lastAppliedRef = useRef<Settings>(saved);
  const saveSeqRef = useRef(0);
  const inFlightSaveRef = useRef<{ seq: number; promise: Promise<SaveOutcome | null> } | null>(null);
  const savedTimerRef = useRef<number | null>(null);

  useEffect(() => {
    return () => {
      if (savedTimerRef.current !== null) window.clearTimeout(savedTimerRef.current);
    };
  }, []);

  useEffect(() => {
    if (!confirmReset) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") {
        e.preventDefault();
        e.stopPropagation();
        setConfirmReset(false);
      }
    };
    window.addEventListener("keydown", onKey, true);
    return () => window.removeEventListener("keydown", onKey, true);
  }, [confirmReset]);

  useEffect(() => {
    let alive = true;
    // A window without the desktop bridge (or an older backend) simply reports
    // no Discord rather than breaking the page.
    try {
      void api
        .discordAvailable()
        .then((ok) => alive && setDiscordAvailable(ok))
        .catch(() => alive && setDiscordAvailable(false));
    } catch {
      setDiscordAvailable(false);
    }
    return () => {
      alive = false;
    };
  }, []);

  const mcVer = data.selection.version;
  const mcLoader = data.selection.loader;
  const instId = data.selection.instance?.id;

  useEffect(() => {
    let alive = true;
    if (typeof api.mapleCoreStatus === "function" && mcLoader === "fabric") {
      void api
        .mapleCoreStatus(mcVer, instId)
        .then((s) => alive && setCoreStatus(s))
        .catch(() => alive && setCoreStatus(null));
    } else {
      setCoreStatus(null);
    }
    if (typeof api.perfPackStatus === "function") {
      void api
        .perfPackStatus(mcVer, mcLoader, instId, requiredJava(mcVer, mcLoader))
        .then((s) => alive && setPerfStatus(s))
        .catch(() => alive && setPerfStatus(null));
    }
    return () => {
      alive = false;
    };
  }, [mcVer, mcLoader, instId]);

  // Sync only when external settings arrive (initial load, reload, or reset), not on our own auto-saves.
  useEffect(() => {
    if (state.settings === lastAppliedRef.current) return;
    lastAppliedRef.current = state.settings;
    savedRef.current = state.settings;
    setDraft(state.settings);
    setErrors({});
  }, [state.settings]);

  const detected =
    data.java.status === "ready" ? data.java.data.analyses.filter((a) => a.status === "compatible") : [];

  function flashSaved() {
    setSaveStatus("saved");
    if (savedTimerRef.current !== null) window.clearTimeout(savedTimerRef.current);
    savedTimerRef.current = window.setTimeout(() => {
      setSaveStatus((cur) => (cur === "saved" ? "idle" : cur));
    }, 2200);
  }

  async function persistSettings(cleaned: Settings, seq: number): Promise<SaveOutcome | null> {
    setSaving(true);
    setSaveStatus("saving");
    try {
      const patch: Partial<Settings> = {};
      for (const key of Object.keys(cleaned) as Array<keyof Settings>) {
        if (!Object.is(cleaned[key], lastAppliedRef.current[key])) {
          Object.assign(patch, { [key]: cleaned[key] });
        }
      }
      const outcome = await api.updateSettings(patch);
      if (seq !== saveSeqRef.current) return null;
      if (outcome.ok && outcome.state) {
        lastAppliedRef.current = outcome.state.settings;
        savedRef.current = outcome.state.settings;
        data.applySettings(outcome.state);
        setErrors({});
        setNotice(null);
        flashSaved();
        return outcome;
      } else {
        const next: SettingsErrors = {};
        for (const e of outcome.errors) next[e.field] = e.message;
        setErrors(next);
        setSaveStatus("invalid");
        return outcome;
      }
    } catch (e) {
      if (seq !== saveSeqRef.current) return null;
      setSaveStatus("invalid");
      setNotice({ tone: "bad", text: `Could not save settings: ${errorMessage(e)}` });
      return null;
    } finally {
      if (seq === saveSeqRef.current) setSaving(false);
    }
  }

  function persistTracked(cleaned: Settings, seq: number): Promise<SaveOutcome | null> {
    const request = { seq, promise: persistSettings(cleaned, seq) };
    inFlightSaveRef.current = request;
    void request.promise.then(
      () => {
        if (inFlightSaveRef.current === request) inFlightSaveRef.current = null;
      },
      () => {
        if (inFlightSaveRef.current === request) inFlightSaveRef.current = null;
      },
    );
    return request.promise;
  }

  function edit(patch: Partial<Settings>) {
    const nextDraft: Settings = { ...draftRef.current, ...patch };
    draftRef.current = nextDraft;
    setDraft(nextDraft);
    setNotice(null);
    setJavaTest({ status: "idle" });

    const cleaned = normalizeDraft(nextDraft);
    const local = validateDraft(cleaned, limits);
    const seq = ++saveSeqRef.current;

    if (hasErrors(local)) {
      setErrors(local);
      setSaving(false);
      setSaveStatus("invalid");
      return;
    }

    setErrors({});
    if (settingsEqual(cleaned, savedRef.current)) {
      setSaveStatus("idle");
      return;
    }

    void persistTracked(cleaned, seq);
  }

  async function reset() {
    setConfirmReset(false);
    const seq = ++saveSeqRef.current;
    setSaving(true);
    setSaveStatus("saving");
    try {
      const fresh = await api.resetSettings();
      if (seq !== saveSeqRef.current) return;
      lastAppliedRef.current = fresh.settings;
      savedRef.current = fresh.settings;
      draftRef.current = fresh.settings;
      setDraft(fresh.settings);
      setErrors({});
      data.applySettings(fresh);
      setNotice({ tone: "good", text: "All settings were reset to their defaults." });
      flashSaved();
    } catch (e) {
      setSaveStatus("invalid");
      setNotice({ tone: "bad", text: `Could not reset settings: ${errorMessage(e)}` });
    } finally {
      if (seq === saveSeqRef.current) setSaving(false);
    }
  }

  async function testJava() {
    const path = draft.javaPath?.trim();
    if (!path) return;
    setJavaTest({ status: "running" });
    try {
      setJavaTest({ status: "done", result: analyzeJava(await api.inspectJava(path)) });
    } catch (e) {
      setJavaTest({ status: "error", message: errorMessage(e) });
    }
  }

  async function savePerfChoice(choice: PerfPackChoice) {
    const pending = inFlightSaveRef.current;
    if (pending && pending.seq === saveSeqRef.current) {
      const pendingOutcome = await pending.promise;
      if (pendingOutcome?.ok && pendingOutcome.state?.settings.performancePackChoice === choice) return;
      if (!pendingOutcome?.ok && savedRef.current.performancePackChoice === choice) return;
    }
    if (savedRef.current.performancePackChoice === choice) return;

    const next = normalizeDraft({ ...draftRef.current, performancePackChoice: choice });
    const seq = ++saveSeqRef.current;
    draftRef.current = next;
    setDraft(next);
    const outcome = await persistTracked(next, seq);
    if (!outcome?.ok || !outcome.state) {
      throw new Error(outcome?.errors[0]?.message ?? "The performance mod preference was not saved.");
    }
  }

  async function handleInstallPerfPack() {
    setPerfBusy(true);
    setPerfNotice(null);
    try {
      await savePerfChoice("accepted");
      const res = await api.installPerfPack(mcVer, mcLoader, instId, requiredJava(mcVer, mcLoader));
      setPerfStatus(res.status);
      data.reloadInstances();
      setPerfNotice({ tone: res.failed.length > 0 ? "warn" : "good", text: res.message });
    } catch (e) {
      setPerfNotice({ tone: "bad", text: errorMessage(e) });
    } finally {
      setPerfBusy(false);
    }
  }

  async function handleRemovePerfPack() {
    setPerfBusy(true);
    setPerfNotice(null);
    try {
      await savePerfChoice("declined");
      const res = await api.removePerfPack(mcVer, mcLoader, instId, requiredJava(mcVer, mcLoader));
      setPerfStatus(res.status);
      data.reloadInstances();
      setPerfNotice({ tone: "good", text: res.message });
    } catch (e) {
      setPerfNotice({ tone: "bad", text: errorMessage(e) });
    } finally {
      setPerfBusy(false);
    }
  }

  async function handleRepairCore() {
    if (typeof api.repairMapleCore !== "function") return;
    setCoreBusy(true);
    setCoreUpdate(null);
    try {
      const next = await api.repairMapleCore(mcVer, instId);
      setCoreStatus(next);
    } catch (e) {
      setNotice({ tone: "bad", text: `Could not repair client files: ${errorMessage(e)}` });
    } finally {
      setCoreBusy(false);
    }
  }

  async function handleCheckCoreUpdate() {
    if (typeof api.checkCoreUpdate !== "function") return;
    setCoreBusy(true);
    try {
      const outcome = await api.checkCoreUpdate(mcVer);
      setCoreUpdate(outcome);
      if (outcome.updated && typeof api.mapleCoreStatus === "function" && mcLoader === "fabric") {
        setCoreStatus(await api.mapleCoreStatus(mcVer, instId));
      }
    } catch (e) {
      setNotice({ tone: "bad", text: `Could not check for client feature updates: ${errorMessage(e)}` });
    } finally {
      setCoreBusy(false);
    }
  }

  return (
    <div className="page settings-page settings-glass-page">
      <header className="settings-winbar">
        <span className="settings-winbar-icon" aria-hidden="true">
          <Icon name="settings" />
        </span>
        <h1 className="settings-winbar-title">{t("settings.title")}</h1>
        <span className="settings-winbar-sub">
          {insideTauri() ? t("settings.subtitleDesktop") : t("settings.subtitleWeb")}
        </span>
        <button
          type="button"
          className="settings-winbar-close"
          aria-label={t("settings.closeAria")}
          onClick={() => (onClose ? onClose() : onNavigate("home"))}
        >
          <Icon name="close" />
        </button>
      </header>
      {state.status === "recoveredFromCorruption" && state.message && (
        <Banner tone="warn" title={t("settings.recoveredTitle")}>
          {state.message}
        </Banner>
      )}

      <div className="settings-layout settings-glass-layout">
        <nav className="settings-tabs settings-glass-nav" aria-label={t("settings.navAria")} role="tablist" aria-orientation="vertical">
          <div className="settings-nav-search">
            <Icon name="search" />
            <input
              type="search"
              aria-label={t("settings.filterAria")}
              placeholder={t("settings.filterPlaceholder")}
              value={navFilter}
              onChange={(e) => setNavFilter(e.target.value)}
            />
            {navFilter && (
              <button
                type="button"
                className="icon-btn"
                aria-label={t("settings.filterClearAria")}
                onClick={() => setNavFilter("")}
              >
                <Icon name="close" />
              </button>
            )}
          </div>
          {(() => {
            const q = navFilter.trim().toLowerCase();
            const groups = q
              ? TAB_GROUPS.map((group) => {
                  const groupLabel = t(group.groupKey);
                  return {
                    groupKey: group.groupKey,
                    groupLabel,
                    tabs: group.tabs.filter(
                      (item) =>
                        t(item.labelKey).toLowerCase().includes(q) ||
                        groupLabel.toLowerCase().includes(q) ||
                        item.id.toLowerCase().includes(q),
                    ),
                  };
                }).filter((group) => group.tabs.length > 0)
              : TAB_GROUPS.map((group) => ({
                  groupKey: group.groupKey,
                  groupLabel: t(group.groupKey),
                  tabs: group.tabs,
                }));
            if (groups.length === 0) {
              return <p className="muted small settings-nav-empty">{t("settings.noMatchingSection")}</p>;
            }
            return groups.map((group) => (
              <div className="settings-tab-group" role="presentation" key={group.groupKey}>
                <p className="settings-tab-group-label" aria-hidden="true">
                  {group.groupLabel}
                </p>
                {group.tabs.map((item) => (
                  <button
                    key={item.id}
                    type="button"
                    role="tab"
                    id={`tab-${item.id}`}
                    aria-selected={tab === item.id}
                    aria-controls="settings-panel"
                    className={`settings-tab settings-glass-tab ${tab === item.id ? "active" : ""}`}
                    onClick={() => setTab(item.id)}
                  >
                    {item.icon}
                    <span>{t(item.labelKey)}</span>
                  </button>
                ))}
              </div>
            ));
          })()}
        </nav>
        <div className="settings-panel settings-glass-panel" id="settings-panel" role="tabpanel" aria-labelledby={`tab-${tab}`}>
          {tab === "general" && (
            <>
      <Card
        id="sec-language"
        title={t("settings.general.languageTitle")}
        tone="cyan"
        icon={<Icon name="settings" />}
        description={t("settings.general.languageDescription")}
        action={isRtl ? <span className="lang-badge-dir mono">RTL</span> : undefined}
      >
        <Field
          id="launcher-language"
          label={t("settings.general.languageLabel")}
          hint={t("settings.general.languageHint")}
        >
          <Select
            id="launcher-language"
            ariaLabel={t("settings.general.languageLabel")}
            value={normalizeLanguage(draft.language ?? lang)}
            options={LANGUAGES.map((item) => ({
              value: item.code,
              label: item.nativeName,
              note: item.dir === "rtl" ? `${item.englishName}, RTL` : item.englishName,
            }))}
            onChange={(next) => {
              const normalized = normalizeLanguage(next) as AppLanguage;
              setLanguage(normalized);
            }}
          />
        </Field>
        {isRtl && <p className="muted small">{t("settings.general.rtlActiveNote")}</p>}
      </Card>
      <NotificationSettings />
      <Card
        id="sec-about"
        title={t("settings.general.communityTitle")}
        tone="blue"
        icon={<BrandIcon name="discord" />}
        description={t("settings.general.communityDescription")}
      >
        <div className="row">
          <button
            type="button"
            className="btn btn-discord"
            onClick={() => void api.openCommunity().catch((e: unknown) => setNotice({ tone: "bad", text: errorMessage(e) }))}
          >
            <BrandIcon name="discord" />
            {t("settings.general.joinDiscord")}
          </button>
          {(discord || discordAvailable !== null) && (
            <button type="button" className="btn" onClick={() => setTab("discord")}>
              {t("settings.general.discordSettings")}
            </button>
          )}
          <button type="button" className="btn" onClick={() => setTab("support")}>
            <Icon name="shield" />
            {t("settings.tabs.support")}
          </button>
        </div>
        <div className="row">
          <button type="button" className="btn" onClick={() => onNavigate("about")}>
            {t("nav.about")}
          </button>
          <button type="button" className="btn" onClick={() => onNavigate("diagnostics")}>
            {t("nav.diagnostics")}
          </button>
          <button type="button" className="btn" onClick={data.reloadJava}>
            {t("settings.general.rescanJava")}
          </button>
        </div>
      </Card>
      {onOpenSetup && (
        <Card
          id="sec-setup-wizard"
          title={t("settings.general.setupTitle")}
          icon={<Icon name="rocket" />}
          description={t("settings.general.setupDescription")}
          action={
            <button type="button" className="btn" onClick={onOpenSetup}>
              {t("settings.general.setupAction")}
            </button>
          }
        >
          <p className="muted small">{t("settings.general.setupHint")}</p>
        </Card>
      )}
      <Card
        title={t("settings.general.fileTitle")}
        icon={<Icon name="info" />}
        description={t("settings.general.fileDescription")}
        action={
          <button
            type="button"
            className="btn btn-small"
            aria-label={t("settings.general.copyPath")}
            onClick={() => {
              void copyText(state.filePath)
                .then(() => {
                  setPathCopied(true);
                  window.setTimeout(() => setPathCopied(false), 1800);
                })
                .catch((error: unknown) => {
                  notify({ title: "Could not copy the settings path", body: errorMessage(error), tone: "bad", category: "system" });
                });
            }}
          >
            <Icon name="copy" />
            {pathCopied ? t("common.copied") : t("settings.general.copyPath")}
          </button>
        }
      >
        <p className="path">{state.filePath}</p>
      </Card>
            </>
          )}
          {tab === "appearance" && (
            <>
      <Card id="sec-interface" title={t("settings.appearance.title")} icon={<Icon name="palette" />} description={t("settings.appearance.description")}>
        <div className="field">
          <span id="theme-label" className="field-label">
            {t("settings.appearance.themeLabel")}
          </span>
          <div className="theme-grid" role="radiogroup" aria-labelledby="theme-label">
            {THEMES.map((t) => (
              <button
                key={t.id}
                type="button"
                role="radio"
                aria-checked={look.theme === t.id}
                aria-label={`${t.label} theme`}
                className={`theme-card ${look.theme === t.id ? "theme-on" : ""}`}
                onClick={() => {
                  setTheme(t.id);
                  setLook((l) => ({ ...l, theme: t.id }));
                }}
              >
                <span className="theme-preview" style={{ background: t.swatch[0] }} aria-hidden="true">
                  <i style={{ background: t.swatch[1] }} />
                  <i style={{ background: t.swatch[2] }} />
                  <b />
                </span>
                <span className="theme-name">{t.label}</span>
                <span className="muted small">{t.blurb}</span>
              </button>
            ))}
          </div>
        </div>
        <SeasonField />
        {insideTauri() && <NativeFrameSwitch />}
        <label className="check switch">
          <input
            type="checkbox"
            checked={draft.reduceMotion}
            onChange={(e) => edit({ reduceMotion: e.target.checked })}
          />
          <span>Reduce motion (turns off animations and transitions)</span>
        </label>
      </Card>
            </>
          )}
          {tab === "performance" && (
            <>
      <Card
        id="sec-perf-pack"
        title="Performance modpack"
        tone="green"
        icon={<Icon name="chip" />}
        description="Optional Fabric optimization mods (Sodium, Lithium, FerriteCore) matched to your Minecraft, Fabric Loader, and Java versions."
        action={
          <Badge tone={draft.performancePackChoice === "accepted" ? "good" : draft.performancePackChoice === "declined" ? "neutral" : "warn"}>
            {draft.performancePackChoice === "accepted"
              ? "Enabled"
              : draft.performancePackChoice === "declined"
                ? "Opted out"
                : "Ask on launch"}
          </Badge>
        }
      >
        <div className="field">
          <span id="perf-pack-choice-label" className="field-label">
            First-launch behavior
          </span>
          <div className="seg" role="radiogroup" aria-labelledby="perf-pack-choice-label">
            {(
              [
                { id: "unset", label: "Ask before launch" },
                { id: "accepted", label: "Use performance pack" },
                { id: "declined", label: "No performance pack" },
              ] as const
            ).map((opt) => (
              <button
                key={opt.id}
                type="button"
                role="radio"
                aria-checked={(draft.performancePackChoice ?? "unset") === opt.id}
                className={(draft.performancePackChoice ?? "unset") === opt.id ? "seg-on" : ""}
                onClick={() => edit({ performancePackChoice: opt.id })}
              >
                {opt.label}
              </button>
            ))}
          </div>
        </div>
        {perfStatus && (
          <div className="perf-pack-summary">
            <p className="muted small">
              Environment: <strong>Minecraft {perfStatus.minecraft}</strong> ({perfStatus.fabric ? "Fabric" : "Vanilla"}
              {perfStatus.loaderVersion ? ` ${perfStatus.loaderVersion}` : ""})
              {perfStatus.javaMajor ? `, Java ${perfStatus.javaMajor}` : ""}
            </p>
            <p className="muted small">{perfStatus.message}</p>
            {perfStatus.managedMods.length > 0 && (
              <ul className="muted small">
                {perfStatus.managedMods.map((m) => (
                  <li key={m.fileName}>
                    <strong>{m.name}</strong> ({m.versionNumber}), <code>{m.fileName}</code>
                  </li>
                ))}
              </ul>
            )}
          </div>
        )}
        {perfNotice && (
          <Banner tone={perfNotice.tone} title={perfNotice.text} />
        )}
        <div className="row">
          <button
            type="button"
            className="btn btn-primary"
            disabled={perfBusy || mcLoader !== "fabric"}
            onClick={() => void handleInstallPerfPack()}
          >
            <Icon name="download" />
            {perfBusy ? "Working…" : perfStatus && perfStatus.installedCount > 0 ? "Update / Reinstall performance mods" : "Install performance mods"}
          </button>
          <button
            type="button"
            className="btn"
            disabled={perfBusy || !perfStatus || perfStatus.installedCount === 0}
            onClick={() => void handleRemovePerfPack()}
          >
            <Icon name="delete" />
            Remove optional performance mods
          </button>
        </div>
        <p className="muted small">
          Only verified optional performance mods tracked by Maple are touched. Built-in Maple features and your other
          mods are never removed.
        </p>
      </Card>
      <Card id="sec-java" title="Java" tone="amber" icon={<Icon name="java" />} description="What is installed, what this Minecraft version needs, and which runtime starts it.">
        <Field
          id="java-path"
          label="Java executable"
          hint="Leave empty to detect Java automatically."
          error={errors.javaPath}
        >
          <input
            id="java-path"
            type="text"
            placeholder={insideTauri() ? "Automatic (e.g. C:\\Program Files\\Eclipse Adoptium\\jdk-21\\bin\\java.exe)" : "Automatic (managed by Maple)"}
            value={draft.javaPath ?? ""}
            aria-invalid={errors.javaPath ? true : undefined}
            onChange={(e) => edit({ javaPath: e.target.value })}
          />
        </Field>

        <div className="row">
          {detected.length > 0 && (
            <Select
              className="java-pick"
              ariaLabel="Pick a detected Java"
              value=""
              options={[
                { value: "", label: "Choose a detected Java…" },
                ...detected.map((a) => ({ value: a.path, label: javaTitle(a), note: a.path })),
              ]}
              onChange={(next) => next && edit({ javaPath: next })}
            />
          )}
          <button
            type="button"
            className="btn"
            onClick={() => void testJava()}
            disabled={!draft.javaPath?.trim() || javaTest.status === "running"}
          >
            <Icon name="refresh" />
            {javaTest.status === "running" ? "Testing…" : "Test this Java"}
          </button>
        </div>

        {javaTest.status === "done" && (
          <p className="test-result" role="status">
            <JavaStatusBadge status={javaTest.result.status} /> {javaTest.result.message}
          </p>
        )}
        {javaTest.status === "error" && (
          <p className="error-text" role="alert">
            {javaTest.message}
          </p>
        )}

        <div className="java-list" aria-label="Detected Java installations">
          <p className="field-label">Detected Java</p>
          {data.java.status === "loading" && <Skeleton label="Scanning for Java" lines={2} />}
          {data.java.status === "error" && <p className="muted small">Java could not be scanned in this window.</p>}
          {data.java.status === "ready" && data.java.data.analyses.length === 0 && (
            <p className="muted small">
              No Java was found. Install one below; it is kept inside Maple&apos;s own folder and Windows is not changed.
            </p>
          )}
          {data.java.status === "ready" && data.java.data.analyses.length > 0 && (
            <ul className="java-rows">
              {data.java.data.analyses.map((a) => {
                const needed = requiredJava(data.selection.version, data.selection.loader);
                const fits = a.major !== null && fitsJavaForVersion(a.major, needed);
                return (
                  <li key={a.path} className="java-row">
                    <div>
                      <strong>{javaTitle(a)}</strong>
                      <span className="muted small path">{a.path}</span>
                    </div>
                    <span className="row">
                      {a.major === null ? (
                        <Badge tone="warn">
                          {a.status === "failed" ? "Could not be run" : "Version not readable"}
                        </Badge>
                      ) : (
                        <Badge tone={fits ? "good" : "warn"}>
                          {fits ? "Compatible" : needed <= 8 ? `Java ${a.major}, needs Java 8` : `Java ${a.major}, needs ${needed}+`}
                        </Badge>
                      )}
                      {draft.javaPath === a.path && <Badge tone="info">Selected</Badge>}
                      <button type="button" className="btn btn-small" onClick={() => edit({ javaPath: a.path })}>
                        Use this
                      </button>
                    </span>
                  </li>
                );
              })}
            </ul>
          )}
          <p className="muted small">
            {requiredJava(data.selection.version, data.selection.loader) <= 8
              ? `Minecraft ${data.selection.version} requires Java 8 specifically (newer Java runtimes break classic LaunchWrapper/LWJGL). An instance can use a different Java from its own settings in the Library.`
              : `Minecraft ${data.selection.version} needs Java ${requiredJava(data.selection.version, data.selection.loader)} or newer. An instance can use a different Java from its own settings in the Library.`}
          </p>
        </div>

        <div className="row">
          <button type="button" className="btn" onClick={data.reloadJava} disabled={data.installer.state.phase === "running"}>
            <Icon name="refresh" /> Refresh detection
          </button>
          {[8, 17, 21].map((major) => (
            <button
              key={major}
              type="button"
              className="btn btn-small"
              onClick={() => data.installer.start(major)}
              disabled={data.installer.state.phase === "running"}
            >
              Install Java {major}
            </button>
          ))}
        </div>
        <JavaInstallPanel installer={data.installer} needed={false} major={requiredJava(data.selection.version, data.selection.loader)} />
      </Card>
      <Card title="JVM options" tone="cyan" icon={<Icon name="chip" />} description="Extra options passed to Java, after the memory limit.">
        <Field
          id="jvm-args"
          label="Extra JVM options"
          hint="Leave empty unless you know what you need. Separate options with spaces, for example -XX:+UseG1GC."
          error={errors.jvmArgs}
        >
          <input
            id="jvm-args"
            type="text"
            placeholder="-XX:+UseG1GC"
            value={draft.jvmArgs}
            aria-invalid={errors.jvmArgs ? true : undefined}
            onChange={(e) => edit({ jvmArgs: e.target.value })}
          />
        </Field>
      </Card>
            </>
          )}
          {tab === "minecraft" && (
            <>
      <Card title="Default version" icon={<Icon name="cube" />} description="What Play starts with. Applied at once.">
        <div className="pick-row">
          <div className="pick">
            <span>Minecraft version</span>
            <Select
              ariaLabel="Default Minecraft version"
              value={data.selection.version}
              options={data.selection.versions.map((v) => ({ value: v, label: v }))}
              onChange={(next) => data.selection.setVersion(next)}
            />
          </div>
          <div className="pick">
            <span id="default-loader-label">Loader</span>
            <div className="seg" role="radiogroup" aria-labelledby="default-loader-label">
              {(["fabric", "vanilla"] as LoaderId[]).map((l) => {
                const disabled = l === "fabric" && !supportsFabric(data.selection.version);
                return (
                  <button
                    key={l}
                    type="button"
                    role="radio"
                    aria-checked={data.selection.loader === l}
                    className={data.selection.loader === l ? "seg-on" : ""}
                    disabled={disabled}
                    title={disabled ? NO_MAPLE_BUILD : undefined}
                    onClick={() => !disabled && data.selection.setLoader(l)}
                  >
                    {l === "fabric" ? "Fabric" : "Vanilla"}
                  </button>
                );
              })}
            </div>
          </div>
        </div>
        <p className="muted small">
          Fabric is the mod loader. Vanilla is the plain game and cannot load mods. Each version and loader keeps its own
          worlds and mods.
        </p>
      </Card>
      <Card
        id="sec-maple-core"
        title="In-Game Client Features"
        tone="blue"
        icon={<Icon name="shield" />}
        description="Built-in Maple HUD, friends panel, wardrobe, and controls for Fabric instances."
        action={
          <Badge tone={coreStatus?.status === "ready" ? "good" : coreStatus?.status === "incompatible" ? "bad" : "warn"}>
            {mcLoader !== "fabric"
              ? "Fabric only"
              : coreStatus?.status === "ready"
                ? "Ready"
                : coreStatus?.status === "incompatible"
                  ? "Incompatible"
                  : coreStatus?.status === "notBundled"
                    ? "Missing"
                    : "Needs repair"}
          </Badge>
        }
      >
        <p className="muted small">
          In-game Maple Client features are included automatically with Fabric instances and checked before launch.
        </p>
        {coreStatus && (
          <dl className="config-list">
            <div>
              <dt>Release</dt>
              <dd className="mono">{coreStatus.version ?? "Bundled"}{coreStatus.minecraftRange ? ` (${coreStatus.minecraftRange})` : ""}</dd>
            </div>
            <div>
              <dt>Fabric API</dt>
              <dd>{coreStatus.fabricApiPresent ? "Installed & active" : "Restored automatically before launch"}</dd>
            </div>
          </dl>
        )}
        {coreStatus && coreStatus.status !== "ready" && (
          <Banner tone="warn" title="In-game features are not ready">{coreStatus.message}</Banner>
        )}
        {coreUpdate && <p className="muted small">{coreUpdate.message}</p>}
        <div className="row">
          <button
            type="button"
            className="btn"
            disabled={coreBusy || mcLoader !== "fabric"}
            onClick={() => void handleRepairCore()}
          >
            <Icon name="refresh" />
            {coreBusy ? "Checking…" : "Verify Client Files"}
          </button>
          <button
            type="button"
            className="btn"
            disabled={coreBusy}
            onClick={() => void handleCheckCoreUpdate()}
          >
            <Icon name="download" />
            Check feature updates
          </button>
        </div>
      </Card>
      <Card title="OptiFine & performance" icon={<Icon name="info" />} description="Classic versions use OptiFine directly; modern Fabric uses Sodium + Lithium.">
        <p className="muted small">
          For classic Minecraft versions (1.8–1.12), you can download OptiFine directly onto any Vanilla instance from
          the Versions page. For modern Fabric versions (1.14+), Sodium, Lithium, and FerriteCore provide higher FPS and
          full mod compatibility.
        </p>
      </Card>
            </>
          )}
          {tab === "memory" && (
            <>
      <Card id="sec-memory" title="Memory" tone="cyan" icon={<Icon name="memory" />} description="How much RAM Minecraft may use.">
        <Field
          id="memory"
          label="Memory for Minecraft"
          hint={`${formatMemory(draft.memoryMb)} of ${formatMemory(state.totalRamMb)} installed. More memory is not automatically faster; leave room for ${insideTauri() ? "Windows" : "your system"}.`}
          error={errors.memoryMb}
        >
          <div className="memory-row">
            <Slider
              aria-label="Memory slider"
              min={limits.min}
              max={limits.max}
              step={MEMORY_STEP_MB}
              value={clampMemory(draft.memoryMb, limits)}
              onChange={(e) => edit({ memoryMb: Number(e.target.value) })}
            />
            <input
              id="memory"
              className="mono"
              type="number"
              inputMode="numeric"
              aria-label="Memory in MB"
              min={limits.min}
              max={limits.max}
              step={MEMORY_STEP_MB}
              value={Number.isFinite(draft.memoryMb) ? draft.memoryMb : ""}
              aria-invalid={errors.memoryMb ? true : undefined}
              onChange={(e) => edit({ memoryMb: e.target.value === "" ? Number.NaN : Number(e.target.value) })}
            />
            <span className="muted mono">MB</span>
          </div>
          <div className="presets" role="group" aria-label="Memory presets">
            {[2048, 4096, 6144, 8192]
              .filter((mb) => mb >= limits.min && mb <= limits.max)
              .map((mb) => (
                <button
                  key={mb}
                  type="button"
                  className={`chip ${draft.memoryMb === mb ? "chip-on" : ""}`}
                  aria-pressed={draft.memoryMb === mb}
                  onClick={() => edit({ memoryMb: mb })}
                >
                  Use {mb / 1024} GB
                </button>
              ))}
          </div>
        </Field>
      </Card>
            </>
          )}
          {tab === "folder" && (
            <>
      <Card id="sec-folder" title="Game folder" tone="green" icon={<Icon name="folder" />} description="Where game data will be stored.">
        <Field
          id="game-dir"
          label="Game directory"
          hint="Where instances and game data will live. Type or paste a full path."
          error={errors.gameDir}
        >
          <input
            id="game-dir"
            type="text"
            value={draft.gameDir}
            aria-invalid={errors.gameDir ? true : undefined}
            onChange={(e) => edit({ gameDir: e.target.value })}
          />
        </Field>
      </Card>
            </>
          )}
          {tab === "launch" && (
            <>
      <Card title="Who plays" icon={<Icon name="singleplayer" />} description="The way Play signs you in by default. Applied at once.">
        <div className="field">
          <span id="default-mode-label" className="field-label">
            Play as
          </span>
          <div className="seg" role="radiogroup" aria-labelledby="default-mode-label">
            {(["microsoft", "offline"] as const).map((m) => (
              <button
                key={m}
                type="button"
                role="radio"
                aria-checked={playMode === m}
                className={playMode === m ? "seg-on" : ""}
                onClick={() => {
                  setPlayMode(m);
                  writeLocal("unlimited.playMode", m);
                }}
              >
                {m === "microsoft" ? "Microsoft account" : "Offline name"}
              </button>
            ))}
          </div>
        </div>
        <div className="field">
          <label htmlFor="default-player-name">Offline player name</label>
          <input
            id="default-player-name"
            type="text"
            value={playerName}
            maxLength={16}
            autoComplete="off"
            spellCheck={false}
            placeholder="Steve"
            aria-invalid={nameProblem ? true : undefined}
            onChange={(e) => {
              setPlayerName(e.target.value);
              writeLocal("unlimited.username", e.target.value);
            }}
          />
          <p className={nameProblem ? "error-text" : "muted small"}>
            {nameProblem ?? "Used for offline play. 3 to 16 letters, numbers or underscores."}
          </p>
        </div>
      </Card>
      <Card title="Java for launching" icon={<Icon name="java" />} description="Which Java starts the game.">
        <p className="muted small">
          Maple finds Java 21 automatically and can install it for you. To pick one yourself or test a path, open
          Performance.
        </p>
        <div className="row">
          <button type="button" className="btn" onClick={() => setTab("performance")}>
            <Icon name="chip" />
            Open Performance
          </button>
        </div>
      </Card>
      <Card title="Game window" icon={<Icon name="rocket" />} description="The size Minecraft opens at.">
        <div className="resolution-row">
          <Field id="window-width" label="Window width" error={errors.windowWidth}>
            <input
              id="window-width"
              className="mono"
              type="number"
              inputMode="numeric"
              min={640}
              max={7680}
              step={10}
              value={Number.isFinite(draft.windowWidth) ? draft.windowWidth : ""}
              aria-invalid={errors.windowWidth ? true : undefined}
              onChange={(e) => edit({ windowWidth: e.target.value === "" ? Number.NaN : Number(e.target.value) })}
            />
          </Field>
          <Field id="window-height" label="Window height" error={errors.windowHeight}>
            <input
              id="window-height"
              className="mono"
              type="number"
              inputMode="numeric"
              min={480}
              max={7680}
              step={10}
              value={Number.isFinite(draft.windowHeight) ? draft.windowHeight : ""}
              aria-invalid={errors.windowHeight ? true : undefined}
              onChange={(e) => edit({ windowHeight: e.target.value === "" ? Number.NaN : Number(e.target.value) })}
            />
          </Field>
        </div>
        <p className="muted small">Passed to Minecraft as --width and --height. Press F11 in game for fullscreen.</p>
      </Card>
            </>
          )}
          {tab === "account" && (
            <>
      <Card title="Active account" icon={<Icon name="singleplayer" />} description="The account Play signs in with.">
        {data.account.state.phase === "signedIn" ? (
          <div className="settings-account-row">
            <SkinHead uuid={data.account.state.profile.id} name={data.account.state.profile.name} size={44} />
            <div className="account-list-text">
              <strong>{data.account.state.profile.name}</strong>
              <span className="muted small">Microsoft account, connected</span>
            </div>
            <Badge tone="good">Active</Badge>
          </div>
        ) : (
          <p className="muted small">
            {data.account.state.phase === "checking"
              ? "Checking your Microsoft account…"
              : "No Microsoft account is signed in. Offline play works without one."}
          </p>
        )}
        <div className="row">
          <button type="button" className="btn btn-primary" onClick={() => onNavigate("accounts")}>
            Manage accounts
          </button>
          <button type="button" className="btn" onClick={() => data.account.signIn()}>
            <Icon name="add" />
            Add account
          </button>
        </div>
        <p className="muted small">
          Sign-ins are kept in {insideTauri() ? "Windows Credential Manager" : "protected desktop credential storage"}, one entry per account. No token is ever written to the
          settings file or shown here.
        </p>
      </Card>
      <Card
        title="Maple Website & Web Store (Optional)"
        icon={<Icon name="shield" />}
        description="Your Microsoft account handles Friends, presence, badges, and cosmetics automatically. Connecting a Maple Website account is only needed for website support or Discord linking."
        action={
          <Badge tone={data.maple?.snapshot?.signedIn ? "good" : "neutral"}>
            {data.maple?.snapshot?.signedIn ? "Connected" : "Automatic with Microsoft"}
          </Badge>
        }
      >
        <p className="muted small">
          {data.maple?.snapshot?.signedIn
            ? `Active for ${data.maple.snapshot.username ?? "Minecraft Player"}, ${data.maple.snapshot.entitlement.maplePlus ? "Maple+ active" : "Standard"}, ${data.maple.snapshot.shardsBalance} Shards.`
            : "Sign in with your Microsoft account to sync Friends, badges, and cosmetics automatically, or visit Accounts for optional website tools."}
        </p>
        <div className="row">
          <button type="button" className="btn" onClick={() => onNavigate("accounts")}>
            Open Accounts
          </button>
        </div>
      </Card>
            </>
          )}
          {tab === "discord" && (
            <>
      <Card
        title="Discord Rich Presence"
        tone="blue"
        icon={<BrandIcon name="discord" />}
        description="Shows your Maple Client status on Discord and keeps it live from the system tray while playing."
      >
        <div className="discord-status">
          <span className={`dot ${discordAvailable ? "dot-on" : ""}`} aria-hidden="true" />
          <div>
            <strong>
              {discordAvailable === null
                ? "Checking for Discord…"
                : discordAvailable
                  ? "Discord is running"
                  : "Discord is not running"}
            </strong>
            <span className="muted small">
              {discordAvailable
                ? "Maple runs in the system tray when closed so your Discord status stays live until you quit."
                : "Open Discord Desktop and Maple will connect automatically from the background tray."}
            </span>
          </div>
          <Badge tone={discordAvailable ? "good" : "neutral"}>{discordAvailable ? "Connected" : "Offline"}</Badge>
        </div>
        {discord ? (
          <label className="switch-row">
            <span>
              <strong>Show what I&apos;m playing on Discord</strong>
              <span className="muted small"> Displays your skin head and instance, or automatic server recognition and IP when playing multiplayer.</span>
            </span>
            <input type="checkbox" role="switch" aria-label="Discord Presence" checked={discord.enabled} onChange={discord.onToggle} />
          </label>
        ) : (
          <p className="muted small">Rich Presence is only available inside the desktop app.</p>
        )}
      </Card>
      <Card title="Community" icon={<Icon name="info" />} description="Questions, bug reports and ideas.">
        <div className="row">
          <button
            type="button"
            className="btn btn-discord"
            onClick={() => void api.openCommunity().catch((e: unknown) => setNotice({ tone: "bad", text: errorMessage(e) }))}
          >
            <BrandIcon name="discord" />
            Open Discord
          </button>
        </div>
      </Card>
            </>
          )}
          {tab === "keybinds" && (
            <>
      <Card title="Shortcuts" icon={<Icon name="keyboard" />} description="Press these anywhere in the launcher.">
        <table className="key-table">
          <tbody>
            <tr>
              <th scope="row">Quick jump (Command Palette)</th>
              <td>
                <kbd>Ctrl</kbd> + <kbd>K</kbd>
              </td>
            </tr>
            {PAGE_SHORTCUTS.map((s) => (
              <tr key={s.key}>
                <th scope="row">{s.label}</th>
                <td>
                  <kbd>Alt</kbd> + <kbd>{s.key}</kbd>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
        <p className="muted small">
          These shortcuts are fixed for now. Keys for the game itself are set in Minecraft.
        </p>
      </Card>
            </>
          )}
          {tab === "updates" && (
            <>
      <Card title="Launcher updates" icon={<Icon name="download" />} description="Checked against Maple's release feed over HTTPS.">
        <label className="check switch">
          <input
            type="checkbox"
            checked={autoUpdates}
            onChange={(e) => {
              setAutoUpdates(e.target.checked);
              writeAutoUpdateCheck(e.target.checked);
            }}
          />
          <span>Check for launcher updates automatically when Maple starts</span>
        </label>
        <UpdateCheckPanel />
      </Card>
      <Card title="What an update keeps" icon={<Icon name="info" />} description="Updating Maple never touches your game data.">
        <p className="muted small">
          Accounts, settings, instances, mods, worlds and Java choices live outside the launcher file and are kept when a
          new build replaces it.
        </p>
        <p className="muted small">
          New releases update your existing Maple Client installation in place. When an update is available, you can
          open the official release page directly from the check panel above to download the installer.
        </p>
      </Card>
            </>
          )}
          {tab === "support" && <SupportPanel data={data} onNavigate={onNavigate} />}
          {tab === "info" && (
            <>
      <Card title="Maple Client" icon={<Icon name="info" />} description="Installed client version and release details.">
        <dl className="config-list">
          <div>
            <dt>Version</dt>
            <dd>
              <strong className="mono">{data.app.status === "ready" ? `v${data.app.data.version}` : "…"}</strong>
            </dd>
          </div>
          <div>
            <dt>Target Minecraft</dt>
            <dd>
              <strong className="mono">{data.app.status === "ready" ? `Minecraft ${data.app.data.target_minecraft}` : "…"}</strong>
            </dd>
          </div>
          <div>
            <dt>Mode</dt>
            <dd>{insideTauri() ? "Desktop application" : "Web preview"}</dd>
          </div>
        </dl>
        <div className="row">
          <button type="button" className="btn" onClick={() => onNavigate("about")}>
            <Icon name="info" />
            {t("common.openAbout")}
          </button>
          <button type="button" className="btn" onClick={() => setTab("support")}>
            <Icon name="shield" />
            {t("common.openSupport")}
          </button>
        </div>
      </Card>
            </>
          )}
        </div>
      </div>

      {notice && (
        <Banner tone={notice.tone} title={notice.text} />
      )}

      {confirmReset &&
        createPortal(
          <div
            className="modal-backdrop settings-reset-backdrop"
            role="presentation"
            onClick={(e) => {
              if (e.target === e.currentTarget) setConfirmReset(false);
            }}
          >
            <div
              className="fr-modal settings-reset-modal"
              role="dialog"
              aria-modal="true"
              aria-labelledby="reset-all-settings-title"
            >
              <header className="fr-modal-head">
                <h2 id="reset-all-settings-title">{t("settings.actions.resetModalTitle")}</h2>
                <button
                  type="button"
                  className="icon-btn"
                  aria-label={t("common.close")}
                  onClick={() => setConfirmReset(false)}
                >
                  <Icon name="close" />
                </button>
              </header>
              <div className="settings-reset-body">
                <p>{t("settings.actions.resetModalBody")}</p>
                <p className="muted small">{t("settings.actions.resetModalKeepNote")}</p>
              </div>
              <footer className="fr-modal-actions">
                <button type="button" className="btn" onClick={() => setConfirmReset(false)}>
                  {t("common.cancel")}
                </button>
                <button type="button" className="btn btn-danger" disabled={saving} onClick={() => void reset()}>
                  {t("settings.actions.resetAll")}
                </button>
              </footer>
            </div>
          </div>,
          document.body,
        )}

      <div className="actions action-bar settings-glass-actions">
        <span className="settings-save-status" role="status" aria-live="polite">
          {saveStatus === "saving" && <span className="settings-save-pill is-saving">{t("settings.actions.saving")}</span>}
          {saveStatus === "saved" && (
            <span className="settings-save-pill is-saved">
              <Icon name="check" />
              <span>{t("settings.actions.saved")}</span>
            </span>
          )}
          {saveStatus === "invalid" && (
            <span className="settings-save-pill is-invalid">{t("settings.actions.fixFields")}</span>
          )}
          {saveStatus === "idle" && (
            <span className="muted small">{t("settings.actions.autoSaveHint")}</span>
          )}
        </span>
        <button type="button" className="btn btn-quiet settings-reset-trigger" disabled={saving} onClick={() => setConfirmReset(true)}>
          {t("settings.actions.resetAll")}
        </button>
      </div>

    </div>
  );
}

/** Manual and automatic checking of official Maple releases. */
function UpdateCheckPanel() {
  const [state, setState] = useState<{ phase: "idle" | "checking" | "done" | "error"; check?: UpdateCheck; message?: string }>({
    phase: "idle",
  });

  const check = () => {
    setState({ phase: "checking" });
    void api
      .checkForUpdates()
      .then((result) => setState({ phase: "done", check: result }))
      .catch((e) => setState({ phase: "error", message: errorMessage(e) }));
  };

  useEffect(() => {
    check();
  }, []);

  return (
    <div className="update-panel" aria-live="polite">
      {state.phase === "checking" && (
        <p className="muted small">Checking for a newer Maple release…</p>
      )}
      {state.phase === "error" && <p className="error-text">{state.message}</p>}
      {state.phase === "done" && state.check && (
        <>
          <p>
            {state.check.available ? (
              <>
                <strong>v{state.check.latest} available</strong>
              </>
            ) : (
              <>
                <strong>Up to date</strong>
                <span className="muted">, you are on the newest release</span>
              </>
            )}
          </p>
          {state.check.available && state.check.notes && (
            <details className="update-notes">
              <summary>What changed</summary>
              <p>{state.check.notes}</p>
            </details>
          )}
          {state.check.available && <p className="muted small">{state.check.installMessage}</p>}
          <div className="row">
            <button type="button" className="btn" onClick={check}>
              <Icon name="refresh" /> Check again
            </button>
            {state.check.available && state.check.pageUrl && (
              <button
                type="button"
                className="btn btn-primary"
                onClick={() => void api.openUpdatePage(state.check!.pageUrl!).catch((e) => setState({ phase: "error", message: errorMessage(e) }))}
              >
                <Icon name="download" /> Open the update
              </button>
            )}
          </div>
        </>
      )}
    </div>
  );
}

/** Back to the normal Windows frame if the Maple title bar ever misbehaves. */
function NativeFrameSwitch() {
  const { t } = useTranslation();
  const native = useNativeFrame();
  return (
    <label className="check switch">
      <input type="checkbox" checked={native} onChange={(e) => setNativeFrame(e.target.checked)} />
      <span>{t("settings.appearance.nativeFrame")}</span>
    </label>
  );
}

const NOTICE_KINDS: Record<NotificationCategory, TranslationKey> = {
  friends: "ecosystem.notifications.catFriends",
  messages: "ecosystem.notifications.catMessages",
  downloads: "ecosystem.notifications.catDownloads",
  updates: "ecosystem.notifications.catUpdates",
  cosmetics: "ecosystem.notifications.catCosmetics",
  announcements: "ecosystem.notifications.catAnnouncements",
  system: "ecosystem.notifications.catSystem",
};

/** Which kinds of notification appear. Applied at once, like the theme. */
function NotificationSettings() {
  const { t } = useTranslation();
  const shown = useNotificationPreferences();
  return (
    <Card id="sec-notifications" title={t("notifications.title")} icon={<Icon name="bell" />} description={t("ecosystem.notifications.prefsHelp")}>
      <div className="switch-grid">
        {(Object.keys(NOTICE_KINDS) as NotificationCategory[]).map((kind) => (
          <label key={kind} className="check switch">
            <input type="checkbox" checked={shown[kind] !== false} onChange={(e) => setNotificationCategoryEnabled(kind, e.target.checked)} />
            <span>{t(NOTICE_KINDS[kind])}</span>
          </label>
        ))}
      </div>
    </Card>
  );
}

const SEASONS: Record<SeasonalPreference, [label: TranslationKey, description: TranslationKey]> = {
  auto: ["ecosystem.layout.seasonAuto", "ecosystem.layout.seasonAutoDesc"],
  none: ["ecosystem.layout.seasonOff", "ecosystem.layout.seasonOffDesc"],
  winter: ["ecosystem.layout.seasonWinter", "ecosystem.layout.seasonWinterDesc"],
  halloween: ["ecosystem.layout.seasonHalloween", "ecosystem.layout.seasonHalloweenDesc"],
  summer: ["ecosystem.layout.seasonSummer", "ecosystem.layout.seasonSummerDesc"],
};

function SeasonField() {
  const { t } = useTranslation();
  const { preference, setPreference } = useSeasonalExperience();
  return (
    <Field id="launcher-season" label={t("ecosystem.layout.seasonalHeading")} hint={t(SEASONS[preference][1])}>
      <Select
        id="launcher-season"
        ariaLabel={t("ecosystem.layout.seasonalHeading")}
        value={preference}
        options={(Object.keys(SEASONS) as SeasonalPreference[]).map((season) => ({ value: season, label: t(SEASONS[season][0]) }))}
        onChange={(next) => setPreference(next as SeasonalPreference)}
      />
    </Field>
  );
}

export function SettingsPage({
  data,
  section,
  onNavigate,
  onClose,
  onOpenSetup,
  discord,
}: {
  data: AppData;
  section?: string;
  onNavigate: (page: PageId, section?: string) => void;
  onClose?: () => void;
  onOpenSetup?: () => void;
  discord?: { enabled: boolean; onToggle: () => void };
}) {
  const { t } = useTranslation();
  const s = data.settings;
  if (s.status === "loading") {
    return (
      <div className="page settings-page settings-glass-page">
        <header className="settings-winbar">
          <span className="settings-winbar-icon" aria-hidden="true">
            <Icon name="settings" />
          </span>
          <h1 className="settings-winbar-title">{t("settings.title")}</h1>
          <button
            type="button"
            className="settings-winbar-close"
            aria-label={t("settings.closeAria")}
            onClick={() => (onClose ? onClose() : onNavigate("home"))}
          >
            <Icon name="close" />
          </button>
        </header>
        <div className="settings-glass-loading">
          <Skeleton label={t("settings.loadingLabel")} lines={4} />
        </div>
      </div>
    );
  }
  if (s.status === "error") {
    return (
      <div className="page settings-page settings-glass-page">
        <header className="settings-winbar">
          <span className="settings-winbar-icon" aria-hidden="true">
            <Icon name="settings" />
          </span>
          <h1 className="settings-winbar-title">{t("settings.title")}</h1>
          <button
            type="button"
            className="settings-winbar-close"
            aria-label={t("settings.closeAria")}
            onClick={() => (onClose ? onClose() : onNavigate("home"))}
          >
            <Icon name="close" />
          </button>
        </header>
        <div className="settings-glass-loading">
          <Banner
            tone="bad"
            title={t("settings.loadErrorTitle")}
            actions={
              <button type="button" className="btn" onClick={data.reloadSettings}>
                {t("common.tryAgain")}
              </button>
            }
          >
            {s.message}
          </Banner>
        </div>
      </div>
    );
  }
  return (
    <SettingsForm
      state={s.data}
      data={data}
      initialTab={isSettingsTab(section) ? section : "general"}
      onNavigate={onNavigate}
      onClose={onClose}
      onOpenSetup={onOpenSetup}
      discord={discord}
    />
  );
}
