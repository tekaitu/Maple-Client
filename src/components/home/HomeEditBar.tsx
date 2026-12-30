import { useEffect, useState } from "react";
import { sameLayout } from "../../core/gridLayout";
import {
  DEFAULT_HOME_ITEMS,
  HOME_WIDGET_IDS,
  MAX_SAVED_LAYOUTS,
  applyNamedHomeLayout,
  canUndoHomeLayout,
  deleteNamedHomeLayout,
  forgetHomeHistory,
  resetHomeLayout,
  saveNamedHomeLayout,
  showHomeWidget,
  undoHomeLayout,
  useHomeLayout,
  type HomeWidgetId,
} from "../../core/homeLayout";
import { useTranslation } from "../../i18n";
import { Button } from "../Button";
import { Icon } from "../Icon";

/** What Home offers while it is edited. It floats above the page, so the page stays visible and usable below it. */
export function HomeEditBar({ label, onDone }: { label: (id: HomeWidgetId) => string; onDone: () => void }) {
  const { t } = useTranslation();
  const { items, savedLayouts } = useHomeLayout();
  const [layoutsOpen, setLayoutsOpen] = useState(false);
  const [name, setName] = useState("");
  const hidden = HOME_WIDGET_IDS.filter((id) => !items.some((item) => item.id === id));
  const isDefault = sameLayout(items, DEFAULT_HOME_ITEMS);
  const full = savedLayouts.length >= MAX_SAVED_LAYOUTS && !savedLayouts.some((layout) => layout.name.toLowerCase() === name.trim().toLowerCase());

  useEffect(() => {
    forgetHomeHistory();
    return forgetHomeHistory;
  }, []);

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        event.preventDefault();
        if (layoutsOpen) setLayoutsOpen(false);
        else onDone();
      } else if ((event.ctrlKey || event.metaKey) && !event.shiftKey && event.key.toLowerCase() === "z") {
        if (event.target instanceof HTMLInputElement) return;
        event.preventDefault();
        undoHomeLayout();
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [layoutsOpen, onDone]);

  return (
    <div className="home-editbar glass" role="region" aria-label={t("launcher.editHome")}>
      {layoutsOpen && (
        <div className="home-layouts">
          <ul>
            <li>
              <button type="button" aria-pressed={isDefault} onClick={resetHomeLayout}>
                <span>{t("launcher.layoutDefault")}</span>
                {isDefault && <Icon name="check" size={16} />}
              </button>
            </li>
            {savedLayouts.map((layout) => {
              const current = sameLayout(items, layout.items);
              return (
                <li key={layout.id}>
                  <button type="button" aria-pressed={current} onClick={() => applyNamedHomeLayout(layout.id)}>
                    <span>{layout.name}</span>
                    {current && <Icon name="check" size={16} />}
                  </button>
                  <button
                    type="button"
                    className="home-layouts__delete"
                    aria-label={t("launcher.layoutDelete", { name: layout.name })}
                    title={t("launcher.layoutDelete", { name: layout.name })}
                    onClick={() => deleteNamedHomeLayout(layout.id)}
                  >
                    <Icon name="delete" size={16} />
                  </button>
                </li>
              );
            })}
          </ul>
          <form
            onSubmit={(event) => {
              event.preventDefault();
              if (saveNamedHomeLayout(name)) setName("");
            }}
          >
            <input
              className="input"
              value={name}
              maxLength={36}
              spellCheck={false}
              aria-label={t("launcher.layoutName")}
              placeholder={t("launcher.layoutName")}
              onChange={(event) => setName(event.target.value)}
            />
            <Button type="submit" size="sm" disabled={!name.trim() || full}>{t("launcher.layoutSave")}</Button>
          </form>
          {full && name.trim() && <p role="status">{t("launcher.layoutFull")}</p>}
        </div>
      )}
      {hidden.length > 0 && (
        <div className="home-hidden" role="group" aria-label={t("launcher.editHidden")}>
          {hidden.map((id) => (
            <button key={id} type="button" aria-label={t("launcher.editAdd", { name: label(id) })} onClick={() => showHomeWidget(id)}>
              <Icon name="add" size={16} />
              {label(id)}
            </button>
          ))}
        </div>
      )}
      <div className="home-editbar__row">
        <p>{t("launcher.editAuto")}</p>
        <Button size="sm" variant="ghost" disabled={!canUndoHomeLayout()} onClick={undoHomeLayout}>{t("launcher.editUndo")}</Button>
        <Button size="sm" variant="ghost" disabled={isDefault} onClick={resetHomeLayout}>{t("launcher.editRestore")}</Button>
        <Button size="sm" aria-expanded={layoutsOpen} onClick={() => setLayoutsOpen((open) => !open)}>{t("launcher.layouts")}</Button>
        <Button size="sm" variant="primary" onClick={onDone}>{t("launcher.editDone")}</Button>
      </div>
    </div>
  );
}
