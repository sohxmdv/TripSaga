import { STATUS_WORD, FAILURE_TYPE_WORD } from '../saga.js';

/** Small stroke icons. Decorative unless given a label. */
const PATHS = {
  check: 'M5 12.5l4.5 4.5L19 7.5',
  cross: 'M6.5 6.5l11 11M17.5 6.5l-11 11',
  undo: 'M9 7L4.5 11.5 9 16M5 11.5h9.5a5 5 0 010 10H11',
  plane: 'M10.5 20l1.5-6-6 1.5-1.5-1.5 6.5-3.5L13 4.5a1.5 1.5 0 012.5 1L14 11l4.5 3.5V16l-5-1.5-1 5.5z',
  bed: 'M3 18V7M3 13h18v5M21 13a3 3 0 00-3-3h-7v3M6.5 11.5a1.5 1.5 0 100-.01',
  card: 'M3 6.5h18v11H3zM3 10h18M6.5 14.5h4',
  flag: 'M5 21V4M5 4h11l-2 4 2 4H5',
  start: 'M12 4v4M12 16v4M4 12h4M16 12h4M12 12h.01',
  alert: 'M12 4l9 16H3zM12 10v4M12 17h.01',
  info: 'M12 8h.01M11 11.5h1v5h1M12 3a9 9 0 100 18 9 9 0 000-18z',
  skip: 'M5 6l7 6-7 6zM13 6l7 6-7 6z',
  replay: 'M4 12a8 8 0 108-8H8M8 4L5 7l3 3',
  refresh: 'M20 12a8 8 0 11-2.3-5.6M20 4v4.5h-4.5',
  logout: 'M14 4h5v16h-5M10 8l-4 4 4 4M6 12h10',
  chevron: 'M9 6l6 6-6 6',
  minus: 'M6 12h12',
  wallet: 'M4 7.5h14a2 2 0 012 2v8a2 2 0 01-2 2H4zM4 7.5l11-3v3M15.5 13.5h.01',
};

export function Icon({ name, size = 20, label, className = '' }) {
  return (
    <svg
      className={`icon ${className}`}
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.8"
      strokeLinecap="round"
      strokeLinejoin="round"
      role={label ? 'img' : undefined}
      aria-label={label}
      aria-hidden={label ? undefined : true}
      focusable="false"
    >
      <path d={PATHS[name]} />
    </svg>
  );
}

export function Loading({ label = 'Loading' }) {
  return (
    <div className="loading" role="status">
      <span className="loading-dots" aria-hidden="true"><i /><i /><i /></span>
      <span>{label}…</span>
    </div>
  );
}

export function ErrorNote({ children, onRetry, title = 'Something went wrong' }) {
  return (
    <div className="note note-failure" role="alert">
      <Icon name="alert" />
      <div>
        <strong>{title}</strong>
        <p>{children}</p>
        {onRetry && <button type="button" className="btn btn-quiet" onClick={onRetry}>Try again</button>}
      </div>
    </div>
  );
}

export function Empty({ title, children, action }) {
  return (
    <div className="empty">
      <svg className="empty-art" viewBox="0 0 160 48" aria-hidden="true">
        <path d="M8 40 C 50 40, 60 8, 100 8 S 150 24, 152 24" fill="none" stroke="currentColor" strokeWidth="2" strokeDasharray="4 6" />
        <circle cx="8" cy="40" r="5" fill="currentColor" />
        <circle cx="152" cy="24" r="5" fill="none" stroke="currentColor" strokeWidth="2" />
      </svg>
      <h3>{title}</h3>
      {children && <p>{children}</p>}
      {action}
    </div>
  );
}

/** An accessible on/off switch with a visible word, not only a coloured knob. */
export function Switch({ checked, onChange, disabled, label, busy }) {
  return (
    <button
      type="button"
      role="switch"
      aria-checked={checked}
      aria-label={label}
      className={`switch ${checked ? 'is-on' : ''}`}
      disabled={disabled}
      aria-busy={busy || undefined}
      onClick={() => onChange(!checked)}
    >
      <span className="switch-track" aria-hidden="true"><span className="switch-knob" /></span>
      <span className="switch-word">{busy ? 'Saving' : checked ? 'On' : 'Off'}</span>
    </button>
  );
}

const STATUS_ICON = { CONFIRMED: 'check', FAILED: 'cross', PENDING: 'minus' };
const STATUS_TONE = { CONFIRMED: 'success', FAILED: 'failure', PENDING: 'neutral' };

export function StatusBadge({ status }) {
  return (
    <span className={`badge badge-${STATUS_TONE[status] || 'neutral'}`}>
      <Icon name={STATUS_ICON[status] || 'minus'} size={14} />
      {STATUS_WORD[status] || status}
    </span>
  );
}

export function FailureTag({ type }) {
  if (!type) return null;
  return <span className={`tag tag-${type.toLowerCase()}`}>{FAILURE_TYPE_WORD[type] || type}</span>;
}

export function PageHeader({ eyebrow, title, children }) {
  return (
    <header className="page-header">
      {eyebrow && <p className="eyebrow">{eyebrow}</p>}
      <h1>{title}</h1>
      {children && <div className="page-header-extra">{children}</div>}
    </header>
  );
}
