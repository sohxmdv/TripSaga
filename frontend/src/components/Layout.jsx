import { NavLink, Outlet, useNavigate } from 'react-router-dom';
import { useAuth } from '../auth.jsx';
import { Icon } from './ui.jsx';

const NAV = {
  USER: [
    { to: '/book', label: 'Book a trip' },
    { to: '/trips', label: 'My trips' },
    { to: '/payments', label: 'Payments' },
  ],
  ADMIN: [
    { to: '/admin/controls', label: 'Failure controls' },
    { to: '/admin/bookings', label: 'All bookings' },
    { to: '/admin/inventory', label: 'Inventory' },
    { to: '/admin/payments', label: 'Payments' },
  ],
};

export default function Layout() {
  const { user, logout } = useAuth();
  const navigate = useNavigate();
  const links = NAV[user?.role] || [];

  return (
    <div className="shell">
      <a className="skip-link" href="#main">Skip to content</a>
      <header className="topbar">
        <div className="topbar-inner">
          <span className="brand" aria-label="TripSaga">
            <svg viewBox="0 0 32 32" width="28" height="28" aria-hidden="true">
              <path d="M4 24 C 12 24, 14 8, 22 8" fill="none" stroke="currentColor" strokeWidth="2.2" strokeDasharray="3 3.5" />
              <circle cx="4" cy="24" r="3" fill="var(--accent)" />
              <circle cx="25" cy="8" r="4" fill="none" stroke="currentColor" strokeWidth="2.2" />
            </svg>
            TripSaga
          </span>
          <nav aria-label="Main">
            <ul className="nav">
              {links.map((l) => (
                <li key={l.to}><NavLink to={l.to}>{l.label}</NavLink></li>
              ))}
            </ul>
          </nav>
          <div className="who">
            <span className="who-name">
              {user?.username}
              <span className={`role role-${user?.role?.toLowerCase()}`}>{user?.role === 'ADMIN' ? 'Admin' : 'Traveller'}</span>
            </span>
            <button
              type="button"
              className="btn btn-ghost"
              onClick={async () => { await logout(); navigate('/login', { replace: true }); }}
            >
              <Icon name="logout" size={16} /> <span className="signout-word">Sign out</span>
            </button>
          </div>
        </div>
      </header>
      <main id="main" className="main" tabIndex={-1}>
        <Outlet />
      </main>
    </div>
  );
}
