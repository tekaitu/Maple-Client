import { useEffect, useRef, useState } from "react";
import { api, errorMessage } from "../api/client";
import type { Diagnosis, DiagnosedFix } from "../api/types";
import { reportText } from "../core/game";
import { notify } from "../core/notifications";
import { createSingleFlight } from "../core/singleFlight";
import type { AppData } from "../hooks/useAppData";
import type { PageId } from "./Navigation";
import { Badge, Spinner } from "./ui";
import { Icon } from "./Icon";
import { useTranslation } from "../i18n";

type Tab = "report" | "log";

/** The live launch log while the game starts or runs, and the crash screen when it ends unexpectedly. */
export function GameDialog({ data, onNavigate }: { data: AppData; onNavigate?: (page: PageId) => void }) {
  const { game } = data;
  if (game.panel === "none") return null;
  return game.panel === "crash" && game.run.phase === "ended" ? (
    <CrashView data={data} onNavigate={onNavigate} />
  ) : (
    <LogView data={data} />
  );
}

function headerLine(data: AppData, extra: string): string {
  const version = data.app.status === "ready" ? data.app.data.version : "";
  const sel = data.game.lastLaunched ?? data.selection;
  return `Maple Client ${version}, Minecraft ${sel.version} (${sel.loader === "fabric" ? "Fabric" : "Vanilla"}), ${extra}`;
}

function useCopy() {
  const [copied, setCopied] = useState(false);
  useEffect(() => {
    if (!copied) return;
    const id = window.setTimeout(() => setCopied(false), 1800);
    return () => window.clearTimeout(id);
  }, [copied]);
  const copy = async (text: string) => {
    try {
      if (!navigator.clipboard?.writeText) throw new Error("Clipboard access is unavailable.");
      await navigator.clipboard.writeText(text);
      setCopied(true);
    } catch (error) {
      notify({
        title: "Could not copy game details",
        body: errorMessage(error),
        tone: "bad",
        category: "system",
      });
    }
  };
  return { copied, copy };
}

// One click opens one window: a second click while the desktop is still opening
// the folder is dropped, and the gate opens again as soon as it answers.
const folderGate = createSingleFlight();
function openFolder(kind: "logs" | "crash-reports" | "game") {
  void folderGate.run(() => api.openGameFolder(kind)).catch((error: unknown) => {
    notify({ title: "Could not open the game folder", body: errorMessage(error), tone: "bad", category: "system" });
  });
}

/** Monospace text that follows the end of the log until the person scrolls up. */
function LogText({ text, label, follow = true }: { text: string; label: string; follow?: boolean }) {
  const ref = useRef<HTMLPreElement>(null);
  const stick = useRef(true);
  useEffect(() => {
    const el = ref.current;
    if (el && follow && stick.current) el.scrollTop = el.scrollHeight;
  }, [text, follow]);
  return (
    <pre
      ref={ref}
      className="log-text"
      tabIndex={0}
      aria-label={label}
      onScroll={(e) => {
        const el = e.currentTarget;
        stick.current = el.scrollHeight - el.scrollTop - el.clientHeight < 40;
      }}
    >
      {text || "Waiting for the game to print something…"}
    </pre>
  );
}

function LogView({ data }: { data: AppData }) {
  const { t, dir } = useTranslation();
  const { game } = data;
  const { copied, copy } = useCopy();
  const live = game.run.phase === "starting" || game.run.phase === "running";
  const status =
    game.run.phase === "starting" ? "Starting" : game.run.phase === "running" ? "Running" : "Last launch";
  return (
    <div className="modal-backdrop" dir={dir}>
      <div className="modal game-modal" role="dialog" aria-modal="true" aria-label={t("dialogs.launchLog")}>
        <header className="game-modal-head">
          <div>
            <h2 className="modal-title">{t("dialogs.launchLog")}</h2>
            <p className="muted small">
              <span className={`dot ${live ? "dot-live" : ""}`} aria-hidden="true" /> {status}, everything Minecraft
              prints is shown here as it happens.
            </p>
          </div>
          <button type="button" className="icon-btn" aria-label={t("dialogs.closeDialog")} onClick={game.closePanel}>
            <Icon name="close" />
          </button>
        </header>
        <LogText text={game.log} label="Launch log text" />
        <div className="row game-modal-actions">
          <button type="button" className="btn" onClick={() => copy(reportText(headerLine(data, "launch log"), game.log))}>
            <Icon name="copy" /> {copied ? t("common.copied") : t("dialogs.copyLog")}
          </button>
          <button type="button" className="btn" onClick={() => openFolder("logs")}>
            <Icon name="folder" /> {t("dialogs.openLogsFolder")}
          </button>
          {live && (
            <button type="button" className="btn btn-danger" onClick={game.stop}>
              {t("play.stopMinecraft")}
            </button>
          )}
          <button type="button" className="btn btn-primary push-right" onClick={game.closePanel}>
            {t("common.close")}
          </button>
        </div>
      </div>
    </div>
  );
}

