import { useCallback, useEffect, useState } from 'react';
import { Link, useLocation, useParams } from 'react-router-dom';
import { getMyBooking, getAnyBooking } from '../api.js';
import { useInventory } from '../useInventory.js';
import { bookingRef, formatDateTime } from '../format.js';
import Journey from '../components/Journey.jsx';
import Ticket from '../components/Ticket.jsx';
import { Loading, ErrorNote, PageHeader, StatusBadge, FailureTag, Icon } from '../components/ui.jsx';

/**
 * Progress and result of one booking. Right after paying, the booking arrives in the navigation
 * state and the journey plays; opened later (history, admin) it is fetched and plays too.
 */
export default function Trip({ admin = false }) {
  const { id } = useParams();
  const location = useLocation();
  const passed = location.state?.booking;
  const [booking, setBooking] = useState(passed && String(passed.id) === id ? passed : null);
  const [error, setError] = useState(null);
  const inv = useInventory();

  const load = useCallback(() => {
    setError(null);
    (admin ? getAnyBooking(id) : getMyBooking(id)).then(setBooking).catch((e) => setError(e));
  }, [admin, id]);

  useEffect(() => {
    if (!booking) load();
  }, [booking, load]);

  const back = admin ? <Link to="/admin/bookings">All bookings</Link> : <Link to="/trips">My trips</Link>;

  if (error) {
    return (
      <div className="page">
        <p className="crumbs">{back}</p>
        <ErrorNote title={error.status === 404 ? 'Trip not found' : 'Could not load this trip'} onRetry={error.status === 404 ? null : load}>
          {error.status === 404 ? 'There is no trip with that reference on your account.' : error.message}
        </ErrorNote>
      </div>
    );
  }
  if (!booking) return <div className="page"><Loading label="Loading trip" /></div>;

  return (
    <div className="page">
      <p className="crumbs">{back} <span aria-hidden="true">/</span> {bookingRef(booking.id)}</p>
      <PageHeader eyebrow={`Trip ${bookingRef(booking.id)} · ${formatDateTime(booking.createdAt)}`} title={location.state?.fresh ? 'Your booking' : 'Trip details'}>
        <StatusBadge status={booking.status} />
        {admin && <FailureTag type={booking.failureType} />}
        {admin && <span className="muted">by {booking.ownerUsername || 'unknown (before logins)'}</span>}
      </PageHeader>
      <div className="trip-grid">
        <Journey key={booking.id} booking={booking} admin={admin} />
        <div className="trip-ticket">
          <Ticket booking={booking} flight={inv.flightById[booking.flightId]} hotel={inv.hotelById[booking.hotelId]} />
          {booking.paymentId && (
            <p className="payment-link">
              <Icon name={booking.paymentMethod === 'WALLET' ? 'wallet' : 'card'} size={18} />
              <span>Payment <span className="mono">{booking.paymentReference || `#${booking.paymentId}`}</span></span>
              <Link to={admin ? `/admin/payments/${booking.paymentId}` : `/payments/${booking.paymentId}`}>View receipt</Link>
            </p>
          )}
          {!admin && (
            <p className="actions"><Link className="btn btn-quiet" to="/book">Book another trip</Link></p>
          )}
        </div>
      </div>
    </div>
  );
}
