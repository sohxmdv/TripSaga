// All calls go to /api/... (the gateway, via the Vite proxy). Errors become an ApiError with a
// readable message and the HTTP status (0 = no response at all).

const TOKEN_KEY = 'tripsaga.token';
const EXPIRES_KEY = 'tripsaga.tokenExpiresAt';

export class ApiError extends Error {
  constructor(message, status) {
    super(message);
    this.status = status;
  }
}

/** Expiry of a JWT from its exp claim (read for timing only; the server verifies the signature). */
function expiryFromJwt(token) {
  try {
    const part = token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/');
    const exp = JSON.parse(atob(part.padEnd(part.length + ((4 - (part.length % 4)) % 4), '='))).exp;
    return typeof exp === 'number' ? exp * 1000 : null;
  } catch {
    return null;
  }
}

/**
 * The login JWT and when it expires, in sessionStorage (closing the tab logs out). Logout is
 * stateless on the server, so dropping the token here is what ends the session in this browser.
 */
export const tokenStore = {
  /** Milliseconds since epoch, or null if unknown. */
  expiresAt: () => {
    const v = Number(sessionStorage.getItem(EXPIRES_KEY));
    return Number.isFinite(v) && v > 0 ? v : null;
  },
  expired() {
    const at = this.expiresAt();
    return at != null && Date.now() >= at;
  },
  /** The raw token, even if expired; use valid() before sending it. */
  raw: () => sessionStorage.getItem(TOKEN_KEY),
  /** The token if it has not expired, else null. */
  get() {
    const t = this.raw();
    return t && !this.expired() ? t : null;
  },
  set(token, expiresAt) {
    const at = expiresAt ? Date.parse(expiresAt) : expiryFromJwt(token);
    sessionStorage.setItem(TOKEN_KEY, token);
    if (at) sessionStorage.setItem(EXPIRES_KEY, String(at));
    else sessionStorage.removeItem(EXPIRES_KEY);
  },
  clear: () => {
    sessionStorage.removeItem(TOKEN_KEY);
    sessionStorage.removeItem(EXPIRES_KEY);
  },
};

/** Called when the server says the token is no longer valid (set by the auth provider). */
let onUnauthorized = () => {};
export const setUnauthorizedHandler = (fn) => {
  onUnauthorized = fn;
};

async function request(path, options = {}) {
  // An expired token is never sent: end the session here instead of waiting for a 401.
  if (tokenStore.raw() && tokenStore.expired() && path !== '/auth/login') onUnauthorized();
  const token = tokenStore.get();
  const headers = { 'Content-Type': 'application/json' };
  if (token) headers.Authorization = `Bearer ${token}`;
  let response;
  try {
    response = await fetch(`/api${path}`, { ...options, headers });
  } catch {
    throw new ApiError('Cannot reach TripSaga right now. Check your connection and try again.', 0);
  }
  const text = await response.text();
  let body = null;
  try {
    body = text ? JSON.parse(text) : null;
  } catch {
    body = null;
  }
  if (!response.ok) {
    if (response.status === 401 && token && path !== '/auth/login') onUnauthorized();
    const fallback = response.status >= 500
      ? 'A TripSaga service is not responding. Try again in a moment.'
      : `Request failed (HTTP ${response.status})`;
    throw new ApiError(body?.message || fallback, response.status);
  }
  return body;
}

const json = (method, data) => ({ method, body: JSON.stringify(data) });

export const login = (username, password) => request('/auth/login', json('POST', { username, password }));
/** Creates a traveller account (never an admin) and returns the same shape as login. */
export const register = (username, password) => request('/auth/register', json('POST', { username, password }));
export const logout = () => request('/auth/logout', { method: 'POST' });
export const me = () => request('/auth/me');

export const getFlights = () => request('/flights');
export const getHotels = () => request('/hotels');

export const getMyBookings = () => request('/bookings');
export const getMyBooking = (id) => request(`/bookings/${id}`);
export const createBooking = (data) => request('/bookings', json('POST', data));

export const getWallet = () => request('/wallet');
export const resetWallet = (username) => request(`/admin/wallets/${encodeURIComponent(username)}/reset`, { method: 'POST' });

// Admin inventory (flight-service / hotel-service through the gateway). Counts are compare-and-set:
// pass the count you were looking at; a 409 means a booking changed it meanwhile.
export const adminFlights = () => request('/admin/flights');
export const createFlight = (data) => request('/admin/flights', json('POST', data));
export const updateFlight = (id, data) => request(`/admin/flights/${id}`, json('PUT', data));
export const setFlightSeats = (id, availableSeats, expectedAvailableSeats) =>
  request(`/admin/flights/${id}/seats`, json('PUT', { availableSeats, expectedAvailableSeats }));
export const setFlightActive = (id, active) => request(`/admin/flights/${id}/active`, json('PUT', { active }));
export const adminHotels = () => request('/admin/hotels');
export const createHotel = (data) => request('/admin/hotels', json('POST', data));
export const updateHotel = (id, data) => request(`/admin/hotels/${id}`, json('PUT', data));
export const setHotelRooms = (id, availableRooms, expectedAvailableRooms) =>
  request(`/admin/hotels/${id}/rooms`, json('PUT', { availableRooms, expectedAvailableRooms }));
export const setHotelActive = (id, active) => request(`/admin/hotels/${id}/active`, json('PUT', { active }));

// Payments (payment-service through the gateway; the owner is taken from the token).
export const getMyPayments = () => request('/me/payments');
export const getMyPayment = (id) => request(`/me/payments/${id}`);
export const getMyWalletLedger = () => request('/me/wallet');
export const getAdminPayments = (filters = {}) => {
  const q = new URLSearchParams(Object.entries(filters).filter(([, v]) => v !== '' && v != null)).toString();
  return request(`/admin/payments${q ? `?${q}` : ''}`);
};
export const getAdminPayment = (id) => request(`/admin/payments/${id}`);

export const getAllBookings = () => request('/admin/bookings');
export const getAnyBooking = (id) => request(`/admin/bookings/${id}`);
export const getRules = () => request('/admin/failure-rules');
export const setRule = (type, targetId, enabled) =>
  request('/admin/failure-rules', json('PUT', { type, targetId: targetId ?? undefined, enabled }));
export const resetRules = () => request('/admin/failure-rules', { method: 'DELETE' });
