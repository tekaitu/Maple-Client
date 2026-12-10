import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { CheckIcon, ChevronDownIcon } from "./Icons";

export interface SelectOption {
  value: string;
  label: string;
  /** A quiet right-hand note, such as the Minecraft version of an instance. */
  note?: string;
}

interface MenuBox {
  left: number;
  top: number;
  bottom: number | null;
  width: number;
}

/**
 * A dropdown drawn by the launcher.
 *
 * A native `<select>` opens the operating system's own list, which ignores the
 * app's surfaces, radii and type. This one opens a `listbox` of real buttons in
 * the portal layer, so what drops out of a control looks like the window it
 * came from. It stays reachable from the keyboard: arrows move, Enter picks,
 * Escape and a click outside close it.
 */
export function Select({
  value,
  options,
  onChange,
  ariaLabel,
  label,
  disabled = false,
  title,
  className = "",
  align = "start",
  id,
}: {
  value: string;
  options: SelectOption[];
  onChange: (next: string) => void;
  /** The accessible name; `label` is only the small word printed in front. */
  ariaLabel: string;
  label?: string;
  disabled?: boolean;
  title?: string;
  /** Extra classes for the wrapper, e.g. `is-locked`. */
  className?: string;
  align?: "start" | "end";
  /** Lets a `<label htmlFor>` name the control. */
  id?: string;
}) {
  const [open, setOpen] = useState(false);
  const [box, setBox] = useState<MenuBox | null>(null);
  const [active, setActive] = useState(0);
  const button = useRef<HTMLButtonElement>(null);
  const menu = useRef<HTMLDivElement>(null);

  const current = useMemo(
    () => options.find((option) => option.value === value) ?? options[0],
    [options, value],
  );

  const close = useCallback(() => {
    setOpen(false);
    setBox(null);
  }, []);

  const openMenu = () => {
    if (disabled || !button.current) return;
    const rect = button.current.getBoundingClientRect();
    const width = Math.max(rect.width, 196);
    const height = Math.min(options.length * 38 + 12, 320);
    const below = window.innerHeight - rect.bottom;
    const placeAbove = below < height + 12 && rect.top > below;
    setBox({
      left: align === "end" ? rect.right - width : rect.left,
      top: rect.bottom + 6,
      bottom: placeAbove ? window.innerHeight - rect.top + 6 : null,
      width,
    });
    setActive(Math.max(0, options.findIndex((option) => option.value === value)));
    setOpen(true);
  };

  // The list is placed against the window, so it stays on its control while the
  // page scrolls, ignores scrolling inside the menu itself, and closes on resize.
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
        const rect = button.current?.getBoundingClientRect();
        if (!rect) return;
        const width = Math.max(rect.width, 196);
        const rawLeft = align === "end" ? rect.right - width : rect.left;
        const nextLeft = Math.max(8, Math.min(rawLeft, window.innerWidth - width - 8));
        const nextTop = rect.bottom + 6;
        setBox((prev) => {
          if (!prev) return prev;
          const nextBottom = prev.bottom === null ? null : window.innerHeight - rect.top + 6;
          if (
            Math.abs(prev.left - nextLeft) < 0.5 &&
            Math.abs(prev.top - nextTop) < 0.5 &&
            prev.bottom === nextBottom &&
            Math.abs(prev.width - width) < 0.5
          ) {
            return prev;
          }
          return { ...prev, left: nextLeft, top: nextTop, bottom: nextBottom, width };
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
  }, [open, align, close]);

  // Keep the moving highlight inside the list. Scrolling the list itself, rather
  // than asking the page to reveal the row, keeps the page where it was.
  useLayoutEffect(() => {
    const list = menu.current;
    if (!open || !list) return;
    const row = list.querySelectorAll<HTMLElement>(".sel-item")[active];
    if (!row) return;
    if (row.offsetTop < list.scrollTop) list.scrollTop = row.offsetTop;
    else if (row.offsetTop + row.offsetHeight > list.scrollTop + list.clientHeight)
      list.scrollTop = row.offsetTop + row.offsetHeight - list.clientHeight;
  }, [active, open]);

  const pick = (next: string) => {
    close();
    button.current?.focus();
    if (next !== value) onChange(next);
  };

  const onKeyDown = (event: React.KeyboardEvent) => {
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
      return;
    }
    if (event.key === "ArrowDown") {
      event.preventDefault();
      setActive((index) => Math.min(options.length - 1, index + 1));
    } else if (event.key === "ArrowUp") {
      event.preventDefault();
      setActive((index) => Math.max(0, index - 1));
    } else if (event.key === "Home") {
      event.preventDefault();
      setActive(0);
    } else if (event.key === "End") {
      event.preventDefault();
      setActive(Math.max(0, options.length - 1));
    } else if (event.key === "Enter" || event.key === " ") {
      event.preventDefault();
      const option = options[active];
      if (option) pick(option.value);
    } else if (event.key === "Tab") {
      close();
    }
  };

  return (
    <div className={`sel ${open ? "is-open" : ""} ${className}`.trim()}>
      {label && <span className="sel-label">{label}</span>}
      <button
        ref={button}
        id={id}
        type="button"
        className="sel-btn"
        aria-label={ariaLabel}
        aria-haspopup="listbox"
        aria-expanded={open}
        disabled={disabled}
        title={title}
        onKeyDown={onKeyDown}
        onClick={() => (open ? close() : openMenu())}
      >
        <span className="sel-value">{current?.label ?? ""}</span>
        <ChevronDownIcon />
      </button>

      {open &&
        box &&
        createPortal(
          <>
            <div className="sel-scrim" onClick={close} aria-hidden="true" />
            <div
              ref={menu}
              className="sel-menu"
              role="listbox"
              aria-label={ariaLabel}
              tabIndex={-1}
              style={{
                left: Math.max(8, Math.min(box.left, window.innerWidth - box.width - 8)),
                top: box.bottom === null ? box.top : undefined,
                bottom: box.bottom === null ? undefined : box.bottom,
                width: box.width,
              }}
              onKeyDown={onKeyDown}
            >
              {options.map((option, index) => {
                const on = option.value === value;
                return (
                  <button
                    key={option.value}
                    type="button"
                    role="option"
                    aria-selected={on}
                    className={`sel-item ${on ? "is-on" : ""} ${index === active ? "is-active" : ""}`.trim()}
                    onMouseEnter={() => setActive(index)}
                    onClick={() => pick(option.value)}
                  >
                    <span className="sel-item-label">{option.label}</span>
                    {option.note && <small className="sel-item-note">{option.note}</small>}
                    {on && <CheckIcon />}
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
