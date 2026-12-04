import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { getMyPayments, getMyWalletLedger } from '../api.js';
import { bookingRef, formatAmount, formatDateTime } from '../format.js';
import { Loading, ErrorNote, Empty, PageHeader, Icon } from '../components/ui.jsx';
import { PayStatus, Method, DemoMoneyNote } from '../components/PaymentBits.jsx';

const LEDGER = {
  DEBIT: { word: 'Paid for a trip', sign: '−', tone: 'out' },
  REFUND_CREDIT: { word: 'Refund', sign: '+', tone: 'in' },
};

export default function Payments() {
  const [txs, setTxs] = useState(null);
  const [wallet, setWallet] = useState(null);
  const [error, setError] = useState(null);
  const load = useCallback(() => {
    setError(null);
    Promise.all([getMyPayments(), getMyWalletLedger()])
      .then(([t, w]) => { setTxs(t); setWallet(w); })
      .catch((e) => setError(e.message));
  }, []);
  useEffect(load, [load]);

  return (
    <div className="page">
      <PageHeader eyebrow="Money" title="Payments" />
      <DemoMoneyNote />
      {error && <ErrorNote onRetry={load} title="Could not load your payments">{error}</ErrorNote>}
      {!error && !txs && <Loading label="Loading your payments" />}
      {txs && wallet && (
        <div className="payments-grid">
          <section aria-labelledby="tx-title">
            <h2 id="tx-title" className="panel-title"><Icon name="card" /> Transactions</h2>
            {txs.length === 0 ? (
              <Empty title="No payments yet" action={<Link className="btn btn-primary" to="/book">Book a trip</Link>}>
                Each trip you book makes one payment. It is listed here with its receipt.
              </Empty>
            ) : (
              <table className="table tx-table">
                <thead>
                  <tr><th scope="col">Reference</th><th scope="col">Trip</th><th scope="col">Paid with</th><th scope="col" className="num">Amount</th><th scope="col">Status</th></tr>
                </thead>
                <tbody>
                  {txs.map((t) => (
                    <tr key={t.id}>
                      <td data-label="Reference"><div><Link className="mono" to={`/payments/${t.id}`}>{t.reference}</Link><br /><span className="muted small">{formatDateTime(t.createdAt)}</span></div></td>
                      <td data-label="Trip"><div><Link to={`/trips/${t.bookingId}`}>{bookingRef(t.bookingId)}</Link></div></td>
                      <td data-label="Paid with"><div><Method tx={t} /></div></td>
                      <td data-label="Amount" className="num"><div>{formatAmount(t.amount)}</div></td>
                      <td data-label="Status"><div><PayStatus status={t.status} /></div></td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </section>

          <section aria-labelledby="wallet-title" className="wallet-panel">
            <h2 id="wallet-title" className="panel-title"><Icon name="wallet" /> Demo wallet</h2>
            <div className="wallet-balance">
              <span className="muted small">Balance</span>
              <strong>{formatAmount(wallet.balance)}</strong>
              {wallet.lastResetAt && <span className="muted small">Reset to the starting balance by an admin on {formatDateTime(wallet.lastResetAt)}.</span>}
            </div>
            <h3 className="receipt-sub">Ledger</h3>
            {wallet.entries.length === 0 ? (
              <p className="muted small">No wallet payments yet. Choose “Demo wallet” when you pay for a trip.</p>
            ) : (
              <ol className="ledger">
                {wallet.entries.map((e) => {
                  const k = LEDGER[e.type] || { word: e.type, sign: '', tone: '' };
                  return (
                    <li key={`${e.paymentId}-${e.type}`} className={`ledger-row ledger-${k.tone}`}>
                      <div>
                        <p className="ledger-what">{k.word}</p>
                        <p className="muted small">
                          {e.reference ? <Link className="mono" to={`/payments/${e.paymentId}`}>{e.reference}</Link> : `Payment #${e.paymentId}`}
                          {e.bookingId ? <> · {bookingRef(e.bookingId)}</> : null} · {formatDateTime(e.at)}
                        </p>
                      </div>
                      <div className="ledger-nums">
                        <span className="ledger-amount">{k.sign}{formatAmount(e.amount)}</span>
                        {e.balanceAfter != null && <span className="muted small">Balance {formatAmount(e.balanceAfter)}</span>}
                      </div>
                    </li>
                  );
                })}
              </ol>
            )}
          </section>
        </div>
      )}
    </div>
  );
}
