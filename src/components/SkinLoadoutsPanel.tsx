import { useState } from "react";
import type { MapleCosmeticItem, SkinEntry } from "../api/types";
import {
  createCosmeticLoadout,
  deleteCosmeticLoadout,
  toggleFavoriteSkin,
  useCosmeticLoadouts,
  useFavoriteSkins,
} from "../core/cosmeticLoadouts";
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
  const favIds = useFavoriteSkins();
  const loadouts = useCosmeticLoadouts();
  const [name, setName] = useState("");
  const [selectedCosmeticIds, setSelectedCosmeticIds] = useState<string[]>([]);
  const [onlyFavs, setOnlyFavs] = useState(false);

  const visibleSkins = onlyFavs ? skins.filter((s) => favIds.includes(s.id)) : skins;

  const toggleCosmeticPick = (id: string) => {
    setSelectedCosmeticIds((prev) =>
      prev.includes(id) ? prev.filter((item) => item !== id) : [...prev, id],
    );
  };

  const handleSaveLoadout = () => {
    if (!name.trim()) return;
    createCosmeticLoadout(
      {
        name,
        skinId: selectedSkin?.id ?? null,
        capeId: null,
        cosmeticIds: selectedCosmeticIds,
      },
      ownedCosmetics,
    );
    setName("");
    setSelectedCosmeticIds([]);
  };

  return (
    <section className="eco-panel" aria-label="Skin favorites and cosmetic loadouts">
      <div className="eco-panel-head">
        <div>
          <span className="section-kicker">CHARACTER STUDIO</span>
          <h2 className="eco-panel-title">Favorites &amp; Cosmetic Loadouts</h2>
        </div>
        <button
          type="button"
          className={`btn btn-small ${onlyFavs ? "btn-primary" : ""}`.trim()}
          aria-pressed={onlyFavs}
          onClick={() => setOnlyFavs((v) => !v)}
        >
          {onlyFavs ? "★ Showing favorites" : `☆ Favorites (${favIds.length})`}
        </button>
      </div>

      <div className="eco-share-grid">
        <div className="eco-share-box">
          <h3>Saved Skin Favorites</h3>
          {visibleSkins.length === 0 ? (
            <p className="muted small">
              {onlyFavs ? "No favorite skins pinned yet." : "Add skins to your library to pin favorites here."}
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
          <h3>Cosmetic Loadouts</h3>
          <p className="muted small">
            Combine your selected skin with server-verified Maple cosmetics you own. Unowned items are never unlocked locally.
          </p>
          <div className="eco-toolbar">
            <input
              type="text"
              className="input"
              placeholder="Loadout name (e.g. Tournament)"
              maxLength={40}
              value={name}
              onChange={(e) => setName(e.target.value)}
            />
            <button type="button" className="btn btn-primary btn-small" disabled={!name.trim()} onClick={handleSaveLoadout}>
              Save loadout
            </button>
          </div>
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
            <p className="muted small">No saved loadouts yet.</p>
          ) : (
            <ul className="eco-issue-list">
              {loadouts.map((lo) => {
                const skin = lo.skinId ? skins.find((s) => s.id === lo.skinId) : null;
                return (
                  <li key={lo.id} className="eco-issue-row">
                    <div>
                      <strong>{lo.name}</strong>
                      <p className="muted small">
                        Skin: {skin ? skin.name : "Account default"} ·{" "}
                        {lo.cosmeticIds.length} owned cosmetic{lo.cosmeticIds.length === 1 ? "" : "s"}
                      </p>
                    </div>
                    <div className="row" style={{ gap: 6 }}>
                      {skin && (
                        <button type="button" className="btn btn-small" onClick={() => onSelectSkin(skin.id)}>
                          Preview
                        </button>
                      )}
                      <Badge tone="good">Verified</Badge>
                      <button type="button" className="btn btn-small" onClick={() => deleteCosmeticLoadout(lo.id)}>
                        Delete
                      </button>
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