const CONFIDENCE: Record<string, { tone: "good" | "warn" | "neutral"; label: string }> = {
  high: { tone: "good", label: "Strong evidence" },
  medium: { tone: "warn", label: "Likely cause" },
  low: { tone: "neutral", label: "Possible cause" },
};

/**
 * The crash screen: the cause in plain words, the lines it is based on, and a
 * fix that says exactly what it will change before it changes anything. The raw
 * report is still one click away, never forced in front of the person.
 */
function CrashView({ data, onNavigate }: { data: AppData; onNavigate?: (page: PageId) => void }) {
  const { t, dir } = useTranslation();
  const { game } = data;
  const run = game.run;
  const { copied, copy } = useCopy();
  const crash = run.phase === "ended" ? run.crash : null;
  const [tab, setTab] = useState<Tab>(crash?.report ? "report" : "log");
  const [diagnosis, setDiagnosis] = useState<Diagnosis | null>(null);
  const [diagnosing, setDiagnosing] = useState(true);
  const [diagnoseError, setDiagnoseError] = useState<string | null>(null);
  const [pending, setPending] = useState<DiagnosedFix | null>(null);
  const [fixing, setFixing] = useState(false);
  const [fixed, setFixed] = useState<string | null>(null);

  // The game that crashed, which may no longer be the one selected in the launcher.
  const ran = game.lastLaunched;
  const instances = data.instances.status === "ready" ? data.instances.data : [];
  const instance = ran ? (instances.find((i) => i.id === ran.instanceId) ?? null) : data.selection.instance;
  const version = ran?.version ?? data.selection.version;
  const loader = ran?.loader ?? data.selection.loader;

  useEffect(() => {
    if (!crash) return;
    let alive = true;
    setDiagnosing(true);
    void api
      .diagnoseCrash({
        logTail: crash.logTail ?? game.log,
        report: crash.report,
        version,
        loader,
        javaMajor: instance?.javaPath
          ? data.java.status === "ready"
            ? data.java.data.analyses.find((j) => j.path === instance.javaPath)?.major ?? null
            : null
          : data.java.status === "ready"
            ? data.java.data.selected?.major ?? null
            : null,
        instanceId: instance?.id ?? null,
      })
      .then((d) => alive && setDiagnosis(d))
      .catch((e) => alive && setDiagnoseError(errorMessage(e)))
      .finally(() => alive && setDiagnosing(false));
    return () => {
      alive = false;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [crash?.report, version, loader]);

  if (run.phase !== "ended" || !crash) return null;

  const shown = tab === "report" && crash.report ? crash.report : crash.logTail || game.log;
  const code = run.code === null ? "no exit code" : `exit code ${run.code}`;
  const confidence = CONFIDENCE[diagnosis?.confidence ?? "low"] ?? CONFIDENCE.low;

  const applyFix = (fix: DiagnosedFix) => {
    setFixing(true);
    setFixed(null);
    const done = (message: string) => {
      setFixed(message);
      setPending(null);
      data.reloadInstances();
    };
    if (fix.kind === "memory" && instance) {
      void api
        .saveInstance({
          id: instance.id,
          minecraft: instance.minecraft,
          loader: instance.loader,
          loaderVersion: instance.loaderVersion,
          name: instance.name,
          icon: instance.icon,
          javaPath: instance.javaPath,
          memoryMb: Number(fix.value),
          gameDir: instance.customGameDir ? instance.gameDir : null,
          jvmArgs: instance.jvmArgs,
          lastPlayed: instance.lastPlayed,
          clonedFrom: instance.clonedFrom,
        })
        .then(() => done(`Memory for “${instance.name}” is now ${fix.value} MB. Start the game again to check.`))
        .catch((e) => setDiagnoseError(errorMessage(e)))
        .finally(() => setFixing(false));
    } else if (fix.kind === "repair" && instance) {
      void api
        .repairInstance(instance.id)
        .then((r) =>
          r.status === "installed"
            ? done("Game files checked and repaired. Worlds and mods were not touched.")
            : setDiagnoseError(r.message ?? "The files could not be repaired."),
        )
        .catch((e) => setDiagnoseError(errorMessage(e)))
        .finally(() => setFixing(false));
    } else {
      setFixing(false);
      setPending(null);
      onNavigate?.(fix.kind === "mods" ? "mods" : fix.kind === "java" ? "settings" : "library");
    }
  };

  const applyLabel = (fix: DiagnosedFix) => {
    if (fix.kind === "memory") return "Change the memory limit";
    if (fix.kind === "repair") return "Repair the game files";
    if (fix.kind === "mods") return "Open the mods";
    if (fix.kind === "java") return "Open Java settings";
    if (fix.kind === "loader") return "Open the instance";
    return "Show me";
  };

  return (
    <div className="modal-backdrop" dir={dir}>
      <div className="modal game-modal crash-modal" role="dialog" aria-modal="true" aria-label={t("play.crashedTitle")}>
        <header className="game-modal-head">
          <span className="crash-icon" aria-hidden="true">
            <Icon name="warning" />
          </span>
          <div>
            <h2 className="modal-title">{t("dialogs.gameCrashedTitle")}</h2>
            <p className="muted small">
              It stopped with <span className="mono">{code}</span>.
            </p>
          </div>
          <button type="button" className="icon-btn" aria-label={t("dialogs.closeDialog")} onClick={game.closePanel}>
            <Icon name="close" />
          </button>
        </header>

        <div className={`crash-hint ${diagnosis?.unknown ? "is-unknown" : ""}`} role="note">
          <div className="crash-hint-head">
            <strong>{diagnosis?.unknown ? "No known cause recognised" : t("dialogs.whatLikelyHappened")}</strong>
            {diagnosis && <Badge tone={confidence.tone}>{confidence.label}</Badge>}
          </div>
          {diagnosing ? (
            <p className="muted small">
              <Spinner label="Reading the crash report" /> Reading the log and crash report…
            </p>
          ) : (
            <p>
              {diagnosis?.cause ??
                crash.hint ??
                "The launcher could not read the crash details. The report below is the best thing to share."}
            </p>
          )}
          {diagnoseError && <p className="muted small">{diagnoseError}</p>}
          {diagnosis?.evidence && diagnosis.evidence.length > 0 && (
            <details className="crash-evidence">
              <summary>What this is based on</summary>
              <ul>
                {diagnosis.evidence.map((line, i) => (
                  <li key={i}>
                    <code>{line}</code>
                  </li>
                ))}
              </ul>
            </details>
          )}
        </div>

        {diagnosis && diagnosis.fixes.length > 0 && (
          <section className="crash-fixes" aria-label={t("dialogs.suggestedFixes")}>
            <h3>
              <Icon name="tools" /> {t("dialogs.suggestedFixes")}
            </h3>
            <ul>
              {diagnosis.fixes.map((fix) => (
                <li key={`${fix.kind}-${fix.label}`}>
                  <div>
                    <strong>{fix.label}</strong>
                    <p className="muted small">{fix.detail}</p>
                  </div>
                  {pending?.label === fix.label ? (
                    <div className="fix-confirm" role="group" aria-label="Confirm fix">
                      <p className="small">
                        {fix.kind === "memory"
                          ? `Memory for this instance becomes ${fix.value} MB. The previous settings file is kept as a backup.`
                          : "Maple will do exactly what is described above, and nothing else."}
                      </p>
                      <div className="row">
                        <button type="button" className="btn btn-small" onClick={() => setPending(null)} disabled={fixing}>
                          {t("common.cancel")}
                        </button>
                        <button type="button" className="btn btn-primary btn-small" onClick={() => applyFix(fix)} disabled={fixing}>
                          {fixing ? <Spinner label="Applying" /> : t("dialogs.applyFix")}
                        </button>
                      </div>
                    </div>
                  ) : (
                    <button
                      type="button"
                      className="btn btn-small"
                      disabled={!!fixed}
                      onClick={() => {
                        if (fix.kind === "driver") {
                          setFixed("Update your graphics driver from your card maker's app, then try again.");
                          return;
                        }
                        setPending(fix);
                      }}
                    >
                      {applyLabel(fix)}
                    </button>
                  )}
                </li>
              ))}
            </ul>
            {fixed && (
              <p className="notice-text" role="status">
                {fixed}
              </p>
            )}
          </section>
        )}

        <div className="seg" role="radiogroup" aria-label="Show">
          {crash.report && (
            <button
              type="button"
              role="radio"
              aria-checked={tab === "report"}
              className={tab === "report" ? "seg-on" : ""}
              onClick={() => setTab("report")}
            >
              {t("dialogs.crashReport")}
            </button>
          )}
          <button
            type="button"
            role="radio"
            aria-checked={tab === "log"}
            className={tab === "log" ? "seg-on" : ""}
            onClick={() => setTab("log")}
          >
            {t("dialogs.gameLog")}
          </button>
        </div>

        <LogText text={shown} label={tab === "report" ? "Crash report text" : "Game log text"} follow={tab === "log"} />

        <div className="row game-modal-actions">
          <button type="button" className="btn" onClick={() => copy(reportText(headerLine(data, code), shown))}>
            <Icon name="copy" /> {copied ? t("common.copied") : "Copy technical details"}
          </button>
          <button type="button" className="btn" onClick={() => openFolder(crash.report ? "crash-reports" : "logs")}>
            <Icon name="folder" /> {crash.report ? t("dialogs.openCrashFolder") : t("dialogs.openLogsFolder")}
          </button>
          <button type="button" className="btn btn-primary push-right" onClick={game.closePanel}>
            {t("common.close")}
          </button>
        </div>
      </div>
    </div>
  );
}
