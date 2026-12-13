import { useEffect, useMemo, useRef, useState } from "react";
import { createPortal } from "react-dom";
import type { InstanceView } from "../api/types";
import type { PageId } from "./Navigation";
import {
  CloseIcon,
  CubeIcon,
  DiagnosticsIcon,
  HomeIcon,
  InfoIcon,
  LibraryIcon,
  ModsIcon,
  SearchIcon,
  ServerIcon,
  SettingsIcon,
  ShirtIcon,
  UserIcon,
  UsersIcon,
} from "./Icons";
import type { AppData } from "../hooks/useAppData";

interface PaletteItem {
  id: string;
  group: "Pages" | "Instances" | "Settings" | "Actions";
  title: string;
  subtitle: string;
  keywords: string;
  icon: JSX.Element;
  run: () => void;
}

export function CommandPalette({
  open,
  onClose,
  onNavigate,
  data,
}: {
  open: boolean;
  onClose: () => void;
  onNavigate: (page: PageId, section?: string) => void;
  data: AppData;
}) {
  const [query, setQuery] = useState("");
  const [activeIndex, setActiveIndex] = useState(0);
  const inputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    if (!open) return;
    setQuery("");
    setActiveIndex(0);
    const id = window.requestAnimationFrame(() => inputRef.current?.focus());
    return () => window.cancelAnimationFrame(id);
  }, [open]);

  const instances: InstanceView[] =
    data.instances.status === "ready" ? data.instances.data : [];

  const items = useMemo<PaletteItem[]>(() => {
    const pages: PaletteItem[] = [
      {
        id: "page-home",
        group: "Pages",
        title: "Play",
        subtitle: "Home launchpad and active setup",
        keywords: "home launch play",
        icon: <HomeIcon />,
        run: () => onNavigate("home"),
      },
      {
        id: "page-versions",
        group: "Pages",
        title: "Versions & Instances",
        subtitle: "Install releases and manage instances",
        keywords: "versions library instances fabric vanilla optifine",
        icon: <CubeIcon />,
        run: () => onNavigate("versions"),
      },
      {
        id: "page-mods",
        group: "Pages",
        title: "Mod manager",
        subtitle: "Toggle, update, and organize installed mods",
        keywords: "mods modpacks installed",
        icon: <ModsIcon />,
        run: () => onNavigate("mods"),
      },
      {
        id: "page-browse",
        group: "Pages",
        title: "Browse mods, packs & shaders",
        subtitle: "Search Modrinth mods, packs, and shaders",
        keywords: "browse search download mods shaders resource packs",
        icon: <SearchIcon />,
        run: () => onNavigate("browse"),
      },
      {
        id: "page-servers",
        group: "Pages",
        title: "Servers",
        subtitle: "Partnered servers and direct connect",
        keywords: "servers multiplayer ping ip join",
        icon: <ServerIcon />,
        run: () => onNavigate("servers"),
      },
      {
        id: "page-social",
        group: "Pages",
        title: "Friends & Chat",
        subtitle: "Manage Maple friends, player profiles, and 1-to-1 DMs",
        keywords: "friends social chat dm requests presence profile",
        icon: <UsersIcon />,
        run: () => onNavigate("social"),
      },
      {
        id: "page-skins",
        group: "Pages",
        title: "Skins & Capes",
        subtitle: "3D character studio and skin library",
        keywords: "skins capes 3d character",
        icon: <ShirtIcon />,
        run: () => onNavigate("skins"),
      },
      {
        id: "page-accounts",
        group: "Pages",
        title: "Accounts",
        subtitle: "Microsoft accounts and offline play",
        keywords: "accounts microsoft login uuid offline",
        icon: <UserIcon />,
        run: () => onNavigate("accounts"),
      },
      {
        id: "page-diagnostics",
        group: "Pages",
        title: "Diagnostics",
        subtitle: "Live hardware, Java scan, and system report",
        keywords: "diagnostics system cpu ram java report",
        icon: <DiagnosticsIcon />,
        run: () => onNavigate("diagnostics"),
      },
      {
        id: "page-about",
        group: "Pages",
        title: "About Maple Client",
        subtitle: "Build info, credits, and license",
        keywords: "about version license credits",
        icon: <InfoIcon />,
        run: () => onNavigate("about"),
      },
    ];

    const settingsTabs: Array<{ id: string; title: string; subtitle: string; keywords: string }> = [
      { id: "general", title: "Settings: General", subtitle: "Community links and settings path", keywords: "general community" },
      { id: "appearance", title: "Settings: Appearance", subtitle: "Theme, motion, and preview rotation", keywords: "theme dark light colorful motion" },
      { id: "minecraft", title: "Settings: Minecraft", subtitle: "Default game version and loader", keywords: "version loader default" },
      { id: "memory", title: "Settings: Memory and RAM", subtitle: "RAM allocation slider and presets", keywords: "ram memory mb gb" },
      { id: "performance", title: "Settings: Performance & Java", subtitle: "Java runtime detection and JVM flags", keywords: "java jdk jvm flags gc" },
      { id: "folder", title: "Settings: Game directory", subtitle: "Where game data and instances live", keywords: "folder path directory" },
      { id: "launch", title: "Settings: Launch settings", subtitle: "Window resolution and offline defaults", keywords: "resolution window width height offline" },
      { id: "keybinds", title: "Settings: Keybinds", subtitle: "Keyboard navigation shortcuts", keywords: "shortcuts keys hotkeys" },
      { id: "updates", title: "Settings: Updates", subtitle: "Check for newer Maple Client releases", keywords: "updates release version" },
      { id: "discord", title: "Settings: Discord", subtitle: "Discord Rich Presence integration", keywords: "discord presence rpc" },
    ];

    const settingsItems: PaletteItem[] = settingsTabs.map((s) => ({
      id: `settings-${s.id}`,
      group: "Settings",
      title: s.title,
      subtitle: s.subtitle,
      keywords: `settings ${s.keywords}`,
      icon: <SettingsIcon />,
      run: () => onNavigate("settings", s.id),
    }));

    const instanceItems: PaletteItem[] = instances.map((inst) => ({
      id: `inst-${inst.id}`,
      group: "Instances",
      title: inst.name,
      subtitle: `${inst.minecraft} · ${inst.loader === "fabric" ? "Fabric" : "Vanilla"} · ${inst.modCount} ${inst.modCount === 1 ? "mod" : "mods"}`,
      keywords: `instance switch select ${inst.minecraft} ${inst.loader}`,
      icon: <LibraryIcon />,
      run: () => {
        data.selection.selectInstance(inst);
        onNavigate("home");
      },
    }));

    const actions: PaletteItem[] = [
      {
        id: "action-rescan-java",
        group: "Actions",
        title: "Re-scan Java runtimes",
        subtitle: "Detect Java installations again on this PC",
        keywords: "java scan detect refresh",
        icon: <DiagnosticsIcon />,
        run: () => {
          data.reloadJava();
          onNavigate("diagnostics");
        },
      },
      {
        id: "action-check-updates",
        group: "Actions",
        title: "Check for Maple updates",
        subtitle: "Open Updates in Settings",
        keywords: "update check release",
        icon: <SettingsIcon />,
        run: () => onNavigate("settings", "updates"),
      },
    ];

    return [...pages, ...instanceItems, ...settingsItems, ...actions];
  }, [data, instances, onNavigate]);

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return items.slice(0, 14);
    return items.filter(
      (item) =>
        item.title.toLowerCase().includes(q) ||
        item.subtitle.toLowerCase().includes(q) ||
        item.keywords.toLowerCase().includes(q),
    );
  }, [items, query]);

  useEffect(() => {
    setActiveIndex((idx) => (filtered.length === 0 ? 0 : Math.min(idx, filtered.length - 1)));
  }, [filtered.length]);

  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") {
        e.preventDefault();
        onClose();
      } else if (e.key === "ArrowDown") {
        e.preventDefault();
        setActiveIndex((i) => (filtered.length > 0 ? (i + 1) % filtered.length : 0));
      } else if (e.key === "ArrowUp") {
        e.preventDefault();
        setActiveIndex((i) => (filtered.length > 0 ? (i - 1 + filtered.length) % filtered.length : 0));
      } else if (e.key === "Enter" && filtered[activeIndex]) {
        e.preventDefault();
        filtered[activeIndex].run();
        onClose();
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [open, filtered, activeIndex, onClose]);

  if (!open) return null;

  return createPortal(
    <div
      className="modal-backdrop cmdk-backdrop"
      role="presentation"
      onClick={(e) => {
        if (e.target === e.currentTarget) onClose();
      }}
    >
      <div className="cmdk" role="dialog" aria-modal="true" aria-label="Quick jump">
        <div className="cmdk-input-row">
          <SearchIcon />
          <input
            ref={inputRef}
            type="text"
            aria-label="Search pages, instances, and settings"
            placeholder="Jump to a page, instance, or setting…"
            value={query}
            onChange={(e) => {
              setQuery(e.target.value);
              setActiveIndex(0);
            }}
          />
          {query && (
            <button
              type="button"
              className="icon-btn"
              aria-label="Clear quick jump search"
              onClick={() => {
                setQuery("");
                inputRef.current?.focus();
              }}
            >
              <CloseIcon />
            </button>
          )}
          <kbd className="cmdk-kbd">Esc</kbd>
        </div>

        <div className="cmdk-list" role="listbox" aria-label="Quick jump results">
          {filtered.length === 0 ? (
            <div className="cmdk-empty">
              <p className="muted small">No matching page, instance, or setting for &ldquo;{query}&rdquo;.</p>
            </div>
          ) : (
            filtered.map((item, idx) => {
              const active = idx === activeIndex;
              return (
                <button
                  key={item.id}
                  type="button"
                  role="option"
                  aria-selected={active}
                  className={`cmdk-item ${active ? "is-active" : ""}`}
                  onMouseEnter={() => setActiveIndex(idx)}
                  onClick={() => {
                    item.run();
                    onClose();
                  }}
                >
                  <span className="cmdk-item-icon" aria-hidden="true">
                    {item.icon}
                  </span>
                  <span className="cmdk-item-text">
                    <strong>{item.title}</strong>
                    <small>{item.subtitle}</small>
                  </span>
                  <span className="cmdk-item-group">{item.group}</span>
                </button>
              );
            })
          )}
        </div>

        <footer className="cmdk-foot">
          <span>
            <kbd>↑</kbd> <kbd>↓</kbd> navigate
          </span>
          <span>
            <kbd>Enter</kbd> open
          </span>
          <span>
            <kbd>Ctrl</kbd>+<kbd>K</kbd> toggle
          </span>
        </footer>
      </div>
    </div>,
    document.body,
  );
}
