import { useEffect, useMemo, useRef, useState } from "react";
import { createPortal } from "react-dom";
import type { InstanceView } from "../api/types";
import { PRESET_CATEGORY_LABEL, markPresetUsed, resolvePresetForInstance, usePlayPresets } from "../core/playPresets";
import { useInstanceSnapshots } from "../core/snapshots";
import { useInstanceMetaMap } from "../core/instanceMeta";
import type { PageId } from "./Navigation";
import { Icon } from "./Icon";
import { usePartnerServers } from "../hooks/usePartnerServers";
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
  const listRef = useRef<HTMLDivElement>(null);

  const playPresets = usePlayPresets();
  const snapshots = useInstanceSnapshots();
  const metaMap = useInstanceMetaMap();
  const { servers: partnerServers } = usePartnerServers(open);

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
        group: t("ecosystem.palette.groupPages"),
        title: t("nav.home"),
        subtitle: t("home.heroSubtitle"),
        keywords: "home launch play presets insights",
        icon: <Icon name="home" />,
        run: () => onNavigate("home"),
      },
      {
        id: "page-versions",
        group: "Pages",
        title: t("versions.title"),
        subtitle: t("versions.subtitle"),
        keywords: "versions library instances fabric vanilla optifine snapshots share codes",
        icon: <Icon name="cube" />,
        run: () => onNavigate("versions"),
      },
      {
        id: "page-mods",
        group: "Pages",
        title: t("mods.manageTitle"),
        subtitle: t("mods.subtitle"),
        keywords: "mods modpacks installed compatibility updates storage",
        icon: <Icon name="grid" />,
        run: () => onNavigate("mods"),
      },
      {
        id: "page-browse",
        group: "Pages",
        title: t("mods.browseTitle"),
        subtitle: t("mods.subtitle"),
        keywords: "browse search download mods shaders resource packs",
        icon: <Icon name="search" />,
        run: () => onNavigate("browse"),
      },
      {
        id: "page-servers",
        group: "Pages",
        title: t("servers.title"),
        subtitle: t("servers.subtitle"),
        keywords: "servers multiplayer ping ip join",
        icon: <Icon name="server" />,
        run: () => onNavigate("servers"),
      },
      {
        id: "page-friends",
        group: "Pages",
        title: t("friends.pageTitle"),
        subtitle: t("friends.pageSubtitle"),
        keywords: "friends chat dm messages requests social online activity",
        icon: <Icon name="multiplayer" />,
        run: () => onNavigate("friends"),
      },
      {
        id: "page-skins",
        group: "Pages",
        title: t("skins.title"),
        subtitle: t("skins.subtitle"),
        keywords: "skins steve alex character look",
        icon: <Icon name="skin" />,
        run: () => onNavigate("skins"),
      },
      {
        id: "page-capes",
        group: "Pages",
        title: t("capes.title"),
        subtitle: t("capes.subtitle"),
        keywords: "capes minecraft mojang migrator",
        icon: <Icon name="cape" />,
        run: () => onNavigate("capes"),
      },
      {
        id: "page-closet",
        group: "Pages",
        title: t("closet.title"),
        subtitle: t("closet.subtitle"),
        keywords: "closet cosmetics cloaks wings hats pets outfits loadouts wardrobe",
        icon: <Icon name="hanger" />,
        run: () => onNavigate("closet"),
      },
      {
        id: "page-accounts",
        group: "Pages",
        title: t("accounts.title"),
        subtitle: t("accounts.subtitle"),
        keywords: "accounts microsoft login switch uuid offline",
        icon: <Icon name="singleplayer" />,
        run: () => onNavigate("accounts"),
      },
      {
        id: "page-diagnostics",
        group: "Pages",
        title: t("diagnostics.title"),
        subtitle: t("diagnostics.subtitle"),
        keywords: "diagnostics system cpu ram java crash report repair network",
        icon: <Icon name="signal" />,
        run: () => onNavigate("diagnostics"),
      },
      {
        id: "page-about",
        group: "Pages",
        title: t("about.title"),
        subtitle: t("about.subtitle"),
        keywords: "about version license credits",
        icon: <Icon name="info" />,
        run: () => onNavigate("about"),
      },
      {
        id: "page-support",
        group: "Pages",
        title: t("support.title"),
        subtitle: t("support.subtitle"),
        keywords: "support help bug crash report ticket",
        icon: <Icon name="shield" />,
        run: () => onNavigate("settings", "support"),
      },
    ];

    const instanceItems: PaletteItem[] = instances.map((inst) => {
      const m = metaMap[inst.id];
      return {
        id: `inst-${inst.id}`,
        group: t("nav.library"),
        title: `${inst.name}${m?.favorite ? " ★" : ""}`,
        subtitle: `${inst.minecraft}, ${inst.loader === "fabric" ? "Fabric" : "Vanilla"}, ${inst.modCount} ${inst.modCount === 1 ? "mod" : "mods"}`,
        keywords: `instance switch select ${inst.minecraft} ${inst.loader} ${(m?.tags ?? []).join(" ")}`,
        icon: <Icon name="layers" />,
        run: () => {
          data.selection.selectInstance(inst);
          onNavigate("home");
        },
      };
    });

    const presetItems: PaletteItem[] = playPresets.map((preset) => {
      const resolved = resolvePresetForInstance(preset, instances);
      return {
        id: `preset-${preset.id}`,
        group: t("ecosystem.palette.groupPresets"),
        title: preset.name,
        subtitle: `${PRESET_CATEGORY_LABEL[preset.category]}, ${resolved.instance ? resolved.instance.name : t("ecosystem.common.none")}, ${resolved.summary}`,
        keywords: `preset launch play ${preset.category}`,
        icon: <Icon name="play" />,
        run: () => {
          if (resolved.instance) {
            data.selection.selectInstance(resolved.instance);
            markPresetUsed(preset.id);
          }
          onNavigate("home");
        },
      };
    });

    const serverItems: PaletteItem[] = partnerServers.map((sv) => ({
      id: `sv-${sv.address}`,
      group: t("ecosystem.palette.groupServers"),
      title: sv.name,
      subtitle: sv.address,
      keywords: `server multiplayer join ${sv.address}`,
      icon: <Icon name="server" />,
      run: () => onNavigate("servers"),
    }));

    const snapshotItems: PaletteItem[] = snapshots.slice(0, 8).map((snap) => ({
      id: `snap-${snap.id}`,
      group: t("ecosystem.palette.groupSnapshots"),
      title: snap.label,
      subtitle: `${snap.payload.minecraft} (${snap.payload.loader}), hash ${snap.integrityHash.slice(0, 8)}`,
      keywords: `snapshot backup restore ${snap.payload.minecraft}`,
      icon: <Icon name="cube" />,
      run: () => onNavigate("versions"),
    }));

    const settingsTabs: Array<{ id: string; title: string; subtitle: string; keywords: string }> = [
      { id: "general", title: `${t("settings.title")}: ${t("settings.tabs.general")}`, subtitle: t("settings.general.languageDescription"), keywords: "general language community" },
      { id: "appearance", title: `${t("settings.title")}: ${t("settings.tabs.appearance")}`, subtitle: t("settings.appearance.description"), keywords: "theme dark light colorful motion seasonal" },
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
      icon: <Icon name="settings" />,
      run: () => onNavigate("settings", s.id),
    }));

    const actions: PaletteItem[] = [
      {
        id: "action-rescan-java",
        group: t("ecosystem.palette.groupActions"),
        title: t("settings.general.rescanJava"),
        subtitle: t("diagnostics.subtitle"),
        keywords: "java scan detect refresh",
        icon: <Icon name="signal" />,
        run: () => {
          data.reloadJava();
          onNavigate("diagnostics");
        },
      },
      {
        id: "action-crash-analyzer",
        group: t("ecosystem.palette.groupActions"),
        title: t("ecosystem.palette.crashAnalyzerAction"),
        subtitle: t("ecosystem.palette.crashAnalyzerDesc"),
        keywords: "crash analyzer log error repair diagnose",
        icon: <Icon name="signal" />,
        run: () => onNavigate("diagnostics"),
      },
      {
        id: "action-switch-account",
        group: t("ecosystem.palette.groupActions"),
        title: t("ecosystem.palette.switchAccountAction"),
        subtitle: t("ecosystem.palette.switchAccountDesc"),
        keywords: "account switch login sign out",
        icon: <Icon name="singleplayer" />,
        run: () => onNavigate("accounts"),
      },
      {
        id: "action-open-cosmetics",
        group: t("ecosystem.palette.groupActions"),
        title: t("ecosystem.palette.openCosmeticsAction"),
        subtitle: t("ecosystem.palette.openCosmeticsDesc"),
        keywords: "skin cosmetic cape loadout studio",
        icon: <Icon name="skin" />,
        run: () => onNavigate("skins"),
      },
      {
        id: "action-check-updates",
        group: t("ecosystem.palette.groupActions"),
        title: t("settings.tabs.updates"),
        subtitle: t("settings.title"),
        keywords: "update check release",
        icon: <Icon name="settings" />,
        run: () => onNavigate("settings", "updates"),
      },
    ];

    return [
      ...actions,
      ...instanceItems,
      ...presetItems,
      ...serverItems,
      ...pages,
      ...snapshotItems,
      ...settingsItems,
    ];
  }, [data, instances, metaMap, onNavigate, partnerServers, playPresets, snapshots, t]);

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return items.slice(0, 16);
    return items.filter(
      (item) =>
        item.title.toLowerCase().includes(q) ||
        item.subtitle.toLowerCase().includes(q) ||
        item.group.toLowerCase().includes(q) ||
        item.keywords.toLowerCase().includes(q),
    );
  }, [items, query]);

  useEffect(() => {
    setActiveIndex((idx) => (filtered.length === 0 ? 0 : Math.min(idx, filtered.length - 1)));
  }, [filtered.length]);

  useEffect(() => {
    if (!open || !listRef.current) return;
    const activeEl = listRef.current.querySelector<HTMLElement>(".cmdk-item.is-active");
    activeEl?.scrollIntoView?.({ block: "nearest" });
  }, [open, activeIndex, filtered.length]);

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
          <Icon name="search" />
          <input
            ref={inputRef}
            type="text"
            aria-label={t("ecosystem.palette.placeholder")}
            placeholder={t("ecosystem.palette.placeholder")}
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
              <Icon name="close" />
            </button>
          )}
          <kbd className="cmdk-kbd">Esc</kbd>
        </div>

        <div ref={listRef} className="cmdk-list" role="listbox" aria-label={t("dialogs.commandPaletteTitle")}>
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
            <kbd>↑</kbd> <kbd>↓</kbd> {t("ecosystem.palette.navHint")}
          </span>
          <span>
            <kbd>Enter</kbd> {t("ecosystem.palette.openHint")}
          </span>
          <span>
            <kbd>Ctrl</kbd>+<kbd>K</kbd> {t("ecosystem.palette.toggleHint")}
          </span>
          <span>
            {filtered.length === 1
              ? t("ecosystem.palette.resultsOne")
              : t("ecosystem.palette.resultsMany", { count: filtered.length })}
          </span>
        </footer>
      </div>
    </div>,
    document.body,
  );
}
