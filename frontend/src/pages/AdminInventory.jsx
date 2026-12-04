import { useCallback, useEffect, useState } from 'react';
import {
  adminFlights, createFlight, updateFlight, setFlightSeats, setFlightActive,
  adminHotels, createHotel, updateHotel, setHotelRooms, setHotelActive,
} from '../api.js';
import { formatMoney, formatDateTime, formatTime } from '../format.js';
import { Loading, ErrorNote, Empty, PageHeader, Icon, Switch } from '../components/ui.jsx';

const KINDS = {
  flight: {
    title: 'Flights', icon: 'plane', noun: 'flight', countKey: 'availableSeats', countLabel: 'Seats left', unit: 'seats',
    list: adminFlights, create: createFlight, update: updateFlight, setCount: setFlightSeats, setActive: setFlightActive,
    name: (f) => f.flightNumber,
    fields: [
      { key: 'flightNumber', label: 'Flight number', placeholder: 'AI-101' },
      { key: 'origin', label: 'From', placeholder: 'Bengaluru' },
      { key: 'destination', label: 'To', placeholder: 'Goa' },
      { key: 'departureTime', label: 'Departs', type: 'datetime-local' },
      { key: 'price', label: 'Price (₹)', type: 'number', step: '0.01', min: '0.01' },
    ],
    toForm: (f) => ({ ...f, departureTime: (f.departureTime || '').slice(0, 16) }),
  },
  hotel: {
    title: 'Hotels', icon: 'bed', noun: 'hotel', countKey: 'availableRooms', countLabel: 'Rooms left', unit: 'rooms',
    list: adminHotels, create: createHotel, update: updateHotel, setCount: setHotelRooms, setActive: setHotelActive,
    name: (h) => h.name,
    fields: [
      { key: 'name', label: 'Hotel name', placeholder: 'Sea Breeze Resort' },
      { key: 'city', label: 'City', placeholder: 'Goa' },
      { key: 'pricePerNight', label: 'Price per night (₹)', type: 'number', step: '0.01', min: '0.01' },
    ],
    toForm: (h) => ({ ...h }),
  },
};

function Level({ item, count }) {
  if (!item.active) return <span className="badge badge-neutral"><Icon name="minus" size={14} /> Off sale</span>;
  if (count <= 0) return <span className="badge badge-failure"><Icon name="cross" size={14} /> Sold out</span>;
  if (count <= 1) return <span className="badge badge-warn"><Icon name="alert" size={14} /> Last one</span>;
  return <span className="badge badge-success"><Icon name="check" size={14} /> Available</span>;
}

/** Edits a seat/room count. Sends the count it started from, so a booking in between is never overwritten. */
function CountEditor({ kind, item, onDone }) {
  const k = KINDS[kind];
  const count = item[k.countKey];
  const [draft, setDraft] = useState(String(count));
  const [busy, setBusy] = useState(false);
  useEffect(() => { setDraft(String(count)); }, [count]);
  const n = Number(draft);
  const valid = draft !== '' && Number.isInteger(n) && n >= 0 && n <= 1000;
  async function save(e) {
    e.preventDefault();
    if (!valid || n === count) return;
    setBusy(true);
    try {
      await k.setCount(item.id, n, count);
      onDone({ ok: true, text: `${k.name(item)}: ${k.unit} set to ${n}.` });
    } catch (err) {
      onDone({ ok: false, text: `${k.name(item)}: ${err.message}` });
    } finally {
      setBusy(false);
    }
  }
  return (
    <form className="count-editor" onSubmit={save}>
      <input type="number" min="0" max="1000" step="1" inputMode="numeric" value={draft} aria-invalid={!valid}
        aria-label={`${k.countLabel} for ${k.name(item)}`} onChange={(e) => setDraft(e.target.value)} />
      <button className="btn btn-quiet btn-small" disabled={!valid || n === count || busy}>{busy ? 'Saving…' : 'Set'}</button>
    </form>
  );
}

