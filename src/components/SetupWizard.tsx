import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { api, errorMessage } from "../api/client";
import type { CoreStatus, DirectoryValidation, GameProgress, GameStatus } from "../api/types";
import { LogoMark } from "./Logo";
import { Select } from "./Select";
import { formatMemory } from "../core/format";
import { gameProgressView, usernameError, type LoaderId } from "../core/game";
import { progressView } from "../core/installer";
import { requiredJava, supportsFabric } from "../core/instances";
import { fitsJavaForVersion, javaForVersion } from "../core/java";
import { clampMemory, MEMORY_STEP_MB, validateDraft } from "../core/settings";
import {
  formatBytes,
  loadSetupState,
  markSetupComplete,
  recommendedMemoryMb,
  saveSetupState,
  type SetupState,
  type SetupStepId,
} from "../core/setup";
import { THEMES, getTheme, setTheme, type ThemeId } from "../core/theme";
import type { AppData } from "../hooks/useAppData";
import { usePlayAs } from "../hooks/usePlayAs";
import { LANGUAGES, normalizeLanguage, useTranslation, type AppLanguage } from "../i18n";

const WIZARD_STEPS: { id: SetupStepId; title: string; subtitle: string }[] = [
  { id: 1, title: "Welcome", subtitle: "Overview & setup" },
  { id: 2, title: "Theme", subtitle: "Classic, Colorful or Light" },
  { id: 3, title: "Java Runtime", subtitle: "Detect or install JDK" },
  { id: 4, title: "Minecraft Folder", subtitle: "Storage & writability" },
  { id: 5, title: "Memory (RAM)", subtitle: "Allocate game heap" },
  { id: 6, title: "Prepare Files", subtitle: "Minecraft & Maple Client" },
  { id: 7, title: "Ready", subtitle: "Summary & account" },
];

export interface SetupWizardProps {
  data: AppData;
  initialStep?: SetupStepId;
  allowDismiss?: boolean;
  onComplete: (destination: "home" | "settings") => void;
  onDismiss?: () => void;
}

