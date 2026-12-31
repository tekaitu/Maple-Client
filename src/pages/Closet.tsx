import { useCallback, useEffect, useMemo, useState, type FormEvent } from "react";
import { api, errorMessage } from "../api/client";
import type { MapleCosmeticItem } from "../api/types";
import { Button, IconButton } from "../components/Button";
import { Icon, type IconName } from "../components/Icon";
import { PickCard } from "../components/PickCard";
import { WardrobeStage } from "../components/WardrobeStage";
import { EmptyState, PageHeader, Skeleton } from "../components/ui";
import { createCosmeticLoadout, deleteCosmeticLoadout, filterOwnedCosmeticIds, useCosmeticLoadouts } from "../core/cosmeticLoadouts";
import { canDraw, capeActor, cosmeticActor, skinActor } from "../cosmetics/assets";
import { KIND_RULES, KINDS, kindOf, type Kind } from "../cosmetics/kinds";
import type { AppData } from "../hooks/useAppData";
import { useMapleDashboard } from "../hooks/useMapleDashboard";
import { usePlayerLook } from "../hooks/usePlayerLook";
import { useTranslation } from "../i18n";

const KIND_ICONS: Record<Kind, IconName> = {
  cloaks: "duo:cosmetics",
  wings: "duo:kind_wings",
  hats: "duo:kind_hat",
  back_items: "duo:backpack",
  nametags: "duo:tag",
  pets: "duo:kind_pet",
  other: "duo:kind_other",
};

/** How the player is turned when several things are worn: the face, and a good part of the back. */
const EVERYTHING = 28;

