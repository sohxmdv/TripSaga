import { bookingRef, formatMoney, formatDate, formatTime } from '../format.js';
import { Icon } from './ui.jsx';

/** A decorative stripe pattern derived from the booking id. Not a scannable code. */
function Stripes({ id }) {
  const bars = [];
  let x = 0;
  let seed = Number(id) * 9301 + 49297;
  while (x < 120) {
    seed = (seed * 9301 + 49297) % 233280;
    const w = 1 + (seed % 3);
    if (seed % 2) bars.push(<rect key={x} x={x} y="0" width={w} height="28" />);
    x += w + 1;
  }
  return <svg className="ticket-stripes" viewBox="0 0 120 28" preserveAspectRatio="none" aria-hidden="true">{bars}</svg>;
}

/**
 * Confirmed booking: a boarding-pass style ticket. Failed booking: the same ticket, voided,
 * with the reason. The word "Confirmed" / "Void" is always printed, not only shown by colour.
 */
export default function Ticket({ booking, flight, hotel }) {
  const ok = booking.status === 'CONFIRMED';
  const from = flight?.origin ?? 'Origin';
  const to = flight?.destination ?? 'Destination';
  return (
    <article className={`ticket ${ok ? 'ticket-ok' : 'ticket-void'}`} aria-label={`${ok ? 'Boarding pass' : 'Voided ticket'} ${bookingRef(booking.id)}`}>
      <div className="ticket-main">
        <div className="ticket-top">
          <span className="ticket-kind">{ok ? 'Boarding pass' : 'Voided ticket'}</span>
          <span className="ticket-status">
            <Icon name={ok ? 'check' : 'cross'} size={14} /> {ok ? 'Confirmed' : 'Void'}
          </span>
        </div>
        <div className="ticket-route">
          <div>
            <span className="ticket-label">From</span>
            <span className="ticket-city">{from}</span>
          </div>
          <svg className="ticket-arc" viewBox="0 0 80 24" aria-hidden="true">
            <path d="M2 20 Q 40 -6 78 20" fill="none" stroke="currentColor" strokeWidth="1.5" strokeDasharray="3 4" />
          </svg>
          <div>
            <span className="ticket-label">To</span>
            <span className="ticket-city">{to}</span>
          </div>
        </div>
        <dl className="ticket-facts">
          <div><dt>Flight</dt><dd className="mono">{flight?.flightNumber ?? `#${booking.flightId}`}</dd></div>
          <div><dt>Departs</dt><dd>{flight?.departureTime ? `${formatDate(flight.departureTime)}, ${formatTime(flight.departureTime)}` : '—'}</dd></div>
          <div><dt>Stay</dt><dd>{hotel ? `${hotel.name}, 1 night` : `Hotel #${booking.hotelId}`}</dd></div>
          <div><dt>{ok ? 'Paid' : 'Total'}</dt><dd>{formatMoney(booking.totalAmount)} <span className="muted">{booking.paymentMethod === 'WALLET' ? 'from demo wallet' : `card •••• ${booking.cardLastFour}`}</span></dd></div>
        </dl>
        {!ok && (
          <p className="ticket-reason">
            <Icon name="info" size={16} /> {booking.failureReason || 'This booking did not complete.'}
          </p>
        )}
      </div>
      <div className="ticket-stub">
        <span className="ticket-label">Booking</span>
        <span className="ticket-ref mono">{bookingRef(booking.id)}</span>
        <span className="ticket-label">Traveller</span>
        <span className="ticket-name">{booking.ownerUsername || '—'}</span>
        {!ok && <span className="ticket-stamp" aria-hidden="true">Void</span>}
        <Stripes id={booking.id} />
      </div>
    </article>
  );
}
