import { STOPS, stateWord } from '../saga.js';
import { Icon } from './ui.jsx';

const STOP_ICON = { START: 'start', FLIGHT: 'plane', HOTEL: 'bed', PAYMENT: 'card', CONFIRM: 'flag' };
const STATE_ICON = { done: 'check', failed: 'cross', undone: 'undo', 'undo-failed': 'alert' };

/**
 * The saga drawn as a route with stops. Horizontal on wide screens, vertical on phones.
 * The marker moves with a CSS transition (none under prefers-reduced-motion).
 * Each stop shows an icon and a word for its state, so colour is never the only signal.
 */
export default function RouteMap({ states = {}, marker = 0, reversing = false, waiting = false }) {
  return (
    <div
      className={`route ${reversing ? 'is-reversing' : ''} ${waiting ? 'is-waiting' : ''}`}
      style={{ '--pos': marker, '--stops': STOPS.length }}
    >
      <ol className="route-stops">
        {STOPS.map((stop, i) => {
          const state = stop.key === 'START' ? 'origin' : states[stop.key] || 'pending';
          // The segment leading into this stop takes the stop's state.
          return (
            <li key={stop.key} className={`stop state-${state}`} data-first={i === 0 || undefined}>
              <span className="stop-dot">
                <Icon name={STATE_ICON[state] || STOP_ICON[stop.key]} size={18} />
              </span>
              <span className="stop-name">{stop.label}</span>
              <span className="stop-state">
                {stop.key === 'START' ? 'Start' : stateWord(stop.key, state)}
              </span>
            </li>
          );
        })}
      </ol>
      <span className="route-marker" aria-hidden="true">
        <Icon name="plane" size={18} />
      </span>
    </div>
  );
}
