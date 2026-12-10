import { INSTANCE_ICONS } from "../core/instances";
import { readInstanceIcon } from "../core/instanceIcons";

/**
 * Crisp Minecraft-themed SVG badge icons for instances and modpacks.
 * Falls back gracefully to custom uploaded instance photos when set.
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
      />
    );
  }

  return (
    <span className={`inst-icon-svg inst-icon-${idx} ${className}`.trim()} aria-hidden="true">
      {renderGlyphSvg(idx, size)}
    </span>
  );
}

function renderGlyphSvg(idx: number, size: number) {
  switch (idx) {
    case 0:
      // Grass block
      return (
        <svg viewBox="0 0 24 24" width={size} height={size} fill="none">
          <path d="M12 2.5 20.5 7v3.6L12 15 3.5 10.6V7L12 2.5Z" fill="#59b84a" />
          <path d="M12 2.5 20.5 7 12 11.4 3.5 7 12 2.5Z" fill="#7be05b" />
          <path d="M3.5 10.6 12 15v6.5L3.5 17V10.6Z" fill="#8b5a36" />
          <path d="M20.5 10.6 12 15v6.5l8.5-4.5v-6.4Z" fill="#6f4628" />
          <path d="M3.5 10.6 6.3 12v1.6l2.4 1.2v-1.5L12 15l3.3-1.7v1.4l2.4-1.2V12l2.8-1.4V7L12 11.4 3.5 7v3.6Z" fill="#469e3a" />
        </svg>
      );
    case 1:
      // Diamond Pickaxe
      return (
        <svg viewBox="0 0 24 24" width={size} height={size} fill="none">
          <path d="M6.5 17.5 15.2 8.8" stroke="#9e6b3b" strokeWidth="2.6" strokeLinecap="round" />
          <path
            d="M8.4 4.2c4.2-.6 8.3 1 11.1 3.8.5.5.3 1.4-.3 1.7l-1.9.9a1 1 0 0 1-1.1-.2l-2.3-2.3-2.3-2.3a1 1 0 0 1-.2-1.1l.9-1.9c.1-.3.5-.5.9-.5Z"
            fill="#3fe0d0"
          />
          <path d="M13.7 6.8c2 .7 3.8 1.9 5 3.5l.5-.6c-1.8-2.4-4.7-4-7.9-4.5l-.4.9c1 .1 2 .4 2.8.7Z" fill="#a8fff5" />
          <path d="M4.8 19.2 6.8 17.2" stroke="#6f4724" strokeWidth="2.8" strokeLinecap="round" />
        </svg>
      );
    case 2:
      // Crossed Sword / Blade
      return (
        <svg viewBox="0 0 24 24" width={size} height={size} fill="none">
          <path d="M18.6 3.5 19.9 4.8l-7.8 9.4-2.3-2.3 8.8-8.4Z" fill="#dbe6f5" />
          <path d="M18.6 3.5 19.9 4.8l-7.8 9.4-1.1-1.1 7.6-9.6Z" fill="#9fb7d6" />
          <path d="M7.6 12.2 11.8 16.4l-1.4 1.4-4.2-4.2 1.4-1.4Z" fill="#e6a23c" />
          <path d="M8.8 15.2 5.2 18.8" stroke="#7d4f28" strokeWidth="2.4" strokeLinecap="round" />
          <circle cx="4.8" cy="19.2" r="1.4" fill="#f3b64b" />
        </svg>
      );
    case 3:
      // Compass
      return (
        <svg viewBox="0 0 24 24" width={size} height={size} fill="none">
          <circle cx="12" cy="12" r="8.6" fill="#2c3342" stroke="#8ea2bf" strokeWidth="1.8" />
          <circle cx="12" cy="12" r="6" fill="#191e29" />
          <path d="m14.8 9.2-1.9 4.4-4.4 1.9 1.9-4.4 4.4-1.9Z" fill="#f05a4f" />
          <path d="m14.8 9.2-4.4 1.9-1.9 4.4 6.3-6.3Z" fill="#ff847a" />
          <circle cx="12" cy="12" r="1.3" fill="#e8edf5" />
        </svg>
      );
    case 4:
      // Golden Apple
      return (
        <svg viewBox="0 0 24 24" width={size} height={size} fill="none">
          <path d="M12.2 6.8c.2-1.8 1.2-3 2.8-3.4" stroke="#7c532c" strokeWidth="1.9" strokeLinecap="round" />
          <path d="M12.4 5.5c1.8-.8 3.6-.3 4.4 1-1.6.9-3.4.6-4.4-1Z" fill="#59c94f" />
          <path
            d="M12 7.2c-3-.9-6.6.8-6.6 5.2 0 4.2 2.9 7.9 5.5 7.9.8 0 1-.4 1.1-.4s.3.4 1.1.4c2.6 0 5.5-3.7 5.5-7.9 0-4.4-3.6-6.1-6.6-5.2Z"
            fill="#f7b629"
          />
          <path d="M8.8 9.8c-.9 1-1.3 2.5-1.1 4" stroke="#fff3b8" strokeWidth="1.6" strokeLinecap="round" />
        </svg>
      );
    case 5:
      // Ender Pearl
      return (
        <svg viewBox="0 0 24 24" width={size} height={size} fill="none">
          <circle cx="12" cy="12" r="8.5" fill="#156e62" />
          <circle cx="12" cy="12" r="6.2" fill="#23a895" />
          <path d="M9.2 12c1.1-1.3 4.5-1.3 5.6 0-1.1 1.4-4.5 1.4-5.6 0Z" fill="#90ffe5" />
          <circle cx="12" cy="12" r="1.6" fill="#0d3530" />
          <circle cx="9.2" cy="8.4" r="1.2" fill="#c7fff3" fillOpacity="0.7" />
        </svg>
      );
    case 6:
      // Diamond Gem
      return (
        <svg viewBox="0 0 24 24" width={size} height={size} fill="none">
          <path d="M7.5 4.2h9l4.3 5.2L12 20 3.2 9.4 7.5 4.2Z" fill="#32d5e8" />
          <path d="M7.5 4.2h9l1.3 5.2H6.2l1.3-5.2Z" fill="#89f3ff" />
          <path d="M6.2 9.4h11.6L12 20 6.2 9.4Z" fill="#1cb0c7" />
          <path d="M9.6 9.4 12 4.2l2.4 5.2L12 20 9.6 9.4Z" fill="#5ce8f7" fillOpacity="0.65" />
        </svg>
      );
    default:
      // Creeper Face
      return (
        <svg viewBox="0 0 24 24" width={size} height={size} fill="none">
          <rect x="3.5" y="3.5" width="17" height="17" rx="3.2" fill="#4aa83b" />
          <rect x="6.6" y="7.2" width="3.5" height="3.5" rx="0.4" fill="#152414" />
          <rect x="13.9" y="7.2" width="3.5" height="3.5" rx="0.4" fill="#152414" />
          <path d="M10.1 10.7h3.8v2.2h1.9v4.4h-2.1v-1.8h-3.4v1.8H8.2v-4.4h1.9v-2.2Z" fill="#152414" />
        </svg>
      );
  }
}
