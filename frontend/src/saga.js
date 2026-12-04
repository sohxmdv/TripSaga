// Pure helpers that turn a booking's recorded step log into the journey the UI plays.
// Nothing here invents a step: every frame is one entry of booking.steps.

export const STOPS = [
  { key: 'START', label: 'Checkout' },
  { key: 'FLIGHT', label: 'Flight' },
  { key: 'HOTEL', label: 'Hotel' },
  { key: 'PAYMENT', label: 'Payment' },
  { key: 'CONFIRM', label: 'Confirmed' },
];

export const stopIndex = (step) => STOPS.findIndex((s) => s.key === step);

/** Short state words for each stop. Every status has a word, never colour alone. */
const STATE_WORDS = {
  FLIGHT: { done: 'Seat reserved', failed: 'Seat not reserved', undone: 'Seat released', 'undo-failed': 'Release failed' },
  HOTEL: { done: 'Room reserved', failed: 'Room not reserved', undone: 'Room released', 'undo-failed': 'Release failed' },
  PAYMENT: { done: 'Paid', failed: 'Payment failed', undone: 'Refunded', 'undo-failed': 'Refund failed' },
  CONFIRM: { done: 'Confirmed', failed: 'Not confirmed' },
};

export const stateWord = (step, state) => STATE_WORDS[step]?.[state] ?? 'Not reached';

/** What the narration says while a frame plays. */
const FRAME_TEXT = {
  EXECUTE: {
    SUCCESS: { FLIGHT: 'Seat reserved', HOTEL: 'Room reserved', PAYMENT: 'Payment taken', CONFIRM: 'Booking confirmed' },
    FAILED: { FLIGHT: 'Flight reservation failed', HOTEL: 'Hotel reservation failed', PAYMENT: 'Payment failed', CONFIRM: 'Confirmation failed' },
  },
  COMPENSATE: {
    SUCCESS: { FLIGHT: 'Seat released', HOTEL: 'Room released', PAYMENT: 'Payment refunded' },
    FAILED: { FLIGHT: 'Could not release the seat', HOTEL: 'Could not release the room', PAYMENT: 'Could not refund the payment' },
    SKIPPED: { FLIGHT: 'No seat to release', HOTEL: 'No room to release', PAYMENT: 'Nothing to refund' },
  },
};

/** "Doing" text for a frame before its result is revealed. */
export const PENDING_TEXT = {
  EXECUTE: { FLIGHT: 'Reserving flight', HOTEL: 'Reserving hotel', PAYMENT: 'Taking payment', CONFIRM: 'Confirming' },
  COMPENSATE: { FLIGHT: 'Releasing seat', HOTEL: 'Releasing room', PAYMENT: 'Refunding payment' },
};

/**
 * The frames the journey plays, in log order. Forward steps that never ran (EXECUTE SKIPPED)
 * are not played: they did not happen. They still appear in the full log as "not run".
 */
export function framesOf(booking) {
  return (booking?.steps || [])
    .filter((s) => !(s.action === 'EXECUTE' && s.outcome === 'SKIPPED'))
    .map((s) => ({
      ...s,
      title: FRAME_TEXT[s.action]?.[s.outcome]?.[s.step] ?? `${s.step} ${s.outcome.toLowerCase()}`,
    }));
}

/**
 * Route state after the first `count` frames: the state of each stop, where the marker is, and
 * whether it is travelling backwards (compensation).
 */
export function routeState(frames, count, booking) {
  const states = {};
  let marker = 0;
  let reversing = false;
  frames.slice(0, count).forEach((f) => {
    marker = stopIndex(f.step);
    if (f.action === 'EXECUTE') {
      states[f.step] = f.outcome === 'SUCCESS' ? 'done' : 'failed';
    } else {
      reversing = true;
      if (f.outcome === 'SUCCESS') states[f.step] = 'undone';
      if (f.outcome === 'FAILED') states[f.step] = 'undo-failed';
    }
  });
  const finished = count >= frames.length;
  // Once everything is undone, the marker is back where the trip started.
  const undoFailed = frames.some((f) => f.action === 'COMPENSATE' && f.outcome === 'FAILED');
  if (finished && booking?.status === 'FAILED' && booking.compensationComplete === true && !undoFailed && reversing) marker = 0;
  return { states, marker, reversing, finished };
}

const join = (parts) =>
  parts.length <= 1 ? parts.join('') : `${parts.slice(0, -1).join(', ')} and ${parts[parts.length - 1]}`;

/**
 * The closing plain sentences: what happened to the money and to the reservations.
 * Never claims something was undone unless the log says so.
 */
export function outcome(booking) {
  const steps = booking.steps || [];
  const has = (step, action, outcomeName) =>
    steps.some((s) => s.step === step && s.action === action && s.outcome === outcomeName);

  if (booking.status === 'CONFIRMED') {
    return {
      tone: 'success',
      headline: 'Your trip is booked',
      lines: [booking.paymentMethod === 'WALLET'
        ? 'You paid the full amount from your wallet. Your seat and your room are reserved.'
        : 'You paid the full amount. Your seat and your room are reserved.'],
    };
  }
  if (booking.status === 'PENDING') {
    return { tone: 'neutral', headline: 'Still in progress', lines: ['This booking has not finished yet.'] };
  }

  const paid = has('PAYMENT', 'EXECUTE', 'SUCCESS');
  const refunded = has('PAYMENT', 'COMPENSATE', 'SUCCESS');
  const released = [];
  const stuck = [];
  if (has('HOTEL', 'COMPENSATE', 'SUCCESS')) released.push('the room');
  if (has('FLIGHT', 'COMPENSATE', 'SUCCESS')) released.push('the seat');
  if (has('PAYMENT', 'COMPENSATE', 'FAILED')) stuck.push('the refund');
  if (has('HOTEL', 'COMPENSATE', 'FAILED')) stuck.push('releasing the room');
  if (has('FLIGHT', 'COMPENSATE', 'FAILED')) stuck.push('releasing the seat');

  const wallet = booking.paymentMethod === 'WALLET';
  let money;
  if (!paid) money = wallet ? 'Nothing was taken from your wallet.' : 'You were not charged.';
  else if (refunded) money = wallet ? 'The amount was taken from your wallet and then returned to it in full.' : 'You were charged and then refunded in full.';
  else money = wallet ? 'The amount was taken from your wallet and has not been returned yet.' : 'You were charged and the refund has not gone through.';

  let holds;
  if (released.length) holds = `We released ${join(released)}, so nothing is held for you.`;
  else if (!stuck.length) holds = 'Nothing was reserved, so there was nothing to release.';
  else holds = '';
  if (stuck.length && released.length) holds = `We released ${join(released)}.`;

  const incomplete = booking.compensationComplete === false || stuck.length > 0;
  return {
    tone: incomplete ? 'alert' : 'failure',
    headline: incomplete ? 'Not everything could be undone' : 'Your trip was not booked',
    lines: [money, holds].filter(Boolean),
    incomplete: incomplete
      ? `${join(stuck.map((s) => s.charAt(0).toUpperCase() + s.slice(1))) || 'Part of the undo'} did not complete. This booking is flagged for manual follow-up; do not assume it was fully reversed.`
      : null,
  };
}

/** The reason line for a failed booking. */
export const failureLine = (booking) => booking.failureReason || 'No reason was recorded.';

export const STATUS_WORD = { CONFIRMED: 'Confirmed', FAILED: 'Not booked', PENDING: 'In progress' };
export const FAILURE_TYPE_WORD = { SIMULATED: 'Simulated (admin rule)', BUSINESS: 'Business', TECHNICAL: 'Technical' };
