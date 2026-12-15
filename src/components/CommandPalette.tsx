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
  ShieldIcon,
  ShirtIcon,
  UserIcon,
  UsersIcon,
} from "./Icons";
import type { AppData } from "../hooks/useAppData";
import { useTranslation } from "../i18n";

interface PaletteItem {
  id: string;
  group: string;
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
  const { t, dir } = useTranslation();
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
        title: t("nav.home"),
        subtitle: t("home.heroSubtitle"),
        keywords: "home launch play",
        icon: <HomeIcon />,
        run: () => onNavigate("home"),
      },
      {
        id: "page-versions",
        group: "Pages",
        title: t("versions.title"),
        subtitle: t("versions.subtitle"),
        keywords: "versions library instances fabric vanilla optifine",
        icon: <CubeIcon />,
        run: () => onNavigate("versions"),
      },
      {
        id: "page-mods",
        group: "Pages",
        title: t("mods.manageTitle"),
        subtitle: t("mods.subtitle"),
        keywords: "mods modpacks installed",
        icon: <ModsIcon />,
        run: () => onNavigate("mods"),
      },
      {
        id: "page-browse",
        group: "Pages",
        title: t("mods.browseTitle"),
        subtitle: t("mods.subtitle"),
        keywords: "browse search download mods shaders resource packs",
        icon: <SearchIcon />,
        run: () => onNavigate("browse"),
      },
      {
        id: "page-servers",
        group: "Pages",
        title: t("servers.title"),
        subtitle: t("servers.subtitle"),
        keywords: "servers multiplayer ping ip join",
        icon: <ServerIcon />,
        run: () => onNavigate("servers"),
      },
      {
        id: "page-friends",
        group: "Pages",
        title: t("friends.pageTitle"),
        subtitle: t("friends.pageSubtitle"),
        keywords: "friends chat dm messages requests social online",
        icon: <UsersIcon />,
        run: () => onNavigate("friends"),
      },
      {
        id: "page-skins",
        group: "Pages",
        title: t("skins.title"),
        subtitle: t("skins.subtitle"),
        keywords: "skins capes 3d character",
        icon: <ShirtIcon />,
        run: () => onNavigate("skins"),
      },
      {
        id: "page-accounts",
        group: "Pages",
        title: t("accounts.title"),
        subtitle: t("accounts.subtitle"),
        keywords: "accounts microsoft login uuid offline",
        icon: <UserIcon />,
        run: () => onNavigate("accounts"),
      },
      {
        id: "page-diagnostics",
        group: "Pages",
        title: t("diagnostics.title"),
        subtitle: t("diagnostics.subtitle"),
        keywords: "diagnostics system cpu ram java report",
        icon: <DiagnosticsIcon />,
        run: () => onNavigate("diagnostics"),
      },
      {
        id: "page-about",
        group: "Pages",
        title: t("about.title"),
        subtitle: t("about.subtitle"),
        keywords: "about version license credits",
        icon: <InfoIcon />,
        run: () => onNavigate("about"),
      },
      {
        id: "page-support",
        group: "Pages",
        title: t("support.title"),
        subtitle: t("support.subtitle"),
        keywords: "support help bug crash report ticket",
        icon: <ShieldIcon />,
        run: () => onNavigate("settings", "support"),
      },
    ];

    const settingsTabs: Array<{ id: string; title: string; subtitle: string; keywords: string }> = [
      { id: "general", title: `${t("settings.title")}: ${t("settings.tabs.general")}`, subtitle: t("settings.general.languageDescription"), keywords: "general language community" },
      { id: "appearance", title: `${t("settings.title")}: ${t("settings.tabs.appearance")}`, subtitle: t("settings.appearance.description"), keywords: "theme dark light colorful motion" },
      { id: "minecraft", title: `${t("settings.title")}: ${t("settings.tabs.minecraft")}`, subtitle: "Minecraft version & Fabric", keywords: "version loader default" },
      { id: "memory", title: `${t("settings.title")}: ${t("settings.tabs.memory")}`, subtitle: "RAM", keywords: "ram memory mb gb" },
      { id: "performance", title: `${t("settings.title")}: ${t("settings.tabs.performance")}`, subtitle: "Java & JVM", keywords: "java jdk jvm flags gc" },
      { id: "folder", title: `${t("settings.title")}: ${t("settings.tabs.folder")}`, subtitle: "Game directory", keywords: "folder path directory" },
      { id: "launch", title: `${t("settings.title")}: ${t("settings.tabs.launch")}`, subtitle: "Window & offline defaults", keywords: "resolution window width height offline" },
      { id: "keybinds", title: `${t("settings.title")}: ${t("settings.tabs.keybinds")}`, subtitle: "Keyboard shortcuts", keywords: "shortcuts keys hotkeys" },
      { id: "updates", title: `${t("settings.title")}: ${t("settings.tabs.updates")}`, subtitle: "Maple Client updates", keywords: "updates release version" },
      { id: "discord", title: `${t("settings.title")}: ${t("settings.tabs.discord")}`, subtitle: "Discord Rich Presence", keywords: "discord presence rpc" },
      { id: "support", title: `${t("settings.title")}: ${t("settings.tabs.support")}`, subtitle: t("support.subtitle"), keywords: "support ticket help contact" },
    ];

    const settingsItems: PaletteItem[] = settingsTabs.map((s) => ({
      id: `settings-${s.id}`,
      group: t("settings.title"),
      title: s.title,
      subtitle: s.subtitle,
      keywords: `settings ${s.keywords}`,
      icon: <SettingsIcon />,
      run: () => onNavigate("settings", s.id),
    }));

    const instanceItems: PaletteItem[] = instances.map((inst) => ({
      id: `inst-${inst.id}`,
      group: t("nav.library"),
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
        title: t("settings.general.rescanJava"),
        subtitle: t("diagnostics.subtitle"),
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
        title: t("settings.tabs.updates"),
        subtitle: t("settings.title"),
        keywords: "update check release",
        icon: <SettingsIcon />,
        run: () => onNavigate("settings", "updates"),
      },
    ];

    return [...pages, ...instanceItems, ...settingsItems, ...actions];
  }, [data, instances, onNavigate, t]);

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
      dir={dir}
      role="presentation"
      onClick={(e) => {
        if (e.target === e.currentTarget) onClose();
      }}
    >
      <div className="cmdk" role="dialog" aria-modal="true" aria-label={t("dialogs.commandPaletteTitle")}>
        <div className="cmdk-input-row">
          <SearchIcon />
          <input
            ref={inputRef}
            type="text"
            aria-label={t("dialogs.commandPalettePlaceholder")}
            placeholder={t("dialogs.commandPalettePlaceholder")}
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
              aria-label={t("common.clear")}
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

        <div className="cmdk-list" role="listbox" aria-label={t("dialogs.commandPaletteTitle")}>
          {filtered.length === 0 ? (
            <div className="cmdk-empty">
              <p className="muted small">{t("dialogs.commandPaletteEmpty")}</p>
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
            <kbd>↑</kbd> <kbd>↓</kbd>
          </span>
          <span>
            <kbd>Enter</kbd>
          </span>
          <span>
            <kbd>Ctrl</kbd>+<kbd>K</kbd>
          </span>
        </footer>
      </div>
    </div>,
    document.body,
  );
}
