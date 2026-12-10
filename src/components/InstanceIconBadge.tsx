import { INSTANCE_ICONS, iconTexture } from "../core/instances";
import { readInstanceIcon } from "../core/instanceIcons";

/**
 * Instance icons: always displays the player's uploaded instance photo if set,
 * otherwise renders an authentic Minecraft texture PNG (`image-rendering: pixelated`).
 */
export function InstanceIconBadge({
  icon,
  instanceId,
  photoUrl,
  size = 20,
  className = "",
}: {
  icon: number;
  instanceId?: string | null;
  photoUrl?: string | null;
  size?: number;
  className?: string;
}) {
  const customPhoto = photoUrl ?? (instanceId ? readInstanceIcon(instanceId) : null);
  const idx = Math.abs(Math.floor(icon || 0)) % INSTANCE_ICONS.length;

  if (customPhoto) {
    return (
      <img
        src={customPhoto}
        alt=""
        aria-hidden="true"
        className={`inst-icon-photo ${className}`.trim()}
        width={size}
        height={size}
        draggable={false}
      />
    );
  }

  return (
    <img
      src={iconTexture(idx)}
      alt=""
      aria-hidden="true"
      className={`inst-icon-minecraft inst-icon-${idx} ${className}`.trim()}
      width={size}
      height={size}
      decoding="async"
      draggable={false}
    />
  );
}