/** The player's Maple cosmetics: what they own, what they wear, and whole outfits to change into. */
export function ClosetPage({ data, onSignIn }: { data: AppData; onSignIn: () => void }) {
  const { t } = useTranslation();
  const { maple } = data;
  const { storeUrl } = useMapleDashboard();
  const look = usePlayerLook(data.account);
  const outfits = useCosmeticLoadouts();
  const [kind, setKind] = useState<Kind | "all" | "owned" | "available" | "equipped">("owned");
  const [search, setSearch] = useState("");
  const [tried, setTried] = useState<string | null>(null);
  const [problem, setProblem] = useState<string | null>(null);
  const [shopError, setShopError] = useState<string | null>(null);
  const [outfitName, setOutfitName] = useState("");

  const snapshot = maple.snapshot;
  const signedIn = Boolean(snapshot?.signedIn);
  useEffect(() => {
    if (!signedIn) return;
    void maple.loadCosmeticCatalog();
    const refreshVisible = () => {
      if (document.visibilityState === "visible") void maple.loadCosmeticCatalog();
    };
    const timer = window.setInterval(refreshVisible, 30_000);
    window.addEventListener("focus", refreshVisible);
    document.addEventListener("visibilitychange", refreshVisible);
    return () => {
      window.clearInterval(timer);
      window.removeEventListener("focus", refreshVisible);
      document.removeEventListener("visibilitychange", refreshVisible);
    };
  }, [signedIn, maple.loadCosmeticCatalog]);

  const items = useMemo(() => {
    if (!signedIn) return [];
    const inventory = new Map((snapshot?.cosmetics ?? []).map((item) => [item.id, item]));
    return (maple.cosmeticCatalog ?? snapshot?.cosmetics ?? []).map((item) => {
      const ownedItem = inventory.get(item.id) ?? inventory.get(item.cosmeticId ?? "");
      const owned = Boolean(ownedItem || item.owned);
      return {
        ...item,
        owned,
        equipped: ownedItem?.equipped ?? (owned ? item.equipped : false),
      };
    });
  }, [signedIn, maple.cosmeticCatalog, snapshot?.cosmetics]);
  const ownedItems = useMemo(() => items.filter((item) => item.owned), [items]);
  const equipped = useMemo(() => ownedItems.filter((item) => item.equipped), [ownedItems]);
  const trying = items.find((item) => item.id === tried && !item.equipped) ?? null;
  const counts = useMemo(() => {
    const found = new Map<Kind, number>();
    for (const item of items) found.set(kindOf(item.kind), (found.get(kindOf(item.kind)) ?? 0) + 1);
    return found;
  }, [items]);

  // Only one of each kind can be worn, so what is tried on takes that place.
  const wears = useMemo(
    () => (trying ? [...equipped.filter((item) => kindOf(item.kind) !== kindOf(trying.kind)), trying] : equipped),
    [equipped, trying],
  );
  const { skin, model, cape } = look;
  const player = useCallback(async () => {
    const figure = await skinActor(skin!, model);
    const drawable = wears.filter(canDraw);
    const drawn = await Promise.allSettled(drawable.map((item) => cosmeticActor(item)));
    const failed = drawn.findIndex((one) => one.status === "rejected");
    setProblem(failed < 0 ? null : t("closet.partial", { name: drawable[failed].name, reason: errorMessage((drawn[failed] as PromiseRejectedResult).reason) }));
    const worn = drawn.flatMap((one) => (one.status === "fulfilled" ? [one.value] : []));
    // Maple's cloak takes the place of the Minecraft cape, as it does in the game.
    if (cape && !wears.some((item) => kindOf(item.kind) === "cloaks")) worn.push(...(await capeActor(cape).then((one) => [one], () => [])));
    return [figure, ...worn];
  }, [skin, model, cape, wears, t]);

  const words = search.trim().toLowerCase();
  const visible = items.filter(
    (item) =>
      (kind === "all" || kind === "owned" || kind === "available" || kind === "equipped" || kindOf(item.kind) === kind) &&
      (kind === "owned" ? item.owned : kind === "available" ? !item.owned : kind === "equipped" ? item.equipped : true) &&
      (!words || item.name.toLowerCase().includes(words) || t(KIND_RULES[kindOf(item.kind)].label).toLowerCase().includes(words)),
  );

  const equip = async (item: MapleCosmeticItem) => {
    if (!item.owned) return;
    setTried(null);
    await maple.equipCosmetic(item.id, !item.equipped);
  };

  const openShop = async () => {
    if (!storeUrl) return;
    try {
      await api.openMaplePage(storeUrl);
    } catch (error) {
      setShopError(errorMessage(error));
    }
  };
  const saveOutfit = (event: FormEvent) => {
    event.preventDefault();
    if (createCosmeticLoadout({ name: outfitName, skinId: null, capeId: null, cosmeticIds: equipped.map((item) => item.id) }, items)) setOutfitName("");
  };

  let body;
  if (!snapshot || (maple.busy && !signedIn)) {
    body = <Skeleton label={t("common.loading")} lines={3} />;
  } else if (!signedIn) {
    const account = data.account.state.phase === "signedIn";
    body = (
      <EmptyState
        icon="duo:nav_closet"
        title={t(account ? "closet.connectTitle" : "closet.signInTitle")}
        action={
          <Button variant="primary" onClick={() => (account ? void maple.restoreAccount() : onSignIn())}>
            {t(account ? "closet.connect" : "header.signIn")}
          </Button>
        }
      >
        {(account && maple.error) || t("closet.signInText")}
      </EmptyState>
    );
  } else if (maple.catalogBusy && items.length === 0) {
    body = <Skeleton label={t("common.loading")} lines={3} />;
  } else if (items.length === 0) {
    body = (
      <EmptyState
        icon="duo:nav_closet"
        title={t("closet.emptyTitle")}
        action={
          storeUrl && (
            <Button variant="primary" onClick={() => void api.openMaplePage(storeUrl).catch((error: unknown) => setShopError(errorMessage(error)))}>
              {t("closet.openShop")}
            </Button>
          )
        }
      >
        {t("closet.emptyText")}
      </EmptyState>
    );
  } else {
    body = (
      <div className="wardrobe">
        <WardrobeStage
          load={player}
          turn={trying ? KIND_RULES[kindOf(trying.kind)].view : equipped.length === 1 ? KIND_RULES[kindOf(equipped[0].kind)].view : EVERYTHING}
          waiting={!skin && !look.error}
          failed={skin ? null : look.error}
          onRetry={look.reload}
          title={trying?.name ?? look.name ?? snapshot.username ?? t("closet.title")}
          note={trying ? t("closet.trying") : equipped.length ? null : t("closet.nothing")}
        >
          {problem && <p className="error-text">{problem}</p>}
          {trying ? (
            <>
              {trying.owned ? (
                <Button variant="primary" block loading={maple.busy} onClick={() => void equip(trying)}>
                  {t("closet.equip")}
                </Button>
              ) : (
                <Button variant="primary" block onClick={() => void openShop()}>
                  {t("closet.openShop")}
                </Button>
              )}
              <Button variant="ghost" size="sm" block onClick={() => setTried(null)}>
                {t("closet.stopTrying")}
              </Button>
            </>
          ) : (
            equipped.length > 0 && (
              <ul className="worn" aria-label={t("closet.wearing")}>
                {equipped.map((item) => (
                  <li key={item.id}>
                    <Icon name={KIND_ICONS[kindOf(item.kind)]} />
                    <span>{item.name}</span>
                    <button type="button" disabled={maple.busy} aria-label={`${t("closet.takeOff")}: ${item.name}`} title={t("closet.takeOff")} onClick={() => void equip(item)}>
                      <Icon name="close" size={16} />
                    </button>
                  </li>
                ))}
              </ul>
            )
          )}
        </WardrobeStage>

        <div className="wardrobe-list">
          <div className="kind-bar" role="group" aria-label={t("closet.kindsAria")}>
            <KindChip on={kind === "all"} label={t("closet.all")} count={items.length} onClick={() => setKind("all")} />
            <KindChip on={kind === "owned"} label={t("closet.owned")} count={ownedItems.length} onClick={() => setKind("owned")} />
            <KindChip on={kind === "available"} label={t("closet.available")} count={items.length - ownedItems.length} onClick={() => setKind("available")} />
            <KindChip on={kind === "equipped"} label={t("closet.equippedOnly")} count={equipped.length} icon="check" onClick={() => setKind("equipped")} />
            {KINDS.filter((id) => counts.has(id)).map((id) => (
              <KindChip key={id} on={kind === id} label={t(KIND_RULES[id].label)} count={counts.get(id)!} icon={KIND_ICONS[id]} onClick={() => setKind(id)} />
            ))}
          </div>
          {visible.length > 0 ? (
            <ul className="picks">
              {visible.map((item) => (
                <CosmeticPick key={item.id} item={item} picked={tried === item.id} busy={maple.busy} onPick={() => setTried(tried === item.id ? null : item.id)} onEquip={() => void equip(item)} onGet={() => void openShop()} />
              ))}
            </ul>
          ) : (
            <EmptyState
              icon="search"
              title={t("closet.noMatchTitle")}
              action={
                <Button
                  onClick={() => {
                    setSearch("");
                    setKind("all");
                  }}
                >
                  {t("closet.showAll")}
                </Button>
              }
            >
              {t("closet.noMatchText")}
            </EmptyState>
          )}

          <section className="outfits" aria-labelledby="outfits-title">
            <h2 id="outfits-title">{t("closet.outfits")}</h2>
            <p>{t("closet.outfitsHelp")}</p>
            {outfits.length > 0 && (
              <ul>
                {outfits.map((outfit) => {
                  const ids = filterOwnedCosmeticIds(outfit.cosmeticIds, ownedItems);
                  return (
                    <li key={outfit.id}>
                      <button
                        type="button"
                        className="outfit"
                        disabled={maple.busy || ids.length === 0}
                        aria-label={t("closet.wearOutfit", { name: outfit.name })}
                        onClick={() => {
                          setTried(null);
                          void maple.wearCosmetics(ids);
                        }}
                      >
                        <Icon name="duo:nav_closet" size={24} />
                        <span>
                          <strong>{outfit.name}</strong>
                          <small>{t("closet.outfitCount", { count: ids.length })}</small>
                        </span>
                      </button>
                      <button type="button" className="outfit-delete" aria-label={t("closet.deleteOutfit", { name: outfit.name })} title={t("closet.deleteOutfit", { name: outfit.name })} onClick={() => deleteCosmeticLoadout(outfit.id)}>
                        <Icon name="delete" size={16} />
                      </button>
                    </li>
                  );
                })}
              </ul>
            )}
            <form onSubmit={saveOutfit}>
              <input className="input" value={outfitName} maxLength={40} aria-label={t("closet.outfitName")} placeholder={t("closet.outfitName")} onChange={(event) => setOutfitName(event.target.value)} />
              <Button type="submit" disabled={!outfitName.trim() || equipped.length === 0}>
                {t("closet.saveOutfit")}
              </Button>
            </form>
          </section>
        </div>
      </div>
    );
  }

  return (
    <div className="page wardrobe-page">
      <PageHeader
        title={t("closet.title")}
        actions={
          items.length > 0 && (
            <>
              <label className="search-field">
                <Icon name="search" size={16} />
                <input type="search" className="input" value={search} aria-label={t("closet.search")} placeholder={t("closet.search")} onChange={(event) => setSearch(event.target.value)} />
              </label>
              <IconButton label={t("closet.refresh")} variant="secondary" icon={<Icon name="refresh" />} disabled={maple.catalogBusy || maple.busy} onClick={() => void maple.loadCosmeticCatalog(true)} />
            </>
          )
        }
      >
        {t("closet.subtitle")}
      </PageHeader>
      {(shopError || (signedIn && maple.error)) && (
        <p className="page-notice is-bad" role="alert">
          {shopError ?? maple.error}
        </p>
      )}
      {body}
    </div>
  );
}

