import { useCallback, useEffect, useRef, useState } from "react";
import { api, errorMessage } from "../api/client";
import type {
  DirectoryValidation,
  InstallerInspection,
  InstallerOutcome,
  InstallerProgress,
} from "../api/types";
import { LogoMark } from "../components/Logo";
import { formatBytes } from "../core/setup";
import { windowActions } from "../core/windowFrame";

type InstallerScreen = "welcome" | "configure" | "complete";

const STEPS: { id: InstallerScreen; num: number; title: string; subtitle: string }[] = [
  { id: "welcome", num: 1, title: "Welcome", subtitle: "Overview & version" },
  { id: "configure", num: 2, title: "Configure & Install", subtitle: "Folder, disk & progress" },
  { id: "complete", num: 3, title: "Ready to Launch", subtitle: "Verified installation" },
];

export function InstallerApp() {
  const [screen, setScreen] = useState<InstallerScreen>("welcome");
  const [inspection, setInspection] = useState<InstallerInspection | null>(null);
  const [inspectError, setInspectError] = useState<string | null>(null);

  const [installDir, setInstallDir] = useState("");
  const [validation, setValidation] = useState<DirectoryValidation | null>(null);
  const [validatingDir, setValidatingDir] = useState(false);

  const [desktopShortcut, setDesktopShortcut] = useState(true);
  const [startMenuShortcut, setStartMenuShortcut] = useState(true);

  const [installing, setInstalling] = useState(false);
  const [cancelling, setCancelling] = useState(false);
  const [progress, setProgress] = useState<InstallerProgress | null>(null);
  const [outcome, setOutcome] = useState<InstallerOutcome | null>(null);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [launchError, setLaunchError] = useState<string | null>(null);

  const mountedRef = useRef(true);
  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
    };
  }, []);

  const refreshInspection = useCallback(async (target?: string | null) => {
    setInspectError(null);
    try {
      const info = await api.installerInspect(target ?? null);
      if (!mountedRef.current) return;
      setInspection(info);
      setInstallDir((prev) => (prev ? prev : info.targetDir));
      setValidation(info.validation);
    } catch (e) {
      if (!mountedRef.current) return;
      setInspectError(errorMessage(e));
    }
  }, []);

  useEffect(() => {
    void refreshInspection(null);
  }, [refreshInspection]);

  const validateDir = useCallback(async (path: string) => {
    setValidatingDir(true);
    try {
      const info = await api.installerInspect(path);
      if (!mountedRef.current) return info.validation;
      setInspection(info);
      setValidation(info.validation);
      return info.validation;
    } catch (e) {
      const fallback: DirectoryValidation = {
        valid: false,
        normalizedPath: path,
        exists: false,
        writable: false,
        availableBytes: null,
        message: errorMessage(e),
      };
      if (mountedRef.current) setValidation(fallback);
      return fallback;
    } finally {
      if (mountedRef.current) setValidatingDir(false);
    }
  }, []);

  const hasEnoughSpace = (() => {
    if (!inspection || !validation) return false;
    if (validation.availableBytes === null) return validation.valid;
    return validation.availableBytes >= inspection.requiredBytes;
  })();

  const handleInstall = async () => {
    setErrorMsg(null);
    setOutcome(null);
    setCancelling(false);
    const currentCheck = await validateDir(installDir);
    if (!currentCheck.valid) {
      setErrorMsg(currentCheck.message ?? "Choose a valid, writable installation folder.");
      return;
    }
    if (
      inspection &&
      currentCheck.availableBytes !== null &&
      currentCheck.availableBytes < inspection.requiredBytes
    ) {
      setErrorMsg(
        `Not enough free disk space in this folder. Need ${formatBytes(inspection.requiredBytes)}, found ${formatBytes(currentCheck.availableBytes)}.`,
      );
      return;
    }

    setInstalling(true);
    setProgress({
      stage: "validating",
      message: "Preparing installation...",
      bytesWritten: 0,
      totalBytes: inspection?.requiredBytes ?? 0,
      percent: 2,
    });

    let unlisten: (() => void) | undefined;
    try {
      unlisten = await api.onInstallerProgress((ev) => {
        if (mountedRef.current) setProgress(ev);
      });
      const result = await api.installerRun({
        installDir: currentCheck.normalizedPath || installDir,
        createDesktopShortcut: desktopShortcut,
        createStartMenuShortcut: startMenuShortcut,
      });
      if (!mountedRef.current) return;
      setOutcome(result);
      if (result.status === "installed" && result.executablePath) {
        setScreen("complete");
      } else {
        setErrorMsg(
          result.message ??
            (result.status === "cancelled"
              ? "Installation was cancelled. No partial files remain."
              : "Installation failed before finishing."),
        );
      }
    } catch (e) {
      if (mountedRef.current) {
        setErrorMsg(errorMessage(e));
      }
    } finally {
      unlisten?.();
      if (mountedRef.current) {
        setInstalling(false);
        setCancelling(false);
      }
    }
  };

  const handleCancelInstall = async () => {
    if (!installing || cancelling) return;
    setCancelling(true);
    try {
      await api.installerCancel();
    } catch {
      // Backend worker reports cancellation status when loop notices flag.
    }
  };

  const handleCloseWindow = async () => {
    if (installing) {
      await handleCancelInstall();
      return;
    }
    try {
      await api.quitApp();
    } catch {
      windowActions.close();
    }
  };

  const handleLaunch = async () => {
    if (!outcome?.executablePath) return;
    setLaunchError(null);
    try {
      await api.installerLaunch(outcome.executablePath);
      await api.quitApp();
    } catch (e) {
      setLaunchError(errorMessage(e));
    }
  };

  const activeIndex = STEPS.findIndex((s) => s.id === screen);
  const versionText = inspection?.version ?? "0.4.0";

  return (
    <div className="maple-installer-root">
      <div className="maple-installer-window" role="application" aria-label="Maple Client Setup">
        <header className="maple-winbar" data-tauri-drag-region>
          <div className="maple-winbar-brand" data-tauri-drag-region>
            <LogoMark size={18} />
            <span>Maple Client Setup</span>
            <span className="maple-winbar-version">v{versionText}</span>
          </div>
          <div className="maple-winbar-controls">
            <button
              type="button"
              className="maple-winbar-btn"
              aria-label="Minimize installer"
              onClick={() => windowActions.minimize()}
            >
              <svg viewBox="0 0 12 12" width="12" height="12" aria-hidden="true">
                <path d="M2 6h8" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" />
              </svg>
            </button>
            <button
              type="button"
              className="maple-winbar-btn maple-winbar-btn--close"
              aria-label={installing ? "Cancel installation" : "Close installer"}
              onClick={() => void handleCloseWindow()}
            >
              <svg viewBox="0 0 12 12" width="12" height="12" aria-hidden="true">
                <path
                  d="M2.5 2.5l7 7M9.5 2.5l-7 7"
                  stroke="currentColor"
                  strokeWidth="1.5"
                  strokeLinecap="round"
                />
              </svg>
            </button>
          </div>
        </header>

        <div className="maple-setup-shell maple-setup-shell--installer">
          <aside className="maple-setup-rail" aria-label="Installer steps">
            <div className="maple-setup-brand">
              <div className="maple-setup-brand-mark">
                <LogoMark size={24} />
              </div>
              <div className="maple-setup-brand-copy">
                <strong>Maple Client</strong>
                <span>Windows Desktop Setup</span>
              </div>
            </div>

            <ol className="maple-step-list">
              {STEPS.map((step, idx) => {
                const isActive = step.id === screen;
                const isDone = idx < activeIndex || (step.id === "complete" && outcome?.status === "installed");
                const isErr = step.id === "configure" && Boolean(errorMsg) && !installing;
                return (
                  <li key={step.id}>
                    <div
                      className={`maple-step-item${isActive ? " is-active" : ""}${isDone ? " is-done" : ""}${isErr ? " is-error" : ""}`}
                      aria-current={isActive ? "step" : undefined}
                    >
                      <span className="maple-step-num" aria-hidden="true">
                        {isDone ? "✓" : step.num}
                      </span>
                      <span className="maple-step-label">
                        <strong>{step.title}</strong>
                        <small>{step.subtitle}</small>
                      </span>
                    </div>
                  </li>
                );
              })}
            </ol>

            <div className="maple-rail-foot">
              Installs the desktop launcher without modifying your saved Minecraft worlds, profiles, or settings.
            </div>
          </aside>

          <main className="maple-setup-main">
            {screen === "welcome" && (
              <>
                <div className="maple-setup-body">
                  <div className="maple-setup-header">
                    <span className="maple-setup-kicker">Maple Client v{versionText}</span>
                    <h1>Install Maple Client on this PC</h1>
                    <p>
                      This standalone installer places the Maple Client launcher in your chosen folder, verifies file
                      integrity, and sets up optional desktop shortcuts.
                    </p>
                  </div>

                  <div className="maple-setup-card maple-setup-card--accent">
                    <ul className="maple-check-list">
                      <li className="maple-check-row">
                        <div className="maple-check-main">
                          <strong>Target Launcher Binary</strong>
                          <small>
                            <code>{inspection?.executableName ?? "Maple Client.exe"}</code> — Minecraft 1.21.11 + Fabric &amp; Classic support
                          </small>
                        </div>
                        <span className="maple-status-tag maple-status-tag--neutral">v{versionText}</span>
                      </li>
                      <li className="maple-check-row">
                        <div className="maple-check-main">
                          <strong>Non-Destructive Upgrades</strong>
                          <small>
                            Existing AppData settings, instances, and mods stay intact when installing over a prior version.
                          </small>
                        </div>
                        <span className="maple-status-tag maple-status-tag--good">Safe</span>
                      </li>
                      <li className="maple-check-row">
                        <div className="maple-check-main">
                          <strong>Required Space</strong>
                          <small>
                            Approx. {formatBytes(inspection?.requiredBytes ?? 64 * 1024 * 1024)} free disk space in the destination folder.
                          </small>
                        </div>
                        <span className="maple-status-tag maple-status-tag--neutral">
                          {inspection?.availableBytes != null ? `${formatBytes(inspection.availableBytes)} free` : "Checked next"}
                        </span>
                      </li>
                    </ul>
                  </div>

                  {inspectError && (
                    <p className="notice bad" role="alert">
                      {inspectError}
                    </p>
                  )}
                </div>

                <footer className="maple-setup-footer">
                  <button type="button" className="ghost" onClick={() => void handleCloseWindow()}>
                    Cancel
                  </button>
                  <button type="button" className="primary" onClick={() => setScreen("configure")}>
                    Continue
                  </button>
                </footer>
              </>
            )}

            {screen === "configure" && (
              <>
                <div className="maple-setup-body">
                  <div className="maple-setup-header">
                    <span className="maple-setup-kicker">Step 2 of 3</span>
                    <h2>Choose Folder &amp; Install</h2>
                    <p>Select where Maple Client should be installed and review shortcut preferences.</p>
                  </div>

                  {inspection?.existingInstall && (
                    <div className="notice good" role="status">
                      Existing Maple Client installation detected
                      {inspection.existingVersion ? ` (v${inspection.existingVersion})` : ""}. Installing here will
                      upgrade the application while keeping your saved data intact.
                    </div>
                  )}

                  <section className="maple-setup-card" aria-label="Installation folder">
                    <label className="field-label" htmlFor="installer-dir-input">
                      Install Folder
                    </label>
                    <div className="maple-path-row">
                      <input
                        id="installer-dir-input"
                        type="text"
                        value={installDir}
                        disabled={installing}
                        onChange={(e) => setInstallDir(e.target.value)}
                        onBlur={() => void validateDir(installDir)}
                        placeholder={inspection?.defaultDir ?? "C:\\Users\\You\\AppData\\Local\\Maple Client"}
                      />
                      <button
                        type="button"
                        className="secondary"
                        disabled={installing || validatingDir}
                        onClick={() => void validateDir(installDir)}
                      >
                        {validatingDir ? "Checking..." : "Check"}
                      </button>
                      {inspection?.defaultDir && installDir !== inspection.defaultDir && (
                        <button
                          type="button"
                          className="ghost"
                          disabled={installing}
                          onClick={() => {
                            setInstallDir(inspection.defaultDir);
                            void validateDir(inspection.defaultDir);
                          }}
                        >
                          Default
                        </button>
                      )}
                    </div>

                    <div className="maple-disk-row">
                      <span>Required: {formatBytes(inspection?.requiredBytes)}</span>
                      <span>
                        Available:{" "}
                        {validation?.availableBytes != null ? formatBytes(validation.availableBytes) : "Unavailable"}
                      </span>
                      {validation && (
                        <span
                          className={`maple-status-tag ${
                            validation.valid && hasEnoughSpace
                              ? "maple-status-tag--good"
                              : "maple-status-tag--bad"
                          }`}
                        >
                          {validation.valid && hasEnoughSpace
                            ? validation.exists
                              ? "Ready (existing folder)"
                              : "Ready (will create)"
                            : "Action needed"}
                        </span>
                      )}
                    </div>

                    {validation && !validation.valid && validation.message && (
                      <p className="notice bad" role="alert">
                        {validation.message}
                      </p>
                    )}
                    {validation?.valid && !hasEnoughSpace && (
                      <p className="notice bad" role="alert">
                        Not enough disk space available at this location. Choose another drive or free up space.
                      </p>
                    )}
                  </section>

                  <section className="maple-setup-card" aria-label="Shortcut options">
                    <label className="check">
                      <input
                        type="checkbox"
                        checked={desktopShortcut}
                        disabled={installing}
                        onChange={(e) => setDesktopShortcut(e.target.checked)}
                      />
                      <span>Create Desktop shortcut</span>
                    </label>
                    <label className="check">
                      <input
                        type="checkbox"
                        checked={startMenuShortcut}
                        disabled={installing}
                        onChange={(e) => setStartMenuShortcut(e.target.checked)}
                      />
                      <span>Add Maple Client to Windows Start Menu</span>
                    </label>
                  </section>

                  {installing && progress && (
                    <section className="maple-setup-card maple-setup-card--accent" aria-live="polite">
                      <div className="maple-progress-block">
                        <div className="maple-progress-head">
                          <strong>{progress.message}</strong>
                          <span>
                            {progress.percent}%
                            {progress.totalBytes > 0
                              ? ` · ${formatBytes(progress.bytesWritten)} / ${formatBytes(progress.totalBytes)}`
                              : ""}
                          </span>
                        </div>
                        <div className="maple-progress-track" role="progressbar" aria-valuenow={progress.percent} aria-valuemin={0} aria-valuemax={100}>
                          <div className="maple-progress-fill" style={{ width: `${Math.max(4, progress.percent)}%` }} />
                        </div>
                      </div>
                    </section>
                  )}

                  {errorMsg && !installing && (
                    <div className="notice bad" role="alert">
                      {errorMsg}
                    </div>
                  )}
                </div>

                <footer className="maple-setup-footer">
                  <button
                    type="button"
                    className="ghost"
                    disabled={installing}
                    onClick={() => setScreen("welcome")}
                  >
                    Back
                  </button>
                  <div className="maple-setup-footer-group">
                    {installing ? (
                      <button
                        type="button"
                        className="danger"
                        disabled={cancelling}
                        onClick={() => void handleCancelInstall()}
                      >
                        {cancelling ? "Cancelling..." : "Cancel Installation"}
                      </button>
                    ) : (
                      <button
                        type="button"
                        className="primary"
                        disabled={!validation?.valid || !hasEnoughSpace || validatingDir}
                        onClick={() => void handleInstall()}
                      >
                        {errorMsg
                          ? "Retry Installation"
                          : inspection?.existingInstall
                            ? "Upgrade Maple Client"
                            : "Install Maple Client"}
                      </button>
                    )}
                  </div>
                </footer>
              </>
            )}

            {screen === "complete" && outcome?.status === "installed" && (
              <>
                <div className="maple-setup-body">
                  <div className="maple-setup-header">
                    <span className="maple-setup-kicker">Installation Verified</span>
                    <h2>Maple Client is Ready</h2>
                    <p>
                      {outcome.upgraded
                        ? "Your Maple Client installation has been upgraded and verified."
                        : "Maple Client has been installed and verified on your computer."}
                    </p>
                  </div>

                  <dl className="maple-summary-grid">
                    <div className="maple-summary-cell">
                      <dt>Install Location</dt>
                      <dd>{outcome.installDir}</dd>
                    </div>
                    <div className="maple-summary-cell">
                      <dt>Executable</dt>
                      <dd>{outcome.executablePath}</dd>
                    </div>
                    <div className="maple-summary-cell">
                      <dt>Shortcuts</dt>
                      <dd>
                        {[
                          outcome.desktopShortcut ? "Desktop" : null,
                          outcome.startMenuShortcut ? "Start Menu" : null,
                        ]
                          .filter(Boolean)
                          .join(" & ") || "None requested"}
                      </dd>
                    </div>
                    <div className="maple-summary-cell">
                      <dt>SHA-256 Verification</dt>
                      <dd>{outcome.sha256 ? `${outcome.sha256.slice(0, 16)}… (verified)` : "Verified"}</dd>
                    </div>
                  </dl>

                  {launchError && (
                    <p className="notice bad" role="alert">
                      {launchError}
                    </p>
                  )}
                </div>

                <footer className="maple-setup-footer">
                  <button type="button" className="secondary" onClick={() => void handleCloseWindow()}>
                    Finish
                  </button>
                  <button type="button" className="primary" onClick={() => void handleLaunch()}>
                    Launch Maple Client
                  </button>
                </footer>
              </>
            )}
          </main>
        </div>
      </div>
    </div>
  );
}