export function SetupWizard({
  data,
  initialStep,
  allowDismiss = false,
  onComplete,
  onDismiss,
}: SetupWizardProps) {
  const { t, lang, dir, setLanguage } = useTranslation();
  const playAs = usePlayAs();
  const mountedRef = useRef(true);
  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
    };
  }, []);

  const [setupState, setSetupState] = useState<SetupState>(() => {
    const loaded = loadSetupState();
    return initialStep ? saveSetupState({ ...loaded, currentStep: initialStep, completed: false }) : loaded;
  });
  const step = setupState.currentStep;

  const updateState = useCallback((patch: Partial<SetupState>) => {
    setSetupState((prev) => saveSetupState({ ...prev, ...patch }));
  }, []);

  const markStepDoneAndGo = useCallback(
    (finished: SetupStepId, next: SetupStepId) => {
      setSetupState((prev) => {
        const done = new Set<SetupStepId>(prev.completedSteps);
        done.add(finished);
        const skipped = prev.skippedSteps.filter((s) => s !== finished);
        return saveSetupState({
          ...prev,
          currentStep: next,
          completedSteps: Array.from(done).sort((a, b) => a - b),
          skippedSteps: skipped,
        });
      });
    },
    [],
  );

  // Step 2: Theme
  const [selectedTheme, setSelectedTheme] = useState<ThemeId>(() => getTheme());
  const chooseTheme = (id: ThemeId) => {
    setTheme(id);
    setSelectedTheme(id);
  };

  // Settings snapshots
  const settingsReady = data.settings.status === "ready" ? data.settings.data : null;
  const systemReady = data.system.status === "ready" ? data.system.data : null;

  // Step 3: Java
  const targetVersion = setupState.selectedVersion || data.selection.version || "1.21.11";
  const targetLoader: LoaderId =
    setupState.selectedLoader === "vanilla" || !supportsFabric(targetVersion) ? "vanilla" : "fabric";
  const requiredJavaMajor = requiredJava(targetVersion, targetLoader);
  const javaAnalyses = useMemo(() => (data.java.status === "ready" ? data.java.data.analyses : []), [data.java]);
  const compatibleJava = useMemo(() => {
    if (data.java.status !== "ready") return null;
    return javaForVersion(data.java.data, requiredJavaMajor);
  }, [data.java, requiredJavaMajor]);
  const [javaSaving, setJavaSaving] = useState(false);
  const [javaSaveError, setJavaSaveError] = useState<string | null>(null);

  const selectExistingJava = async (javaPath: string) => {
    if (!settingsReady) return;
    setJavaSaving(true);
    setJavaSaveError(null);
    try {
      const res = await api.updateSettings({ javaPath });
      if (res?.ok && res.state) {
        data.applySettings(res.state);
      } else if (res && !res.ok) {
        setJavaSaveError(res.errors?.[0]?.message ?? "Could not save selected Java runtime.");
      }
    } catch (e) {
      setJavaSaveError(errorMessage(e));
    } finally {
      if (mountedRef.current) setJavaSaving(false);
    }
  };

  // Step 4: Minecraft Directory
  const [gameDir, setGameDir] = useState(() => settingsReady?.settings.gameDir ?? "");
  const defaultGameDirRef = useRef<string>("");
  useEffect(() => {
    if (!settingsReady) return;
    if (!defaultGameDirRef.current && settingsReady.settings.gameDir) {
      defaultGameDirRef.current = settingsReady.settings.gameDir;
    }
    setGameDir((prev) => (prev ? prev : settingsReady.settings.gameDir));
  }, [settingsReady]);

  const [dirValidation, setDirValidation] = useState<DirectoryValidation | null>(null);
  const [dirChecking, setDirChecking] = useState(false);
  const [dirError, setDirError] = useState<string | null>(null);
  const [dirSaving, setDirSaving] = useState(false);

  const validateGameDir = useCallback(
    async (candidate: string): Promise<boolean> => {
      setDirError(null);
      const minMem = settingsReady?.minMemoryMb ?? 1024;
      const maxMem = settingsReady?.maxMemoryMb ?? 32768;
      if (settingsReady) {
        const draftErr = validateDraft({ ...settingsReady.settings, gameDir: candidate }, { min: minMem, max: maxMem });
        if (draftErr.gameDir) {
          setDirValidation({
            valid: false,
            normalizedPath: candidate.trim(),
            exists: false,
            writable: false,
            availableBytes: null,
            message: draftErr.gameDir,
          });
          return false;
        }
      }
      setDirChecking(true);
      try {
        const backendCheck = await api.validateDirectory(candidate);
        if (!mountedRef.current) return false;
        if (backendCheck && typeof backendCheck.valid === "boolean") {
          setDirValidation(backendCheck);
          return backendCheck.valid;
        }
        setDirValidation({
          valid: true,
          normalizedPath: candidate.trim(),
          exists: true,
          writable: true,
          availableBytes: null,
          message: null,
        });
        return true;
      } catch (e) {
        if (!mountedRef.current) return false;
        setDirValidation({
          valid: false,
          normalizedPath: candidate.trim(),
          exists: false,
          writable: false,
          availableBytes: null,
          message: errorMessage(e),
        });
        return false;
      } finally {
        if (mountedRef.current) setDirChecking(false);
      }
    },
    [settingsReady],
  );

  useEffect(() => {
    if (step === 4 && gameDir.trim()) {
      void validateGameDir(gameDir);
    }
  }, [step, gameDir, validateGameDir]);

  const saveDirectoryAndNext = async () => {
    const ok = await validateGameDir(gameDir);
    if (!ok) return;
    if (!settingsReady) {
      markStepDoneAndGo(4, 5);
      return;
    }
    setDirSaving(true);
    setDirError(null);
    try {
      const normalized = dirValidation?.normalizedPath || gameDir.trim();
      const res = await api.updateSettings({ gameDir: normalized });
      if (res && !res.ok) {
        setDirError(res.errors?.[0]?.message ?? "Could not save game directory.");
        return;
      }
      if (res?.state) data.applySettings(res.state);
      markStepDoneAndGo(4, 5);
    } catch (e) {
      setDirError(errorMessage(e));
    } finally {
      if (mountedRef.current) setDirSaving(false);
    }
  };

  // Step 5: Memory Allocation
  const totalRamMb = systemReady?.totalRamMb ?? settingsReady?.totalRamMb ?? 8192;
  const availableRamMb = systemReady?.availableRamMb ?? null;
  const minMem = settingsReady?.minMemoryMb ?? 1024;
  const maxMem = settingsReady?.maxMemoryMb ?? 8192;
  const recommendedMb = clampMemory(recommendedMemoryMb(totalRamMb), { min: minMem, max: maxMem });
  const [memoryMb, setMemoryMb] = useState<number>(() =>
    clampMemory(settingsReady?.settings.memoryMb ?? recommendedMb, { min: minMem, max: maxMem }),
  );
  useEffect(() => {
    if (settingsReady) {
      setMemoryMb(clampMemory(settingsReady.settings.memoryMb || recommendedMb, { min: minMem, max: maxMem }));
    }
  }, [settingsReady, recommendedMb, minMem, maxMem]);
  const [memError, setMemError] = useState<string | null>(null);
  const [memSaving, setMemSaving] = useState(false);

  const memoryInputError = useMemo(() => {
    if (!Number.isFinite(memoryMb) || memoryMb < minMem) return `Memory must be at least ${minMem} MB.`;
    if (memoryMb > maxMem) return `Memory cannot exceed ${maxMem} MB on this PC.`;
    return null;
  }, [memoryMb, minMem, maxMem]);

  const memoryPresets = useMemo(
    () => [2048, 4096, 6144, 8192].filter((v) => v >= minMem && v <= maxMem),
    [minMem, maxMem],
  );

  const saveMemoryAndNext = async () => {
    if (memoryInputError) {
      setMemError(memoryInputError);
      return;
    }
    if (!settingsReady) {
      markStepDoneAndGo(5, 6);
      return;
    }
    setMemSaving(true);
    setMemError(null);
    try {
      const res = await api.updateSettings({ memoryMb: Math.round(memoryMb) });
      if (res && !res.ok) {
        setMemError(res.errors?.[0]?.message ?? "Could not save memory setting.");
        return;
      }
      if (res?.state) data.applySettings(res.state);
      markStepDoneAndGo(5, 6);
    } catch (e) {
      setMemError(errorMessage(e));
    } finally {
      if (mountedRef.current) setMemSaving(false);
    }
  };

  // Step 6: Installation Preparation
  const [versions, setVersions] = useState<string[]>(["1.21.11", "1.21.4", "1.20.4", "1.8.9"]);
  useEffect(() => {
    if (step !== 6) return;
    void api
      .listGameVersions()
      .then((list) => {
        if (mountedRef.current && Array.isArray(list) && list.length > 0) {
          setVersions(list);
        }
      })
      .catch(() => {});
  }, [step]);

  const [gameStatus, setGameStatus] = useState<GameStatus | null>(null);
  const [coreStatus, setCoreStatus] = useState<CoreStatus | null>(null);
  const [checkingPrep, setCheckingPrep] = useState(false);
  const [preparing, setPreparing] = useState(false);
  const [prepCancelling, setPrepCancelling] = useState(false);
  const [prepProgress, setPrepProgress] = useState<GameProgress | null>(null);
  const [prepError, setPrepError] = useState<string | null>(null);

  const refreshPrepStatus = useCallback(async () => {
    setCheckingPrep(true);
    setPrepError(null);
    try {
      const [gameResult, coreResult] = await Promise.allSettled([
        api.gameStatus(targetVersion, targetLoader),
        targetLoader === "fabric" ? api.mapleCoreStatus(targetVersion) : Promise.resolve(null),
      ]);
      if (!mountedRef.current) return;
      const failures: string[] = [];
      if (gameResult.status === "fulfilled") {
        setGameStatus(gameResult.value);
      } else {
        setGameStatus(null);
        failures.push(`Could not verify Minecraft files: ${errorMessage(gameResult.reason)}`);
      }
      if (targetLoader === "fabric" && coreResult.status === "rejected") {
        setCoreStatus(null);
        failures.push(`Could not verify Maple Core: ${errorMessage(coreResult.reason)}`);
      } else {
        setCoreStatus(coreResult.status === "fulfilled" ? coreResult.value : null);
      }
      if (failures.length > 0) setPrepError(failures.join(" "));
    } finally {
      if (mountedRef.current) setCheckingPrep(false);
    }
  }, [targetVersion, targetLoader]);

  useEffect(() => {
    if (step === 6) {
      void refreshPrepStatus();
    }
  }, [step, refreshPrepStatus]);

  const dirValidForPrep =
    Boolean(gameDir.trim()) && (dirValidation ? dirValidation.valid : true) && !memoryInputError;
  const javaReadyForPrep = Boolean(compatibleJava);
  const coreReadyForPrep =
    targetLoader !== "fabric" || coreStatus?.status === "ready";
  const filesReadyForPrep = Boolean(gameStatus?.installed) && coreReadyForPrep && !prepError;

  const runPreparation = async () => {
    if (!javaReadyForPrep || !dirValidForPrep) return;
    setPreparing(true);
    setPrepCancelling(false);
    setPrepError(null);
    setPrepProgress({ stage: "metadata", message: `Preparing Minecraft ${targetVersion} (${targetLoader})...`, done: 0, total: 1 });

    let unlisten: (() => void) | undefined;
    try {
      unlisten = await api.onGameProgress((ev) => {
        if (mountedRef.current) setPrepProgress(ev);
      });
      const installOutcome = await api.installGame(targetVersion, targetLoader, null);
      if (!mountedRef.current) return;
      if (installOutcome && installOutcome.status !== "installed") {
        setPrepError(
          installOutcome.message ??
            (installOutcome.status === "cancelled"
              ? "Preparation was cancelled before completing."
              : "Game files could not be prepared."),
        );
        return;
      }

      if (targetLoader === "fabric") {
        setPrepProgress({ stage: "metadata", message: "Preparing in-game Maple Client features...", done: 1, total: 1 });
        const currentCore = await api.mapleCoreStatus(targetVersion);
        if (mountedRef.current) setCoreStatus(currentCore);
        if (currentCore.status !== "ready") {
          const repaired = await api.repairMapleCore(targetVersion);
          if (mountedRef.current) setCoreStatus(repaired);
          if (repaired.status !== "ready") {
            setPrepError(repaired.message || "Maple Core could not be verified after repair.");
            return;
          }
        }
      }

      await refreshPrepStatus();
      data.game.refresh();
      data.reloadInstances();
    } catch (e) {
      if (mountedRef.current) setPrepError(errorMessage(e));
    } finally {
      unlisten?.();
      if (mountedRef.current) {
        setPreparing(false);
        setPrepCancelling(false);
      }
    }
  };

  const cancelPreparation = async () => {
    if (!preparing || prepCancelling) return;
    setPrepCancelling(true);
    try {
      const cancelled = await api.cancelGameInstall();
      if (mountedRef.current && !cancelled) {
        setPrepError("Maple could not confirm cancellation. The download may already have finished.");
        setPrepCancelling(false);
      }
    } catch (e) {
      if (mountedRef.current) {
        setPrepError(`Could not cancel the download: ${errorMessage(e)}`);
        setPrepCancelling(false);
      }
    }
  };

  // Step 7: Optional inline account setup & Finish
  const [offlineInput, setOfflineInput] = useState(() => playAs.name || "Player");
  const [accountErr, setAccountErr] = useState<string | null>(null);
  const microsoftProfile = data.account.state.phase === "signedIn" ? data.account.state.profile : null;

  const finishWizard = (destination: "home" | "settings") => {
    // Never allow completing setup if required steps were not satisfied.
    if (!javaReadyForPrep || !dirValidForPrep || Boolean(memoryInputError) || !filesReadyForPrep) {
      return;
    }
    if (playAs.mode === "offline" || !microsoftProfile) {
      const trimmed = offlineInput.trim();
      if (trimmed) {
        const err = usernameError(trimmed);
        if (err) {
          setAccountErr(err);
          return;
        }
        playAs.useOffline(trimmed);
      }
    }
    markSetupComplete(setupState);
    onComplete(destination);
  };

  const appVersion = data.app.status === "ready" ? data.app.data.version : "0.4.0";
  const javaProgress =
    data.installer.state.phase === "running" && data.installer.state.progress
      ? progressView(data.installer.state.progress)
      : null;
  const prepProgressView = preparing ? gameProgressView(prepProgress) : null;

  return (
    <div className="maple-setup-backdrop" role="presentation" dir={dir}>
      <div
        className="maple-setup-shell"
        role="dialog"
        aria-modal="true"
        aria-label="Maple Client Setup"
      >
        <aside className="maple-setup-rail" aria-label="Setup steps">
          <div className="maple-setup-brand">
            <div className="maple-setup-brand-mark">
              <LogoMark size={24} />
            </div>
            <div className="maple-setup-brand-copy">
              <strong>Maple Client</strong>
              <span>Setup · v{appVersion}</span>
            </div>
          </div>

          <ol className="maple-step-list">
            {WIZARD_STEPS.map((item) => {
              const isActive = step === item.id;
              const isDone = setupState.completedSteps.includes(item.id) && !isActive;
              const canJump =
                !preparing &&
                data.installer.state.phase !== "running" &&
                (item.id <= step || setupState.completedSteps.includes(item.id));
              return (
                <li key={item.id}>
                  <button
                    type="button"
                    disabled={!canJump}
                    className={`maple-step-item${isActive ? " is-active" : ""}${isDone ? " is-done" : ""}`}
                    aria-current={isActive ? "step" : undefined}
                    onClick={() => canJump && updateState({ currentStep: item.id })}
                  >
                    <span className="maple-step-num" aria-hidden="true">
                      {isDone ? "✓" : item.id}
                    </span>
                    <span className="maple-step-label">
                      <strong>{item.title}</strong>
                      <small>{item.subtitle}</small>
                    </span>
                  </button>
                </li>
              );
            })}
          </ol>

          <div className="maple-rail-foot">
            Progress saves automatically after each step. You can reopen this wizard later from Settings.
          </div>
        </aside>

        <section className="maple-setup-main">
          {step === 1 && (
            <>
              <div className="maple-setup-body">
                <div className="maple-setup-header">
                  <span className="maple-setup-kicker">{t("setup.stepOf", { current: 1, total: 7 })}</span>
                  <h2>{t("setup.welcomeTitle")}</h2>
                  <p>
                    Let&apos;s verify Java, choose your language and theme, confirm your Minecraft directory, tune memory, and
                    prepare your first launch environment.
                  </p>
                </div>

                <div className="maple-setup-card maple-setup-card--accent">
                  <div className="field" style={{ marginBottom: 14 }}>
                    <label className="field-label" htmlFor="setup-language-select">
                      {t("setup.languageLabel")}
                    </label>
                    <Select
                      id="setup-language-select"
                      ariaLabel={t("setup.languageLabel")}
                      value={lang}
                      options={LANGUAGES.map((item) => ({
                        value: item.code,
                        label: item.nativeName,
                        note: item.dir === "rtl" ? `${item.englishName} · RTL` : item.englishName,
                      }))}
                      onChange={(next) => setLanguage(normalizeLanguage(next) as AppLanguage)}
                    />
                  </div>
                  <ul className="maple-check-list">
                    <li className="maple-check-row">
                      <div className="maple-check-main">
                        <strong>Environment &amp; Runtime Checks</strong>
                        <small>Automatically detects existing Java runtimes and prevents duplicate downloads.</small>
                      </div>
                      <span className="maple-status-tag maple-status-tag--good">Automatic</span>
                    </li>
                    <li className="maple-check-row">
                      <div className="maple-check-main">
                        <strong>Resumable Setup Progress</strong>
                        <small>Your completed steps are saved so closing early picks up where you left off.</small>
                      </div>
                      <span className="maple-status-tag maple-status-tag--neutral">7 Steps</span>
                    </li>
                    <li className="maple-check-row">
                      <div className="maple-check-main">
                        <strong>Maple Client &amp; Fabric Ready</strong>
                        <small>Prepares clean Minecraft &amp; Fabric game files before allowing completion.</small>
                      </div>
                      <span className="maple-status-tag maple-status-tag--neutral">v{appVersion}</span>
                    </li>
                  </ul>
                </div>
              </div>
              <footer className="maple-setup-footer">
                <div>
                  {allowDismiss && onDismiss && (
                    <button type="button" className="ghost" onClick={onDismiss}>
                      {t("common.close")}
                    </button>
                  )}
                </div>
                <button type="button" className="primary" onClick={() => markStepDoneAndGo(1, 2)}>
                  {t("setup.continueBtn")}
                </button>
              </footer>
            </>
          )}

          {step === 2 && (
            <>
              <div className="maple-setup-body">
                <div className="maple-setup-header">
                  <span className="maple-setup-kicker">{t("setup.stepOf", { current: 2, total: 7 })}</span>
                  <h2>{t("setup.appearanceTitle")}</h2>
                  <p>
                    Pick how Maple Client looks right now. Your instances, accounts, and settings stay identical and
                    can switch themes anytime in Settings.
                  </p>
                </div>

                <div className="maple-setup-grid-3" role="radiogroup" aria-label="Launcher theme">
                  {THEMES.map((theme) => {
                    const active = selectedTheme === theme.id;
                    return (
                      <button
                        key={theme.id}
                        type="button"
                        role="radio"
                        aria-checked={active}
                        aria-label={`${theme.label} theme`}
                        className={`maple-theme-card${active ? " is-selected" : ""}`}
                        onClick={() => chooseTheme(theme.id)}
                      >
                        <div className="maple-theme-thumb" aria-hidden="true" style={{ background: theme.swatch[0] }}>
                          <div className="maple-theme-thumb-rail" style={{ background: theme.swatch[2] }}>
                            <span />
                            <span />
                            <span />
                          </div>
                          <div className="maple-theme-thumb-main" style={{ background: theme.swatch[1] }}>
                            <div className="maple-theme-thumb-cta" style={{ background: theme.accent }} />
                          </div>
                        </div>
                        <div className="maple-theme-card-head">
                          <strong>{theme.label}</strong>
                          {active && <span className="maple-theme-tag">Selected</span>}
                        </div>
                        <p>{theme.blurb}</p>
                      </button>
                    );
                  })}
                </div>
              </div>
              <footer className="maple-setup-footer">
                <button type="button" className="ghost" onClick={() => updateState({ currentStep: 1 })}>
                  {t("common.back")}
                </button>
                <button type="button" className="primary" onClick={() => markStepDoneAndGo(2, 3)}>
                  {t("setup.continueBtn")}
                </button>
              </footer>
            </>
          )}

          {step === 3 && (
            <>
              <div className="maple-setup-body">
                <div className="maple-setup-header">
                  <span className="maple-setup-kicker">{t("setup.stepOf", { current: 3, total: 7 })}</span>
                  <h2>{t("setup.javaStepTitle")}</h2>
                  <p>
                    Minecraft {targetVersion} requires Java {requiredJavaMajor}
                    {requiredJavaMajor > 8 ? " or newer" : ""}. Existing compatible runtimes are reused automatically.
                  </p>
                </div>

                {data.java.status === "loading" && (
                  <div className="maple-setup-card">
                    <p className="muted">Scanning your computer for Java installations...</p>
                  </div>
                )}

                {data.java.status === "error" && (
                  <div className="notice bad" role="alert">
                    Java detection failed: {data.java.message}
                  </div>
                )}

                {data.java.status === "ready" && (
                  <div className="maple-setup-card">
                    {javaAnalyses.length === 0 ? (
                      <div className="notice warn" role="status">
                        No Java installations were detected on this PC. Install portable Java {requiredJavaMajor} below
                        so Minecraft {targetVersion} can start.
                      </div>
                    ) : (
                      <ul className="maple-check-list" aria-label="Detected Java installations">
                        {javaAnalyses.map((j) => {
                          const ok = fitsJavaForVersion(j.major, requiredJavaMajor);
                          const isSelected = compatibleJava?.path === j.path;
                          return (
                            <li
                              key={`${j.path}-${j.source}`}
                              className={`maple-check-row${isSelected ? " is-selected" : ""}`}
                            >
                              <div className="maple-check-main">
                                <strong>
                                  {j.major ? `Java ${j.major}` : "Unreadable Java"}
                                  {j.versionString ? ` (${j.versionString})` : ""} · {j.source}
                                </strong>
                                <small>
                                  <code>{j.path}</code>
                                </small>
                              </div>
                              <div className="maple-setup-footer-group">
                                <span
                                  className={`maple-status-tag ${
                                    ok ? "maple-status-tag--good" : "maple-status-tag--warn"
                                  }`}
                                >
                                  {ok ? (isSelected ? "Active" : "Compatible") : j.major ? "Incompatible" : "Invalid"}
                                </span>
                                {ok && !isSelected && (
                                  <button
                                    type="button"
                                    className="ghost"
                                    disabled={javaSaving}
                                    onClick={() => void selectExistingJava(j.path)}
                                  >
                                    Use
                                  </button>
                                )}
                              </div>
                            </li>
                          );
                        })}
                      </ul>
                    )}

                    {!compatibleJava && (
                      <div className="notice warn" role="status">
                        Compatible Java {requiredJavaMajor} is missing. Click Install Java {requiredJavaMajor} to
                        download a managed runtime cleanly into Maple Client&apos;s runtime folder.
                      </div>
                    )}
                  </div>
                )}

                {data.installer.state.phase === "running" && javaProgress && (
                  <div className="maple-setup-card maple-setup-card--accent" aria-live="polite">
                    <div className="maple-progress-block">
                      <div className="maple-progress-head">
                        <strong>{javaProgress.label}</strong>
                        <span>{javaProgress.percent !== null ? `${javaProgress.percent}%` : "Working…"}</span>
                      </div>
                      <div className="maple-progress-track">
                        <div
                          className={`maple-progress-fill${javaProgress.percent === null ? " maple-progress-fill--indeterminate" : ""}`}
                          style={javaProgress.percent !== null ? { width: `${Math.max(4, javaProgress.percent)}%` } : undefined}
                        />
                      </div>
                    </div>
                  </div>
                )}

                {data.installer.state.phase === "error" && (
                  <p className="notice bad" role="alert">
                    {data.installer.state.message}
                  </p>
                )}
                {javaSaveError && (
                  <p className="notice bad" role="alert">
                    {javaSaveError}
                  </p>
                )}
              </div>

              <footer className="maple-setup-footer">
                <button
                  type="button"
                  className="ghost"
                  disabled={data.installer.state.phase === "running"}
                  onClick={() => updateState({ currentStep: 2 })}
                >
                  {t("common.back")}
                </button>
                <div className="maple-setup-footer-group">
                  <button
                    type="button"
                    className="secondary"
                    disabled={data.installer.state.phase === "running"}
                    onClick={data.reloadJava}
                  >
                    Re-scan
                  </button>
                  {data.installer.state.phase === "running" ? (
                    <button
                      type="button"
                      className="danger"
                      disabled={data.installer.state.cancelling}
                      onClick={data.installer.cancel}
                    >
                      {data.installer.state.cancelling ? "Cancelling..." : "Cancel Java Install"}
                    </button>
                  ) : !compatibleJava ? (
                    <button
                      type="button"
                      className="primary"
                      onClick={() => data.installer.start(requiredJavaMajor)}
                    >
                      Install Java {requiredJavaMajor}
                    </button>
                  ) : (
                    <button type="button" className="primary" onClick={() => markStepDoneAndGo(3, 4)}>
                      {t("setup.continueBtn")}
                    </button>
                  )}
                </div>
              </footer>
            </>
          )}

          {step === 4 && (
            <>
              <div className="maple-setup-body">
                <div className="maple-setup-header">
                  <span className="maple-setup-kicker">{t("setup.stepOf", { current: 4, total: 7 })}</span>
                  <h2>{t("setup.dirStepTitle")}</h2>
                  <p>
                    Choose where Maple Client stores downloaded Minecraft assets, versions, worlds, and mods.
                  </p>
                </div>

                <div className="maple-setup-card">
                  <label className="field-label" htmlFor="setup-game-dir">
                    Game Directory Path
                  </label>
                  <div className="maple-path-row">
                    <input
                      id="setup-game-dir"
                      type="text"
                      value={gameDir}
                      disabled={dirSaving}
                      onChange={(e) => setGameDir(e.target.value)}
                      onBlur={() => void validateGameDir(gameDir)}
                      placeholder="C:\\Users\\You\\AppData\\Roaming\\com.limitedfps.app\\game"
                    />
                    <button
                      type="button"
                      className="secondary"
                      disabled={dirChecking || dirSaving}
                      onClick={() => void validateGameDir(gameDir)}
                    >
                      {dirChecking ? "Checking..." : "Validate"}
                    </button>
                    {defaultGameDirRef.current && gameDir !== defaultGameDirRef.current && (
                      <button
                        type="button"
                        className="ghost"
                        disabled={dirSaving}
                        onClick={() => setGameDir(defaultGameDirRef.current)}
                      >
                        Reset Default
                      </button>
                    )}
                  </div>

                  <div className="maple-disk-row">
                    <span>
                      Writability:{" "}
                      {dirValidation ? (dirValidation.writable ? "Writable" : "Not writable") : "Pending"}
                    </span>
                    <span>
                      Free Space:{" "}
                      {dirValidation?.availableBytes != null
                        ? formatBytes(dirValidation.availableBytes)
                        : "Available on desktop"}
                    </span>
                    {dirValidation && (
                      <span
                        className={`maple-status-tag ${
                          dirValidation.valid ? "maple-status-tag--good" : "maple-status-tag--bad"
                        }`}
                      >
                        {dirValidation.valid ? "Valid directory" : "Invalid path"}
                      </span>
                    )}
                  </div>

                  {dirValidation && !dirValidation.valid && dirValidation.message && (
                    <p className="notice bad" role="alert">
                      {dirValidation.message}
                    </p>
                  )}
                  {dirError && (
                    <p className="notice bad" role="alert">
                      {dirError}
                    </p>
                  )}
                </div>
              </div>

              <footer className="maple-setup-footer">
                <button type="button" className="ghost" disabled={dirSaving} onClick={() => updateState({ currentStep: 3 })}>
                  {t("common.back")}
                </button>
                <button
                  type="button"
                  className="primary"
                  disabled={dirChecking || dirSaving || !dirValidation?.valid}
                  onClick={() => void saveDirectoryAndNext()}
                >
                  {dirSaving ? t("common.saving") : t("setup.saveContinue")}
                </button>
              </footer>
            </>
          )}

          {step === 5 && (
            <>
              <div className="maple-setup-body">
                <div className="maple-setup-header">
                  <span className="maple-setup-kicker">{t("setup.stepOf", { current: 5, total: 7 })}</span>
                  <h2>{t("setup.memoryStepTitle")}</h2>
                  <p>
                    Allocated RAM sets the maximum Java heap size for Minecraft. Too little causes lag spikes; too much
                    starves Windows and background apps.
                  </p>
                </div>

                <div className="maple-setup-card">
                  <div className="maple-disk-row">
                    <span>Total System RAM: <strong>{formatMemory(totalRamMb)}</strong></span>
                    {availableRamMb != null && (
                      <span>Currently Free: <strong>{formatMemory(availableRamMb)}</strong></span>
                    )}
                    <span className="maple-status-tag maple-status-tag--good">
                      Recommended: {formatMemory(recommendedMb)}
                    </span>
                  </div>

                  <label className="field-label" htmlFor="setup-memory-range">
                    Allocated Memory ({formatMemory(memoryMb)} · {memoryMb} MB)
                  </label>
                  <input
                    id="setup-memory-range"
                    type="range"
                    min={minMem}
                    max={maxMem}
                    step={MEMORY_STEP_MB}
                    value={clampMemory(memoryMb, { min: minMem, max: maxMem })}
                    onChange={(e) => {
                      setMemError(null);
                      setMemoryMb(Number(e.target.value));
                    }}
                  />

                  <div className="maple-path-row">
                    <input
                      id="setup-memory-number"
                      aria-label="Memory in megabytes"
                      type="number"
                      min={minMem}
                      max={maxMem}
                      step={MEMORY_STEP_MB}
                      value={memoryMb}
                      onChange={(e) => {
                        setMemError(null);
                        setMemoryMb(Number(e.target.value));
                      }}
                    />
                    <button
                      type="button"
                      className="secondary"
                      onClick={() => {
                        setMemError(null);
                        setMemoryMb(recommendedMb);
                      }}
                    >
                      Use Recommended
                    </button>
                  </div>

                  {memoryPresets.length > 0 && (
                    <div className="maple-setup-footer-group">
                      {memoryPresets.map((preset) => (
                        <button
                          key={preset}
                          type="button"
                          className={memoryMb === preset ? "primary" : "ghost"}
                          onClick={() => {
                            setMemError(null);
                            setMemoryMb(preset);
                          }}
                        >
                          {formatMemory(preset)}
                        </button>
                      ))}
                    </div>
                  )}

                  {(memoryInputError || memError) && (
                    <p className="notice bad" role="alert">
                      {memoryInputError ?? memError}
                    </p>
                  )}
                </div>
              </div>

              <footer className="maple-setup-footer">
                <button type="button" className="ghost" disabled={memSaving} onClick={() => updateState({ currentStep: 4 })}>
                  {t("common.back")}
                </button>
                <button
                  type="button"
                  className="primary"
                  disabled={Boolean(memoryInputError) || memSaving}
                  onClick={() => void saveMemoryAndNext()}
                >
                  {memSaving ? t("common.saving") : t("setup.saveContinue")}
                </button>
              </footer>
            </>
          )}

          {step === 6 && (
            <>
              <div className="maple-setup-body">
                <div className="maple-setup-header">
                  <span className="maple-setup-kicker">{t("setup.stepOf", { current: 6, total: 7 })}</span>
                  <h2>{t("setup.prepStepTitle")}</h2>
                  <p>
                    Check prerequisites and download the Minecraft {targetVersion} ({targetLoader}) runtime and Maple
                    Client files before finishing setup.
                  </p>
                </div>

                <div className="maple-setup-card">
                  <div className="maple-setup-grid-2">
                    <div className="field">
                      <label className="field-label" htmlFor="setup-mc-version">
                        Minecraft Version
                      </label>
                      <Select
                        id="setup-mc-version"
                        ariaLabel="Minecraft Version"
                        value={targetVersion}
                        disabled={preparing}
                        options={versions.map((v) => ({ value: v, label: v }))}
                        onChange={(nextVer) => {
                          updateState({
                            selectedVersion: nextVer,
                            selectedLoader: supportsFabric(nextVer) ? targetLoader : "vanilla",
                          });
                        }}
                      />
                    </div>
                    <div className="field">
                      <label className="field-label" htmlFor="setup-mc-loader">
                        Loader
                      </label>
                      <Select
                        id="setup-mc-loader"
                        ariaLabel="Loader"
                        value={targetLoader}
                        disabled={preparing || !supportsFabric(targetVersion)}
                        options={[
                          ...(supportsFabric(targetVersion) ? [{ value: "fabric", label: "Fabric" }] : []),
                          { value: "vanilla", label: "Vanilla" },
                        ]}
                        onChange={(nextLoader) =>
                          updateState({ selectedLoader: nextLoader === "vanilla" ? "vanilla" : "fabric" })
                        }
                      />
                    </div>
                  </div>

                  <ul className="maple-check-list">
                    <li className="maple-check-row">
                      <div className="maple-check-main">
                        <strong>Java Runtime</strong>
                        <small>
                          {compatibleJava
                            ? `Java ${compatibleJava.major} (${compatibleJava.path})`
                            : `Missing Java ${requiredJavaMajor} for Minecraft ${targetVersion}`}
                        </small>
                      </div>
                      <span
                        className={`maple-status-tag ${
                          javaReadyForPrep ? "maple-status-tag--good" : "maple-status-tag--bad"
                        }`}
                      >
                        {javaReadyForPrep ? "Ready" : "Missing"}
                      </span>
                    </li>
                    <li className="maple-check-row">
                      <div className="maple-check-main">
                        <strong>Game Directory &amp; RAM</strong>
                        <small>
                          <code>{gameDir || "Not configured"}</code> · {formatMemory(memoryMb)}
                        </small>
                      </div>
                      <span
                        className={`maple-status-tag ${
                          dirValidForPrep ? "maple-status-tag--good" : "maple-status-tag--bad"
                        }`}
                      >
                        {dirValidForPrep ? "Valid" : "Check settings"}
                      </span>
                    </li>
                    <li className="maple-check-row">
                      <div className="maple-check-main">
                        <strong>Minecraft {targetVersion} ({targetLoader})</strong>
                        <small>
                          {checkingPrep
                            ? "Checking installed files..."
                            : gameStatus?.installed
                              ? "Client jar, libraries, and assets verified."
                              : "Game files need to be downloaded before launch."}
                        </small>
                      </div>
                      <span
                        className={`maple-status-tag ${
                          gameStatus?.installed ? "maple-status-tag--good" : "maple-status-tag--warn"
                        }`}
                      >
                        {gameStatus?.installed ? "Ready" : "Needs Setup"}
                      </span>
                    </li>
                    {targetLoader === "fabric" && (
                      <li className="maple-check-row">
                        <div className="maple-check-main">
                          <strong>In-Game Client Features</strong>
                          <small>{coreStatus?.message ?? "Ready automatically when Fabric launches."}</small>
                        </div>
                        <span
                          className={`maple-status-tag ${
                            coreReadyForPrep ? "maple-status-tag--good" : "maple-status-tag--warn"
                          }`}
                        >
                          {coreReadyForPrep ? "Ready" : "Needs Repair"}
                        </span>
                      </li>
                    )}
                  </ul>
                </div>

                {preparing && prepProgressView && (
                  <div className="maple-setup-card maple-setup-card--accent" aria-live="polite">
                    <div className="maple-progress-block">
                      <div className="maple-progress-head">
                        <strong>{prepProgressView.label}</strong>
                        <span>{prepProgressView.percent !== null ? `${prepProgressView.percent}%` : "Working…"}</span>
                      </div>
                      <div className="maple-progress-track">
                        <div
                          className={`maple-progress-fill${prepProgressView.percent === null ? " maple-progress-fill--indeterminate" : ""}`}
                          style={
                            prepProgressView.percent !== null
                              ? { width: `${Math.max(4, prepProgressView.percent)}%` }
                              : undefined
                          }
                        />
                      </div>
                    </div>
                  </div>
                )}

                {prepError && (
                  <p className="notice bad" role="alert">
                    {prepError}
                  </p>
                )}
              </div>

              <footer className="maple-setup-footer">
                <button type="button" className="ghost" disabled={preparing} onClick={() => updateState({ currentStep: 5 })}>
                  {t("common.back")}
                </button>
                <div className="maple-setup-footer-group">
                  {preparing ? (
                    <button
                      type="button"
                      className="danger"
                      disabled={prepCancelling}
                      onClick={() => void cancelPreparation()}
                    >
                      {prepCancelling ? "Cancelling..." : t("common.cancel")}
                    </button>
                  ) : (
                    <>
                      <button
                        type="button"
                        className={filesReadyForPrep ? "secondary" : "primary"}
                        disabled={!javaReadyForPrep || !dirValidForPrep || checkingPrep}
                        onClick={() => void runPreparation()}
                      >
                        {prepError
                          ? "Retry Preparation"
                          : filesReadyForPrep
                            ? "Re-verify Files"
                            : t("setup.prepStepTitle")}
                      </button>
                      <button
                        type="button"
                        className="primary"
                        disabled={!filesReadyForPrep || !javaReadyForPrep || !dirValidForPrep || checkingPrep}
                        onClick={() => markStepDoneAndGo(6, 7)}
                      >
                        {t("setup.continueBtn")}
                      </button>
                    </>
                  )}
                </div>
              </footer>
            </>
          )}

          {step === 7 && (
            <>
              <div className="maple-setup-body">
                <div className="maple-setup-header">
                  <span className="maple-setup-kicker">{t("setup.stepOf", { current: 7, total: 7 })}</span>
                  <h2>{t("setup.readyStepTitle")}</h2>
                  <p>
                    Review your configuration and confirm who you are playing as before entering Maple Client.
                  </p>
                </div>

                <dl className="maple-summary-grid">
                  <div className="maple-summary-cell">
                    <dt>Theme</dt>
                    <dd>{THEMES.find((t) => t.id === selectedTheme)?.label ?? "Light"}</dd>
                  </div>
                  <div className="maple-summary-cell">
                    <dt>Java Runtime</dt>
                    <dd>{compatibleJava ? `Java ${compatibleJava.major}` : "Configured"}</dd>
                  </div>
                  <div className="maple-summary-cell">
                    <dt>Game Directory</dt>
                    <dd>{gameDir}</dd>
                  </div>
                  <div className="maple-summary-cell">
                    <dt>Memory &amp; Target</dt>
                    <dd>
                      {formatMemory(memoryMb)} · {targetVersion} ({targetLoader})
                    </dd>
                  </div>
                </dl>

                <div className="maple-setup-card">
                  {microsoftProfile ? (
                    <div className="maple-check-row">
                      <div className="maple-check-main">
                        <strong>Microsoft Account Signed In</strong>
                        <small>{microsoftProfile.name}</small>
                      </div>
                      <span className="maple-status-tag maple-status-tag--good">Online</span>
                    </div>
                  ) : (
                    <>
                      <div className="maple-disk-row">
                        <strong>Player Profile</strong>
                        {data.account.state.phase !== "notConfigured" && (
                          <button
                            type="button"
                            className="secondary"
                            onClick={() => data.account.signIn()}
                          >
                            Sign in with Microsoft
                          </button>
                        )}
                      </div>
                      <label className="field-label" htmlFor="setup-offline-name">
                        Offline Player Name (if not signing in with Microsoft)
                      </label>
                      <input
                        id="setup-offline-name"
                        type="text"
                        maxLength={16}
                        value={offlineInput}
                        onChange={(e) => {
                          setAccountErr(null);
                          setOfflineInput(e.target.value);
                        }}
                        placeholder="Player"
                      />
                      {accountErr && (
                        <p className="notice bad" role="alert">
                          {accountErr}
                        </p>
                      )}
                    </>
                  )}
                </div>
              </div>

              <footer className="maple-setup-footer">
                <button type="button" className="ghost" onClick={() => updateState({ currentStep: 6 })}>
                  {t("common.back")}
                </button>
                <div className="maple-setup-footer-group">
                  <button type="button" className="secondary" onClick={() => finishWizard("settings")}>
                    {t("setup.openSettings")}
                  </button>
                  <button type="button" className="primary" onClick={() => finishWizard("home")}>
                    {t("setup.launchClient")}
                  </button>
                </div>
              </footer>
            </>
          )}
        </section>
      </div>
    </div>
  );
}
