import { useState } from "react";
import type { MapleCosmeticItem, SkinEntry } from "../api/types";
import {
  createCosmeticLoadout,
  deleteCosmeticLoadout,
  toggleFavoriteSkin,
  useCosmeticLoadouts,
  useFavoriteSkins,
} from "../core/cosmeticLoadouts";
import { useTranslation } from "../i18n";
import { Badge } from "./ui";

export function SkinLoadoutsPanel({
  skins,
  selectedSkin,
  ownedCosmetics,
  onSelectSkin,
}: {
  skins: SkinEntry[];
  selectedSkin: SkinEntry | null;
  ownedCosmetics: MapleCosmeticItem[];
  onSelectSkin: (skinId: string) => void;
}) {
  const { t } = useTranslation();
  const favIds = useFavoriteSkins();
  const loadouts = useCosmeticLoadouts();
  const [name, setName] = useState("");
  const [selectedCosmeticIds, setSelectedCosmeticIds] = useState<string[]>([]);
  const [onlyFavs, setOnlyFavs] = useState(false);
  const [savedNotice, setSavedNotice] = useState<string | null>(null);
  const [confirmDeleteId, setConfirmDeleteId] = useState<string | null>(null);

  const visibleSkins = onlyFavs ? skins.filter((s) => favIds.includes(s.id)) : skins;

  const toggleCosmeticPick = (id: string) => {
    setSelectedCosmeticIds((prev) =>
      prev.includes(id) ? prev.filter((item) => item !== id) : [...prev, id],
    );
  };

  const handleSaveLoadout = () => {
    const clean = name.trim();
    if (!clean) return;
    const saved = createCosmeticLoadout(
      {
        name: clean,
        skinId: selectedSkin?.id ?? null,
        capeId: null,
        cosmeticIds: selectedCosmeticIds,
      },
      ownedCosmetics,
    );
    setName("");
    setSelectedCosmeticIds([]);
    if (saved) {
      setSavedNotice(t("ecosystem.skins.loadoutSaved", { name: saved.name }));
    }
  };

  return (
    <section className="eco-panel" aria-label={t("ecosystem.skins.title")}>
      <div className="eco-panel-head">
        <div>
          <span className="section-kicker">{t("ecosystem.skins.kicker")}</span>
          <h2 className="eco-panel-title">{t("ecosystem.skins.title")}</h2>
        </div>
        <button
          type="button"
          className={`btn btn-small ${onlyFavs ? "btn-primary" : ""}`.trim()}
          aria-pressed={onlyFavs}
          onClick={() => setOnlyFavs((v) => !v)}
        >
          {onlyFavs
            ? t("ecosystem.skins.showingFavs")
            : t("ecosystem.skins.favoritesCount", { count: favIds.length })}
        </button>
      </div>

      <div className="eco-share-grid">
        <div className="eco-share-box">
          <h3>{t("ecosystem.skins.savedFavorites")}</h3>
          {visibleSkins.length === 0 ? (
            <p className="muted small">
              {onlyFavs ? t("ecosystem.skins.favsEmpty") : t("ecosystem.skins.libraryEmpty")}
            </p>
          ) : (
            <ul className="eco-issue-list">
              {visibleSkins.slice(0, 8).map((skin) => {
                const fav = favIds.includes(skin.id);
                return (
                  <li key={skin.id} className="eco-issue-row">
                    <button
                      type="button"
                      className="eco-preset-btn"
                      onClick={() => onSelectSkin(skin.id)}
                    >
                      <strong>{skin.name}</strong>
                      <span className="muted small">{skin.model}</span>
                    </button>
                    <button
                      type="button"
                      className="eco-star-btn"
                      aria-label={fav ? `Unfavorite ${skin.name}` : `Favorite ${skin.name}`}
                      onClick={() => toggleFavoriteSkin(skin.id)}
                    >
                      {fav ? "★" : "☆"}
                    </button>
                  </li>
                );
              })}
            </ul>
          )}
        </div>

        <div className="eco-share-box">
          <h3>{t("ecosystem.skins.loadoutsTitle")}</h3>
          <p className="muted small">{t("ecosystem.skins.loadoutsHelp")}</p>
          <form
            className="eco-toolbar"
            onSubmit={(e) => {
              e.preventDefault();
              handleSaveLoadout();
            }}
          >
            <input
              type="text"
              className="input"
              placeholder={t("ecosystem.skins.loadoutPlaceholder")}
              maxLength={40}
              value={name}
              onChange={(e) => setName(e.target.value)}
            />
            <button type="submit" className="btn btn-primary btn-small" disabled={!name.trim()}>
              {t("ecosystem.skins.saveLoadout")}
            </button>
          </form>
          {savedNotice && (
            <p className="eco-inline-notice" role="status">
              {savedNotice}
            </p>
          )}
          {ownedCosmetics.length > 0 && (
            <div className="eco-accent-row">
              {ownedCosmetics.map((cos) => {
                const on = selectedCosmeticIds.includes(cos.id);
                return (
                  <button
                    key={cos.id}
                    type="button"
                    className={`eco-accent-btn ${on ? "is-active" : ""}`.trim()}
                    aria-pressed={on}
                    onClick={() => toggleCosmeticPick(cos.id)}
                  >
                    {cos.name}
                  </button>
                );
              })}
            </div>
          )}
          {loadouts.length === 0 ? (
            <p className="muted small">{t("ecosystem.skins.loadoutsEmpty")}</p>
          ) : (
            <ul className="eco-issue-list">
              {loadouts.map((lo) => {
                const skin = lo.skinId ? skins.find((s) => s.id === lo.skinId) : null;
                const confirming = confirmDeleteId === lo.id;
                return (
                  <li key={lo.id} className="eco-issue-row">
                    <div>
                      <strong>{lo.name}</strong>
                      <p className="muted small">
                        {t("ecosystem.skins.skinLabel")}: {skin ? skin.name : t("ecosystem.skins.accountDefault")} ·{" "}
                        {t("ecosystem.skins.ownedCosmeticsCount", { count: lo.cosmeticIds.length })}
                      </p>
                    </div>
                    <div className="row" style={{ gap: 6, flexWrap: "wrap" }}>
                      {skin && (
                        <button type="button" className="btn btn-small" onClick={() => onSelectSkin(skin.id)}>
                          {t("ecosystem.skins.preview")}
                        </button>
                      )}
                      <span title={t("ecosystem.skins.verifiedHint")}>
                        <Badge tone="good">{t("ecosystem.skins.verified")}</Badge>
                      </span>
                      {confirming ? (
                        <>
                          <button
                            type="button"
                            className="btn btn-small btn-primary"
                            onClick={() => {
                              deleteCosmeticLoadout(lo.id);
                              setConfirmDeleteId(null);
                            }}
                          >
                            {t("ecosystem.common.confirmDelete")}
                          </button>
                          <button type="button" className="btn btn-small" onClick={() => setConfirmDeleteId(null)}>
                            {t("ecosystem.common.cancel")}
                          </button>
                        </>
                      ) : (
                        <button type="button" className="btn btn-small" onClick={() => setConfirmDeleteId(lo.id)}>
                          {t("ecosystem.common.delete")}
                        </button>
                      )}
                    </div>
                  </li>
                );
              })}
            </ul>
          )}
        </div>
      </div>
    </section>
  );
}
