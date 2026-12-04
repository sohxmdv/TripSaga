import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { getAdminPayments } from '../api.js';
import { bookingRef, formatAmount, formatDateTime } from '../format.js';
import { Loading, ErrorNote, Empty, PageHeader, Icon } from '../components/ui.jsx';
import { PayStatus, Method, DemoMoneyNote } from '../components/PaymentBits.jsx';

const EMPTY = { status: '', method: '', user: '', bookingId: '', from: '', to: '' };

function Tile({ label, value, note, tone }) {
  return (
    <div className={`tile ${tone ? `tile-${tone}` : ''}`}>
      <span className="tile-label">{label}</span>
      <strong className="tile-value">{value}</strong>
      {note && <span className="tile-note">{note}</span>}
    </div>
  );
}

export default function AdminPayments() {
  const [draft, setDraft] = useState(EMPTY);
  const [applied, setApplied] = useState(EMPTY);
  const [data, setData] = useState(null);
  const [error, setError] = useState(null);
  const [loading, setLoading] = useState(false);

  const load = useCallback(async (filters) => {
    setLoading(true);
    setError(null);
    try {
      setData(await getAdminPayments(filters));
    } catch (e) {
      setError(e.message);
    } finally {
      setLoading(false);
    }
  }, []);
  useEffect(() => { load(applied); }, [load, applied]);

  const set = (k) => (e) => setDraft((d) => ({ ...d, [k]: e.target.value }));
  const active = Object.values(applied).some((v) => v !== '');
  const t = data?.totals;

  return (
    <div className="page">
      <PageHeader eyebrow="Admin" title="Payments" />
      <DemoMoneyNote />
      <form className="panel pay-filters" onSubmit={(e) => { e.preventDefault(); setApplied({ ...draft }); }} aria-label="Filter payments">
        <label className="field field-select"><span>Status</span>
          <select value={draft.status} onChange={set('status')}>
            <option value="">Any</option><option value="SUCCESS">Charged</option><option value="REFUNDED">Refunded</option><option value="FAILED">Declined</option>
          </select>
        </label>
        <label className="field field-select"><span>Paid with</span>
          <select value={draft.method} onChange={set('method')}>
            <option value="">Any</option><option value="CARD">Card</option><option value="WALLET">Demo wallet</option>
          </select>
        </label>
        <label className="field"><span>Traveller</span><input value={draft.user} onChange={set('user')} placeholder="username" autoComplete="off" /></label>
        <label className="field"><span>Trip number</span><input value={draft.bookingId} onChange={set('bookingId')} inputMode="numeric" pattern="[0-9]*" placeholder="e.g. 12" /></label>
        <label className="field"><span>From</span><input type="date" value={draft.from} onChange={set('from')} /></label>
        <label className="field"><span>To</span><input type="date" value={draft.to} onChange={set('to')} /></label>
        <div className="pay-filters-actions">
          <button className="btn btn-primary" disabled={loading}>{loading ? 'Loading…' : 'Apply'}</button>
          {active && <button type="button" className="btn btn-quiet" onClick={() => { setDraft(EMPTY); setApplied(EMPTY); }}>Clear</button>}
        </div>
      </form>

      {error && <ErrorNote onRetry={() => load(applied)} title="Could not load payments">{error}</ErrorNote>}
      {!error && !data && <Loading label="Loading payments" />}
      {data && (
        <>
          <section className="tiles" aria-label={active ? 'Totals for the filtered payments' : 'Totals for all payments'}>
            <Tile label="Charged" value={formatAmount(t.charged)} note={`${t.charges} charge${t.charges === 1 ? '' : 's'}`} />
            <Tile label="Refunded" value={formatAmount(t.refunded)} note={`${t.refunds} refund${t.refunds === 1 ? '' : 's'}`} tone="undone" />
            <Tile label="Net kept" value={formatAmount(t.net)} note="charged minus refunded" tone="strong" />
            <Tile label="Declined" value={t.declined} note="no money taken" tone="failure" />
          </section>
          <p className="muted small" role="status">
            {t.count} payment{t.count === 1 ? '' : 's'}{active ? ' match the filters' : ''}{data.truncated ? `; showing the latest ${data.payments.length}` : ''}.
          </p>
          {data.payments.length === 0 ? <Empty title="No payments match" /> : (
            <table className="table tx-table">
              <thead>
                <tr><th scope="col">Reference</th><th scope="col">Traveller</th><th scope="col">Trip</th><th scope="col">Paid with</th><th scope="col" className="num">Amount</th><th scope="col">Status</th></tr>
              </thead>
              <tbody>
                {data.payments.map((p) => (
                  <tr key={p.id}>
                    <td data-label="Reference"><div><Link className="mono" to={`/admin/payments/${p.id}`}>{p.reference}</Link><br /><span className="muted small">{formatDateTime(p.createdAt)}</span></div></td>
                    <td data-label="Traveller"><div>{p.username || <span className="muted">unknown</span>}</div></td>
                    <td data-label="Trip"><div><Link to={`/admin/bookings/${p.bookingId}`}>{bookingRef(p.bookingId)}</Link></div></td>
                    <td data-label="Paid with"><div><Method tx={p} /></div></td>
                    <td data-label="Amount" className="num"><div>{formatAmount(p.amount)}</div></td>
                    <td data-label="Status"><div><PayStatus status={p.status} />{p.failureReason && <span className="muted small"> {p.failureReason}</span>}</div></td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </>
      )}
    </div>
  );
}
