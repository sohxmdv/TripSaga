# frontend (TripSaga)

React + Vite + React Router. The browser only calls `/api/...`; the Vite dev server proxies that
to the API gateway (`http://localhost:8080`, override with `GATEWAY_URL`), so no CORS setup is needed.

```powershell
cd frontend
npm install
npm run dev      # http://localhost:5173  (gateway and services must be running)
npm run build    # production build into dist/
```

## Pages

Sign in with one of the two seeded accounts (see the root README). There is no sign-up. The login
token is kept in `sessionStorage`, so closing the tab signs you out; a 401 from the server also
signs you out. Screens are hidden by role, but booking-service enforces the same rules itself.

| Path | Role | What it shows |
|---|---|---|
| `/login` | anyone | sign-in form |
| `/book` | USER | choose flight, choose hotel, review and pay (one payment for both); itinerary panel with the total |
| `/trips/:id` | USER | progress and result of one booking: the journey and the ticket |
| `/trips` | USER | own bookings as ticket stubs |
| `/admin/controls` | ADMIN | failure rules: a switch per flight, per hotel, decline payments, fail after payment; active rules listed at the top; reset all (asks first) |
| `/admin/bookings` | ADMIN | every booking with failure type and undo status; expand a row for the full saga log, filter, replay any journey |
| `/admin/inventory` | ADMIN | seats and rooms left, with refresh |

## The journey (progress screen)

The booking request is synchronous. While it runs, the screen says it is waiting and draws the
route without any progress, so nothing is invented. When the response arrives, the recorded step
log is played on the route Checkout -> Flight -> Hotel -> Payment -> Confirmed, about 0.8 s per
entry. On a failure the marker stops at the failed stop, shows why, then travels back as each
compensation ran (refund, release room, release seat). It returns to Checkout only if every undo
succeeded. Forward steps that never ran are listed once as "Not run", not animated. Skip jumps to
the end and Replay starts over; with reduced motion the page opens on the final state with no animation.

It ends with plain sentences about the money and the reservations. If compensation was
incomplete, a red "Not everything could be undone" panel says what failed and does not claim a
full reversal. A confirmed booking is shown as a boarding pass, a failed one as a voided ticket
with the reason.

A traveller never sees that a failure was simulated: booking-service leaves out `failureType`
from the user's view. Admin views show it (Simulated, Business, Technical).

## Design

Tokens are in `src/styles/tokens.css`: deep navy base, warm orange accent, separate success
(green), failure (red) and undone (teal) colours, a 1.25 type scale and a 4px spacing scale.
Fonts are bundled from npm (`@fontsource`): Fraunces for headings, IBM Plex Sans for body text,
IBM Plex Mono for codes. Status is never shown by colour alone: every state has an icon and a word.
Animation is CSS and inline SVG only, with no animation library. Below 680px the route turns
vertical and tables become stacked cards.

## Files

- `src/main.jsx`: routes
- `src/auth.jsx`: session and role guard
- `src/api.js`: HTTP calls
- `src/saga.js`: step log to journey frames, route state and closing sentences
- `src/format.js`
- `src/useInventory.js`
- `src/components/`: `RouteMap`, `Journey`, `Ticket`, `Layout`, `ui`
- `src/pages/`: one file per page
- `src/styles/`: `tokens.css`, `app.css`
