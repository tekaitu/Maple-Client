import { useState } from "react";
import { api } from "../api/client";
import type { AppData } from "../hooks/useAppData";
import { BrandIcon } from "./BrandIcon";
import { ContextMenu } from "./ContextMenu";
import { COMMUNITY_INVITE } from "../core/brand";
import type { PageId } from "./Navigation";

/**
 * Quiet footer: the version, a way to About, and the Discord community. A warning
 * shows only when Java is a problem.
 *
 * The Discord pill fills with Discord's own blurple on hover, and a right-click
 * opens a menu drawn by the launcher rather than the browser's.
 */
export function FooterBar({ data, onNavigate }: { data: AppData; onNavigate: (page: PageId) => void; onLicense?: () => void }) {
  const version = data.app.status === "ready" ? data.app.data.version : null;
  const [menu, setMenu] = useState<{ x: number; y: number } | null>(null);
  const javaProblem =
    data.java.status === "error" || (data.java.status === "ready" && !data.java.data.selected && data.installer.state.phase !== "running");
  return (
    <footer className="footbar">
      <div className="foot-left">
        <span className="pill">{version ? `Maple Client ${version}` : "Maple Client"}</span>
        <button type="button" className="pill pill-button" onClick={() => onNavigate("about")}>
          About
        </button>
        {javaProblem && (
          <button type="button" className="pill pill-button pill-warn" onClick={() => onNavigate("diagnostics")}>
            <span className="dot" aria-hidden="true" />
            Java needs attention
          </button>
        )}
      </div>
      <div className="foot-right">
        <button
          type="button"
          className="pill pill-button pill-community"
          title="Join the Maple Client community on Discord"
          onClick={() => void api.openCommunity().catch(() => {})}
          onContextMenu={(event) => {
            event.preventDefault();
            setMenu({ x: event.clientX, y: event.clientY });
          }}
        >
          <BrandIcon name="discord" />
          <span>Discord</span>
        </button>
      </div>
      {menu && (
        <ContextMenu
          x={menu.x}
          y={menu.y}
          title="Maple Client on Discord"
          onClose={() => setMenu(null)}
          items={[
            { label: "Join the Discord", detail: COMMUNITY_INVITE, onSelect: () => void api.openCommunity().catch(() => {}) },
            {
              label: "Copy invite link",
              detail: COMMUNITY_INVITE,
              onSelect: () => void Promise.resolve(navigator.clipboard?.writeText(COMMUNITY_INVITE)).catch(() => {}),
            },
          ]}
        />
      )}
    </footer>
  );
}
