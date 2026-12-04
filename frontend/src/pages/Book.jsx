import { useRef, useState, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { createBooking, getWallet } from '../api.js';
import { useInventory } from '../useInventory.js';
import { formatMoney, formatDate, formatTime } from '../format.js';
import { Icon, Loading, ErrorNote, Empty, PageHeader } from '../components/ui.jsx';
import { ProcessingJourney } from '../components/Journey.jsx';

const STAGES = [
  { key: 'flight', label: 'Flight' },
  { key: 'hotel', label: 'Hotel' },
  { key: 'review', label: 'Review & pay' },
];

function Stepper({ stage, canGo, onGo }) {
  const at = STAGES.findIndex((s) => s.key === stage);
  return (
    <ol className="stepper" aria-label="Booking steps">
      {STAGES.map((s, i) => (
        <li key={s.key} className={i < at ? 'is-done' : i === at ? 'is-current' : ''}>
          <button type="button" onClick={() => onGo(s.key)} disabled={!canGo(s.key)} aria-current={i === at ? 'step' : undefined}>
            <span className="stepper-num" aria-hidden="true">{i < at ? <Icon name="check" size={14} /> : i + 1}</span>
            {s.label}
            {i < at && <span className="visually-hidden"> (done)</span>}
          </button>
        </li>
      ))}
    </ol>
  );
}

function Availability({ count, unit, active = true }) {
  if (active === false) return <span className="avail avail-none"><Icon name="cross" size={14} /> Not available</span>;
  if (count <= 0) return <span className="avail avail-none"><Icon name="cross" size={14} /> Sold out</span>;
  if (count <= 1) return <span className="avail avail-low">Last {unit}</span>;
  return <span className="avail">{count} {unit}s left</span>;
}

const bookable = (item, count) => item.active !== false && count > 0;
const uniq = (xs) => [...new Set(xs)].sort((a, b) => a.localeCompare(b));

function Select({ label, value, onChange, options, any }) {
  return (
    <label className="field field-select">
      <span>{label}</span>
      <select value={value} onChange={(e) => onChange(e.target.value)}>
        <option value="">{any}</option>
        {options.map((o) => <option key={o} value={o}>{o}</option>)}
      </select>
    </label>
  );
}

function OptionList({ name, legend, items, selected, onSelect, render, available }) {
  return (
    <fieldset className="options">
      <legend className="visually-hidden">{legend}</legend>
      {items.map((item) => {
        const disabled = !bookable(item, available(item));
        return (
          <label key={item.id} className={`option ${selected === item.id ? 'is-selected' : ''} ${disabled ? 'is-disabled' : ''}`}>
            <input
              type="radio"
              name={name}
              value={item.id}
              checked={selected === item.id}
              disabled={disabled}
              onChange={() => onSelect(item.id)}
            />
            {render(item)}
          </label>
        );
      })}
    </fieldset>
  );
}

export default function Book() {
  const navigate = useNavigate();
  const inv = useInventory();
  const [stage, setStage] = useState('flight');
  const [flightId, setFlightId] = useState(null);
  const [hotelId, setHotelId] = useState(null);
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [city, setCity] = useState(null); // null = not chosen yet: defaults to the flight's destination
  const [card, setCard] = useState('');
  const [method, setMethod] = useState('CARD');
  const [wallet, setWallet] = useState({ loading: false, balance: null, error: null });
  const [processing, setProcessing] = useState(false);
  const [error, setError] = useState(null);
  const headingRef = useRef(null);

  useEffect(() => { headingRef.current?.focus(); }, [stage]);

  // Fresh balance every time the review step opens.
  useEffect(() => {
    if (stage !== 'review') return;
    setWallet({ loading: true, balance: null, error: null });
    getWallet()
      .then((w) => setWallet({ loading: false, balance: Number(w.balance), error: null }))
      .catch((e) => setWallet({ loading: false, balance: null, error: e.message }));
  }, [stage]);

  const flight = inv.flightById[flightId];
  const hotel = inv.hotelById[hotelId];
  const total = flight && hotel ? Number(flight.price) + Number(hotel.pricePerNight) : null;
  const cardDigits = card.replace(/[\s-]/g, '');
  const cardValid = /^\d{12,19}$/.test(cardDigits);
  const walletCovers = wallet.balance != null && total != null && wallet.balance >= total;
  const walletUsable = !wallet.loading && !wallet.error && walletCovers;
  const canPay = method === 'WALLET' ? walletUsable : cardValid;

  const shownFlights = inv.flights.filter((f) => (!from || f.origin === from) && (!to || f.destination === to));
  const hotelCity = city ?? flight?.destination ?? '';
  const shownHotels = inv.hotels.filter((h) => !hotelCity || h.city === hotelCity);
  const cityMismatch = flight && hotel && hotel.city !== flight.destination;
  const mismatchNote = cityMismatch && (
    <p className="note note-warn" role="status">
      <Icon name="alert" />
      <span>{hotel.name} is in <strong>{hotel.city}</strong>, but your flight lands in <strong>{flight.destination}</strong>. You can still book it.</span>
    </p>
  );

  const canGo = (key) => key === 'flight' || (key === 'hotel' && flight) || (key === 'review' && flight && hotel);

  async function pay(e) {
    e.preventDefault();
    if (!canPay || processing) return;
    setProcessing(true);
    setError(null);
    try {
      const booking = await createBooking(method === 'WALLET'
        ? { flightId, hotelId, paymentMethod: 'WALLET' }
        : { flightId, hotelId, paymentMethod: 'CARD', cardNumber: cardDigits });
      navigate(`/trips/${booking.id}`, { state: { booking, fresh: true } });
    } catch (err) {
      setProcessing(false);
      if (err.status === 0 || err.status >= 500) {
        setError({
          title: 'We could not get a result',
          text: `${err.message} If the booking went through, it will appear under My trips; check there before trying again.`,
        });
      } else {
        setError({ title: 'The booking was not started', text: `${err.message} No booking was made and you were not charged.` });
      }
      inv.reload();
    }
  }

  if (processing) {
    return (
      <div className="page">
        <PageHeader eyebrow="Booking" title="Hold tight" />
        <ProcessingJourney />
      </div>
    );
  }

  return (
    <div className="page page-split">
      <div className="page-primary">
        <PageHeader eyebrow="New trip" title="Book a flight and a hotel" />
        <Stepper stage={stage} canGo={canGo} onGo={setStage} />

        {inv.loading && !inv.flights.length && <Loading label="Loading flights and hotels" />}
        {inv.error && <ErrorNote onRetry={inv.reload} title="Could not load flights and hotels">{inv.error}</ErrorNote>}

        {!inv.loading && !inv.error && stage === 'flight' && (
          <section aria-labelledby="stage-title">
            <h2 id="stage-title" ref={headingRef} tabIndex={-1} className="stage-title">Choose your flight</h2>
            {inv.flights.length > 0 && (
              <div className="filters" role="group" aria-label="Filter flights">
                <Select label="From" value={from} onChange={setFrom} any="Any city" options={uniq(inv.flights.map((f) => f.origin))} />
                <Select label="To" value={to} onChange={setTo} any="Any city" options={uniq(inv.flights.map((f) => f.destination))} />
                <p className="filters-count muted small" role="status">
                  {shownFlights.length} of {inv.flights.length} flights
                </p>
              </div>
            )}
            {inv.flights.length === 0 ? (
              <Empty title="No flights to show">There are no flights on sale right now.</Empty>
            ) : shownFlights.length === 0 ? (
              <Empty title="No flights on this route" action={
                <button type="button" className="btn btn-quiet" onClick={() => { setFrom(''); setTo(''); }}>Show all flights</button>}>
                Try another city, or clear the filters.
              </Empty>
            ) : (
              <OptionList
                name="flight" legend="Flights" items={shownFlights} selected={flightId}
                onSelect={(id) => { setFlightId(id); setCity(null); }}
                available={(f) => f.availableSeats}
                render={(f) => (
                  <span className="option-body">
                    <span className="option-main">
                      <span className="option-title">{f.origin} <Icon name="chevron" size={14} /> {f.destination}</span>
                      <span className="option-sub mono">{f.flightNumber}</span>
                    </span>
                    <span className="option-meta">{formatDate(f.departureTime)} · {formatTime(f.departureTime)}</span>
                    <Availability count={f.availableSeats} unit="seat" active={f.active} />
                    <span className="option-price">{formatMoney(f.price)}</span>
                  </span>
                )}
              />
            )}
            {inv.flights.length > 0 && inv.flights.every((f) => !bookable(f, f.availableSeats)) && (
              <p className="note note-info" role="status">Every flight is sold out right now, so a trip cannot be booked.</p>
            )}
            <div className="actions">
              <button type="button" className="btn btn-primary" disabled={!flight} onClick={() => setStage('hotel')}>
                Continue to hotel
              </button>
            </div>
          </section>
        )}

        {!inv.error && stage === 'hotel' && (
          <section aria-labelledby="stage-title">
            <h2 id="stage-title" ref={headingRef} tabIndex={-1} className="stage-title">Choose where to stay</h2>
            <p className="muted">
              One night.{' '}
              {hotelCity === (flight?.destination ?? '')
                ? `Showing hotels in ${hotelCity || 'every city'}, where your flight lands.`
                : `Showing hotels in ${hotelCity || 'every city'}. Your flight lands in ${flight?.destination}.`}
            </p>
            {inv.hotels.length > 0 && (
              <div className="filters" role="group" aria-label="Filter hotels">
                <Select label="City" value={hotelCity} onChange={setCity} any="Any city" options={uniq(inv.hotels.map((h) => h.city))} />
                <p className="filters-count muted small" role="status">{shownHotels.length} of {inv.hotels.length} hotels</p>
              </div>
            )}
            {inv.hotels.length === 0 ? (
              <Empty title="No hotels to show">There are no hotels on sale right now.</Empty>
            ) : shownHotels.length === 0 ? (
              <Empty title={`No hotels in ${hotelCity}`} action={
                <button type="button" className="btn btn-quiet" onClick={() => setCity('')}>Show hotels in every city</button>}>
                You can stay somewhere else, but it will not be where your flight lands.
              </Empty>
            ) : (
              <OptionList
                name="hotel" legend="Hotels" items={shownHotels} selected={hotelId} onSelect={setHotelId}
                available={(h) => h.availableRooms}
                render={(h) => (
                  <span className="option-body">
                    <span className="option-main">
                      <span className="option-title">{h.name}</span>
                      <span className="option-sub">{h.city}</span>
                    </span>
                    <span className="option-meta">per night</span>
                    <Availability count={h.availableRooms} unit="room" active={h.active} />
                    <span className="option-price">{formatMoney(h.pricePerNight)}</span>
                  </span>
                )}
              />
            )}
            {mismatchNote}
            <div className="actions">
              <button type="button" className="btn btn-quiet" onClick={() => setStage('flight')}>Back</button>
              {inv.hotels.length > 0 && inv.hotels.every((h) => !bookable(h, h.availableRooms)) && (
                <p className="note note-info" role="status">Every hotel is sold out right now.</p>
              )}
              <button type="button" className="btn btn-primary" disabled={!hotel} onClick={() => setStage('review')}>
                Review trip
              </button>
            </div>
          </section>
        )}

        {!inv.error && stage === 'review' && (
          <section aria-labelledby="stage-title">
            <h2 id="stage-title" ref={headingRef} tabIndex={-1} className="stage-title">Review and pay</h2>
            <p className="muted">
              Flight, hotel and payment are one purchase. If any part fails, everything already done is undone
              and any charge is refunded.
            </p>
            {mismatchNote}
            {error && <ErrorNote title={error.title}>{error.text}</ErrorNote>}
            <form className="form form-pay" onSubmit={pay} noValidate>
              <fieldset className="options pay-methods">
                <legend className="field-legend">Pay with</legend>
                <label className={`option ${method === 'CARD' ? 'is-selected' : ''}`}>
                  <input type="radio" name="method" value="CARD" checked={method === 'CARD'} onChange={() => setMethod('CARD')} />
                  <span className="option-body pay-body">
                    <span className="option-main"><span className="option-title"><Icon name="card" /> Card</span></span>
                  </span>
                </label>
                <label className={`option ${method === 'WALLET' ? 'is-selected' : ''} ${!walletUsable ? 'is-disabled' : ''}`}>
                  <input type="radio" name="method" value="WALLET" checked={method === 'WALLET'} disabled={!walletUsable}
                    onChange={() => setMethod('WALLET')} aria-describedby="wallet-help" />
                  <span className="option-body pay-body">
                    <span className="option-main">
                      <span className="option-title"><Icon name="wallet" /> Demo wallet</span>
                      <span id="wallet-help" className={`option-sub ${wallet.balance != null && !walletCovers ? 'is-error' : ''}`}>
                        {wallet.loading ? 'Checking your balance…'
                          : wallet.error ? `Wallet unavailable: ${wallet.error}`
                            : walletCovers ? `Balance ${formatMoney(wallet.balance)}, ${formatMoney(wallet.balance - total)} left after this trip`
                              : `Balance ${formatMoney(wallet.balance)} does not cover ${formatMoney(total)}`}
                      </span>
                    </span>
                  </span>
                </label>
              </fieldset>
              {method === 'CARD' && (<>
              <label className="field">
                <span>Card number</span>
                <input
                  inputMode="numeric"
                  autoComplete="cc-number"
                  value={card}
                  onChange={(e) => setCard(e.target.value)}
                  placeholder="4111 1111 1111 1111"
                  aria-describedby="card-help"
                  aria-invalid={card !== '' && !cardValid}
                />
              </label>
              <p id="card-help" className={`field-help ${card !== '' && !cardValid ? 'is-error' : ''}`}>
                {card !== '' && !cardValid
                  ? 'Enter 12 to 19 digits. Spaces are fine.'
                  : 'Demo payments only: no real money moves. A card ending in 0000 is declined by the payment service.'}
              </p>
              </>)}
              <div className="actions">
                <button type="button" className="btn btn-quiet" onClick={() => setStage('hotel')}>Back</button>
                <button className="btn btn-primary" disabled={!canPay || !flight || !hotel}>
                  Pay {formatMoney(total)} and book
                </button>
              </div>
            </form>
          </section>
        )}
      </div>

      <aside className="itinerary" aria-label="Your trip so far">
        <h2 className="itinerary-title">Itinerary</h2>
        <ol className="itinerary-list">
          <li className={flight ? 'is-set' : ''}>
            <Icon name="plane" />
            <div>
              <span className="itinerary-label">Flight</span>
              {flight ? (
                <>
                  <strong>{flight.origin} to {flight.destination}</strong>
                  <span className="muted small mono">{flight.flightNumber} · {formatDate(flight.departureTime)}</span>
                </>
              ) : <span className="muted">Not chosen yet</span>}
            </div>
            <span className="itinerary-price">{flight ? formatMoney(flight.price) : '—'}</span>
          </li>
          <li className={hotel ? 'is-set' : ''}>
            <Icon name="bed" />
            <div>
              <span className="itinerary-label">Hotel</span>
              {hotel ? (
                <>
                  <strong>{hotel.name}</strong>
                  <span className="muted small">{hotel.city}, 1 night</span>
                </>
              ) : <span className="muted">Not chosen yet</span>}
            </div>
            <span className="itinerary-price">{hotel ? formatMoney(hotel.pricePerNight) : '—'}</span>
          </li>
        </ol>
        <div className="itinerary-total">
          <span>Total, one payment</span>
          <strong>{formatMoney(total)}</strong>
        </div>
      </aside>
    </div>
  );
}
