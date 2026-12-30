import { useEffect, useState } from "react";
import { createPortal } from "react-dom";
import { api, errorMessage } from "../api/client";
import type { PerfPackChoice, PerfPackResult } from "../api/types";
import { requiredJava } from "../core/instances";
import type { AppData } from "../hooks/useAppData";
import { Button } from "./Button";
import { Icon } from "./Icon";
import { Banner, Spinner } from "./ui";

type StepStage = "prompt" | "installing" | "review";

/**
 * First-launch modal shown before launching Minecraft when the user has not yet
 * chosen whether to install compatible performance mods.
 */
export function PerfPackPromptDialog({
  open,
  data,
  javaMajor,
  onContinueLaunch,
  onCancel,
}: {
  open: boolean;
  data: AppData;
  javaMajor: number | null;
  onContinueLaunch: () => void;
  onCancel: () => void;
}) {
  const [stage, setStage] = useState<StepStage>("prompt");
  const [statusLine, setStatusLine] = useState("Checking your Minecraft version, Fabric Loader and Java environment…");
  const [result, setResult] = useState<PerfPackResult | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  const dismissible = open && stage !== "installing" && !saving;
  useEffect(() => {
    if (!dismissible) return;
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Escape" && !event.defaultPrevented) onCancel();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [dismissible, onCancel]);

  if (!open) return null;

  const version = data.selection.version;
  const loader = data.selection.loader;
  const profileId = data.selection.instance?.id;
  const resolvedJava = javaMajor ?? requiredJava(version, loader);

  const persistChoice = async (choice: PerfPackChoice) => {
    if (data.settings.status !== "ready") {
      throw new Error("Settings are still loading. Please try again in a moment.");
    }
    const current = data.settings.data.settings;
    if (current.performancePackChoice === choice) return;
    const outcome = await api.updateSettings({ performancePackChoice: choice });
    if (outcome.ok && outcome.state) {
      data.applySettings(outcome.state);
      return;
    }
    throw new Error(outcome.errors[0]?.message ?? "The performance mod preference was not saved.");
  };

  const handleDecline = async () => {
    setSaving(true);
    setError(null);
    try {
      await persistChoice("declined");
      onContinueLaunch();
    } catch (e) {
      setError(errorMessage(e));
    } finally {
      setSaving(false);
    }
  };

  const handleAccept = async () => {
    setSaving(true);
    setError(null);
    try {
      await persistChoice("accepted");
    } catch (e) {
      setError(errorMessage(e));
      setSaving(false);
      return;
    }

    setSaving(false);
    // Before the first download there is no instance folder yet. The launcher adds the mods
    // to the right one when it starts the game with this saved choice.
    if (!data.game.status?.installed) {
      onContinueLaunch();
      return;
    }
    setStage("installing");
    setStatusLine(
      `Detecting Minecraft ${version} (${loader === "fabric" ? "Fabric" : "Vanilla"}) and Java ${resolvedJava}…`,
    );
    try {
      setStatusLine(`Selecting compatible performance mods (Sodium, Lithium, FerriteCore) for ${version}…`);
      const res = await api.installPerfPack(version, loader, profileId, resolvedJava);
      setResult(res);
      data.reloadInstances();
      if (res.ok && res.failed.length === 0) {
        onContinueLaunch();
        return;
      }
      setStage("review");
    } catch (e) {
      setError(errorMessage(e));
      setStage("review");
    }
  };

  // Rendered outside the page: an animated page would hold a fixed layer inside itself.
  const dialog = (
    <div className="modal-backdrop" role="presentation" onClick={stage === "installing" ? undefined : onCancel}>
      <div
        className="modal perf-pack-modal"
        role="dialog"
        aria-modal="true"
        aria-labelledby="perf-pack-prompt-title"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="row" style={{ alignItems: "center", gap: "0.6rem" }}>
          <Icon name="chip" />
          <h2 className="modal-title" id="perf-pack-prompt-title">
            Would you like us to install performance mods to improve your Minecraft experience?
          </h2>
        </div>

        {stage === "prompt" && (
          <>
            <p>
              If you select Yes, Maple will detect your Minecraft version (<strong>{version}</strong>), Fabric Loader
              environment, and Java runtime (<strong>Java {resolvedJava}</strong>), then automatically download and
              verify compatible optimization mods from Modrinth (such as Sodium, Lithium, and FerriteCore) without
              affecting Maple Client features or your existing mods.
            </p>
            {loader !== "fabric" && (
              <p className="muted small">
                Note: Your selected profile currently uses Vanilla. Maple will save your preference and apply the
                performance modpack when launching a Fabric profile.
              </p>
            )}
            <p className="muted small">
              You can change this choice, update, or remove optional performance mods anytime in Settings › Performance.
            </p>
            {error && <Banner tone="bad" title="Could not save preference">{error}</Banner>}
            <div className="row perf-pack-actions">
              <Button variant="primary" size="md" loading={saving} onClick={() => void handleAccept()}>
                Yes, install performance mods
              </Button>
              <Button variant="secondary" size="md" disabled={saving} onClick={() => void handleDecline()}>
                No, continue without them
              </Button>
              <Button variant="ghost" size="md" disabled={saving} onClick={onCancel}>
                Cancel
              </Button>
            </div>
          </>
        )}

        {stage === "installing" && (
          <div className="perf-pack-progress" aria-live="polite">
            <Spinner label={statusLine} />
            <p className="muted small">{statusLine}</p>
          </div>
        )}

        {stage === "review" && (
          <>
            {error ? (
              <Banner tone="warn" title="Performance mod setup encountered an issue">
                {error}
              </Banner>
            ) : result ? (
              <Banner tone={result.failed.length > 0 ? "warn" : "good"} title="Performance modpack check finished">
                {result.message}
              </Banner>
            ) : null}
            <p className="muted small">
              Built-in Maple features remain intact. You can launch Minecraft now or retry setup later from Settings ›
              Performance.
            </p>
            <div className="row perf-pack-actions">
              <Button variant="primary" size="md" onClick={onContinueLaunch}>
                Continue launching Minecraft
              </Button>
              <Button variant="secondary" size="md" onClick={() => setStage("prompt")}>
                Try again
              </Button>
              <Button variant="ghost" size="md" onClick={onCancel}>
                Cancel
              </Button>
            </div>
          </>
        )}
      </div>
    </div>
  );
  const target = typeof document !== "undefined" ? (document.querySelector(".app-shell") ?? document.getElementById("root") ?? document.body) : null;
  return target ? createPortal(dialog, target) : dialog;
}
