import { useEffect, useRef, useState } from "react";
import { exitText, formatSessionDuration, gameProgressView, usernameError } from "../core/game";
import { usePlayAs } from "../hooks/usePlayAs";
import { javaForVersion } from "../core/java";
import { requiredJava, supportsFabric, supportsOptifine } from "../core/instances";
import type { AppData } from "../hooks/useAppData";
import { BrandIcon } from "./BrandIcon";
import { PackageIcon, PlayArrowIcon, SettingsIcon, StopIcon, TerminalIcon } from "./Icons";
import { Banner } from "./ui";
import { InstallProgress } from "./InstallProgress";
import { Button } from "./Button";
import { LaunchConfig } from "./LaunchConfig";
import type { PageId } from "./Navigation";
import { PerfPackPromptDialog } from "./PerfPackPromptDialog";
import { useTranslation } from "../i18n";

/** Version, loader and player choice, plus the one button that sets up, signs in, or starts the game. */
export function PlayPanel({
  data,
  onNavigate,
  onOpenAccount,
  onChangeVersion,
  variant = "full",
}: {
  data: AppData;
  onNavigate: (page: PageId) => void;
  onOpenAccount: () => void;
  /** Opens the version catalogue; the library owns version choice in the full panel. */
  onChangeVersion?: () => void;
  /** "quick" (Home) is the big Play button and a one-line summary; "full" (Play page) adds every choice. */
  variant?: "quick" | "full";
}) {
  const { t } = useTranslation();
  const { game, selection } = data;
  // Who plays is shared with the account panel, so a name chosen there is used here at once.
  const playAs = usePlayAs();
  const { mode, name } = playAs;
  const setMode = playAs.setMode;
  const setName = playAs.setName;
  const [touched, setTouched] = useState(false);
  const [autoPlay, setAutoPlay] = useState(false);
  const [perfPrompt, setPerfPrompt] = useState<"closed" | "setupAndPlay" | "play">("closed");
  // When the current download started, so the panel can show a real elapsed time and average speed.
  const [installStartedAt, setInstallStartedAt] = useState(0);
  const [sessionNow, setSessionNow] = useState(() => Date.now());
  // Each setup step is tried once per click, so a step that "succeeds" without changing anything cannot repeat forever.
  const tried = useRef({ java: false, game: false });

  const acct = data.account.state;
  const signedIn = acct.phase === "signedIn";
  const checkingAccount = acct.phase === "checking";
  // Online play needs the Microsoft account; offline play needs a valid name and nothing else.
  const offlineReady = mode === "offline" && name.trim().length > 0 && usernameError(name) === null;
  const accountReady = mode === "offline" ? offlineReady : signedIn;

  // The Java this Minecraft version needs (8 for 1.8.9, 17 for 1.18, 21 for 1.20.5+), not one
  // fixed runtime: an old game is happy on an old Java, and a new one is not.
  const javaNeeded = requiredJava(selection.version);
  const javaState = data.java;
  const java = javaState.status === "ready" ? javaForVersion(javaState.data, javaNeeded) : null;
  // An instance may carry its own Java; the backend uses it and refuses a path
  // that no longer exists, so the panel only needs a path it can offer.
  const launchJavaPath = selection.instance?.javaPath ?? java?.path ?? null;
  const javaLoading = javaState.status === "loading";
  const nameProblem = usernameError(name);
  const running = game.run.phase === "running";
  const launching = game.run.phase === "starting";
  const javaPhase = data.installer.state.phase;
  const gamePhase = game.installer.phase;
  const installing = gamePhase === "running" || javaPhase === "running";
  const needsSetup = !javaLoading && game.status !== null && (!launchJavaPath || !game.status.installed);

  useEffect(() => {
    if (!running || game.startedAt === null) return;
    setSessionNow(Date.now());
    const timer = window.setInterval(() => setSessionNow(Date.now()), 1000);
    return () => window.clearInterval(timer);
  }, [running, game.startedAt]);

  useEffect(() => {
    if (gamePhase === "running") setInstallStartedAt((at) => (at === 0 ? Date.now() : at));
    else if (gamePhase === "idle" || gamePhase === "error" || gamePhase === "cancelled") setInstallStartedAt(0);
  }, [gamePhase]);

  // "Set up & play": install Java, then the game files, then start, one step after another.
  // `auto` is the real switch; it is cleared before the game starts, so this can never repeat.
  // The effect reads the latest values through `latest` and only reacts to simple values.
  const auto = useRef(false);
  const latest = useRef({ game, installer: data.installer, mode, name, javaPath: launchJavaPath });
  latest.current = { game, installer: data.installer, mode, name, javaPath: launchJavaPath };
  const javaPath = launchJavaPath;
  const gameInstalled = game.status?.installed ?? null;
  const fabric = selection.loader === "fabric";
  // The version summary says what the game status of the chosen version is, in the same words everywhere.
  const installedNote = !game.status
    ? "Game status is only available in the desktop app."
    : game.status.installed
      ? fabric && game.status.loader
        ? `Fabric ${game.status.loader} is installed for ${selection.version}.`
        : `Minecraft ${selection.version} is installed and ready to play.`
      : `Minecraft ${selection.version}${fabric ? " with Fabric" : ""} is not downloaded yet. Play sets it up first.`;

  useEffect(() => {
    if (!auto.current) return;
    if (javaPhase === "running" || gamePhase === "running" || javaLoading || gameInstalled === null) return;
    const stop = () => {
      auto.current = false;
      setAutoPlay(false);
    };
    if (javaPhase === "error" || javaPhase === "cancelled" || gamePhase === "error" || gamePhase === "cancelled") {
      stop();
      return;
    }
    const now = latest.current;
    if (javaPath === null || javaPath === undefined) {
      if (javaPhase === "idle" && !tried.current.java) {
        tried.current.java = true;
        now.installer.start(javaNeeded);
      } else stop();
      return;
    }
    if (!gameInstalled) {
      if (gamePhase === "idle" && !tried.current.game) {
        tried.current.game = true;
        now.game.install();
      } else stop();
      return;
    }
    stop();
    now.game.play(javaPath, now.mode, now.name);
  }, [autoPlay, javaPhase, gamePhase, javaLoading, javaPath, gameInstalled]);

  const needsPerfPrompt =
    data.settings.status === "ready" &&
    (data.settings.data.settings.performancePackChoice ?? "unset") === "unset";

  const startSetupAndPlay = () => {
    tried.current = { java: false, game: false };
    auto.current = true;
    setAutoPlay(true);
  };

  let action: { label: string; kind?: "signin"; onClick?: () => void; disabled?: boolean; danger?: boolean; hint?: string };
  if (running) {
    action = { label: t("play.stopMinecraft"), onClick: game.stop, danger: true };
  } else if (launching) {
    action = { label: t("play.launching"), disabled: true, hint: "Minecraft is starting. The log opens when the game is up." };
  } else if (mode === "microsoft" && checkingAccount) {
    action = { label: t("play.checkingAccount"), disabled: true };
  } else if (mode === "microsoft" && !signedIn) {
    action = {
      label: t("play.signInToPlay"),
      kind: "signin",
      onClick: onOpenAccount,
      hint: "Sign in to play online with your own account, or switch to “Offline name” to play without signing in.",
    };
  } else if (mode === "offline" && nameProblem) {
    action = { label: t("play.play"), disabled: true, hint: "Choose a valid player name first." };
  } else if (!launchJavaPath && javaLoading) {
    action = { label: t("play.checking"), disabled: true };
  } else if (!game.status) {
    action = { label: t("play.play"), disabled: true, hint: "Game status is only available in the desktop app." };
  } else if (needsSetup || autoPlay) {
    action = {
      label: autoPlay ? t("play.settingUp") : t("play.setupAndPlay"),
      onClick: () => {
        if (needsPerfPrompt) setPerfPrompt("setupAndPlay");
        else startSetupAndPlay();
      },
      disabled: autoPlay || installing,
      hint: !launchJavaPath
        ? `Installs Java ${javaNeeded}${game.status?.installed ? "" : ", Minecraft"}${selection.loader === "fabric" && !game.status?.installed ? " and Fabric" : ""}, then starts the game.`
        : `Downloads Minecraft ${selection.version}${selection.loader === "fabric" ? " with Fabric" : ""}, then starts the game.`,
    };
  } else if (launchJavaPath) {
    action = {
      label: t("play.play"),
      onClick: () => {
        if (needsPerfPrompt) setPerfPrompt("play");
        else game.play(launchJavaPath, mode, name);
      },
    };
  } else {
    action = { label: t("play.play"), disabled: true, hint: "Java is needed first. Settings › Java can install it." };
  }

  const gameProgress = game.installer.phase === "running" ? game.installer.progress : null;
  const progress = game.installer.phase === "running" ? gameProgressView(game.installer.progress) : null;
  const cancelAll = () => {
    setAutoPlay(false);
    game.cancelInstall();
  };

  const steps: Array<{ label: string; done: boolean; active: boolean }> = [
    { label: mode === "offline" ? "Player" : "Account", done: accountReady, active: !accountReady },
    { label: "Java", done: launchJavaPath !== null, active: accountReady && launchJavaPath === null },
    { label: "Game files", done: game.status?.installed === true, active: accountReady && launchJavaPath !== null && game.status?.installed !== true },
  ];
  const doneCount = steps.filter((x) => x.done).length;

  return (
    <div className={`play-panel lp lp-${variant}`}>
      {variant === "full" && (
      <ol className="steps" aria-label="Setup progress">
        {steps.map((st, i) => (
          <li key={st.label} className={`${st.done ? "step-done" : ""} ${st.active ? "step-active" : ""}`.trim()}>
            <span className="step-dot" aria-hidden="true">{st.done ? "✓" : i + 1}</span>
            <span className="step-label">{st.label}</span>
          </li>
        ))}
        <li className="steps-meter" aria-hidden="true">
          <span className={`steps-fill steps-fill-${doneCount}`} />
        </li>
      </ol>
      )}
      {variant === "full" && selection.instance && (
        <div className="profile-chip">
          <PackageIcon />
          <span>
            Instance: <strong>{selection.instance.name}</strong>
          </span>
          <button type="button" className="btn btn-quiet btn-small" onClick={() => selection.selectInstance(null)}>
            {t("play.useDefault")}
          </button>
        </div>
      )}
      {variant === "full" && (
        <>
          <section className="launch-block launch-account" aria-label={t("header.account")}>
            <div className="launch-block-head">
              <span className="launch-block-title">{t("header.account")}</span>
              <span className={`launch-status launch-status-${accountReady ? "good" : "warn"}`}>
                {mode === "offline"
                  ? name.trim()
                    ? "Offline identity"
                    : "No name yet"
                  : signedIn
                    ? t("accounts.microsoftConnected")
                    : checkingAccount
                      ? t("play.checkingAccount")
                      : "Not signed in"}
              </span>
            </div>
            <div className="seg seg-wide" role="radiogroup" aria-label="Play as">
              {(["microsoft", "offline"] as const).map((m) => (
                <button
                  key={m}
                  type="button"
                  role="radio"
                  aria-checked={mode === m}
                  className={mode === m ? "seg-on" : ""}
                  onClick={() => setMode(m)}
                >
                  {m === "microsoft" ? t("play.microsoftAccount") : t("play.offlineName")}
                </button>
              ))}
            </div>

            {mode === "offline" ? (
              <div className="name-field">
                <label htmlFor="player-name">{t("play.playerName")}</label>
                <input
                  id="player-name"
                  type="text"
                  value={name}
                  maxLength={16}
                  autoComplete="off"
                  spellCheck={false}
                  placeholder="Steve"
                  aria-invalid={touched && nameProblem ? true : undefined}
                  aria-describedby="name-help"
                  onChange={(e) => setName(e.target.value)}
                  onBlur={() => setTouched(true)}
                />
                <p id="name-help" className={touched && nameProblem ? "error-text" : "muted small"}>
                  {touched && nameProblem
                    ? nameProblem
                    : "Unverified offline identity. Offline play works for singleplayer and offline-mode servers; servers that check Microsoft accounts will refuse it, and it has no account skin or cape."}
                </p>
              </div>
            ) : (
              <p className="play-as muted small">
                {signedIn ? (
                  <>
                    Playing as <strong>{acct.profile.name}</strong>
                  </>
                ) : (
                  "Sign in with Microsoft to play online with your own account and skin, or choose Offline name to play without signing in."
                )}
              </p>
            )}
          </section>

          <section className="launch-block launch-version" aria-label="Selected version">
            <div className="launch-block-head">
              <span className="launch-block-title">Selected version</span>
              {onChangeVersion && (
                <button type="button" className="link-inline" onClick={onChangeVersion}>
                  Change
                </button>
              )}
            </div>
            <p className="launch-version-line" aria-label="Selected Minecraft version">
              <strong>{selection.version}</strong>
              <span className="vp-chip">{fabric ? "Fabric" : "Vanilla"}</span>
              {selection.instance && <span className="muted small">{selection.instance.name}</span>}
              <span className={`launch-status launch-status-${game.status?.installed ? "good" : "warn"}`}>
                {game.status?.installed ? "Installed · Ready to play" : "Not installed"}
              </span>
            </p>
            {selection.instance?.javaPath && (
              <p className="muted small">
                This instance uses its own Java: <code>{selection.instance.javaPath}</code>
              </p>
            )}
            <div className="seg seg-wide" role="radiogroup" aria-label="Loader for this version">
              {(["fabric", "vanilla"] as const).map((l) => {
                const unsupportedFabric = l === "fabric" && !supportsFabric(selection.version);
                return (
                  <button
                    key={l}
                    type="button"
                    role="radio"
                    aria-checked={selection.loader === l}
                    className={selection.loader === l ? "seg-on" : ""}
                    disabled={running || installing || unsupportedFabric}
                    title={unsupportedFabric ? "Fabric requires Minecraft 1.14 or newer" : undefined}
                    onClick={() => selection.setLoader(l)}
                  >
                    {l === "fabric" ? "Fabric" : "Vanilla"}
                  </button>
                );
              })}
            </div>
            <p className="launch-version-note muted small">{installedNote}</p>
            <details className="why-optifine">
              <summary>
                {supportsOptifine(selection.version)
                  ? "Need OptiFine for classic Minecraft?"
                  : "Why is there no OptiFine?"}
              </summary>
              <p className="muted small">
                {supportsOptifine(selection.version)
                  ? `OptiFine for Minecraft ${selection.version} can be downloaded directly on the Versions page for any Vanilla instance, or added from a local .jar file.`
                  : "OptiFine is supported directly on classic Vanilla versions (1.8–1.12) in Versions. On modern Fabric versions, Maple automatically sets up compatible performance mods such as Sodium, Lithium, and FerriteCore."}
              </p>
            </details>
          </section>
        </>
      )}

      <div className="play-dock" aria-busy={launching || installing || undefined}>
      {progress ? (
        <InstallProgress
          progress={gameProgress}
          startedAt={installStartedAt || Date.now()}
          cancelling={game.installer.phase === "running" && game.installer.cancelling}
          onCancel={cancelAll}
        />
      ) : (
        <div className="hero-actions">
          {variant === "quick" ? (
            <Button
              variant={action.danger ? "danger" : "primary"}
              size="lg"
              aria-label={action.label}
              className={`lp-go lp-go-hero ${launching ? "is-launching" : ""} ${running ? "lp-go-running-compact" : ""}`.trim()}
              disabled={action.disabled}
              loading={launching}
              loadingLabel={t("play.launching")}
              onClick={action.onClick}
            >
              <span className="lp-go-quick-content">
                <span className="lp-go-tile" aria-hidden="true">
                  {action.danger ? (
                    <StopIcon />
                  ) : action.kind === "signin" ? (
                    <BrandIcon name="microsoft" size={18} />
                  ) : (
                    <PlayArrowIcon />
                  )}
                </span>
                <span className="lp-go-copy">
                  <span className="lp-go-kicker">
                    {action.danger
                      ? t("play.runningKicker")
                      : action.kind === "signin"
                        ? t("play.accountKicker")
                        : needsSetup || autoPlay
                          ? t("play.setupKicker")
                          : t("play.launchKicker")}
                  </span>
                  <strong className="lp-go-title">
                    {action.danger
                      ? t("play.stopMinecraft")
                      : action.kind === "signin"
                        ? t("play.signInToPlay")
                        : selection.instance?.name ?? `Maple ${selection.version}`}
                  </strong>
                </span>
              </span>
            </Button>
          ) : (
            <Button
              variant={action.danger ? "danger" : "primary"}
              size="lg"
              className={`lp-go ${launching ? "is-launching" : ""}`.trim()}
              disabled={action.disabled}
              loading={launching}
              loadingLabel={t("play.launching")}
              onClick={action.onClick}
              icon={
                action.danger ? <StopIcon /> : action.kind === "signin" ? <BrandIcon name="microsoft" size={20} /> : <PlayArrowIcon />
              }
            >
              {action.label}
            </Button>
          )}
          {game.run.phase === "starting" || running ? (
            <Button variant="secondary" size="lg" onClick={game.openLog} icon={<TerminalIcon />}>
              {t("play.viewLog")}
            </Button>
          ) : (
            variant === "full" && (
              <Button variant="secondary" size="lg" onClick={() => onNavigate("settings")} icon={<SettingsIcon />}>
                {t("nav.settings")}
              </Button>
            )
          )}
        </div>
      )}
      {variant === "quick" && running && game.startedAt !== null && (
        <span className="lp-live-session" role="timer" aria-label={`Minecraft running for ${formatSessionDuration(game.startedAt, sessionNow)}`}>
          <span className="lp-live-session-dot" aria-hidden="true" />
          <span>RUNNING</span>
          <time>{formatSessionDuration(game.startedAt, sessionNow)}</time>
        </span>
      )}
      </div>
      {variant === "full" && (
        <details className="launch-advanced">
          <summary>{t("play.advancedOptions")}</summary>
          <LaunchConfig data={data} onNavigate={onNavigate} />
        </details>
      )}
      {!progress && (action.hint || running || launching) && (
        <p className="muted small hero-note" role="status">
          {action.hint ?? (running ? "Minecraft is running." : "Minecraft is starting…")}
        </p>
      )}

      {game.installer.phase === "error" && (
        <Banner
          tone="bad"
          title={t("play.downloadFailedTitle")}
          actions={
            <Button variant="secondary" size="sm" onClick={() => game.install()}>
              {t("common.tryAgain")}
            </Button>
          }
        >
          {game.installer.message}
        </Banner>
      )}
      {game.installer.phase === "cancelled" && <p className="muted small">Download cancelled. Nothing was changed.</p>}
      {game.run.phase === "error" && (
        <Banner
          tone="bad"
          title={t("play.launchFailedTitle")}
          actions={
            <button type="button" className="btn btn-pill" onClick={game.dismissRun}>
              {t("play.dismiss")}
            </button>
          }
        >
          {game.run.message}
        </Banner>
      )}
      {game.run.phase === "ended" && (
        <Banner
          tone={game.run.crash ? "bad" : game.run.code === 0 || game.run.stopped ? "good" : "warn"}
          title={game.run.crash ? t("play.crashedTitle") : t("play.closedTitle")}
          actions={
            <>
              {game.run.crash && (
                <button type="button" className="btn btn-pill" onClick={game.openCrash}>
                  {t("play.crashDetails")}
                </button>
              )}
              {!game.run.crash && (
                <button type="button" className="btn btn-pill" onClick={game.openLog}>
                  {t("play.viewLog")}
                </button>
              )}
              <button type="button" className="btn btn-pill" onClick={game.dismissRun}>
                {t("play.dismiss")}
              </button>
            </>
          }
        >
          {exitText(game.run.code, game.run.stopped)}
        </Banner>
      )}
      <PerfPackPromptDialog
        open={perfPrompt !== "closed"}
        data={data}
        javaMajor={java?.major ?? null}
        onCancel={() => setPerfPrompt("closed")}
        onContinueLaunch={() => {
          const modeChoice = perfPrompt;
          setPerfPrompt("closed");
          if (modeChoice === "setupAndPlay") {
            startSetupAndPlay();
          } else if (launchJavaPath) {
            game.play(launchJavaPath, mode, name);
          }
        }}
      />
    </div>
  );
}
