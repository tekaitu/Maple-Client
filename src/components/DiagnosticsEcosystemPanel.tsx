import type { ConnectionService } from "../api/types";
import { useEffect, useMemo, useState } from "react";
import { api, errorMessage } from "../api/client";
import { analyzeCrashText } from "../core/diagnosticsTools";
import { requiredJava } from "../core/instances";
import type { AppData } from "../hooks/useAppData";
import { useTranslation } from "../i18n";
import { Badge, Banner } from "./ui";

type NetworkCheckResult = {
  endpoint: string;
  label: string;
  status: "checking" | "ok" | "error";
  latencyMs: number | null;
  detail: string;
};

const PROBE_ENDPOINTS: { label: string; endpoint: string; service: ConnectionService }[] = [
  { label: "Mojang Version Manifest", endpoint: "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json", service: "mojang" },
  { label: "Modrinth API", endpoint: "https://api.modrinth.com/v2/tag/loader", service: "modrinth" },
  { label: "Maple Website", endpoint: "https://mapleclient.net", service: "maple" },
];

export function DiagnosticsEcosystemPanel({ data }: { data: AppData }) {
  const { t } = useTranslation();
  const [crashInput, setCrashInput] = useState("");
  const [copyState, setCopyState] = useState<"idle" | "ok" | "err">("idle");

  // Repair state
  const [repairBusy, setRepairBusy] = useState(false);
  const [repairConfirmOpen, setRepairConfirmOpen] = useState(false);
  const [repairNotice, setRepairNotice] = useState<{ tone: "good" | "bad"; text: string } | null>(null);

  // Network diagnostics state
  const [netResults, setNetResults] = useState<NetworkCheckResult[]>([]);
  const [netRunning, setNetRunning] = useState(false);

  const selected = data.selection.instance;
  const javaMajor = data.java.status === "ready" ? data.java.data.selected?.major ?? null : null;
  const neededJava = requiredJava(selected?.minecraft ?? data.selection.version, selected?.loader ?? data.selection.loader);

  const analysis = useMemo(
    () => analyzeCrashText(crashInput, selected?.minecraft ?? data.selection.version),
    [crashInput, selected?.minecraft, data.selection.version],
  );

  useEffect(() => {
    if (!repairConfirmOpen) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !repairBusy) {
        e.preventDefault();
        setRepairConfirmOpen(false);
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [repairConfirmOpen, repairBusy]);

  const handleCopyAnalysis = () => {
    const summary = [
      `Maple Crash Analysis — ${analysis.title} (${analysis.code})`,
      `Confidence: ${analysis.confidence}`,
      `Explanation: ${analysis.explanation}`,
      analysis.implicatedMods.length ? `Implicated mods: ${analysis.implicatedMods.join(", ")}` : "",
      `Recommended steps:`,
      ...analysis.steps.map((s, i) => `${i + 1}. ${s}`),
    ]
      .filter(Boolean)
      .join("\n");
    void Promise.resolve(navigator.clipboard?.writeText(summary))
      .then(() => {
        setCopyState("ok");
        window.setTimeout(() => setCopyState("idle"), 1800);
      })
      .catch(() => {
        setCopyState("err");
        window.setTimeout(() => setCopyState("idle"), 2400);
      });
  };

  const handleRepairInstance = async () => {
    if (!selected) return;
    setRepairBusy(true);
    setRepairNotice(null);
    try {
      const res = await api.repairInstance(selected.id);
      setRepairNotice({
        tone: res.status === "installed" ? "good" : "bad",
        text:
          res.status === "installed"
            ? t("ecosystem.diagnostics.repairSuccessText", { name: selected.name })
            : res.message ?? t("ecosystem.diagnostics.repairFailed"),
      });
    } catch (e) {
      setRepairNotice({ tone: "bad", text: errorMessage(e) });
    } finally {
      setRepairBusy(false);
      setRepairConfirmOpen(false);
    }
  };

  const handleRunNetworkCheck = async () => {
    setNetRunning(true);
    setNetResults(
      PROBE_ENDPOINTS.map((p) => ({
        ...p,
        status: "checking",
        latencyMs: null,
        detail: `${t("ecosystem.diagnostics.statusChecking")}…`,
      })),
    );
    const updated: NetworkCheckResult[] = [];
    for (const probe of PROBE_ENDPOINTS) {
      try {
        const ms = await api.checkConnection(probe.service);
        updated.push({
          ...probe,
          status: "ok",
          latencyMs: ms,
          detail: "HTTPS reachable",
        });
      } catch (e) {
        updated.push({
          ...probe,
          status: "error",
          latencyMs: null,
          detail: errorMessage(e),
        });
      }
      setNetResults([...updated]);
    }
    setNetRunning(false);
  };

  const healthChecks = [
    {
      label: "Java compatibility",
      ok: javaMajor !== null && javaMajor >= neededJava,
      detail:
        javaMajor === null
          ? `No Java detected (needs Java ${neededJava}+)`
          : javaMajor >= neededJava
            ? `Java ${javaMajor} satisfies Minecraft ${selected?.minecraft ?? data.selection.version}`
            : `Java ${javaMajor} is older than recommended Java ${neededJava}`,
    },
    {
      label: "Memory allocation",
      ok: (selected?.memoryMb ?? 4096) >= 2048,
      detail: `${selected?.memoryMb ?? 4096} MB assigned${selected ? ` to “${selected.name}”` : " (default)"}`,
    },
    {
      label: "Active instance",
      ok: Boolean(selected),
      detail: selected ? `${selected.name} (${selected.minecraft} · ${selected.loader})` : "No instance selected",
    },
  ];

  return (
    <div className="eco-diag-stack">
      <section className="eco-panel" aria-label={t("ecosystem.diagnostics.healthTitle")}>
        <div className="eco-panel-head">
          <div>
            <span className="section-kicker">{t("ecosystem.diagnostics.reliabilityKicker")}</span>
            <h2 className="eco-panel-title">{t("ecosystem.diagnostics.healthTitle")}</h2>
          </div>
          {selected && !repairConfirmOpen && (
            <button type="button" className="btn btn-primary btn-small" onClick={() => setRepairConfirmOpen(true)}>
              {t("ecosystem.diagnostics.repairBtn", { name: selected.name })}
            </button>
          )}
        </div>

        <ul className="eco-issue-list">
          {healthChecks.map((check) => (
            <li key={check.label} className="eco-issue-row">
              <div>
                <strong>{check.label}</strong>
                <p className="muted small">{check.detail}</p>
              </div>
              <Badge tone={check.ok ? "good" : "warn"}>
                {check.ok ? t("ecosystem.diagnostics.healthy") : t("ecosystem.diagnostics.check")}
              </Badge>
            </li>
          ))}
        </ul>

        {repairConfirmOpen && selected && (
          <div className="eco-confirm-box" role="alertdialog" aria-label={t("ecosystem.diagnostics.confirmRepair")}>
            <p className="small" style={{ margin: 0 }}>
              {t("ecosystem.diagnostics.repairConfirm", { name: selected.name })}
            </p>
            <div className="row" style={{ gap: 8 }}>
              <button type="button" className="btn btn-primary btn-small" disabled={repairBusy} onClick={() => void handleRepairInstance()}>
                {repairBusy ? t("ecosystem.diagnostics.repairing") : t("ecosystem.diagnostics.confirmRepair")}
              </button>
              <button type="button" className="btn btn-small" disabled={repairBusy} onClick={() => setRepairConfirmOpen(false)}>
                {t("ecosystem.common.cancel")}
              </button>
            </div>
          </div>
        )}

        {repairNotice && (
          <Banner
            tone={repairNotice.tone}
            title={repairNotice.tone === "good" ? t("ecosystem.diagnostics.repairComplete") : t("ecosystem.diagnostics.repairFailed")}
          >
            {repairNotice.text}
          </Banner>
        )}
      </section>

      <section className="eco-panel" aria-label={t("ecosystem.diagnostics.crashTitle")}>
        <div className="eco-panel-head">
          <div>
            <span className="section-kicker">{t("ecosystem.diagnostics.troubleshootingKicker")}</span>
            <h2 className="eco-panel-title">{t("ecosystem.diagnostics.crashTitle")}</h2>
          </div>
          {crashInput.trim() && (
            <div className="row" style={{ gap: 6 }}>
              <button type="button" className="btn btn-small" onClick={handleCopyAnalysis}>
                {copyState === "ok"
                  ? t("ecosystem.common.copied")
                  : copyState === "err"
                    ? t("ecosystem.common.copyFailed")
                    : t("ecosystem.diagnostics.copyAnalysis")}
              </button>
              <button type="button" className="btn btn-small" onClick={() => setCrashInput("")}>
                {t("ecosystem.common.clear")}
              </button>
            </div>
          )}
        </div>

        <textarea
          className="input mono eco-textarea"
          rows={5}
          placeholder={t("ecosystem.diagnostics.crashPlaceholder")}
          value={crashInput}
          onChange={(e) => setCrashInput(e.target.value)}
          aria-label={t("ecosystem.diagnostics.crashTitle")}
        />

        {crashInput.trim() && (
          <div className="eco-analysis-card">
            <div className="eco-snap-head">
              <strong>{analysis.title}</strong>
              <Badge tone={analysis.severity === "critical" ? "bad" : analysis.severity === "warning" ? "warn" : "neutral"}>
                {t("ecosystem.diagnostics.confidenceSuffix", { level: analysis.confidence })}
              </Badge>
            </div>
            <p className="muted small" style={{ margin: 0 }}>{analysis.explanation}</p>
            {analysis.implicatedMods.length > 0 && (
              <p className="small" style={{ margin: 0 }}>
                <strong>{t("ecosystem.diagnostics.implicatedMods")}</strong>{" "}
                <span className="mono">{analysis.implicatedMods.join(", ")}</span>
              </p>
            )}
            <ul className="eco-step-list">
              {analysis.steps.map((step, i) => (
                <li key={i} className="small">{step}</li>
              ))}
            </ul>
          </div>
        )}
      </section>

      <section className="eco-panel" aria-label={t("ecosystem.diagnostics.networkTitle")}>
        <div className="eco-panel-head">
          <div>
            <span className="section-kicker">{t("ecosystem.diagnostics.connectivityKicker")}</span>
            <h2 className="eco-panel-title">{t("ecosystem.diagnostics.networkTitle")}</h2>
          </div>
          <button type="button" className="btn btn-primary btn-small" disabled={netRunning} onClick={() => void handleRunNetworkCheck()}>
            {netRunning ? t("ecosystem.diagnostics.testing") : t("ecosystem.diagnostics.runNetworkCheck")}
          </button>
        </div>

        <p className="muted small" style={{ margin: 0 }}>{t("ecosystem.diagnostics.networkHelp")}</p>

        {netResults.length > 0 && (
          <ul className="eco-issue-list">
            {netResults.map((res) => (
              <li key={res.endpoint} className="eco-issue-row">
                <div>
                  <strong>{res.label}</strong>
                  <p className="muted small mono">{res.detail}</p>
                </div>
                <Badge tone={res.status === "ok" ? "good" : res.status === "checking" ? "info" : "bad"}>
                  {res.status === "ok"
                    ? `${res.latencyMs ?? 0} ms`
                    : res.status === "checking"
                      ? t("ecosystem.diagnostics.statusChecking")
                      : t("ecosystem.diagnostics.statusError")}
                </Badge>
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  );
}
