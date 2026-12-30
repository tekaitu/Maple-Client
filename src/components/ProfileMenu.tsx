import { useCallback, useEffect, useMemo, useRef, useState, type FormEvent, type RefObject } from "react";
import { createPortal } from "react-dom";
import { usernameError } from "../core/game";
import { announceFloatingLayer, nextFloatingLayerId, subscribeFloatingLayer } from "../core/floating";
import { isMaplePlusActive } from "../core/maplePlatform";
import { getOrAssignOfflineSkin } from "../core/defaultSkins";
import { setTheme } from "../core/theme";
import { skinActor } from "../cosmetics/assets";
import type { Account } from "../hooks/useAuth";
import type { MapleAccount } from "../hooks/useMapleAccount";
import { usePlayAs } from "../hooks/usePlayAs";
import { usePlayerLook } from "../hooks/usePlayerLook";
import { useTheme } from "../hooks/useTheme";
import { useTranslation } from "../i18n";
import { BrandIcon } from "./BrandIcon";
import { Button } from "./Button";
import { Icon, type IconName } from "./Icon";
import type { PageId } from "./Navigation";
import { PlayerStage } from "./PlayerStage";
import { SkinHead } from "./SkinHead";
import { Segmented } from "./ui";

const GAP = 8;
const MARGIN = 12;

/**
 * The menu under the player's name: who plays, who else could, and where to change how they look.
 * Choosing an account plays online with it; the offline name plays without one.
 */
export function ProfileMenu({ open, account, maple, anchorRef, onClose, onNavigate }: {
  open: boolean;
  account: Account;
  maple: MapleAccount;
  anchorRef: RefObject<HTMLElement>;
  onClose: () => void;
  onNavigate: (page: PageId) => void;
}) {
  const { t, dir, isRtl } = useTranslation();
  const playAs = usePlayAs();
  const look = usePlayerLook(account);
  const theme = useTheme();
  const layerId = useMemo(() => nextFloatingLayerId("profile"), []);
  const panel = useRef<HTMLDivElement>(null);
  const [place, setPlace] = useState<{ top: number; side: number } | null>(null);
  const [naming, setNaming] = useState(false);

  useEffect(() => {
    if (!open) return;
    setNaming(false);
    announceFloatingLayer(layerId);
    const unsubscribe = subscribeFloatingLayer((other) => {
      if (other !== layerId) onClose();
    });
    const anchor = anchorRef.current;
    const measure = () => {
      const box = anchor?.getBoundingClientRect();
      setPlace({
        top: (box?.bottom || 48) + GAP,
        side: Math.max(MARGIN, box ? (isRtl ? box.left : window.innerWidth - box.right) : MARGIN),
      });
    };
    measure();
    panel.current?.focus({ preventScroll: true });
    const press = (event: MouseEvent) => {
      const target = event.target as Node;
      if (!panel.current?.contains(target) && !anchor?.contains(target)) onClose();
    };
    const key = (event: KeyboardEvent) => {
      if (event.key !== "Escape") return;
      event.preventDefault();
      event.stopPropagation();
      onClose();
      anchor?.focus();
    };
    window.addEventListener("resize", measure);
    document.addEventListener("mousedown", press);
    window.addEventListener("keydown", key, true);
    return () => {
      unsubscribe();
      window.removeEventListener("resize", measure);
      document.removeEventListener("mousedown", press);
      window.removeEventListener("keydown", key, true);
    };
  }, [open, layerId, anchorRef, isRtl, onClose]);

  const { skin, model } = look;
  const portrait = useCallback(async () => (skin ? [await skinActor(skin, model)] : []), [skin, model]);

  if (!open) return null;

  const { state } = account;
  const profile = state.phase === "signedIn" ? state.profile : null;
  const busy = state.phase === "starting" || state.phase === "waiting" || state.phase === "checking";
  const offlineName = playAs.name.trim();
  const active = account.activeId ?? profile?.id ?? null;
  const snapshot = maple.snapshot?.signedIn && !look.offline ? maple.snapshot : null;
  const nobody = !look.offline && !profile;

  const go = (page: PageId) => {
    onClose();
    onNavigate(page);
  };

  return createPortal(
    <div
      ref={panel}
      className="profile-menu"
      dir={dir}
      role="dialog"
      aria-label={t("header.account")}
      tabIndex={-1}
      style={place ? { top: place.top, maxHeight: `calc(100vh - ${place.top + MARGIN}px)`, [isRtl ? "left" : "right"]: place.side } : { visibility: "hidden" }}
    >
      <div className="pm-who">
        <PlayerStage load={portrait} frame="bust" turn={28} tilt={4} plays={false} label={t("skins.previewAria")} className="pm-portrait" />
        <div className="pm-name">
          <strong>{look.name ?? (look.offline ? t("header.chooseName") : t("profile.signedOut"))}</strong>
          <span>{look.offline ? t("profile.offlinePlayer") : profile ? t("profile.microsoft") : t("accountDrawer.minecraftAccountTitle")}</span>
          {snapshot && (
            <span className="pm-extras">
              {isMaplePlusActive(snapshot) && (
                <span className="pm-plus">
                  <img src="/assets/ranks/maple_plus.png" alt="" draggable={false} />
                  Maple+
                </span>
              )}
              <span>{t("profile.shards", { count: snapshot.shardsBalance })}</span>
            </span>
          )}
        </div>
      </div>

      {nobody && (
        <div className="pm-group pm-sign-in">
          <p>{state.phase === "error" || (state.phase === "signedOut" && state.message) ? state.message : t("profile.signedOutText")}</p>
          <Button variant="primary" block icon={<BrandIcon name="microsoft" size={16} />} disabled={busy} loading={busy} onClick={() => account.signIn()}>
            {t("accountDrawer.signInWithMicrosoft")}
          </Button>
          <Button variant="ghost" size="sm" block disabled={busy} onClick={() => account.signIn("code")}>
            {t("profile.useCode")}
          </Button>
        </div>
      )}

      <div className="pm-group" role="group" aria-labelledby={`${layerId}-play`}>
        <h2 id={`${layerId}-play`}>{t("profile.playAs")}</h2>
        {account.accounts.map((saved) => {
          const on = !look.offline && saved.id === active;
          return (
            <button
              key={saved.id}
              type="button"
              className="pm-row"
              aria-pressed={on}
              disabled={busy}
              onClick={() => {
                if (saved.id !== active) account.switchAccount(saved.id);
                playAs.useMicrosoft();
                onClose();
              }}
            >
              <SkinHead uuid={saved.id} name={saved.name} size={24} />
              <span>{saved.name}</span>
              {on && <Icon name="check" size={16} />}
            </button>
          );
        })}
        {naming || (look.offline && !offlineName) ? (
          <OfflineName
            name={playAs.name}
            onUse={(name) => {
              playAs.useOffline(name);
              setNaming(false);
            }}
          />
        ) : (
          <div className="pm-row-pair">
            <button
              type="button"
              className="pm-row"
              aria-pressed={look.offline}
              onClick={() => {
                if (!offlineName) return setNaming(true);
                playAs.useOffline(offlineName);
                onClose();
              }}
            >
              {offlineName ? <SkinHead dataUrl={getOrAssignOfflineSkin(offlineName).texture} name={offlineName} size={24} /> : <Icon name="singleplayer" />}
              <span>
                {offlineName || t("profile.playOffline")}
                {offlineName && <small>{t("header.offline")}</small>}
              </span>
              {look.offline && <Icon name="check" size={16} />}
            </button>
            {offlineName && (
              <button type="button" className="pm-row-edit" aria-label={t("profile.changeName")} title={t("profile.changeName")} onClick={() => setNaming(true)}>
                <Icon name="edit" size={16} />
              </button>
            )}
          </div>
        )}
        {!nobody && <Row icon="add" label={t(account.accounts.length > 0 ? "profile.addAccount" : "accountDrawer.signInWithMicrosoft")} disabled={busy} onClick={() => account.signIn()} />}
      </div>

      <div className="pm-group">
        <Row icon="skin" label={t("profile.changeSkin")} onClick={() => go("skins")} />
        <Row icon="hanger" label={t("profile.openCloset")} onClick={() => go("closet")} />
        <Row icon="multiplayer" label={t("accountDrawer.manageAccounts")} onClick={() => go("accounts")} />
        <Row icon="settings" label={t("nav.settings")} onClick={() => go("settings")} />
      </div>

      <div className="pm-group pm-theme">
        <span>{t("profile.theme")}</span>
        <Segmented
          label={t("profile.theme")}
          value={theme === "light" ? "light" : "classic"}
          options={[
            { value: "light", label: t("profile.light"), icon: "sun" },
            { value: "classic", label: t("profile.dark"), icon: "moon" },
          ]}
          onChange={setTheme}
        />
      </div>

      {profile && !look.offline && (
        <div className="pm-group">
          <Row
            icon="sign_out"
            danger
            label={t("accountDrawer.removeAccount")}
            onClick={() => {
              account.signOut();
              onClose();
            }}
          />
        </div>
      )}
    </div>,
    document.body,
  );
}

