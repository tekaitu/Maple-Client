import { useState } from "react";
import { api } from "../api/client";
import type { AppData } from "../hooks/useAppData";
import { BrandIcon } from "./BrandIcon";
import { ContextMenu } from "./ContextMenu";
import { COMMUNITY_INVITE } from "../core/brand";
import type { PageId } from "./Navigation";
import { useTranslation } from "../i18n";

/**
 * Quiet footer: About, Support shortcut, Java status indicator, and Discord community.
 */
export function FooterBar({
  data,
  onNavigate,
}: {
  data: AppData;
  onNavigate: (page: PageId, section?: string) => void;
  onLicense?: () => void;
}) {
  const { t } = useTranslation();
  const [menu, setMenu] = useState<{ x: number; y: number } | null>(null);
  const javaProblem =
    data.java.status === "error" || (data.java.status === "ready" && !data.java.data.selected && data.installer.state.phase !== "running");
  return (
    <footer className="footbar">
      <div className="foot-left">
        <span className="pill pill-version mono">Maple Client</span>
        <button type="button" className="pill pill-button" onClick={() => onNavigate("about")}>
          {t("footer.about")}
        </button>
        <button type="button" className="pill pill-button" onClick={() => onNavigate("settings", "support")}>
          {t("footer.support")}
        </button>
        {javaProblem && (
          <button type="button" className="pill pill-button pill-warn" onClick={() => onNavigate("diagnostics")}>
            <span className="dot" aria-hidden="true" />
            {t("footer.javaNeedsAttention")}
          </button>
        )}
      </div>
      <div className="foot-right">
        <button
          type="button"
          className="pill pill-button pill-community"
          title={t("footer.discordTitle")}
          onClick={() => void api.openCommunity().catch(() => {})}
          onContextMenu={(event) => {
            event.preventDefault();
            setMenu({ x: event.clientX, y: event.clientY });
          }}
        >
          <BrandIcon name="discord" />
          <span>{t("footer.discord")}</span>
        </button>
      </div>
      {menu && (
        <ContextMenu
          x={menu.x}
          y={menu.y}
          preferUp
          title={t("footer.discordMenuTitle")}
          onClose={() => setMenu(null)}
          items={[
            { label: t("footer.joinDiscord"), detail: COMMUNITY_INVITE, onSelect: () => void api.openCommunity().catch(() => {}) },
            {
              label: t("footer.copyInvite"),
              detail: COMMUNITY_INVITE,
              onSelect: () => void Promise.resolve(navigator.clipboard?.writeText(COMMUNITY_INVITE)).catch(() => {}),
            },
          ]}
        />
      )}
    </footer>
  );
}
