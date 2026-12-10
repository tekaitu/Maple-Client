import { useId } from "react";
import { INSTANCE_ICONS } from "../core/instances";
import { readInstanceIcon } from "../core/instanceIcons";

/**
 * Crisp scalable vector artwork for the 8 built-in instance themes, replacing
 * blurry upscaled 16x16 PNGs while respecting user-uploaded custom instance photos.
 */
function VectorInstanceArt({ idx, size }: { idx: number; size: number }) {
  const uid = useId().replace(/:/g, "");

  switch (idx) {
    case 0: // Grass block — isometric layered terrain block
      return (
        <svg viewBox="0 0 48 48" width={size} height={size} className={`inst-icon-minecraft inst-icon-${idx}`} aria-hidden="true">
          <defs>
            <linearGradient id={`${uid}-top`} x1="0%" y1="0%" x2="100%" y2="100%">
              <stop offset="0%" stopColor="#8fd958" />
              <stop offset="100%" stopColor="#52a435" />
            </linearGradient>
            <linearGradient id={`${uid}-left`} x1="0%" y1="0%" x2="0%" y2="100%">
              <stop offset="0%" stopColor="#8d5e3c" />
              <stop offset="100%" stopColor="#654026" />
            </linearGradient>
            <linearGradient id={`${uid}-right`} x1="0%" y1="0%" x2="0%" y2="100%">
              <stop offset="0%" stopColor="#724a2e" />
              <stop offset="100%" stopColor="#4f311c" />
            </linearGradient>
          </defs>
          <polygon points="24,6 42,15 24,24 6,15" fill={`url(#${uid}-top)`} />
          <polygon points="6,15 24,24 24,42 6,33" fill={`url(#${uid}-left)`} />
          <polygon points="24,24 42,15 42,33 24,42" fill={`url(#${uid}-right)`} />
          <path d="M6,15 L24,24 L24,29 L19,26.5 L19,30 L14,27.5 L14,23.5 L10,21.5 L10,25 L6,23 Z" fill="#63b842" />
          <path d="M24,24 L42,15 L42,22.5 L38,24.5 L38,21.5 L33,24 L33,28 L29,30 L29,26.5 L24,29 Z" fill="#4f9b33" />
          <polygon points="24,6 42,15 24,24 6,15" fill="none" stroke="rgba(255,255,255,0.22)" strokeWidth="1" />
        </svg>
      );

    case 1: // Pickaxe — forged diamond pickaxe on slate badge
      return (
        <svg viewBox="0 0 48 48" width={size} height={size} className={`inst-icon-minecraft inst-icon-${idx}`} aria-hidden="true">
          <defs>
            <linearGradient id={`${uid}-bg`} x1="0%" y1="0%" x2="100%" y2="100%">
              <stop offset="0%" stopColor="#263142" />
              <stop offset="100%" stopColor="#141b26" />
            </linearGradient>
            <linearGradient id={`${uid}-head`} x1="0%" y1="0%" x2="100%" y2="100%">
              <stop offset="0%" stopColor="#7ff3ff" />
              <stop offset="55%" stopColor="#22c7dc" />
              <stop offset="100%" stopColor="#0f8ba3" />
            </linearGradient>
          </defs>
          <rect x="4" y="4" width="40" height="40" rx="11" fill={`url(#${uid}-bg)`} />
          <path d="M13 35 L29 19" stroke="#9b6a3e" strokeWidth="4.2" strokeLinecap="round" />
          <path d="M13 35 L29 19" stroke="#c58f58" strokeWidth="1.6" strokeLinecap="round" />
          <path
            d="M15.5 13 C23 11 31 13.5 35 17.5 C34.5 22.5 32.5 29.5 34.5 33 C30 30.5 28 24.5 27.5 20.5 C23.5 19.5 18.5 17.5 15.5 13 Z"
            fill={`url(#${uid}-head)`}
          />
          <circle cx="30" cy="18" r="2.2" fill="#e6fcff" />
        </svg>
      );

    case 2: // Sword — crystalline combat blade
      return (
        <svg viewBox="0 0 48 48" width={size} height={size} className={`inst-icon-minecraft inst-icon-${idx}`} aria-hidden="true">
          <defs>
            <linearGradient id={`${uid}-bg`} x1="0%" y1="0%" x2="100%" y2="100%">
              <stop offset="0%" stopColor="#2f1c2e" />
              <stop offset="100%" stopColor="#18121f" />
            </linearGradient>
            <linearGradient id={`${uid}-blade`} x1="15%" y1="15%" x2="85%" y2="85%">
              <stop offset="0%" stopColor="#aef8ff" />
              <stop offset="50%" stopColor="#35cfe3" />
              <stop offset="100%" stopColor="#128ba1" />
            </linearGradient>
          </defs>
          <rect x="4" y="4" width="40" height="40" rx="11" fill={`url(#${uid}-bg)`} />
          <polygon points="36.5,11.5 35,19 22,32 16,26 29,13" fill={`url(#${uid}-blade)`} />
          <line x1="34.5" y1="13.5" x2="19.5" y2="28.5" stroke="rgba(255,255,255,0.45)" strokeWidth="1.5" strokeLinecap="round" />
          <path d="M13 24 L24 35" stroke="#e4a948" strokeWidth="3.8" strokeLinecap="round" />
          <path d="M16.5 31.5 L11.5 36.5" stroke="#8a5a32" strokeWidth="4" strokeLinecap="round" />
          <circle cx="11.5" cy="36.5" r="2.5" fill="#f3c14b" />
        </svg>
      );

    case 3: // Compass — warm exploration dial
      return (
        <svg viewBox="0 0 48 48" width={size} height={size} className={`inst-icon-minecraft inst-icon-${idx}`} aria-hidden="true">
          <defs>
            <linearGradient id={`${uid}-rim`} x1="0%" y1="0%" x2="100%" y2="100%">
              <stop offset="0%" stopColor="#94a3b8" />
              <stop offset="100%" stopColor="#475569" />
            </linearGradient>
            <radialGradient id={`${uid}-face`} cx="40%" cy="35%" r="65%">
              <stop offset="0%" stopColor="#262c3a" />
              <stop offset="100%" stopColor="#12161f" />
            </radialGradient>
          </defs>
          <circle cx="24" cy="24" r="19" fill={`url(#${uid}-rim)`} />
          <circle cx="24" cy="24" r="14.5" fill={`url(#${uid}-face)`} />
          <polygon points="31,15 26,26 22,22" fill="#f05a32" />
          <polygon points="17,33 22,22 26,26" fill="#cbd5e1" />
          <circle cx="24" cy="24" r="2.2" fill="#f8fafc" />
        </svg>
      );

    case 4: // Apple — golden apple emblem
      return (
        <svg viewBox="0 0 48 48" width={size} height={size} className={`inst-icon-minecraft inst-icon-${idx}`} aria-hidden="true">
          <defs>
            <radialGradient id={`${uid}-gold`} cx="35%" cy="32%" r="68%">
              <stop offset="0%" stopColor="#fff099" />
              <stop offset="48%" stopColor="#f5bc33" />
              <stop offset="100%" stopColor="#b87309" />
            </radialGradient>
          </defs>
          <rect x="4" y="4" width="40" height="40" rx="11" fill="#231912" />
          <path d="M24 15 C24 11 26.5 8.5 29.5 8" stroke="#8b5a2b" strokeWidth="2.6" strokeLinecap="round" fill="none" />
          <path d="M24.5 13 C28 9.5 33 10.5 33.5 13.5 C30 15.5 26.5 15 24.5 13 Z" fill="#6ac445" />
          <path
            d="M24 16 C18 14 11.5 18 11.5 26 C11.5 34.5 17 39.5 21.5 39 C23 38.8 23.6 38 24 38 C24.4 38 25 38.8 26.5 39 C31 39.5 36.5 34.5 36.5 26 C36.5 18 30 14 24 16 Z"
            fill={`url(#${uid}-gold)`}
          />
          <ellipse cx="18.5" cy="22.5" rx="3" ry="5" transform="rotate(-18 18.5 22.5)" fill="rgba(255,255,255,0.42)" />
        </svg>
      );

    case 5: // Ender pearl — glowing abyssal orb
      return (
        <svg viewBox="0 0 48 48" width={size} height={size} className={`inst-icon-minecraft inst-icon-${idx}`} aria-hidden="true">
          <defs>
            <radialGradient id={`${uid}-orb`} cx="38%" cy="32%" r="68%">
              <stop offset="0%" stopColor="#94ffe8" />
              <stop offset="38%" stopColor="#1ca88f" />
              <stop offset="78%" stopColor="#094a44" />
              <stop offset="100%" stopColor="#041e1d" />
            </radialGradient>
          </defs>
          <circle cx="24" cy="24" r="19" fill={`url(#${uid}-orb)`} />
          <circle cx="24" cy="24" r="18.5" fill="none" stroke="rgba(148,255,232,0.35)" strokeWidth="1" />
          <ellipse cx="18" cy="17" rx="4.2" ry="2.6" transform="rotate(-32 18 17)" fill="rgba(255,255,255,0.55)" />
        </svg>
      );

    case 6: // Diamond — faceted gemstone
      return (
        <svg viewBox="0 0 48 48" width={size} height={size} className={`inst-icon-minecraft inst-icon-${idx}`} aria-hidden="true">
          <defs>
            <linearGradient id={`${uid}-gem`} x1="10%" y1="5%" x2="90%" y2="95%">
              <stop offset="0%" stopColor="#beffff" />
              <stop offset="45%" stopColor="#3ad8eb" />
              <stop offset="100%" stopColor="#0e7d99" />
            </linearGradient>
          </defs>
          <rect x="4" y="4" width="40" height="40" rx="11" fill="#12212d" />
          <polygon points="15,12 33,12 40,21 24,39 8,21" fill={`url(#${uid}-gem)`} />
          <polygon points="15,12 33,12 29,21 19,21" fill="#9cf7ff" opacity="0.7" />
          <polygon points="19,21 29,21 24,39" fill="#1eaec4" opacity="0.85" />
          <polygon points="15,12 33,12 40,21 24,39 8,21" fill="none" stroke="rgba(255,255,255,0.3)" strokeWidth="1" />
        </svg>
      );

    default: // Creeper — crisp modern emerald tile
      return (
        <svg viewBox="0 0 48 48" width={size} height={size} className={`inst-icon-minecraft inst-icon-${idx}`} aria-hidden="true">
          <defs>
            <linearGradient id={`${uid}-creeper`} x1="0%" y1="0%" x2="100%" y2="100%">
              <stop offset="0%" stopColor="#6ed459" />
              <stop offset="100%" stopColor="#35882a" />
            </linearGradient>
          </defs>
          <rect x="5" y="5" width="38" height="38" rx="9" fill={`url(#${uid}-creeper)`} />
          <rect x="12" y="13" width="8" height="8" rx="1.2" fill="#132110" />
          <rect x="28" y="13" width="8" height="8" rx="1.2" fill="#132110" />
          <path d="M20 21 H28 V26 H32 V36 H27 V31 H21 V36 H16 V26 H20 Z" fill="#132110" />
          <rect x="5" y="5" width="38" height="38" rx="9" fill="none" stroke="rgba(255,255,255,0.22)" strokeWidth="1" />
        </svg>
      );
  }
}

/**
 * Instance icons: always displays the player's uploaded instance photo if set,
 * otherwise renders a sharp, scalable custom SVG illustration.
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
    <span
      className={`inst-icon-svg-wrap ${className}`.trim()}
      style={{ width: size, height: size }}
      aria-hidden="true"
    >
      <VectorInstanceArt idx={idx} size={size} />
    </span>
  );
}
