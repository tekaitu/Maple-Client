import { useEffect, useMemo, useRef, useState, type RefObject } from "react";
import { createPortal } from "react-dom";
import type { Account } from "../hooks/useAuth";
import { usePlayAs } from "../hooks/usePlayAs";
import { getOrAssignOfflineSkin } from "../core/defaultSkins";
import { AccountPanel } from "./AccountPanel";
import { SkinHead } from "./SkinHead";
import { CloseIcon, TrashIcon } from "./Icons";
import { OfflineAccount } from "./OfflineAccount";
import {
  announceFloatingLayer,
  nextFloatingLayerId,
  subscribeFloatingLayer,
} from "../core/floating";
import { useTranslation } from "../i18n";

interface DropdownPlace {
  top: number;
  left?: number;
  right?: number;
  maxHeight: number;
}

/**
 * Anchored account switcher dropdown opened from the top-bar account button.
 * Provides quick switching between saved accounts, account removal, Microsoft
 * sign-in (window and device code), offline play, and full account management.
 */
export function AccountDrawer({
  open,
  account,
  anchorRef,
  onClose,
  onManage,
}: {
  open: boolean;
  account: Account;
  anchorRef?: RefObject<HTMLElement>;
  onClose: () => void;
  onManage: () => void;
}) {
  const { t, dir, isRtl } = useTranslation();
  const playAs = usePlayAs();
  const layerId = useMemo(() => nextFloatingLayerId("acct"), []);
  const panelRef = useRef<HTMLDivElement>(null);
  const [place, setPlace] = useState<DropdownPlace | null>(null);

  useEffect(() => {
    if (!open) return;
    announceFloatingLayer(layerId);
    const unsub = subscribeFloatingLayer((opened) => {
      if (opened !== layerId) onClose();
    });

    const measure = () => {
      const margin = 12;
      const panelWidth = Math.min(376, window.innerWidth - margin * 2);
      const rect = anchorRef?.current?.getBoundingClientRect();
      if (!rect || (rect.width === 0 && rect.height === 0)) {
        const top = 66;
        const maxHeight = Math.max(260, Math.min(620, window.innerHeight - top - margin));
        setPlace(isRtl ? { top, left: margin, maxHeight } : { top, right: margin, maxHeight });
        return;
      }
      const top = Math.min(Math.max(margin, rect.bottom + 8), Math.max(margin, window.innerHeight - 240));
      const maxHeight = Math.max(260, Math.min(640, window.innerHeight - top - margin));
      if (isRtl) {
        const left = Math.max(margin, Math.min(rect.left, window.innerWidth - panelWidth - margin));
        setPlace({ top, left, maxHeight });
      } else {
        const right = Math.max(margin, Math.min(window.innerWidth - rect.right, window.innerWidth - panelWidth - margin));
        setPlace({ top, right, maxHeight });
      }
    };
    measure();

    const onDown = (event: MouseEvent) => {
      const target = event.target as Node;
      if (panelRef.current?.contains(target) || anchorRef?.current?.contains(target)) return;
      onClose();
    };
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        event.preventDefault();
        event.stopPropagation();
        onClose();
      }
    };
    window.addEventListener("resize", measure);
    window.addEventListener("scroll", measure, true);
    document.addEventListener("mousedown", onDown);
    window.addEventListener("keydown", onKey, true);
    return () => {
      unsub();
      window.removeEventListener("resize", measure);
      window.removeEventListener("scroll", measure, true);
      document.removeEventListener("mousedown", onDown);
      window.removeEventListener("keydown", onKey, true);
    };
  }, [open, layerId, anchorRef, isRtl, onClose]);

  if (!open) return null;

  const state = account.state;
  const signedInProfile = state.phase === "signedIn" ? state.profile : null;
  const savedAccounts = account.accounts ?? [];
  const offlineActive = playAs.mode === "offline";
  const offlineName = playAs.name.trim();
  const displayName = offlineActive
    ? offlineName || t("header.chooseName")
    : signedInProfile?.name ?? t("header.signIn");
  const activeId = account.activeId ?? signedInProfile?.id ?? null;
  const busy = state.phase === "starting" || state.phase === "waiting" || state.phase === "checking";
  const dotTone = offlineActive ? "offline" : signedInProfile ? "online" : "offline";
  const dotLabel = offlineActive
    ? t("header.offline")
    : signedInProfile
      ? t("header.microsoft")
      : t("header.signIn");

  const activeSkinUrl =
    offlineActive && offlineName ? getOrAssignOfflineSkin(offlineName).texture : undefined;
  const activeModel =
    offlineActive && offlineName
      ? getOrAssignOfflineSkin(offlineName).model === "classic"
        ? "Steve"
        : "Alex"
      : undefined;

  const handleSwitch = (id: string) => {
    account.switchAccount(id);
    playAs.useMicrosoft();
    onClose();
  };

  return createPortal(
    <div className="acct-layer acct-dropdown-layer" dir={dir}>
      <div
        ref={panelRef}
        className="acct-dropdown"
        role="dialog"
        aria-modal="false"
        aria-labelledby="acct-title"
        style={
          place
            ? {
                top: `${place.top}px`,
                left: place.left !== undefined ? `${place.left}px` : undefined,
                right: place.right !== undefined ? `${place.right}px` : undefined,
                maxHeight: `${place.maxHeight}px`,
              }
            : undefined
        }
      >
        <header className="acct-dropdown-head">
          <div className="acct-dropdown-current">
            <div className="acct-dropdown-avatar">
              <SkinHead
                uuid={offlineActive ? null : (signedInProfile?.id ?? null)}
                name={offlineActive ? offlineName || null : (signedInProfile?.name ?? null)}
                size={36}
                skinUrl={activeSkinUrl}
                model={activeModel}
              />
              <span
                className={`acct-presence-dot is-${dotTone}`}
                role="img"
                aria-label={dotLabel}
                title={dotLabel}
              />
            </div>
            <div className="acct-dropdown-meta">
              <h2 id="acct-title" className="acct-dropdown-heading">
                {t("accountDrawer.title")}
              </h2>
              <strong className="acct-dropdown-name">{displayName}</strong>
            </div>
          </div>
          <button
            type="button"
            className="icon-btn acct-dropdown-close"
            aria-label={t("accountDrawer.closeAria")}
            onClick={onClose}
          >
            <CloseIcon />
          </button>
        </header>

        <div className="acct-dropdown-body">
          {savedAccounts.length > 0 && (
            <section className="acct-dropdown-section" aria-label="Saved accounts">
              <p className="acct-dropdown-label">Saved accounts</p>
              <ul className="acct-dropdown-list">
                {savedAccounts.map((entry) => {
                  const isActive = !offlineActive && entry.id === activeId;
                  return (
                    <li
                      key={entry.id}
                      className={`acct-dropdown-item ${isActive ? "is-active" : ""}`.trim()}
                    >
                      <button
                        type="button"
                        className="acct-dropdown-switch"
                        disabled={busy}
                        aria-current={isActive ? "true" : undefined}
                        onClick={() => handleSwitch(entry.id)}
                      >
                        <div className="acct-dropdown-item-avatar">
                          <SkinHead uuid={entry.id} name={entry.name} size={28} />
                          <span
                            className={`acct-presence-dot is-${isActive ? "online" : "idle"}`}
                            role="img"
                            aria-label={isActive ? entry.name : `${entry.name} saved`}
                            title={isActive ? "Active account" : "Switch to this account"}
                          />
                        </div>
                        <span className="acct-dropdown-item-name">{entry.name}</span>
                        {isActive && <span className="acct-dropdown-active-mark" aria-hidden="true">✓</span>}
                      </button>
                      <button
                        type="button"
                        className="icon-btn acct-dropdown-remove"
                        aria-label={`Remove ${entry.name}`}
                        title={`Remove ${entry.name}`}
                        disabled={busy}
                        onClick={() => account.signOut(entry.id)}
                      >
                        <TrashIcon />
                      </button>
                    </li>
                  );
                })}
              </ul>
            </section>
          )}

          <div className="acct-dropdown-account-panel">
            <AccountPanel
              account={account}
              title={t("accountDrawer.minecraftAccountTitle")}
              compact
              onManage={() => {
                onClose();
                onManage();
              }}
            />
          </div>

          <div className="acct-dropdown-offline">
            <OfflineAccount />
          </div>
        </div>
      </div>
    </div>,
    document.body,
  );
}
