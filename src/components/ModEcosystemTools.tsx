import { useMemo, useState } from "react";
import type { InstalledMod, InstanceView, ModVersion } from "../api/types";
import {
  buildSmartUpdatePlan,
  deletePackProfile,
  inspectInstalledModsCompatibility,
  savePackProfile,
  usePackProfiles,
} from "../core/diagnosticsTools";
import { formatFileSize } from "../core/mods";
import { Badge } from "./ui";

type ModToolTab = "compat" | "packs" | "updates" | "storage";

export function ModEcosystemTools({
  instance,
  installed,
  updates,
  javaMajor,
}: {
  instance: InstanceView | null;
  installed: InstalledMod[];
  updates: Record<string, ModVersion>;
  javaMajor: number | null;
}) {
  const [tab, setTab] = useState<ModToolTab>("compat");
  const packProfiles = usePackProfiles();

  // Pack profile form
  const [profileName, setProfileName] = useState("");
  const [resourceInput, setResourceInput] = useState("");
  const [shaderInput, setShaderInput] = useState("");

  const compatIssues = useMemo(
    () => inspectInstalledModsCompatibility(instance, installed, javaMajor),
    [instance, installed, javaMajor],
  );

  const updatePlan = useMemo(
    () =>
      buildSmartUpdatePlan({
        installed,
        modUpdates: updates,
        instance,
        javaMajor,
      }),
    [installed, updates, instance, javaMajor],
  );

  const totalModBytes = useMemo(
    () => installed.reduce((sum, m) => sum + (m.size ?? 0), 0),
    [installed],
  );

  const disabledCount = installed.filter((m) => !m.enabled).length;

  const instanceProfiles = useMemo(
    () => (instance ? packProfiles.filter((p) => p.instanceId === instance.id) : packProfiles),
    [packProfiles, instance],
  );

  const handleSavePackProfile = () => {
    if (!instance || !profileName.trim()) return;
    savePackProfile({
      instanceId: instance.id,
      name: profileName,
      resourcePacks: resourceInput.split(",").map((s) => s.trim()).filter(Boolean),
      shaderPack: shaderInput.trim() || null,
    });
    setProfileName("");
    setResourceInput("");
    setShaderInput("");
  };

  return (
    <section className="eco-panel" aria-label="Mod compatibility and planning tools">
      <div className="eco-panel-head">
        <div>
          <span className="section-kicker">MOD ECOSYSTEM</span>
          <h2 className="eco-panel-title">Compatibility, Pack Profiles, Update Planner &amp; Storage</h2>
        </div>
        <div className="seg" role="tablist" aria-label="Mod ecosystem tools">
          {(
            [
              ["compat", `Compatibility (${compatIssues.length})`],
              ["packs", `Pack Profiles (${instanceProfiles.length})`],
              ["updates", `Update Plan (${updatePlan.length})`],
              ["storage", "Storage"],
            ] as const
          ).map(([id, label]) => (
            <button
              key={id}
              type="button"
              role="tab"
              aria-selected={tab === id}
              className={tab === id ? "seg-on" : ""}
              onClick={() => setTab(id)}
            >
              {label}
            </button>
          ))}
        </div>
      </div>

      {tab === "compat" && (
        <div className="eco-tab-body">
          {!instance ? (
            <p className="muted small">Select an instance to inspect Java, loader, duplicate mod, and Fabric API compatibility.</p>
          ) : compatIssues.length === 0 ? (
            <p className="small" style={{ color: "#4ade80" }}>
              No metadata conflicts detected for “{instance.name}” ({installed.length} installed mods checked).
            </p>
          ) : (
            <ul className="eco-issue-list">
              {compatIssues.map((issue) => (
                <li key={issue.id} className={`eco-issue-row is-${issue.severity}`}>
                  <div>
                    <strong>{issue.title}</strong>
                    <p className="muted small">{issue.detail}</p>
                  </div>
                  <Badge tone={issue.severity === "error" ? "bad" : issue.severity === "warning" ? "warn" : "info"}>
                    {issue.severity}
                  </Badge>
                </li>
              ))}
            </ul>
          )}
        </div>
      )}

      {tab === "packs" && (
        <div className="eco-tab-body">
          <div className="eco-toolbar">
            <input
              type="text"
              className="input"
              placeholder="Profile name (e.g. Vibrant Shaders)"
              value={profileName}
              onChange={(e) => setProfileName(e.target.value)}
            />
            <input
              type="text"
              className="input"
              placeholder="Resource packs (comma separated)"
              value={resourceInput}
              onChange={(e) => setResourceInput(e.target.value)}
            />
            <input
              type="text"
              className="input"
              placeholder="Shader pack (optional)"
              value={shaderInput}
              onChange={(e) => setShaderInput(e.target.value)}
            />
            <button
              type="button"
              className="btn btn-primary"
              disabled={!instance || !profileName.trim()}
              onClick={handleSavePackProfile}
            >
              Save profile
            </button>
          </div>
          {instanceProfiles.length === 0 ? (
            <p className="muted small">
              Save named combinations of resource packs and shaders for quick switching per instance.
            </p>
          ) : (
            <ul className="eco-snap-list">
              {instanceProfiles.map((p) => (
                <li key={p.id} className="eco-snap-card">
                  <div className="eco-snap-head">
                    <div>
                      <strong>{p.name}</strong>
                      <p className="muted small">
                        Resource packs: {p.resourcePacks.length > 0 ? p.resourcePacks.join(", ") : "Default"} · Shader:{" "}
                        {p.shaderPack ?? "None"}
                      </p>
                    </div>
                    <button type="button" className="btn btn-small" onClick={() => deletePackProfile(p.id)}>
                      Delete
                    </button>
                  </div>
                </li>
              ))}
            </ul>
          )}
        </div>
      )}

      {tab === "updates" && (
        <div className="eco-tab-body">
          {updatePlan.length === 0 ? (
            <p className="muted small">
              Run &ldquo;Check for updates&rdquo; above to build a review-first update plan for mods, Java runtime, and launcher components.
            </p>
          ) : (
            <ul className="eco-issue-list">
              {updatePlan.map((item) => (
                <li key={item.id} className="eco-issue-row">
                  <div>
                    <strong>{item.title}</strong>
                    <p className="muted small">
                      <span className="mono">{item.currentVersion} → {item.targetVersion}</span> · {item.note}
                    </p>
                  </div>
                  <Badge tone={item.risk === "medium" ? "warn" : "good"}>
                    {item.risk} risk
                  </Badge>
                </li>
              ))}
            </ul>
          )}
        </div>
      )}

      {tab === "storage" && (
        <div className="eco-tab-body">
          <div className="eco-insight-stats">
            <div>
              <span className="muted small">Installed mods size</span>
              <strong className="mono">{totalModBytes > 0 ? formatFileSize(totalModBytes) : "Not reported"}</strong>
            </div>
            <div>
              <span className="muted small">Total mod files</span>
              <strong className="mono">{installed.length}</strong>
            </div>
            <div>
              <span className="muted small">Disabled mods</span>
              <strong className="mono">{disabledCount}</strong>
            </div>
          </div>
          <p className="muted small">
            Maple never deletes worlds, saves, or active mods automatically. Full per-folder disk scanning for Minecraft assets, caches, and logs requires the desktop Tauri filesystem command.
          </p>
        </div>
      )}
    </section>
  );
}
