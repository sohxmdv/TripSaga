import { useCallback, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { getMyPayment, getAdminPayment } from '../api.js';
import { Loading, ErrorNote, PageHeader } from '../components/ui.jsx';
import { ReceiptCard, DemoMoneyNote } from '../components/PaymentBits.jsx';

export default function Receipt({ admin = false }) {
  const { id } = useParams();
  const [receipt, setReceipt] = useState(null);
  const [error, setError] = useState(null);
  const load = useCallback(() => {
    setError(null);
    (admin ? getAdminPayment(id) : getMyPayment(id)).then(setReceipt).catch((e) => setError(e));
  }, [admin, id]);
  useEffect(load, [load]);
  const back = <Link to={admin ? '/admin/payments' : '/payments'}>{admin ? 'All payments' : 'Payments'}</Link>;

  return (
    <div className="page page-narrow">
      <p className="crumbs">{back} <span aria-hidden="true">/</span> {receipt?.transaction.reference || '…'}</p>
      <PageHeader eyebrow="Payment" title="Receipt" />
      {error && (error.status === 404
        ? <ErrorNote title="Receipt not found">There is no payment with this number on your account.</ErrorNote>
        : <ErrorNote onRetry={load} title="Could not load the receipt">{error.message}</ErrorNote>)}
      {!error && !receipt && <Loading label="Loading receipt" />}
      {receipt && <ReceiptCard receipt={receipt} admin={admin} />}
      <DemoMoneyNote />
    </div>
  );
}
