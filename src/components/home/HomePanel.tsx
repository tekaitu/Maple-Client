import type { ReactNode } from "react";

/** One widget on the board: its title, its actions, and a body that scrolls when the widget is made small. */
export function HomePanel({
  title,
  actions,
  className = "",
  children,
}: {
  title: string;
  actions?: ReactNode;
  className?: string;
  children: ReactNode;
}) {
  return (
    <section className={`hw ${className}`.trim()} aria-label={title}>
      <header className="hw-head">
        <h2>{title}</h2>
        {actions && <div className="hw-actions">{actions}</div>}
      </header>
      <div className="hw-body">{children}</div>
    </section>
  );
}
