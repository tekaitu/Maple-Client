import { useMemo, useState } from "react";
import { api, errorMessage } from "../api/client";
import { analyzeCrashText } from "../core/diagnosticsTools";
import { requiredJava } from "../core/instances";
import type { AppData } from "../hooks/useAppData";
import { Badge, Banner } from "./ui";

type NetworkCheckResult = {
  endpoint: string;
  label: string;
  status: "checking" | "ok" | "error";
  latencyMs: number | null;
  detail: string;
};

const PROBE_ENDPOINTS: { label: string; endpoint: string }[] = [
  { label: "Mojang Version Manifest", endpoint: "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json" },
  { label: "Modrinth API", endpoint: "https://api.modrinth.com/v2/tag/loader" },
  { label: "Maple Website", endpoint: "https://mapleclient.com" },
];

export function DiagnosticsEcosystemPanel({ data }: { data: AppData }) {
  const [crashInput, setCrashInput] = useState("");
  const [copiedSummary, setCopiedSummary] = useState(false);

  // Repair state
  const [repairBusy, setRepairBusy] = useState(false);
  const [repairConfirmOpen, setRepairConfirmOpen] = useState(false);
  const [repairNotice, setRepairNotice] = useState<{ tone: "good" | "bad"; text: string } | null>(null);

  // Network diagnostics state
  const [netResults, setNetResults] = useState<NetworkCheckResult[]>([]);
  const [netRunning, setNetRunning] = useState(false);

  const selected = data.selection.instance;
  const javaMajor = data.java.status === "ready" ? data.java.data.selected?.major ?? null : null;
  const neededJava = requiredJava(selected?.minecraft ?? data.selection.version);

  const analysis = useMemo(
    () => analyzeCrashText(crashInput, selected?.minecraft ?? data.selection.version),
    [crashInput, selected?.minecraft, data.selection.version],
  );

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
        setCopiedSummary(true);
        window.setTimeout(() => setCopiedSummary(false), 1800);
      })
      .catch(() => {});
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
            ? `Verified and repaired game files for “${selected.name}”. Worlds and mods were left untouched.`
            : res.message ?? "Repair could not finish.",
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
        detail: "Checking reachability…",
      })),
    );
    const updated: NetworkCheckResult[] = [];
    for (const probe of PROBE_ENDPOINTS) {
      const started = performance.now();
      try {
        await fetch(probe.endpoint, { method: "HEAD", mode: "no-cors", cache: "no-store" });
        const ms = Math.round(performance.now() - started);
        updated.push({
          ...probe,
          status: "ok",
          latencyMs: ms,
          detail: "Reachable from this launcher environment",
        });
      } catch (e) {
        updated.push({
          ...probe,
          status: "error",
          latencyMs: null,
          detail: e instanceof Error ? e.message : "Request blocked or offline",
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
      <section className="eco-panel" aria-label="Smart instance health and repair">
        <div className="eco-panel-head">
          <div>
            <span className="section-kicker">RELIABILITY</span>
            <h2 className="eco-panel-title">Smart Health &amp; Safe Repair</h2>
          </div>
          {selected && !repairConfirmOpen && (
            <button type="button" className="btn btn-primary btn-small" onClick={() => setRepairConfirmOpen(true)}>
              Repair “{selected.name}”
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
              <Badge tone={check.ok ? "good" : "warn"}>{check.ok ? "Healthy" : "Check"}</Badge>
            </li>
          ))}
        </ul>

        {repairConfirmOpen && selected && (
          <div className="eco-confirm-box" role="alertdialog" aria-label="Confirm instance repair">
            <p className="small">
              Maple will re-verify core game files and libraries for <strong>{selected.name}</strong>. Your worlds, screenshots, settings, and active mods will not be deleted.
            </p>
            <div className="row" style={{ gap: 8 }}>
              <button type="button" className="btn btn-primary btn-small" disabled={repairBusy} onClick={() => void handleRepairInstance()}>
                {repairBusy ? "Repairing…" : "Confirm repair"}
              </button>
              <button type="button" className="btn btn-small" disabled={repairBusy} onClick={() => setRepairConfirmOpen(false)}>
                Cancel
              </button>
            </div>
          </div>
        )}

        {repairNotice && (
          <Banner tone={repairNotice.tone} title={repairNotice.tone === "good" ? "Repair complete" : "Repair failed"}>
            {repairNotice.text}
          </Banner>
        )}
      </section>

      <section className="eco-panel" aria-label="Crash report analyzer">
        <div className="eco-panel-head">
          <div>
            <span className="section-kicker">TROUBLESHOOTING</span>
            <h2 className="eco-panel-title">Crash Report Analyzer</h2>
          </div>
          {crashInput.trim() && (
            <button type="button" className="btn btn-small" onClick={handleCopyAnalysis}>
              {copiedSummary ? "Copied!" : "Copy analysis"}
            </button>
          )}
        </div>

        <textarea
          className="input mono eco-textarea"
          rows={5}
          placeholder="Paste a Minecraft crash report or latest.log excerpt to identify OOM, Java mismatch, missing Fabric API, Mixin errors, or GPU issues…"
          value={crashInput}
          onChange={(e) => setCrashInput(e.target.value)}
          aria-label="Crash report input"
        />

        {crashInput.trim() && (
          <div className="eco-analysis-card">
            <div className="eco-snap-head">
              <strong>{analysis.title}</strong>
              <Badge tone={analysis.severity === "critical" ? "bad" : analysis.severity === "warning" ? "warn" : "neutral"}>
                {analysis.confidence} confidence
              </Badge>
            </div>
            <p className="muted small">{analysis.explanation}</p>
            {analysis.implicatedMods.length > 0 && (
              <p className="small">
                <strong>Implicated mods/files:</strong> <span className="mono">{analysis.implicatedMods.join(", ")}</span>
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

      <section className="eco-panel" aria-label="Network diagnostics">
        <div className="eco-panel-head">
          <div>
            <span className="section-kicker">CONNECTIVITY</span>
            <h2 className="eco-panel-title">Network Diagnostics</h2>
          </div>
          <button type="button" className="btn btn-primary btn-small" disabled={netRunning} onClick={() => void handleRunNetworkCheck()}>
            {netRunning ? "Testing…" : "Run network check"}
          </button>
        </div>

        <p className="muted small">
          Tests HTTPS reachability to Mojang, Modrinth, and Maple endpoints from this environment. Low-level TCP/ICMP ping and DNS resolver inspection require the desktop Rust backend.
        </p>

        {netResults.length > 0 && (
          <ul className="eco-issue-list">
            {netResults.map((res) => (
              <li key={res.endpoint} className="eco-issue-row">
                <div>
                  <strong>{res.label}</strong>
                  <p className="muted small mono">{res.detail}</p>
                </div>
                <Badge tone={res.status === "ok" ? "good" : res.status === "checking" ? "info" : "bad"}>
                  {res.status === "ok" ? `${res.latencyMs ?? 0} ms` : res.status}
                </Badge>
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  );
}
