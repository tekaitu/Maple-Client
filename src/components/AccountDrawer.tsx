import { useEffect, useMemo } from "react";
import { createPortal } from "react-dom";
import type { Account } from "../hooks/useAuth";
import { AccountPanel } from "./AccountPanel";
import { CloseIcon } from "./Icons";
import { OfflineAccount } from "./OfflineAccount";
import {
  announceFloatingLayer,
  nextFloatingLayerId,
  subscribeFloatingLayer,
} from "../core/floating";
import { useTranslation } from "../i18n";

/**
 * The account panel, on the side of the window.
 */
export function AccountDrawer({
  open,
  account,
  onClose,
  onManage,
}: {
  open: boolean;
  account: Account;
  onClose: () => void;
  onManage: () => void;
}) {
  const { t, dir } = useTranslation();
  const layerId = useMemo(() => nextFloatingLayerId("acct"), []);

  useEffect(() => {
    if (!open) return;
    announceFloatingLayer(layerId);
    const unsub = subscribeFloatingLayer((opened) => {
      if (opened !== layerId && (opened.startsWith("bell:") || opened.startsWith("vp:"))) {
        onClose();
      }
    });
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        event.preventDefault();
        event.stopPropagation();
        onClose();
      }
    };
    window.addEventListener("keydown", onKey, true);
    return () => {
      unsub();
      window.removeEventListener("keydown", onKey, true);
    };
  }, [open, layerId, onClose]);

  if (!open) return null;

  return createPortal(
    <div className="acct-layer" dir={dir}>
      <div className="acct-scrim" role="presentation" onClick={onClose} />
      <aside className="acct-drawer" role="dialog" aria-modal="true" aria-labelledby="acct-title">
        <header className="acct-head">
          <div>
            <p className="eyebrow">{t("accountDrawer.eyebrow")}</p>
            <h2 id="acct-title">{t("accountDrawer.title")}</h2>
          </div>
          <button type="button" className="icon-btn" aria-label={t("accountDrawer.closeAria")} onClick={onClose}>
            <CloseIcon />
          </button>
        </header>
        <div className="acct-body">
          <AccountPanel account={account} title={t("accountDrawer.minecraftAccountTitle")} compact onManage={onManage} />
          <OfflineAccount />
        </div>
      </aside>
    </div>,
    document.body,
  );
}
