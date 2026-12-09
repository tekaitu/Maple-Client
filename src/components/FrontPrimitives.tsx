import { useEffect, useLayoutEffect, useRef, useState, type KeyboardEvent as ReactKeyboardEvent, type ReactNode } from "react";
import { createPortal } from "react-dom";
import markUrl from "../assets/brand/maple-mark.png";
import { defaultSkinForModel } from "../core/defaultSkins";

export type FrontIconName =
  | "home"
  | "cube"
  | "shirt"
  | "users"
  | "settings"
  | "bell"
  | "chevron"
  | "play"
  | "download"
  | "sparkles"
  | "menu"
  | "arrow"
  | "check"
  | "moon"
  | "sun"
  | "folder"
  | "sliders"
  | "plus"
  | "clock"
  | "server"
  | "mods";

const paths: Record<FrontIconName, ReactNode> = {
  home: (
    <>
      <path d="m3.5 10 8.5-7 8.5 7" />
      <path d="M5.5 9v11h13V9M9.5 20v-6h5v6" />
    </>
  ),
  cube: (
    <>
      <path d="m12 2.8 8 4.5v9.4l-8 4.5-8-4.5V7.3Z" />
      <path d="m4.4 7.5 7.6 4.3 7.6-4.3M12 21v-9.2" />
    </>
  ),
  mods: (
    <>
      <rect x="4" y="4" width="7" height="7" rx="1.5" />
      <rect x="13" y="4" width="7" height="7" rx="1.5" />
      <rect x="4" y="13" width="7" height="7" rx="1.5" />
      <path d="M16.5 13v7M13 16.5h7" />
    </>
  ),
  server: (
    <>
      <rect x="3" y="4" width="18" height="7" rx="2" />
      <rect x="3" y="13" width="18" height="7" rx="2" />
      <path d="M7 7.5h.01M7 16.5h.01" />
    </>
  ),
  shirt: <path d="m8.3 3 3.7 2 3.7-2 5 3.6-2.8 4-2-1.1V21H8.1V9.5l-2 1.1-2.8-4Z" />,
  users: (
    <>
      <circle cx="9" cy="8" r="3.2" />
      <path d="M3.5 20v-1.6A5.5 5.5 0 0 1 9 13a5.5 5.5 0 0 1 5.5 5.4V20M15 5.3a3 3 0 0 1 0 5.7M17 13.7a5 5 0 0 1 3.5 4.7V20" />
    </>
  ),
  settings: (
    <>
      <circle cx="12" cy="12" r="3" />
      <path d="M19 15.1a1.7 1.7 0 0 0 .3 1.9l-2.3 2.3a1.7 1.7 0 0 0-2-.3 1.7 1.7 0 0 0-1 1.6V21h-4v-.4A1.7 1.7 0 0 0 9 19a1.7 1.7 0 0 0-2 .3L4.7 17a1.7 1.7 0 0 0 .3-2A1.7 1.7 0 0 0 3.4 14H3v-4h.4A1.7 1.7 0 0 0 5 9a1.7 1.7 0 0 0-.3-2L7 4.7a1.7 1.7 0 0 0 2 .3 1.7 1.7 0 0 0 1-1.6V3h4v.4A1.7 1.7 0 0 0 15 5a1.7 1.7 0 0 0 2-.3L19.3 7a1.7 1.7 0 0 0-.3 2 1.7 1.7 0 0 0 1.6 1h.4v4h-.4a1.7 1.7 0 0 0-1.6 1.1Z" />
    </>
  ),
  bell: (
    <>
      <path d="M18 8a6 6 0 0 0-12 0c0 7-3 7-3 7h18s-3 0-3-7M14.3 19a2.6 2.6 0 0 1-4.6 0" />
    </>
  ),
  chevron: <path d="m8.5 10 3.5 3.5 3.5-3.5" />,
  play: <path d="m8 5 11 7-11 7Z" />,
  download: <path d="M12 3v12m0 0 4-4m-4 4-4-4M5 20h14" />,
  sparkles: (
    <path d="m12 3 1 3.2L16 7.5l-3 1.2-1 3.3-1.1-3.3-3-1.2 3-1.3ZM18.5 13l.7 2.1 2.1.8-2.1.8-.7 2.3-.7-2.3-2.1-.8 2.1-.8Z" />
  ),
  menu: <path d="M4 7h16M4 12h16M4 17h16" />,
  arrow: <path d="M5 12h14m-5-5 5 5-5 5" />,
  check: <path d="m5 12 4 4L19 6" />,
  moon: <path d="M20 15.2A8.5 8.5 0 0 1 8.8 4a8.5 8.5 0 1 0 11.2 11.2Z" />,
  sun: (
    <>
      <circle cx="12" cy="12" r="3.5" />
      <path d="M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4" />
    </>
  ),
  folder: <path d="M3 6.5h7l2 2h9v10.5H3Z" />,
  sliders: (
    <>
      <path d="M4 7h10M18 7h2M4 17h2M10 17h10" />
      <circle cx="16" cy="7" r="2" />
      <circle cx="8" cy="17" r="2" />
    </>
  ),
  plus: <path d="M12 5v14M5 12h14" />,
  clock: (
    <>
      <circle cx="12" cy="12" r="9" />
      <path d="M12 7v5l3 2" />
    </>
  ),
};