function ItemForm({ kind, initial, onCancel, onSaved }) {
  const k = KINDS[kind];
  const editing = Boolean(initial?.id);
  const [values, setValues] = useState(() => (editing ? k.toForm(initial) : { [k.countKey]: '' }));
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  async function submit(e) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    const body = {};
    for (const f of k.fields) body[f.key] = f.type === 'number' ? Number(values[f.key]) : (values[f.key] ?? '').trim();
    if (!editing) body[k.countKey] = Number(values[k.countKey]);
    try {
      const saved = editing ? await k.update(initial.id, body) : await k.create(body);
      onSaved(saved, editing);
    } catch (err) {
      setError(err.message);
      setBusy(false);
    }
  }
  const titleId = `${kind}-form-title`;
  return (
    <form className="panel item-form" onSubmit={submit} aria-labelledby={titleId}>
      <h3 id={titleId} className="panel-title">{editing ? `Edit ${k.name(initial)}` : `Add a ${k.noun}`}</h3>
      {editing && <p className="muted small">The {k.unit} count is changed in the table, so bookings made meanwhile are never lost.</p>}
      <div className="item-form-grid">
        {k.fields.map((f) => (
          <label key={f.key} className="field">
            <span>{f.label}</span>
            <input required type={f.type || 'text'} step={f.step} min={f.min} placeholder={f.placeholder}
              value={values[f.key] ?? ''} onChange={(e) => setValues((v) => ({ ...v, [f.key]: e.target.value }))} />
          </label>
        ))}
        {!editing && (
          <label className="field">
            <span>{k.countLabel.replace(' left', '')} for sale</span>
            <input required type="number" min="0" max="1000" step="1" value={values[k.countKey]}
              onChange={(e) => setValues((v) => ({ ...v, [k.countKey]: e.target.value }))} />
          </label>
        )}
      </div>
      {error && <p className="field-error" role="alert"><Icon name="alert" size={16} /> {error}</p>}
      <div className="actions">
        <button type="button" className="btn btn-quiet" onClick={onCancel}>Cancel</button>
        <button className="btn btn-primary" disabled={busy}>{busy ? 'Saving…' : editing ? 'Save changes' : `Add ${k.noun}`}</button>
      </div>
    </form>
  );
}

