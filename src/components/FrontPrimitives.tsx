import { Icon } from "./Icon";
import {
  useCallback,
  useEffect,
  useLayoutEffect,
  useMemo,
  useRef,
  useState,
  type KeyboardEvent as ReactKeyboardEvent,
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
      align: "end",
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
        <Icon name="chevron_down" size={16} />
      </button>
      {open &&
        box &&
        createPortal(
          <>
            <div className="select-scrim" onClick={close} aria-hidden="true" />
            <div
              ref={menu}
              className="select-menu float-menu glass"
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
                          {isSelected && <Icon name="check" size={16} />}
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
                      <Icon name={action.busy ? "clock" : "refresh"} size={16} />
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

