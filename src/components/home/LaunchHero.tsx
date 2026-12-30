import { Icon } from "../Icon";
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { api, errorMessage } from "../../api/client";
import type { InstanceView } from "../../api/types";
import { formatPlaytime, instanceOfVersion, requiredJava, sortInstances } from "../../core/instances";
import { formatAgo } from "../../core/recent";
import { useInstanceMetaMap } from "../../core/instanceMeta";
import { readRecentServers, subscribeRecentServers } from "../../core/servers";
import type { AppData } from "../../hooks/useAppData";
import { useTranslation } from "../../i18n";
import { CustomSelect, type CustomSelectOption } from "../FrontPrimitives";
import type { PageId } from "../Navigation";
import { PlayPanel } from "../PlayPanel";
import { BackgroundPicker, PlayBackdrop } from "./PlayBackdrop";

/** Verifies the chosen game or its Java, and says in one line how that went. */
function useRepair(data: AppData, javaNeeded: number) {
  const { game, selection, installer } = data;
  const instance = selection.instance;
  const [busy, setBusy] = useState(false);
  const [feedback, setFeedback] = useState<string | null>(null);
  const gameAsked = useRef(false);
  const javaAsked = useRef(false);

  useEffect(() => {
    if (!gameAsked.current || game.installer.phase === "running") return;
    gameAsked.current = false;
    if (game.installer.phase === "error") setFeedback(game.installer.message);
    else if (game.installer.phase === "cancelled") setFeedback("Game file verification was cancelled.");
    else setFeedback("Game files are verified and ready.");
  }, [game.installer]);

  useEffect(() => {
    const state = installer.state;
    if (!javaAsked.current || state.phase === "running") return;
    if (state.phase === "done") setFeedback(state.result.message || `Java ${javaNeeded} is ready.`);
    else if (state.phase === "error") setFeedback(state.message);
    else if (state.phase === "cancelled") setFeedback("Java runtime check was cancelled.");
    else return;
    javaAsked.current = false;
    data.reloadJava();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [installer.state]);

  const verifyGame = async () => {
    setFeedback("Verifying Minecraft files…");
    if (!instance) {
      game.install();
      gameAsked.current = true;
      return;
    }
    setBusy(true);
    try {
      const result = await api.repairInstance(instance.id);
      if (result.status === "installed") {
        game.refresh();
        data.reloadInstances();
        setFeedback(`${instance.name} is verified and ready.`);
      } else {
        setFeedback(result.message || "Maple could not verify this instance.");
      }
    } catch (error) {
      setFeedback(errorMessage(error));
    } finally {
      setBusy(false);
    }
  };

  const verifyJava = () => {
    setFeedback(`Checking Java ${javaNeeded}…`);
    installer.start(javaNeeded);
    javaAsked.current = true;
  };

  return { busy, feedback, verifyGame, verifyJava };
}

/** What the caret beside the Play button offers: every instance, then releases that have none yet. */
function useLaunchChoices(data: AppData, instances: InstanceView[]) {
  const { selection } = data;
  const { instance, loader, version, versions } = selection;
  return useMemo(() => {
    const ordered = sortInstances(instances, "recent");
    const taken = new Set(ordered.filter((item) => item.loader === loader).map((item) => item.minecraft));
    const releases = versions.filter((v) => !taken.has(v)).slice(0, 6);
    if (!instance && version && !releases.includes(version)) releases.unshift(version);
    const loaderName = loader === "fabric" ? "Fabric" : "Vanilla";
    const options: CustomSelectOption[] = [
      ...ordered.map((item) => ({
        value: `inst:${item.id}`,
        label: item.name,
        note: `${item.minecraft}, ${item.loader === "fabric" ? "Fabric" : "Vanilla"}`,
        group: "Instances",
      })),
      ...releases.map((v) => ({
        value: `ver:${v}`,
        label: `${loaderName} ${v}`,
        group: "Quick releases",
      })),
    ];
    return { options, value: instance ? `inst:${instance.id}` : `ver:${version}` };
  }, [instances, instance, loader, version, versions]);
}

function formatMemory(mb: number): string {
  return mb >= 1024 ? `${(mb / 1024).toFixed(mb % 1024 === 0 ? 0 : 1)} GB` : `${mb} MB`;
}

/** The launch console: what starts, the button that starts it, and what is known about it. */
export function LaunchHero({
  data,
  instances,
  onNavigate,
  onOpenAccount,
}: {
  data: AppData;
  instances: InstanceView[];
  onNavigate: (page: PageId, section?: string) => void;
  onOpenAccount: () => void;
}) {
  const { t } = useTranslation();
  const { selection, game } = data;
  const instance = selection.instance;
  const counted = instance ?? instanceOfVersion(instances, selection.version, selection.loader);
  const javaNeeded = requiredJava(selection.version, selection.loader);
  const repair = useRepair(data, javaNeeded);
  const choices = useLaunchChoices(data, instances);
  const meta = useInstanceMetaMap()[instance?.id ?? ""];
  const [picking, setPicking] = useState(false);
  const stopPicking = useCallback(() => setPicking(false), []);
  const [lastServer, setLastServer] = useState(() => readRecentServers()[0] ?? null);
  useEffect(() => subscribeRecentServers(() => setLastServer(readRecentServers()[0] ?? null)), []);

  const running = game.run.phase === "running" || game.run.phase === "starting";
  const installing = game.installer.phase === "running" || data.installer.state.phase === "running";
  const settings = data.settings.status === "ready" ? data.settings.data.settings : null;
  const memoryMb = instance?.memoryMb ?? settings?.memoryMb ?? null;

  const choose = (value: string) => {
    const id = value.slice(value.indexOf(":") + 1);
    if (value.startsWith("ver:")) return selection.setVersion(id);
    const found = instances.find((item) => item.id === id);
    if (found) selection.selectInstance(found);
  };

  // The last server is only worth naming when it was really joined and is newer than the last plain launch.
  const instanceAt = instance?.lastPlayed ?? 0;
  const serverAt = lastServer ? (lastServer.lastLeftAt ?? lastServer.lastJoinedAt) : 0;
  const lastPlayed =
    lastServer && serverAt > 0 && serverAt >= instanceAt
      ? { name: lastServer.serverName ?? lastServer.address, at: serverAt }
      : instanceAt > 0
        ? { name: instance?.name ?? "", at: instanceAt }
        : null;

  const loaderText = (instance?.loader ?? selection.loader) === "fabric" ? "Fabric" : "Vanilla";
  const state = running
    ? t("home.stateRunning")
    : installing
      ? t("home.statePreparing")
      : game.status?.installed
        ? t("home.stateReady")
        : t("home.stateSetup");

  return (
    <section className={`hero ${picking ? "is-picking" : ""}`.trim()} aria-labelledby="hero-title">
      <PlayBackdrop version={selection.version} editing={picking} />
      {!picking && (
        <button type="button" className="hero-tool glass" onClick={() => setPicking(true)}>
          <Icon name="screenshots" size={16} />
          {t("launcher.background")}
        </button>
      )}
      <div className="hero-body">
        <p className="hero-state" aria-label="Selected version">
          <span className={`mh-state ${running ? "is-running" : game.status?.installed ? "is-ready" : ""}`.trim()}>{state}</span>
          <span>
            {instance ? `Minecraft ${selection.version} ${t("home.withLoader", { loader: loaderText })}` : loaderText}
            {instance?.loader === "fabric" && instance.loaderVersion ? ` ${instance.loaderVersion}` : ""}
          </span>
        </p>
        <h1 id="hero-title">{instance?.name ?? `Minecraft ${selection.version}`}</h1>
        {meta?.description && <p className="hero-text">{meta.description}</p>}
        <div className="mh-hero__launch">
          <PlayPanel data={data} onNavigate={onNavigate} onOpenAccount={onOpenAccount} variant="quick" />
          <CustomSelect
            label={t("home.instanceLabel")}
            ariaLabel="Select instance or version"
            value={choices.value}
            options={choices.options}
            onChange={choose}
            footerActions={[
              {
                label: "Verify game & Fabric files",
                onClick: () => void repair.verifyGame(),
                disabled: running || installing || repair.busy,
                busy: repair.busy || game.installer.phase === "running",
              },
              {
                label: `Check / repair Java ${javaNeeded} runtime`,
                onClick: repair.verifyJava,
                disabled: running || installing || repair.busy,
                busy: data.installer.state.phase === "running",
              },
            ]}
          />
        </div>
        {repair.feedback && <p className="hero-feedback" role="status">{repair.feedback}</p>}
      </div>
      <dl className="hero-facts">
        <div>
          <dt>{t("launcher.lastPlayed")}</dt>
          <dd>
            {lastPlayed ? (
              <>
                <strong>{lastPlayed.name}</strong> {formatAgo(lastPlayed.at)}
              </>
            ) : (
              t("home.readyForFirstLaunch")
            )}
          </dd>
        </div>
        <div>
          <dt>{t("launcher.instancePlaytime")}</dt>
          <dd><strong>{formatPlaytime(counted?.playTimeMs ?? 0)}</strong></dd>
        </div>
        {memoryMb !== null && (
          <div>
            <dt>{t("launcher.allocatedRam")}</dt>
            <dd>
              <button type="button" title={t("launcher.allocatedRamTitle")} onClick={() => onNavigate("settings", "memory")}>
                {formatMemory(memoryMb)}
              </button>
            </dd>
          </div>
        )}
      </dl>
      {picking && <BackgroundPicker version={selection.version} onDone={stopPicking} />}
    </section>
  );
}