function Row({ icon, label, danger = false, disabled = false, onClick }: { icon: IconName; label: string; danger?: boolean; disabled?: boolean; onClick: () => void }) {
  return (
    <button type="button" className={`pm-row ${danger ? "is-danger" : ""}`} disabled={disabled} onClick={onClick}>
      <Icon name={icon} />
      <span>{label}</span>
    </button>
  );
}

function OfflineName({ name, onUse }: { name: string; onUse: (name: string) => void }) {
  const { t } = useTranslation();
  const [draft, setDraft] = useState(name);
  const problem = usernameError(draft);
  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (!problem) onUse(draft.trim());
  };
  return (
    <form className="pm-offline" onSubmit={submit}>
      <label htmlFor="profile-offline-name">{t("profile.offlineName")}</label>
      <div>
        <input
          id="profile-offline-name"
          className="input"
          value={draft}
          maxLength={16}
          autoComplete="off"
          spellCheck={false}
          autoFocus
          placeholder="Steve"
          aria-invalid={draft && problem ? true : undefined}
          aria-describedby="pm-offline-help"
          onChange={(event) => setDraft(event.target.value)}
        />
        <Button type="submit" variant="primary" disabled={Boolean(problem)}>
          {t("profile.useName")}
        </Button>
      </div>
      <p id="pm-offline-help" className={draft && problem ? "error-text" : ""}>
        {(draft && problem) || t("profile.offlineHelp")}
      </p>
    </form>
  );
}
