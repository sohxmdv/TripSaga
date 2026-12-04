import { useEffect, useMemo, useState } from 'react';
import RouteMap from './RouteMap.jsx';
import { Icon, FailureTag } from './ui.jsx';
import { framesOf, routeState, outcome, failureLine } from '../saga.js';

const STEP_MS = 800;

const prefersReducedMotion = () =>
  typeof window !== 'undefined' && window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;

/** While the synchronous booking request is still running: honest waiting, no invented steps. */
export function ProcessingJourney() {
  return (
    <section className="journey" aria-labelledby="journey-title">
      <h2 id="journey-title" className="journey-title">Processing your booking</h2>
      <RouteMap waiting />
      <p className="journey-narration" role="status">
        <span className="loading-dots" aria-hidden="true"><i /><i /><i /></span>
        Waiting for the booking service. This usually takes a few seconds; please keep this page open.
        Each step will be shown once the result is back.
      </p>
    </section>
  );
}

const sameText = (a, b) => (a || '').toLowerCase().replace(/\W/g, '') === (b || '').toLowerCase().replace(/\W/g, '');

const FRAME_ICON = (f) => {
  if (f.outcome === 'FAILED') return f.action === 'COMPENSATE' ? 'alert' : 'cross';
  if (f.outcome === 'SKIPPED') return 'minus';
  return f.action === 'COMPENSATE' ? 'undo' : 'check';
};

const FRAME_TONE = (f) => {
  if (f.outcome === 'FAILED') return 'failure';
  if (f.outcome === 'SKIPPED') return 'skipped';
  return f.action === 'COMPENSATE' ? 'undone' : 'success';
};

/**
 * Plays the recorded step log as a journey: about 0.8 s per step, forward along the route and,
 * on failure, backwards as each compensation ran. Skip jumps to the end; replay starts over.
 * With reduced motion it starts at the end and moves without animation.
 */
export default function Journey({ booking, admin = false, animate = true }) {
  const frames = useMemo(() => framesOf(booking), [booking]);
  const [count, setCount] = useState(() => (animate && !prefersReducedMotion() ? 0 : frames.length));
  // After Skip (or with reduced motion) the remaining entries appear at once, without the entry animation.
  const [instant, setInstant] = useState(count === frames.length);

  useEffect(() => {
    if (count >= frames.length) return undefined;
    const t = setTimeout(() => setCount((c) => c + 1), STEP_MS);
    return () => clearTimeout(t);
  }, [count, frames.length]);

  const route = routeState(frames, count, booking);
  const current = count > 0 ? frames[count - 1] : null;
  const notRun = (booking.steps || []).filter((s) => s.action === 'EXECUTE' && s.outcome === 'SKIPPED');
  const result = outcome(booking);
  const done = route.finished;

  return (
    <section className="journey" aria-labelledby="journey-title">
      <div className="journey-head">
        <h2 id="journey-title" className="journey-title">
          {done ? 'The journey' : route.reversing ? 'Retracing the route' : 'On the way'}
        </h2>
        <div className="journey-controls">
          <button type="button" className="btn btn-quiet" onClick={() => { setInstant(true); setCount(frames.length); }} disabled={done}>
            <Icon name="skip" size={16} /> Skip
          </button>
          <button type="button" className="btn btn-quiet" onClick={() => { setInstant(prefersReducedMotion()); setCount(0); }} disabled={frames.length === 0}>
            <Icon name="replay" size={16} /> Replay
          </button>
        </div>
      </div>

      <RouteMap states={route.states} marker={route.marker} reversing={route.reversing} />

      <p className="journey-narration" aria-live="polite">
        {current ? (
          <>
            <strong>{current.title}.</strong> {sameText(current.title, current.message) ? '' : current.message}
          </>
        ) : frames.length ? 'Starting the trip…' : 'No steps were recorded for this booking.'}
      </p>

      <ol className={`steplog ${instant ? 'is-instant' : ''}`} aria-label="Recorded steps">
        {frames.slice(0, count).map((f, i) => (
          <li key={i} className={`steplog-item tone-${FRAME_TONE(f)}`}>
            <Icon name={FRAME_ICON(f)} size={16} />
            <span className="steplog-kind">{f.action === 'COMPENSATE' ? 'Undo' : 'Step'}</span>
            <span className="steplog-text">
              <strong>{f.title}</strong>
              {f.message && !sameText(f.title, f.message) && <span className="steplog-msg">{f.message}</span>}
            </span>
            {admin && f.failureType && <FailureTag type={f.failureType} />}
          </li>
        ))}
        {done && notRun.length > 0 && (
          <li className="steplog-item tone-skipped">
            <Icon name="minus" size={16} />
            <span className="steplog-kind">Not run</span>
            <span className="steplog-text">
              <strong>{notRun.map((s) => ({ FLIGHT: 'Flight', HOTEL: 'Hotel', PAYMENT: 'Payment', CONFIRM: 'Confirmation' })[s.step]).join(', ')}</strong>
              <span className="steplog-msg">An earlier step failed, so these never started.</span>
            </span>
          </li>
        )}
      </ol>

      {done && (
        <div className={`outcome outcome-${result.tone}`} role={result.incomplete ? 'alert' : 'status'}>
          <Icon name={result.tone === 'success' ? 'check' : result.incomplete ? 'alert' : 'info'} size={24} />
          <div>
            <h3>{result.headline}</h3>
            {booking.status === 'FAILED' && <p className="outcome-reason">Why: {failureLine(booking)}</p>}
            {result.incomplete && <p className="outcome-incomplete">{result.incomplete}</p>}
            {result.lines.map((l) => <p key={l}>{l}</p>)}
          </div>
        </div>
      )}
    </section>
  );
}
