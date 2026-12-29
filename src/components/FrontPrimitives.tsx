import {
  useCallback,
  useEffect,
  useLayoutEffect,
  useMemo,
  useRef,
  useState,
  type KeyboardEvent as ReactKeyboardEvent,
  type ReactNode,
} from "react";
import { createPortal } from "react-dom";
import markUrl from "../assets/brand/maple-mark.png";
import { defaultSkinForModel } from "../core/defaultSkins";
import {
  announceFloatingLayer,
  computeFloatingPosition,
  nextFloatingLayerId,
  subscribeFloatingLayer,
} from "../core/floating";

export type FrontIconName =
  | "home"
  | "cube"
  | "shirt"
  | "users"
  | "news"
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
  | "mods"
  | "more"
  | "chat"
  | "bag"
  | "external"
  | "pencil"
  | "search";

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
  more: (
    <>
      <circle cx="5" cy="12" r="1.1" />
      <circle cx="12" cy="12" r="1.1" />
      <circle cx="19" cy="12" r="1.1" />
    </>
  ),
  chat: (
    <>
      <path d="M20.5 11.5a8 8 0 0 1-8 7.5 9 9 0 0 1-3.4-.7L4 20l1.5-4.3a7.3 7.3 0 0 1-1.5-4.2A8 8 0 0 1 12.3 4a8 8 0 0 1 8.2 7.5Z" />
      <path d="M9 10.2h7M9 13.6h4.5" />
    </>
  ),
  bag: <path d="M5.5 8h13l1 12.5h-15ZM8.5 10.5V7a3.5 3.5 0 0 1 7 0v3.5" />,
  external: <path d="M9 5H5v14h14v-4M13.5 4H20v6.5M19.5 4.5 11 13" />,
  pencil: <path d="m4 20 1-4.5L16.2 4.3a1.7 1.7 0 0 1 2.4 0l1.1 1.1a1.7 1.7 0 0 1 0 2.4L8.5 19ZM14 6.5l3.5 3.5" />,
  search: (
    <>
      <circle cx="10.5" cy="10.5" r="6.5" />
      <path d="m15.5 15.5 5 5" />
    </>
  ),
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
  news: (
    <>
      <path d="M7 3.5h7l4 4V20a1.5 1.5 0 0 1-1.5 1.5h-9A1.5 1.5 0 0 1 6 20V5a1.5 1.5 0 0 1 1-1.5Z" />
      <path d="M14 3.5V8h4M9 12h6M9 15.5h6" />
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
  group?: string;
}

export interface CustomSelectAction {
  label: string;
  onClick: () => void;
  disabled?: boolean;
  busy?: boolean;
}

interface CustomMenuBox {
  left: number;
  top: number;
  maxHeight: number;
  width: number;
}

