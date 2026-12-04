import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react';
import { Navigate, useLocation } from 'react-router-dom';
import * as api from './api.js';
import { Loading } from './components/ui.jsx';

const AuthContext = createContext(null);

const EXPIRED = 'Your session has expired. Please sign in again.';

/**
 * Holds the logged-in user. The JWT and its expiry live in sessionStorage, so closing the tab logs
 * out. The session ends at the token's expiry (a timer), on any 401, or on Sign out.
 */
export function AuthProvider({ children }) {
  const [user, setUser] = useState(null);
  const [checking, setChecking] = useState(() => Boolean(api.tokenStore.get()));
  const [notice, setNotice] = useState(null);

  const drop = useCallback((message) => {
    api.tokenStore.clear();
    setUser(null);
    setNotice(message || null);
  }, []);

  useEffect(() => {
    api.setUnauthorizedHandler(() => drop(api.tokenStore.expired() ? EXPIRED : 'Your session has ended. Please sign in again.'));
    if (api.tokenStore.raw() && api.tokenStore.expired()) {
      drop(EXPIRED);
      return;
    }
    if (!api.tokenStore.get()) return;
    api.me()
      .then((u) => setUser(u))
      .catch(() => api.tokenStore.clear())
      .finally(() => setChecking(false));
  }, [drop]);

  // Sign out when the token expires, even if the page is idle.
  useEffect(() => {
    const at = user && api.tokenStore.expiresAt();
    if (!at) return undefined;
    const id = setTimeout(() => drop(EXPIRED), Math.max(0, Math.min(at - Date.now(), 2 ** 31 - 1)));
    return () => clearTimeout(id);
  }, [user, drop]);

  const value = useMemo(() => ({
    user,
    checking,
    notice,
    async login(username, password) {
      const r = await api.login(username, password);
      api.tokenStore.set(r.token, r.expiresAt);
      setNotice(null);
      setUser({ username: r.username, role: r.role });
      return r;
    },
    async register(username, password) {
      const r = await api.register(username, password);
      api.tokenStore.set(r.token, r.expiresAt);
      setNotice(null);
      setUser({ username: r.username, role: r.role });
      return r;
    },
    async logout() {
      // The server keeps no sessions (stateless JWT): dropping the token is the logout.
      try { await api.logout(); } catch { /* dropped either way */ }
      drop(null);
    },
  }), [user, checking, notice, drop]);

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export const useAuth = () => useContext(AuthContext);

export const homeFor = (user) => (user?.role === 'ADMIN' ? '/admin/controls' : '/book');

/** Route guard. Screens are hidden by role here, but the server enforces the same rules. */
export function RequireRole({ role, children }) {
  const { user, checking } = useAuth();
  const location = useLocation();
  if (checking) return <Loading label="Checking your session" />;
  if (!user) return <Navigate to="/login" replace state={{ from: location.pathname }} />;
  if (role && user.role !== role) return <Navigate to={homeFor(user)} replace />;
  return children;
}