function InventorySection({ kind, items, onReload, setItems }) {
  const k = KINDS[kind];
  const [form, setForm] = useState(null); // null | {} (add) | item (edit)
  const [msg, setMsg] = useState(null);
  const [busyId, setBusyId] = useState(null);

  function done(m) {
    setMsg(m);
    onReload();
  }

  async function toggle(item, active) {
    setBusyId(item.id);
    try {
      const saved = await k.setActive(item.id, active);
      setItems((xs) => xs.map((x) => (x.id === saved.id ? saved : x)));
      setMsg({ ok: true, text: `${k.name(item)} is ${active ? 'on sale again' : 'off sale: it cannot be booked; existing bookings are unaffected'}.` });
    } catch (err) {
      setMsg({ ok: false, text: `${k.name(item)}: ${err.message}` });
    } finally {
      setBusyId(null);
    }
  }

  return (
    <section className="inventory-section" aria-labelledby={`inv-${kind}`}>
      <div className="section-head">
        <h2 id={`inv-${kind}`} className="panel-title"><Icon name={k.icon} /> {k.title}</h2>
        {!form && <button type="button" className="btn btn-quiet" onClick={() => { setForm({}); setMsg(null); }}>Add a {k.noun}</button>}
      </div>
      {form && (
        <ItemForm key={form.id ?? 'new'} kind={kind} initial={form} onCancel={() => setForm(null)}
          onSaved={(saved, editing) => { setForm(null); done({ ok: true, text: `${k.name(saved)} ${editing ? 'updated' : 'added'}.` }); }} />
      )}
      {msg && (
        <p className={`inline-msg ${msg.ok ? '' : 'is-error'}`} role={msg.ok ? 'status' : 'alert'}>
          <Icon name={msg.ok ? 'check' : 'alert'} size={16} /> {msg.text}
        </p>
      )}
      {items.length === 0 ? <Empty title={`No ${k.title.toLowerCase()}`} /> : (
        <table className="table inventory-table">
          <thead>
            <tr>
              <th scope="col">{kind === 'flight' ? 'Flight' : 'Hotel'}</th>
              {kind === 'flight' && <th scope="col">Departs</th>}
              <th scope="col">Price</th>
              <th scope="col">{k.countLabel}</th>
              <th scope="col">Status</th>
              <th scope="col">On sale</th>
              <th scope="col"><span className="visually-hidden">Actions</span></th>
            </tr>
          </thead>
          <tbody>
            {items.map((it) => (
              <tr key={it.id} className={it.active ? '' : 'is-inactive'}>
                <td data-label={kind === 'flight' ? 'Flight' : 'Hotel'}>
                  <div>
                    {kind === 'flight'
                      ? <><span className="mono">{it.flightNumber}</span><br /><span className="muted small">{it.origin} to {it.destination}</span></>
                      : <>{it.name}<br /><span className="muted small">{it.city}</span></>}
                  </div>
                </td>
                {kind === 'flight' && <td data-label="Departs"><div>{formatDateTime(it.departureTime)}</div></td>}
                <td data-label="Price"><div>{formatMoney(kind === 'flight' ? it.price : it.pricePerNight)}</div></td>
                <td data-label={k.countLabel}><div><CountEditor kind={kind} item={it} onDone={done} /></div></td>
                <td data-label="Status"><div><Level item={it} count={it[k.countKey]} /></div></td>
                <td data-label="On sale">
                  <div>
                    <Switch checked={it.active} busy={busyId === it.id} disabled={busyId === it.id}
                      label={`${k.name(it)} on sale`} onChange={(v) => toggle(it, v)} />
                  </div>
                </td>
                <td className="cell-actions">
                  <button type="button" className="btn btn-quiet btn-small" onClick={() => { setForm(it); setMsg(null); }}>
                    Edit<span className="visually-hidden"> {k.name(it)}</span>
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </section>
  );
}

export default function AdminInventory() {
  const [flights, setFlights] = useState(null);
  const [hotels, setHotels] = useState(null);
  const [error, setError] = useState(null);
  const [loading, setLoading] = useState(false);
  const [loadedAt, setLoadedAt] = useState(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [f, h] = await Promise.all([adminFlights(), adminHotels()]);
      setFlights(f);
      setHotels(h);
      setLoadedAt(new Date());
    } catch (e) {
      setError(e.message);
    } finally {
      setLoading(false);
    }
  }, []);
  useEffect(() => { load(); }, [load]);

  return (
    <div className="page">
      <PageHeader eyebrow="Admin" title="Inventory">
        <span className="muted small">{loadedAt ? `Updated ${formatTime(loadedAt)}` : ''}</span>
        <button type="button" className="btn btn-quiet" onClick={load} disabled={loading}>
          <Icon name="refresh" size={16} /> {loading ? 'Refreshing…' : 'Refresh'}
        </button>
      </PageHeader>
      <p className="lede">
        Add and edit flights and hotels, set what is left for sale, or take something off sale. Nothing is ever deleted:
        an item off sale cannot be booked, but trips already booked on it can still be undone.
      </p>
      {error && <ErrorNote onRetry={load} title="Could not load inventory">{error}</ErrorNote>}
      {!flights && !error && <Loading label="Loading inventory" />}
      {flights && hotels && (
        <div className="inventory-stack">
          <InventorySection kind="flight" items={flights} setItems={setFlights} onReload={load} />
          <InventorySection kind="hotel" items={hotels} setItems={setHotels} onReload={load} />
        </div>
      )}
    </div>
  );
}
