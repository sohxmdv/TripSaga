import { useState } from 'react';
import { Link, Navigate, useLocation, useNavigate } from 'react-router-dom';
import { useAuth, homeFor } from '../auth.jsx';
import { Icon } from '../components/ui.jsx';

// Same rules as booking-service (AuthService.register); the server checks them again.
const USERNAME = /^[A-Za-z0-9][A-Za-z0-9._-]{2,29}$/;
const MIN_PASSWORD = 8;
const bytes = (s) => new TextEncoder().encode(s).length;

function signupProblem(username, password, confirm) {
  if (!USERNAME.test(username.trim())) return 'Username: 3 to 30 letters, digits, dot, dash or underscore, starting with a letter or digit.';
  if (password.length < MIN_PASSWORD) return `Password: at least ${MIN_PASSWORD} characters.`;
  if (!password.trim()) return 'Password cannot be only spaces.';
  if (bytes(password) > 72) return 'Password is too long (at most 72 bytes).';
  if (password !== confirm) return 'The two passwords do not match.';
  return null;
}

/** Sign in, or (signup) create a traveller account. Both end signed in. */
export default function Login({ signup = false }) {
  const { user, login, register, notice } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [confirm, setConfirm] = useState('');
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);

  if (user) return <Navigate to={homeFor(user)} replace />;

  async function submit(e) {
    e.preventDefault();
    if (signup) {
      const problem = signupProblem(username, password, confirm);
      if (problem) { setError(problem); return; }
    }
    setBusy(true);
    setError(null);
    try {
      if (signup) {
        await register(username.trim(), password);
        navigate('/book', { replace: true });
        return;
      }
      const r = await login(username, password);
      const from = location.state?.from;
      const allowed = from && (r.role === 'ADMIN' ? from.startsWith('/admin') : !from.startsWith('/admin'));
      navigate(allowed ? from : homeFor(r), { replace: true });
    } catch (err) {
      if (signup) setError(err.status === 409 ? 'That username is taken. Try another one.' : err.message);
      else setError(err.status === 401 ? 'That username and password do not match.' : err.message);
      setBusy(false);
    }
  }

  return (
    <div className="login">
      <section className="login-art" aria-hidden="true">
        <svg viewBox="0 0 400 300" className="login-route">
          <path d="M30 250 C 120 250, 110 120, 200 120 S 300 40, 370 50" fill="none" stroke="currentColor" strokeWidth="2.5" strokeDasharray="6 9" />
          {[[30, 250], [137, 170], [200, 120], [280, 72], [370, 50]].map(([x, y], i) => (
            <circle key={i} cx={x} cy={y} r={i === 0 ? 8 : 6} fill={i === 0 ? 'var(--accent)' : 'var(--ink)'} stroke="currentColor" strokeWidth="2.5" />
          ))}
        </svg>
        <p className="login-tag">Flight, hotel and payment. One checkout.</p>
      </section>

      <section className="login-panel">
        <span className="brand brand-lg">TripSaga</span>
        <h1>{signup ? 'Create an account' : 'Sign in'}</h1>
        {notice && !signup && <p className="note note-info" role="status"><Icon name="info" /> {notice}</p>}
        <form onSubmit={submit} className="form" noValidate>
          <label className="field">
            <span>Username</span>
            <input autoComplete="username" value={username} onChange={(e) => setUsername(e.target.value)} required autoFocus
              aria-describedby={signup ? 'username-hint' : undefined} maxLength={signup ? 30 : undefined} />
          </label>
          {signup && <p id="username-hint" className="field-help">3 to 30 letters, digits, dot, dash or underscore.</p>}
          <label className="field">
            <span>Password</span>
            <input type="password" autoComplete={signup ? 'new-password' : 'current-password'} value={password}
              onChange={(e) => setPassword(e.target.value)} required aria-describedby={signup ? 'password-hint' : undefined} />
          </label>
          {signup && <p id="password-hint" className="field-help">At least {MIN_PASSWORD} characters.</p>}
          {signup && (
            <label className="field">
              <span>Repeat password</span>
              <input type="password" autoComplete="new-password" value={confirm} onChange={(e) => setConfirm(e.target.value)} required />
            </label>
          )}
          {error && <p className="field-error" role="alert"><Icon name="alert" size={16} /> {error}</p>}
          <button className="btn btn-primary btn-wide" disabled={busy || !username || !password || (signup && !confirm)}>
            {signup ? (busy ? 'Creating account…' : 'Create account') : (busy ? 'Signing in…' : 'Sign in')}
          </button>
        </form>
        {signup ? (
          <p className="muted small">Already have an account? <Link to="/login">Sign in</Link>. New accounts are travellers; admin accounts are set up by whoever runs this server.</p>
        ) : (
          <p className="muted small">New here? <Link to="/signup">Create an account</Link>.</p>
        )}
      </section>
    </div>
  );
}
