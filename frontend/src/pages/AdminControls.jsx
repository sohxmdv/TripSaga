import { useCallback, useEffect, useState } from 'react';
import { getRules, setRule, resetRules, resetWallet } from '../api.js';
import { useInventory } from '../useInventory.js';
import { formatMoney, formatDateTime } from '../format.js';
import { Loading, ErrorNote, Empty, PageHeader, Switch, Icon } from '../components/ui.jsx';

const key = (type, targetId) => `${type}:${targetId ?? ''}`;

export default function AdminControls() {
  const inv = useInventory();
  const [rules, setRules] = useState(null);
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState({});
  const [confirmReset, setConfirmReset] = useState(false);
  const [walletUser, setWalletUser] = useState('');
  const [walletMsg, setWalletMsg] = useState(null);

  async function doWalletReset(e) {
    e.preventDefault();
    setBusy((b) => ({ ...b, wallet: true }));
    setWalletMsg(null);
    try {
      const w = await resetWallet(walletUser.trim());
      setWalletMsg({ ok: true, text: `${walletUser.trim()}'s wallet is back to ${formatMoney(w.balance)}.` });
    } catch (err) {
      setWalletMsg({ ok: false, text: err.message });
    } finally {
      setBusy((b) => ({ ...b, wallet: false }));
    }
  }

  const load = useCallback(() => {
    setError(null);
    getRules().then(setRules).catch((e) => setError(e.message));
  }, []);
  useEffect(load, [load]);

  const byKey = Object.fromEntries((rules || []).map((r) => [key(r.type, r.targetId), r]));
  const isOn = (type, id) => Boolean(byKey[key(type, id)]?.enabled);
  const active = (rules || []).filter((r) => r.enabled);

  async function toggle(type, targetId, enabled) {
    const k = key(type, targetId);
    setBusy((b) => ({ ...b, [k]: true }));
    setError(null);
    try {
      const saved = await setRule(type, targetId, enabled);
      setRules((rs) => [...(rs || []).filter((r) => key(r.type, r.targetId) !== k), saved]);
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy((b) => ({ ...b, [k]: false }));
    }
  }

  async function reset() {
    setBusy((b) => ({ ...b, reset: true }));
    try {
      await resetRules();
      setRules([]);
      setConfirmReset(false);
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy((b) => ({ ...b, reset: false }));
    }
  }

  const ruleSwitch = (type, id, label) => (
    <Switch
      checked={isOn(type, id)}
      busy={busy[key(type, id)]}
      disabled={!rules || busy[key(type, id)]}
      label={label}
      onChange={(on) => toggle(type, id, on)}
    />
  );

  const describe = (r) => {
    if (r.type === 'FLIGHT') return `Fail flight ${inv.flightById[r.targetId]?.flightNumber ?? `#${r.targetId}`}`;
    if (r.type === 'HOTEL') return `Fail hotel ${inv.hotelById[r.targetId]?.name ?? `#${r.targetId}`}`;
    return r.type === 'PAYMENT_DECLINE' ? 'Decline every payment' : 'Fail after payment';
  };

  return (
    <div className="page">
      <PageHeader eyebrow="Admin" title="Failure controls" />
      <p className="lede">
        Make chosen steps fail on purpose to watch the saga undo itself. Travellers see an ordinary failure;
        only admins see that it was simulated. If several rules apply to a booking, the first step that matches fails.
      </p>

      {error && <ErrorNote onRetry={load}>{error}</ErrorNote>}

      <section className={`rules-panel ${active.length ? 'has-active' : ''}`} aria-labelledby="active-title" aria-live="polite">
        <div className="rules-panel-head">
          <h2 id="active-title">
            <Icon name={active.length ? 'alert' : 'check'} />
            {active.length ? `${active.length} active rule${active.length > 1 ? 's' : ''}: new bookings will fail` : 'No active rules: bookings run normally'}
          </h2>
          {confirmReset ? (
            <span className="confirm">
              <span>Turn off and remove every rule?</span>
              <button type="button" className="btn btn-danger" onClick={reset} disabled={busy.reset}>
                {busy.reset ? 'Resetting…' : 'Yes, reset all'}
              </button>
              <button type="button" className="btn btn-quiet" onClick={() => setConfirmReset(false)}>Cancel</button>
            </span>
          ) : (
            <button type="button" className="btn btn-quiet" onClick={() => setConfirmReset(true)} disabled={!rules || rules.length === 0}>
              Reset all
            </button>
          )}
        </div>
        {active.length > 0 && (
          <ul className="chips">
            {active.map((r) => (
              <li key={r.id} className="chip">
                <span>{describe(r)}</span>
                <span className="muted small">by {r.updatedBy}, {formatDateTime(r.updatedAt)}</span>
                <button type="button" className="chip-x" onClick={() => toggle(r.type, r.targetId, false)} aria-label={`Turn off: ${describe(r)}`}>
                  <Icon name="cross" size={14} />
                </button>
              </li>
            ))}
          </ul>
        )}
      </section>

      {(!rules && !error) || inv.loading ? <Loading label="Loading rules and inventory" /> : null}
      {inv.error && <ErrorNote onRetry={inv.reload} title="Could not load flights and hotels">{inv.error}</ErrorNote>}

      <div className="controls-grid">
        <section className="panel" aria-labelledby="pay-title">
          <h2 id="pay-title" className="panel-title"><Icon name="card" /> Payment</h2>
          <ul className="control-rows">
            <li>
              <div>
                <strong>Decline every payment</strong>
                <p className="muted small">Flight and hotel are reserved, payment fails, both are released. No charge.</p>
              </div>
              {ruleSwitch('PAYMENT_DECLINE', null, 'Decline every payment')}
            </li>
            <li>
              <div>
                <strong>Fail after payment</strong>
                <p className="muted small">Everything succeeds, then confirmation fails: refund, release room, release seat.</p>
              </div>
              {ruleSwitch('AFTER_PAYMENT', null, 'Fail after payment')}
            </li>
          </ul>
        </section>

        <section className="panel" aria-labelledby="wallet-title">
          <h2 id="wallet-title" className="panel-title"><Icon name="wallet" /> Demo wallet</h2>
          <p className="muted small">Put a traveller's wallet back to the starting balance. Their history is kept.</p>
          <form className="wallet-reset" onSubmit={doWalletReset}>
            <label className="field">
              <span>Username</span>
              <input value={walletUser} onChange={(e) => setWalletUser(e.target.value)} autoComplete="off" />
            </label>
            <button className="btn btn-quiet" disabled={!walletUser.trim() || busy.wallet}>{busy.wallet ? 'Resetting…' : 'Reset wallet'}</button>
          </form>
          {walletMsg && (
            <p className={`field-help ${walletMsg.ok ? '' : 'is-error'}`} role={walletMsg.ok ? 'status' : 'alert'}>
              <Icon name={walletMsg.ok ? 'check' : 'alert'} size={16} /> {walletMsg.text}
            </p>
          )}
        </section>

        <section className="panel" aria-labelledby="flights-title">
          <h2 id="flights-title" className="panel-title"><Icon name="plane" /> Flights</h2>
          {inv.flights.length === 0 && !inv.loading ? <Empty title="No flights" /> : (
            <ul className="control-rows">
              {inv.flights.map((f) => (
                <li key={f.id}>
                  <div>
                    <strong className="mono">{f.flightNumber}</strong> <span>{f.origin} to {f.destination}</span>
                    <p className="muted small">{formatDateTime(f.departureTime)} · {formatMoney(f.price)} · {f.availableSeats} {f.availableSeats === 1 ? 'seat' : 'seats'} left</p>
                  </div>
                  {ruleSwitch('FLIGHT', f.id, `Fail flight ${f.flightNumber}`)}
                </li>
              ))}
            </ul>
          )}
        </section>

        <section className="panel" aria-labelledby="hotels-title">
          <h2 id="hotels-title" className="panel-title"><Icon name="bed" /> Hotels</h2>
          {inv.hotels.length === 0 && !inv.loading ? <Empty title="No hotels" /> : (
            <ul className="control-rows">
              {inv.hotels.map((h) => (
                <li key={h.id}>
                  <div>
                    <strong>{h.name}</strong>
                    <p className="muted small">{h.city} · {formatMoney(h.pricePerNight)} a night · {h.availableRooms} {h.availableRooms === 1 ? 'room' : 'rooms'} left</p>
                  </div>
                  {ruleSwitch('HOTEL', h.id, `Fail hotel ${h.name}`)}
                </li>
              ))}
            </ul>
          )}
        </section>
      </div>
    </div>
  );
}