export function FrontIcon({ name, size = 20 }: { name: FrontIconName; size?: number }) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.8"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
    >
      {paths[name]}
    </svg>
  );
}

export function LogoBox({ compact = false }: { compact?: boolean }) {
  return (
    <div className={`logo-wrap ${compact ? "logo-wrap--compact" : ""}`}>
      <img src={markUrl} alt="Maple Client" draggable={false} />
    </div>
  );
}

export function PixelHead({
  small = false,
  model = "Alex",
  skinUrl,
  label,
}: {
  small?: boolean;
  model?: "Steve" | "Alex";
  skinUrl?: string;
  label?: string;
}) {
  const texture = skinUrl ?? defaultSkinForModel(model === "Steve" ? "classic" : "slim").texture;
  return (
    <div
      className={`pixel-head ${small ? "pixel-head--small" : ""} ${model === "Steve" ? "pixel-head--steve" : "pixel-head--alex"}`}
      aria-label={label ?? `${model} player head`}
    >
      <span className="pixel-head-face" style={{ backgroundImage: `url(${texture})` }} />
      <span className="pixel-head-face pixel-head-hat" style={{ backgroundImage: `url(${texture})` }} />
    </div>
  );
}

export interface CustomSelectOption {
  value: string;
  label: string;
  note?: string;
}

interface CustomMenuBox {
  left: number;
  top: number;
  bottom: number | null;
  width: number;
}

