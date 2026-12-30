import { useCallback, useEffect, useState } from "react";
import { api, errorMessage } from "../api/client";
import type { OwnedCape } from "../api/types";
import { Button } from "../components/Button";
import { Icon } from "../components/Icon";
import type { PageId } from "../components/Navigation";
import { PickCard } from "../components/PickCard";
import { WardrobeStage } from "../components/WardrobeStage";
import { Banner, EmptyState, PageHeader, Skeleton } from "../components/ui";
import { capeActor, skinActor } from "../cosmetics/assets";
import { kindOf } from "../cosmetics/kinds";
import type { AppData } from "../hooks/useAppData";
import { usePlayerLook } from "../hooks/usePlayerLook";
import { useTranslation } from "../i18n";

const NONE = "none";
/** A little to the side, so that both the cape and that it hangs off the shoulders can be seen. */
const FROM_BEHIND = 205;

/**
 * The capes Mojang gave the Minecraft account. They belong to Minecraft: everybody sees them, and
 * wearing one changes the account. Maple's own cloaks are cosmetics and live in the closet.
 */
export function CapesPage({ data, onNavigate, onSignIn }: { data: AppData; onNavigate: (page: PageId) => void; onSignIn: () => void }) {
  const { t } = useTranslation();
  const look = usePlayerLook(data.account);
  const [capes, setCapes] = useState<OwnedCape[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [picked, setPicked] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [notice, setNotice] = useState<{ tone: "good" | "bad"; text: string } | null>(null);
  const { uuid } = look;

  const reload = useCallback(async () => {
    setError(null);
    setCapes(null);
    try {
      setCapes(await api.accountCapes());
    } catch (reason) {
      setError(errorMessage(reason));
    }
  }, []);
  useEffect(() => {
    setPicked(null);
    setNotice(null);
    if (uuid) void reload();
  }, [uuid, reload]);

  const worn = capes?.find((cape) => cape.active) ?? null;
  const shownId = picked ?? worn?.id ?? NONE;
  const shown = capes?.find((cape) => cape.id === shownId) ?? null;
  const changed = shownId !== (worn?.id ?? NONE);
  const cloak = data.maple.snapshot?.signedIn ? data.maple.snapshot.cosmetics.find((item) => item.equipped && kindOf(item.kind) === "cloaks") : null;

  const { skin, model } = look;
  const texture = shown?.cape ?? null;
  const player = useCallback(
    () => Promise.all([skinActor(skin!, model), ...(texture ? [capeActor(texture)] : [])]),
    [skin, model, texture],
  );

  const wear = async () => {
    setBusy(true);
    setNotice(null);
    try {
      setCapes(await api.showCape(shown?.id ?? null));
      setPicked(null);
      setNotice({ tone: "good", text: shown ? t("capes.changed", { name: shown.alias }) : t("capes.tookOff") });
      look.reload();
    } catch (reason) {
      setNotice({ tone: "bad", text: errorMessage(reason) });
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="page wardrobe-page">
      <PageHeader title={t("capes.title")}>{t("capes.subtitle")}</PageHeader>
      {notice && <p className={`page-notice is-${notice.tone}`} role={notice.tone === "bad" ? "alert" : "status"}>{notice.text}</p>}
      {!uuid ? (
        <EmptyState icon="duo:cosmetics" title={t("capes.signInTitle")} action={<Button variant="primary" onClick={onSignIn}>{t("header.signIn")}</Button>}>
          {t("capes.signInText")}
        </EmptyState>
      ) : (
        <div className="wardrobe">
          <WardrobeStage
            load={player}
            turn={shown ? FROM_BEHIND : 26}
            waiting={!skin && !look.error}
            failed={skin ? null : look.error}
            onRetry={look.reload}
            title={shown?.alias ?? t("capes.none")}
            note={shown && !changed ? t("capes.worn") : null}
          >
            {changed && (
              <Button variant="primary" block loading={busy} loadingLabel={t("capes.changing")} onClick={() => void wear()}>
                {t(shown ? "capes.wear" : "capes.wearNone")}
              </Button>
            )}
            {cloak && (
              <button type="button" className="wardrobe-hint" onClick={() => onNavigate("closet")}>
                <Icon name="info" size={16} />
                <span>{t("capes.coveredBy", { name: cloak.name })}</span>
              </button>
            )}
          </WardrobeStage>
          <div className="wardrobe-list">
            {error && (
              <Banner tone="bad" title={t("capes.failedTitle")} actions={<Button size="sm" onClick={() => void reload()}>{t("common.tryAgain")}</Button>}>
                {error}
              </Banner>
            )}
            {!error && capes === null && <Skeleton label={t("common.loading")} lines={3} />}
            {capes?.length === 0 && (
              <EmptyState icon="duo:cosmetics" title={t("capes.emptyTitle")}>
                {t("capes.emptyText")}
              </EmptyState>
            )}
            {Boolean(capes?.length) && (
              <ul className="picks">
                {capes!.map((cape) => (
                  <CapePick key={cape.id} cape={cape} picked={shownId === cape.id} onPick={() => setPicked(cape.id)} />
                ))}
                <PickCard name={t("capes.none")} picked={shownId === NONE} badge={worn ? null : t("capes.worn")} instead={{ icon: "blocked" }} onPick={() => setPicked(NONE)} />
              </ul>
            )}
          </div>
        </div>
      )}
    </div>
  );
}

function CapePick({ cape, picked, onPick }: { cape: OwnedCape; picked: boolean; onPick: () => void }) {
  const { t } = useTranslation();
  const texture = cape.cape;
  const load = useCallback(async () => [await capeActor(texture!)], [texture]);
  return (
    <PickCard
      name={cape.alias}
      badge={cape.active ? t("capes.worn") : null}
      picked={picked}
      load={texture ? load : undefined}
      turn={FROM_BEHIND}
      instead={{ icon: "duo:cosmetics", text: t("capes.noPicture") }}
      onPick={onPick}
    />
  );
}
