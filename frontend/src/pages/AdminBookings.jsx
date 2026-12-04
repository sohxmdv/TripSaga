import { Fragment, useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { getAllBookings } from '../api.js';
import { useInventory } from '../useInventory.js';
import { bookingRef, formatMoney, formatDateTime } from '../format.js';
import { Loading, ErrorNote, Empty, PageHeader, StatusBadge, FailureTag, Icon } from '../components/ui.jsx';

const FILTERS = [
  { key: 'ALL', label: 'All' },
  { key: 'CONFIRMED', label: 'Confirmed' },
  { key: 'FAILED', label: 'Not booked' },
  { key: 'FOLLOWUP', label: 'Needs follow-up' },
];

const OUTCOME_WORD = { SUCCESS: 'Success', FAILED: 'Failed', SKIPPED: 'Skipped' };

function SagaLog({ steps }) {
  if (!steps?.length) return <p className="muted">No step log was recorded (booking made before the log existed).</p>;
  return (
    <ol className="sagalog">
      {steps.map((s, i) => (
        <li key={i} className={`sagalog-row out-${s.outcome.toLowerCase()} act-${s.action.toLowerCase()}`}>
          <span className="sagalog-n mono">{i + 1}</span>
          <span className="sagalog-act">{s.action === 'COMPENSATE' ? 'Undo' : 'Step'} · {s.step}</span>
          <span className="sagalog-out">{OUTCOME_WORD[s.outcome]}</span>
          <span className="sagalog-msg">{s.message} {s.failureType && <FailureTag type={s.failureType} />}</span>
          <span className="sagalog-time mono muted">{s.timestamp ? new Date(s.timestamp).toLocaleTimeString('en-IN') : ''}</span>
        </li>
      ))}
    </ol>
  );
}

export default function AdminBookings() {
  const [bookings, setBookings] = useState(null);
  const [error, setError] = useState(null);
  const [open, setOpen] = useState(null);
  const [filter, setFilter] = useState('ALL');
  const inv = useInventory();

  const load = useCallback(() => {
    setError(null);
    getAllBookings().then(setBookings).catch((e) => setError(e.message));
  }, []);
  useEffect(load, [load]);

  const shown = (bookings || []).filter((b) =>
    filter === 'ALL' ? true : filter === 'FOLLOWUP' ? b.compensationComplete === false : b.status === filter);

  return (
    <div className="page">
      <PageHeader eyebrow="Admin" title="All bookings">
        <button type="button" className="btn btn-quiet" onClick={load}><Icon name="refresh" size={16} /> Refresh</button>
      </PageHeader>

      <div className="filters" role="group" aria-label="Filter bookings">
        {FILTERS.map((f) => (
          <button key={f.key} type="button" className={`filter ${filter === f.key ? 'is-on' : ''}`} aria-pressed={filter === f.key} onClick={() => setFilter(f.key)}>
            {f.label}
          </button>
        ))}
      </div>

      {error && <ErrorNote onRetry={load} title="Could not load bookings">{error}</ErrorNote>}
      {!error && !bookings && <Loading label="Loading bookings" />}
      {bookings && shown.length === 0 && <Empty title={bookings.length ? 'No bookings match this filter' : 'No bookings yet'} />}

      {shown.length > 0 && (
        <table className="table">
          <thead>
            <tr>
              <th scope="col">Booking</th>
              <th scope="col">Traveller</th>
              <th scope="col">Trip</th>
              <th scope="col">Total</th>
              <th scope="col">Status</th>
              <th scope="col">Failure</th>
              <th scope="col">Undo</th>
              <th scope="col"><span className="visually-hidden">Saga log</span></th>
            </tr>
          </thead>
          <tbody>
            {shown.map((b) => {
              const f = inv.flightById[b.flightId];
              const h = inv.hotelById[b.hotelId];
              const isOpen = open === b.id;
              return (
                <Fragment key={b.id}>
                  <tr className={isOpen ? 'is-open' : ''}>
                    <td data-label="Booking"><div><span className="mono">{bookingRef(b.id)}</span><br /><span className="muted small">{formatDateTime(b.createdAt)}</span></div></td>
                    <td data-label="Traveller"><div>{b.ownerUsername || <span className="muted">—</span>}</div></td>
                    <td data-label="Trip"><div>{f?.flightNumber ?? `Flight #${b.flightId}`}<br /><span className="muted small">{h?.name ?? `Hotel #${b.hotelId}`}</span></div></td>
                    <td data-label="Total"><div>{formatMoney(b.totalAmount)}</div></td>
                    <td data-label="Status"><div><StatusBadge status={b.status} /></div></td>
                    <td data-label="Failure"><div>{b.failureType ? <FailureTag type={b.failureType} /> : <span className="muted">—</span>}</div></td>
                    <td data-label="Undo">
                      {b.compensationComplete == null ? <span className="muted">—</span>
                        : b.compensationComplete ? <span className="badge badge-undone"><Icon name="undo" size={14} /> Complete</span>
                          : <span className="badge badge-alert"><Icon name="alert" size={14} /> Incomplete</span>}
                    </td>
                    <td className="cell-actions">
                      <button type="button" className="btn btn-quiet btn-sm" aria-expanded={isOpen} aria-controls={`log-${b.id}`} onClick={() => setOpen(isOpen ? null : b.id)}>
                        {isOpen ? 'Hide log' : 'Saga log'}
                      </button>
                    </td>
                  </tr>
                  {isOpen && (
                    <tr className="log-row" id={`log-${b.id}`}>
                      <td colSpan={8}>
                        {b.failureReason && <p><strong>Reason:</strong> {b.failureReason}</p>}
                        <SagaLog steps={b.steps} />
                        <Link to={`/admin/bookings/${b.id}`} className="btn btn-quiet btn-sm">Replay journey</Link>
                      </td>
                    </tr>
                  )}
                </Fragment>
              );
            })}
          </tbody>
        </table>
      )}
    </div>
  );
}
