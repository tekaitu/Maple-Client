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
import { useTranslation } from "../i18n";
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
  const { t } = useTranslation();
  const [tab, setTab] = useState<ModToolTab>("compat");
  const packProfiles = usePackProfiles();

  // Pack profile form
  const [profileName, setProfileName] = useState("");
  const [resourceInput, setResourceInput] = useState("");
  const [shaderInput, setShaderInput] = useState("");
  const [confirmDeleteId, setConfirmDeleteId] = useState<string | null>(null);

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
    <section className="eco-panel" aria-label={t("ecosystem.mods.title")}>
      <div className="eco-panel-head">
        <div>
          <span className="section-kicker">{t("ecosystem.mods.kicker")}</span>
          <h2 className="eco-panel-title">{t("ecosystem.mods.title")}</h2>
        </div>
        <div className="seg" role="tablist" aria-label={t("ecosystem.mods.title")}>
          {(
            [
              ["compat", t("ecosystem.mods.tabCompat", { count: compatIssues.length })],
              ["packs", t("ecosystem.mods.tabPacks", { count: instanceProfiles.length })],
              ["updates", t("ecosystem.mods.tabUpdates", { count: updatePlan.length })],
              ["storage", t("ecosystem.mods.tabStorage")],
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
            <p className="muted small">{t("ecosystem.mods.compatEmpty")}</p>
          ) : compatIssues.length === 0 ? (
            <p className="eco-good-text small">
              {t("ecosystem.mods.compatClean", { name: instance.name, count: installed.length })}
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
          <form
            className="eco-toolbar"
            onSubmit={(e) => {
              e.preventDefault();
              handleSavePackProfile();
            }}
          >
            <input
              type="text"
              className="input"
              placeholder={t("ecosystem.mods.packNamePlaceholder")}
              value={profileName}
              onChange={(e) => setProfileName(e.target.value)}
            />
            <input
              type="text"
              className="input"
              placeholder={t("ecosystem.mods.packResourcesPlaceholder")}
              value={resourceInput}
              onChange={(e) => setResourceInput(e.target.value)}
            />
            <input
              type="text"
              className="input"
              placeholder={t("ecosystem.mods.packShaderPlaceholder")}
              value={shaderInput}
              onChange={(e) => setShaderInput(e.target.value)}
            />
            <button type="submit" className="btn btn-primary" disabled={!instance || !profileName.trim()}>
              {t("ecosystem.mods.saveProfile")}
            </button>
          </form>
          {instanceProfiles.length === 0 ? (
            <p className="muted small">{t("ecosystem.mods.packsEmpty")}</p>
          ) : (
            <ul className="eco-snap-list">
              {instanceProfiles.map((p) => {
                const confirming = confirmDeleteId === p.id;
                return (
                  <li key={p.id} className="eco-snap-card">
                    <div className="eco-snap-head">
                      <div>
                        <strong>{p.name}</strong>
                        <p className="muted small">
                          {t("ecosystem.mods.resourcePacksLabel")}:{" "}
                          {p.resourcePacks.length > 0 ? p.resourcePacks.join(", ") : t("ecosystem.mods.defaultLabel")} ·{" "}
                          {t("ecosystem.mods.shaderLabel")}: {p.shaderPack ?? t("ecosystem.common.none")}
                        </p>
                      </div>
                      {confirming ? (
                        <div className="row" style={{ gap: 6 }}>
                          <button
                            type="button"
                            className="btn btn-small btn-primary"
                            onClick={() => {
                              deletePackProfile(p.id);
                              setConfirmDeleteId(null);
                            }}
                          >
                            {t("ecosystem.common.confirmDelete")}
                          </button>
                          <button type="button" className="btn btn-small" onClick={() => setConfirmDeleteId(null)}>
                            {t("ecosystem.common.cancel")}
                          </button>
                        </div>
                      ) : (
                        <button type="button" className="btn btn-small" onClick={() => setConfirmDeleteId(p.id)}>
                          {t("ecosystem.common.delete")}
                        </button>
                      )}
                    </div>
                  </li>
                );
              })}
            </ul>
          )}
        </div>
      )}

      {tab === "updates" && (
        <div className="eco-tab-body">
          {updatePlan.length === 0 ? (
            <p className="muted small">{t("ecosystem.mods.updatesEmpty")}</p>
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
                    {item.risk === "medium" ? t("ecosystem.mods.riskMedium") : t("ecosystem.mods.riskLow")}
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
              <span className="muted small">{t("ecosystem.mods.storageModsSize")}</span>
              <strong className="mono">{totalModBytes > 0 ? formatFileSize(totalModBytes) : t("ecosystem.mods.notReported")}</strong>
            </div>
            <div>
              <span className="muted small">{t("ecosystem.mods.storageTotalFiles")}</span>
              <strong className="mono">{installed.length}</strong>
            </div>
            <div>
              <span className="muted small">{t("ecosystem.mods.storageDisabled")}</span>
              <strong className="mono">{disabledCount}</strong>
            </div>
          </div>
          <p className="muted small">{t("ecosystem.mods.storageNote")}</p>
        </div>
      )}
    </section>
  );
}
