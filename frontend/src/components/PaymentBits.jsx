import { Link } from 'react-router-dom';
import { bookingRef, formatAmount, formatDateTime } from '../format.js';
import { Icon } from './ui.jsx';

const STATUS = {
  SUCCESS: { word: 'Charged', tone: 'success', icon: 'check' },
  FAILED: { word: 'Declined', tone: 'failure', icon: 'cross' },
  REFUNDED: { word: 'Refunded', tone: 'undone', icon: 'undo' },
};

export function PayStatus({ status }) {
  const s = STATUS[status] || { word: status, tone: 'neutral', icon: 'minus' };
  return <span className={`badge badge-${s.tone}`}><Icon name={s.icon} size={14} /> {s.word}</span>;
}

export function Method({ tx }) {
  return tx.method === 'WALLET'
    ? <span className="method"><Icon name="wallet" size={16} /> Demo wallet</span>
    : <span className="method"><Icon name="card" size={16} /> Card{tx.cardLast4 ? <> •••• <span className="mono">{tx.cardLast4}</span></> : ''}</span>;
}

/** Said on every payments screen: this is a demo. */
export function DemoMoneyNote() {
  return (
    <p className="note note-info demo-money" role="note">
      <Icon name="info" />
      <span>
        <strong>Demo payments: no real money moves.</strong> Cards are never charged and the wallet holds
        pretend rupees. Mock rules: a card ending in 0000 is declined; a wallet that does not cover the total is declined.
      </span>
    </p>
  );
}

const EVENT = {
  CHARGED: { word: 'Charged', icon: 'check', tone: 'success' },
  DECLINED: { word: 'Declined', icon: 'cross', tone: 'failure' },
  REFUNDED: { word: 'Refunded', icon: 'undo', tone: 'undone' },
};

/** The receipt: what was paid, how, for which trip, and every status change in order. */
export function ReceiptCard({ receipt, admin }) {
  const tx = receipt.transaction;
  const tripLink = admin ? `/admin/bookings/${tx.bookingId}` : `/trips/${tx.bookingId}`;
  return (
    <article className={`receipt receipt-${(STATUS[tx.status]?.tone) || 'neutral'}`} aria-label={`Receipt ${tx.reference}`}>
      <header className="receipt-head">
        <div>
          <p className="eyebrow">Receipt</p>
          <p className="receipt-ref mono">{tx.reference}</p>
        </div>
        <PayStatus status={tx.status} />
      </header>
      <p className="receipt-amount">{formatAmount(tx.amount)}</p>
      <dl className="receipt-facts">
        <div><dt>Trip</dt><dd><Link to={tripLink}>{bookingRef(tx.bookingId)}</Link></dd></div>
        <div><dt>Paid with</dt><dd><Method tx={tx} /></dd></div>
        {admin && <div><dt>Traveller</dt><dd>{tx.username || '—'}</dd></div>}
        <div><dt>Made</dt><dd>{formatDateTime(tx.createdAt)}</dd></div>
        <div><dt>Last change</dt><dd>{formatDateTime(tx.updatedAt)}</dd></div>
        {tx.failureReason && <div><dt>Reason</dt><dd>{tx.failureReason}</dd></div>}
      </dl>
      <h2 className="receipt-sub">What happened</h2>
      {receipt.history.length === 0 ? (
        <p className="muted small">No history was recorded for this payment (it was made before history was kept).</p>
      ) : (
        <ol className="trail">
          {receipt.history.map((e) => {
            const k = EVENT[e.type] || { word: e.type, icon: 'minus', tone: 'neutral' };
            return (
              <li key={e.type} className={`trail-item trail-${k.tone}`}>
                <span className="trail-dot" aria-hidden="true"><Icon name={k.icon} size={14} /></span>
                <div>
                  <p className="trail-title">{k.word} <strong>{formatAmount(e.amount)}</strong></p>
                  <p className="muted small">{e.detail} · {formatDateTime(e.at)}</p>
                </div>
              </li>
            );
          })}
        </ol>
      )}
      {receipt.refund && (
        <p className="receipt-refund">
          <Icon name="undo" size={16} /> Refund #{receipt.refund.refundId}: {formatAmount(receipt.refund.amount)} given back
          {tx.method === 'WALLET' ? ' to the wallet' : ' to the card'} on {formatDateTime(receipt.refund.at)}.
        </p>
      )}
    </article>
  );
}
