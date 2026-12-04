import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { getMyBookings, getWallet } from '../api.js';
import { useInventory } from '../useInventory.js';
import { bookingRef, formatMoney, formatDateTime } from '../format.js';
import { Loading, ErrorNote, Empty, PageHeader, StatusBadge, Icon } from '../components/ui.jsx';

export default function History() {
  const [bookings, setBookings] = useState(null);
  const [error, setError] = useState(null);
  const inv = useInventory();
  const [balance, setBalance] = useState(undefined);
  useEffect(() => { getWallet().then((w) => setBalance(w.balance)).catch(() => setBalance(null)); }, []);

  const load = useCallback(() => {
    setError(null);
    getMyBookings().then(setBookings).catch((e) => setError(e.message));
  }, []);
  useEffect(load, [load]);

  return (
    <div className="page">
      <PageHeader eyebrow="History" title="My trips">
        <span className="wallet-chip">
          <Icon name="wallet" size={18} />
          {balance === undefined ? 'Wallet…' : balance === null ? 'Wallet unavailable' : <>Wallet balance <strong>{formatMoney(balance)}</strong></>}
        </span>
      </PageHeader>
      {error && <ErrorNote onRetry={load} title="Could not load your trips">{error}</ErrorNote>}
      {!error && !bookings && <Loading label="Loading your trips" />}
      {bookings && bookings.length === 0 && (
        <Empty title="No trips yet" action={<Link className="btn btn-primary" to="/book">Book a trip</Link>}>
          Trips you book will be listed here, including ones that did not go through.
        </Empty>
      )}
      {bookings && bookings.length > 0 && (
        <ul className="stubs">
          {bookings.map((b) => {
            const f = inv.flightById[b.flightId];
            const h = inv.hotelById[b.hotelId];
            return (
              <li key={b.id} className={`stub ${b.status === 'CONFIRMED' ? 'stub-ok' : 'stub-void'}`}>
                <Link to={`/trips/${b.id}`} className="stub-link">
                  <span className="stub-ref mono">{bookingRef(b.id)}</span>
                  <span className="stub-route">
                    <strong>{f ? `${f.origin} to ${f.destination}` : `Flight #${b.flightId}`}</strong>
                    <span className="muted small">{f?.flightNumber} · {h ? h.name : `Hotel #${b.hotelId}`}</span>
                  </span>
                  <span className="stub-when muted small">{formatDateTime(b.createdAt)}</span>
                  <span className="stub-amount">{formatMoney(b.totalAmount)}</span>
                  <StatusBadge status={b.status} />
                  {b.compensationComplete === false && (
                    <span className="badge badge-alert"><Icon name="alert" size={14} /> Needs follow-up</span>
                  )}
                  <Icon name="chevron" size={18} className="stub-go" />
                </Link>
              </li>
            );
          })}
        </ul>
      )}
    </div>
  );
}