export function CustomSelect({
  label,
  value,
  options,
  onChange,
  ariaLabel,
}: {
  label: string;
  value: string;
  options: CustomSelectOption[];
  onChange: (value: string) => void;
  ariaLabel?: string;
}) {
  const [open, setOpen] = useState(false);
  const [box, setBox] = useState<CustomMenuBox | null>(null);
  const [active, setActive] = useState(0);
  const trigger = useRef<HTMLButtonElement>(null);
  const menu = useRef<HTMLDivElement>(null);
  const selected = options.find((o) => o.value === value) ?? options[0];

  const computeBox = (): CustomMenuBox | null => {
    const el = trigger.current;
    if (!el) return null;
    const rect = el.getBoundingClientRect();
    const width = Math.max(rect.width || 0, 224);
    const estHeight = Math.min(Math.max(options.length, 1) * 38 + 14, 260);
    const spaceBelow = window.innerHeight - rect.bottom;
    const placeAbove = spaceBelow < estHeight + 12 && rect.top > spaceBelow;
    return {
      left: Math.max(8, Math.min(rect.left, window.innerWidth - width - 8)),
      top: rect.bottom + 7,
      bottom: placeAbove ? window.innerHeight - rect.top + 7 : null,
      width,
    };
  };

  const close = () => {
    setOpen(false);
    setBox(null);
  };

  const openMenu = () => {
    const nextBox = computeBox();
    if (!nextBox) return;
    setBox(nextBox);
    setActive(Math.max(0, options.findIndex((o) => o.value === value)));
    setOpen(true);
  };

  const pick = (next: string) => {
    close();
    trigger.current?.focus();
    if (next !== value) onChange(next);
  };

  useEffect(() => {
    if (!open) return;
    const follow = () => {
      const next = computeBox();
      if (next) setBox(next);
    };
    const onResize = () => close();
    window.addEventListener("resize", onResize);
    window.addEventListener("scroll", follow, true);
    return () => {
      window.removeEventListener("resize", onResize);
      window.removeEventListener("scroll", follow, true);
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open, options.length]);

  useLayoutEffect(() => {
    const list = menu.current;
    if (!open || !list) return;
    const row = list.querySelectorAll<HTMLElement>("button")[active];
    if (!row) return;
    if (row.offsetTop < list.scrollTop) list.scrollTop = row.offsetTop;
    else if (row.offsetTop + row.offsetHeight > list.scrollTop + list.clientHeight) {
      list.scrollTop = row.offsetTop + row.offsetHeight - list.clientHeight;
    }
  }, [active, open]);

  const onKeyDown = (event: ReactKeyboardEvent) => {
    if (!open) {
      if (event.key === "ArrowDown" || event.key === "ArrowUp") {
        event.preventDefault();
        openMenu();
      }
      return;
    }
    if (event.key === "Escape") {
      event.preventDefault();
      event.stopPropagation();
      close();
      trigger.current?.focus();
    } else if (event.key === "ArrowDown") {
      event.preventDefault();
      setActive((idx) => Math.min(options.length - 1, idx + 1));
    } else if (event.key === "ArrowUp") {
      event.preventDefault();
      setActive((idx) => Math.max(0, idx - 1));
    } else if (event.key === "Enter" || event.key === " ") {
      event.preventDefault();
      const option = options[active];
      if (option) pick(option.value);
    } else if (event.key === "Tab") {
      close();
    }
  };

  return (
    <div className={`custom-select ${open ? "is-open" : ""}`}>
      <span className="select-label">{label}</span>
      <button
        ref={trigger}
        className="select-trigger"
        type="button"
        aria-label={ariaLabel ?? label}
        aria-haspopup="listbox"
        aria-expanded={open}
        onKeyDown={onKeyDown}
        onClick={() => (open ? close() : openMenu())}
      >
        <span className="select-trigger-label">{selected?.label ?? value}</span>
        <FrontIcon name="chevron" size={16} />
      </button>
      {open &&
        box &&
        createPortal(
          <>
            <div className="select-scrim" onClick={close} aria-hidden="true" />
            <div
              ref={menu}
              className="select-menu"
              role="listbox"
              aria-label={ariaLabel ?? label}
              tabIndex={-1}
              style={{
                left: box.left,
                top: box.bottom === null ? box.top : undefined,
                bottom: box.bottom === null ? undefined : box.bottom,
                width: box.width,
              }}
              onKeyDown={onKeyDown}
            >
              {options.map((option, index) => {
                const isSelected = option.value === value;
                return (
                  <button
                    key={option.value}
                    type="button"
                    role="option"
                    aria-selected={isSelected}
                    className={`${isSelected ? "is-selected" : ""} ${index === active ? "is-active" : ""}`.trim()}
                    onMouseEnter={() => setActive(index)}
                    onClick={() => pick(option.value)}
                  >
                    <span className="select-option-label">{option.label}</span>
                    {option.note && <small className="select-option-note">{option.note}</small>}
                    {isSelected && <FrontIcon name="check" size={15} />}
                  </button>
                );
              })}
            </div>
          </>,
          document.body,
        )}
    </div>
  );
}

