import type { MouseEvent } from "react";
import type { InstanceView } from "../api/types";
import { Button } from "./Button";
import { Icon } from "./Icon";
import { VersionArt } from "./VersionCard";
import { formatPlaytime, lastPlayedText } from "../core/instances";
import { readInstanceIcon } from "../core/instanceIcons";

function loaderLine(instance: InstanceView) {
  if (instance.loader === "fabric") {
    return instance.modCount > 0 ? `${instance.modCount} ${instance.modCount === 1 ? "mod" : "mods"}` : "no mods yet";
  }
  return instance.optifine ? `OptiFine ${instance.optifine}` : "";
}

/**
 * An installed instance as one row: its picture, its name, what it runs, and
 * the actions for it.
 *
 * Selecting the card selects the instance; the buttons act on this card only.
 */
export function InstanceCard({
  instance,
  selected,
  onSelect,
  onLaunch,
  onMods,
  onSettings,
  onFolder,
  onContextMenu,
  launchDisabled = false,
  launchTitle,
}: {
  instance: InstanceView;
  selected: boolean;
  onSelect: () => void;
  onLaunch: () => void;
  onMods?: () => void;
  onSettings?: () => void;
  onFolder?: () => void;
  onContextMenu?: (event: MouseEvent<HTMLElement>) => void;
  launchDisabled?: boolean;
  launchTitle?: string;
}) {
  const title = `Minecraft ${instance.minecraft} ${instance.loader === "fabric" ? "Fabric" : "Vanilla"}`;
  // A picture chosen for this instance wins over the Minecraft family art.
  const photo = readInstanceIcon(instance.id);
  return (
    <article className={`inst ${selected ? "is-selected" : ""}`.trim()} aria-label={instance.name} onContextMenu={onContextMenu}>
      <button type="button" className="inst-main" aria-pressed={selected} aria-label={`Select ${instance.name}`} onClick={onSelect}>
        {photo ? (
          <img className="inst-art" src={photo} alt="" aria-hidden="true" />
        ) : (
          <VersionArt version={instance.minecraft} extra={instance.loader} className="inst-art" />
        )}
        <span className="inst-text">
          <span className="inst-name">
            <h3>{instance.name}</h3>
            {selected && <span className="inst-selected">Selected</span>}
          </span>
          <span>{[title, loaderLine(instance)].filter(Boolean).join(", ")}</span>
          <span>
            {lastPlayedText(instance.lastPlayed)}
            {instance.playTimeMs && instance.playTimeMs > 0 ? `, ${formatPlaytime(instance.playTimeMs)}` : ""}
          </span>
        </span>
      </button>
      <div className="inst-actions">
        <Button variant="primary" size="sm" onClick={onLaunch} disabled={launchDisabled} title={launchTitle} icon={<Icon name="play" />}>
          Launch
        </Button>
        {instance.loader === "fabric" && onMods && (
          <Button variant="secondary" size="sm" onClick={onMods} title={`Manage mods for ${instance.name}`} icon={<Icon name="grid" />}>
            Mods
          </Button>
        )}
        
          {onSettings && (
            <button
              type="button"
              className="icon-btn"
              aria-label={`Settings for ${instance.name}`}
              data-tip="Instance settings"
              onClick={onSettings}
            >
              <Icon name="settings" />
            </button>
          )}
          {onFolder && (
            <button
              type="button"
              className="icon-btn"
              aria-label={`Open folder for ${instance.name}`}
              data-tip="Open folder"
              onClick={onFolder}
            >
              <Icon name="folder" />
            </button>
          )}
      </div>
    </article>
  );
}