export function CustomSelect({
  label,
  value,
  options,
  onChange,
  ariaLabel,
  searchable,
  searchPlaceholder = "Filter instances…",
  footerActions = [],
}: {
  label: string;
  value: string;
  options: CustomSelectOption[];
  onChange: (value: string) => void;
  ariaLabel?: string;
  searchable?: boolean;
  searchPlaceholder?: string;
  footerActions?: CustomSelectAction[];
}) {
  const layerId = useMemo(() => nextFloatingLayerId("custom-select"), []);
  const [open, setOpen] = useState(false);
  const [box, setBox] = useState<CustomMenuBox | null>(null);
  const [active, setActive] = useState(0);
  const [filterText, setFilterText] = useState("");
  const trigger = useRef<HTMLButtonElement>(null);
  const menu = useRef<HTMLDivElement>(null);
  const searchInput = useRef<HTMLInputElement>(null);
  const showSearch = searchable ?? options.length > 8;

  const optionByValue = useMemo(() => {
    const map = new Map<string, CustomSelectOption>();
    for (const opt of options) map.set(opt.value, opt);
    return map;
  }, [options]);

  const selected = optionByValue.get(value) ?? options[0];

  const filteredOptions = useMemo(() => {
    const q = filterText.trim().toLowerCase();
    if (!q) return options;
    return options.filter(
      (opt) =>
        opt.label.toLowerCase().includes(q) ||
        (opt.note && opt.note.toLowerCase().includes(q)) ||
        (opt.group && opt.group.toLowerCase().includes(q)),
    );
  }, [options, filterText]);

  const computeBox = useCallback((): CustomMenuBox | null => {
    const el = trigger.current;
    if (!el) return null;
    const rect = el.getBoundingClientRect();
    const width = Math.max(rect.width || 0, 248);
    const estHeight = Math.min(
      Math.max(options.length, 1) * 38 + (showSearch ? 52 : 14) + footerActions.length * 42,
      376,
    );
    const pos = computeFloatingPosition({
      anchor: { left: rect.left, right: rect.right, top: rect.top, bottom: rect.bottom, width: rect.width },
      menuWidth: width,
      estimatedHeight: estHeight,
      viewportWidth: window.innerWidth,
      viewportHeight: window.innerHeight,
      align: "start",
      gap: 7,
      margin: 8,
      maxMenuHeight: 376,
    });
    return {
      left: pos.left,
      top: pos.top,
      maxHeight: pos.maxHeight,
      width: Math.min(width, window.innerWidth - 16),
    };
  }, [options.length, showSearch, footerActions.length]);

  const close = useCallback(() => {
    setOpen(false);
    setBox(null);
    setFilterText("");
  }, []);

  const openMenu = () => {
    const nextBox = computeBox();
    if (!nextBox) return;
    announceFloatingLayer(layerId);
    setFilterText("");
    setBox(nextBox);
    setActive(Math.max(0, options.findIndex((o) => o.value === value)));
    setOpen(true);
  };

  useEffect(() => {
    if (!open) return;
    return subscribeFloatingLayer((opened) => {
      if (opened !== layerId) close();
    });
  }, [open, layerId, close]);

  const pick = (next: string) => {
    close();
    trigger.current?.focus();
    if (next !== value) onChange(next);
  };

  useEffect(() => {
    if (!open) return;
    let rafId = 0;
    const follow = (event: Event) => {
      if (menu.current && event.target instanceof Node && menu.current.contains(event.target)) {
        return;
      }
      if (rafId) return;
      rafId = window.requestAnimationFrame(() => {
        rafId = 0;
        const next = computeBox();
        if (!next) return;
        setBox((prev) => {
          if (
            prev &&
            Math.abs(prev.left - next.left) < 0.5 &&
            Math.abs(prev.top - next.top) < 0.5 &&
            Math.abs(prev.maxHeight - next.maxHeight) < 0.5 &&
            Math.abs(prev.width - next.width) < 0.5
          ) {
            return prev;
          }
          return next;
        });
      });
    };
    const onResize = () => close();
    window.addEventListener("resize", onResize);
    window.addEventListener("scroll", follow, { capture: true, passive: true });
    return () => {
      if (rafId) window.cancelAnimationFrame(rafId);
      window.removeEventListener("resize", onResize);
      window.removeEventListener("scroll", follow, { capture: true });
    };
  }, [open, computeBox, close]);

  useEffect(() => {
    if (open && showSearch) {
      window.requestAnimationFrame(() => searchInput.current?.focus());
    }
  }, [open, showSearch]);

  useEffect(() => {
    setActive((prev) => {
      if (filteredOptions.length === 0) return 0;
      return Math.min(prev, filteredOptions.length - 1);
    });
  }, [filteredOptions.length]);

  useLayoutEffect(() => {
    const list = menu.current?.querySelector<HTMLElement>(".select-menu-options");
    if (!open || !list) return;
    const row = list.querySelectorAll<HTMLElement>('button[role="option"]')[active];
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
    if (event.target instanceof HTMLElement && event.target.closest(".select-menu-actions")) {
      if (event.key === "Tab") close();
      return;
    }
    if (event.key === "Escape") {
      event.preventDefault();
      event.stopPropagation();
      close();
      trigger.current?.focus();
    } else if (event.key === "ArrowDown") {
      event.preventDefault();
      setActive((idx) => Math.min(Math.max(0, filteredOptions.length - 1), idx + 1));
    } else if (event.key === "ArrowUp") {
      event.preventDefault();
      setActive((idx) => Math.max(0, idx - 1));
    } else if (event.key === "Home") {
      event.preventDefault();
      setActive(0);
    } else if (event.key === "End") {
      event.preventDefault();
      setActive(Math.max(0, filteredOptions.length - 1));
    } else if (event.key === "Enter" || (event.key === " " && document.activeElement !== searchInput.current)) {
      event.preventDefault();
      const option = filteredOptions[active];
      if (option) pick(option.value);
    } else if (event.key === "Tab") {
      close();
    }
  };

  let lastGroup: string | undefined;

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
              role="group"
              aria-label={ariaLabel ?? label}
              tabIndex={-1}
              style={{
                left: box.left,
                top: box.top,
                maxHeight: box.maxHeight,
                width: box.width,
              }}
              onKeyDown={onKeyDown}
            >
              {showSearch && (
                <div className="select-menu-search">
                  <input
                    ref={searchInput}
                    type="text"
                    value={filterText}
                    placeholder={searchPlaceholder}
                    aria-label={searchPlaceholder}
                    onChange={(e) => {
                      setFilterText(e.target.value);
                      setActive(0);
                    }}
                  />
                </div>
              )}
              <div className="select-menu-options" role="listbox" aria-label={ariaLabel ?? label}>
                {filteredOptions.length === 0 ? (
                  <div className="select-menu-empty">No matching instances or versions</div>
                ) : (
                  filteredOptions.map((option, index) => {
                    const isSelected = option.value === value;
                    const showGroup = option.group && option.group !== lastGroup;
                    if (option.group) lastGroup = option.group;
                    return (
                      <div key={option.value} className="select-option-wrap">
                        {showGroup && (
                          <div className="select-menu-group" aria-hidden="true">
                            {option.group}
                          </div>
                        )}
                        <button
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
                      </div>
                    );
                  })
                )}
              </div>
              {footerActions.length > 0 && (
                <div className="select-menu-actions">
                  {footerActions.map((action) => (
                    <button
                      key={action.label}
                      type="button"
                      className="select-menu-action"
                      disabled={action.disabled || action.busy}
                      aria-busy={action.busy || undefined}
                      onClick={() => {
                        close();
                        trigger.current?.focus();
                        action.onClick();
                      }}
                    >
                      <FrontIcon name={action.busy ? "clock" : "check"} size={15} />
                      <span>{action.busy ? `${action.label}…` : action.label}</span>
                    </button>
                  ))}
                </div>
              )}
            </div>
          </>,
          document.body,
        )}
    </div>
  );
}

