import type { ReactNode } from "react";

/** Shared page title treatment used by launcher sections. */
export function PageHeading({
  eyebrow,
  title,
  description,
  actions,
  className = "",
}: {
  eyebrow?: ReactNode;
  title: ReactNode;
  description?: ReactNode;
  actions?: ReactNode;
  className?: string;
}) {
  return (
    <header className={`ld-page-heading ${className}`.trim()}>
      <div className="ld-page-heading__copy">
        {eyebrow && <p className="ld-eyebrow">{eyebrow}</p>}
        <h1>{title}</h1>
        {description && <p className="ld-page-heading__description">{description}</p>}
      </div>
      {actions && <div className="ld-page-heading__actions">{actions}</div>}
    </header>
  );
}

/** Reusable section title for dashboard, account and library surfaces. */
export function SectionHeading({
  eyebrow,
  title,
  description,
  action,
  titleId,
  level = 2,
  className = "",
}: {
  eyebrow?: ReactNode;
  title: ReactNode;
  description?: ReactNode;
  action?: ReactNode;
  titleId?: string;
  level?: 2 | 3;
  className?: string;
}) {
  const Heading = level === 2 ? "h2" : "h3";
  return (
    <div className={`ld-section-heading ${className}`.trim()}>
      <div className="ld-section-heading__copy">
        {eyebrow && <span className="ld-eyebrow">{eyebrow}</span>}
        <Heading id={titleId}>{title}</Heading>
        {description && <p>{description}</p>}
      </div>
      {action && <div className="ld-section-heading__action">{action}</div>}
    </div>
  );
}

/** Small semantic status pill with the same restrained Website state language. */
export function StatusPill({
  children,
  tone = "neutral",
  className = "",
}: {
  children: ReactNode;
  tone?: "neutral" | "good" | "warn" | "bad" | "accent";
  className?: string;
}) {
  return <span className={`ld-status-pill ld-status-pill--${tone} ${className}`.trim()}>{children}</span>;
}

/** A small row of mutually exclusive filters. */
export function FilterChips<T extends string>({
  label,
  value,
  options,
  onChange,
}: {
  label: string;
  value: T;
  options: Array<{ value: T; label: string }>;
  onChange: (value: T) => void;
}) {
  return (
    <div className="mh-chips" role="group" aria-label={label}>
      {options.map((option) => (
        <button key={option.value} type="button" aria-pressed={option.value === value} onClick={() => onChange(option.value)}>
          {option.label}
        </button>
      ))}
    </div>
  );
}