function KindChip({ on, label, count, icon, onClick }: { on: boolean; label: string; count: number; icon?: IconName; onClick: () => void }) {
  return (
    <button type="button" aria-pressed={on} onClick={onClick}>
      {icon && <Icon name={icon} />}
      {label}
      <small>{count}</small>
    </button>
  );
}

function CosmeticPick({ item, picked, busy, onPick, onEquip, onGet }: { item: MapleCosmeticItem; picked: boolean; busy: boolean; onPick: () => void; onEquip: () => void; onGet: () => void }) {
  const { t } = useTranslation();
  const kind = kindOf(item.kind);
  const load = useCallback(async () => [await cosmeticActor(item, false)], [item]);
  return (
    <PickCard
      name={item.name}
      note={`${t(KIND_RULES[kind].label)} · ${t(item.owned ? "closet.owned" : "closet.available")}`}
      label={t("closet.tryOn", { name: item.name })}
      badge={item.equipped ? t("closet.equipped") : null}
      picked={picked}
      load={canDraw(item) ? load : undefined}
      turn={KIND_RULES[kind].view}
      instead={{ icon: KIND_ICONS[kind], text: t("closet.noPreview") }}
      onPick={onPick}
    >
      {item.owned ? (
        <Button size="sm" block variant={item.equipped ? "ghost" : "secondary"} disabled={busy} aria-label={`${t(item.equipped ? "closet.takeOff" : "closet.equip")}: ${item.name}`} onClick={onEquip}>
          {t(item.equipped ? "closet.takeOff" : "closet.equip")}
        </Button>
      ) : (
        <Button size="sm" block variant="secondary" disabled={busy} onClick={onGet}>
          {t("closet.openShop")}
        </Button>
      )}
    </PickCard>
  );
}
