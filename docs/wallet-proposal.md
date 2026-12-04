> **Status: implemented** on `feature/roles-auth` (Part D). The optional timeout follow-up was not approved and is not implemented.

# Proposal: demo wallet (Part D, not implemented)

**Status:** awaiting approval. No code has been written for this.

## Goal

A traveller can pay from a demo wallet instead of a card:

- They see their balance.
- Booking debits it.
- A refund (compensation) credits it back.
- An insufficient balance is a normal payment failure, so the Saga releases the room and the seat.

It's still one checkout and one payment per booking. The wallet is a payment method, not a second purchase.

## Ownership: payment-service

Money already lives in payment-service. It owns `payments` and `refunds`, and it already guarantees
one refund per payment. Keeping the wallet there means a debit is written in the **same local
transaction** as the payment row, and a refund credit in the same transaction as the refund row.
There's no cross-service consistency problem and no new Saga step.

payment-service doesn't know about logins, so it never authenticates anyone. booking-service,
which owns users and tokens, passes the user id on its internal calls. The gateway keeps blocking
every payment-service path.

## Tables (`payment_db`)

| Table | Columns | Notes |
|---|---|---|
| `wallet` (new) | `user_id` PK, `balance` DECIMAL(10,2) ≥ 0, `updated_at` | Created on first use with a configurable demo balance (`WALLET_START_BALANCE`, e.g. 20000) |
| `wallet_entry` (new) | `id`, `user_id`, `type` (DEBIT, REFUND_CREDIT), `amount`, `payment_id`, `created_at` | Unique (`payment_id`, `type`): at most one debit and one credit per payment |
| `payment` (changed) | + `method` (CARD, WALLET), + `user_id` | Existing rows: `method = CARD` |

`booking_db.booking` gains `payment_method`, which the step log and ticket can show.

## APIs

**payment-service** (internal only)

- `POST /payments` takes two new optional fields:
  - `method`: defaults to `CARD`, so the current request is unchanged.
  - `userId`: required when `method` is `WALLET`.
- For `WALLET`, it runs one conditional update:
  `UPDATE wallet SET balance = balance - :amt WHERE user_id = :u AND balance >= :amt`.
  - One row updated: write the `DEBIT` entry and return payment `SUCCESS`.
  - Zero rows: return HTTP 200 with status `FAILED` and reason `Insufficient balance`, exactly like a declined card today. booking-service already treats that as a BUSINESS failure.
- `POST /payments/{id}/refunds`: when the refund row is **created** (the 201 path) and the payment method was `WALLET`, it adds the `REFUND_CREDIT` entry and the credit in the same transaction. The 200 "already refunded" path does nothing more.
- `GET /wallets/{userId}`: balance and the latest entries.

**booking-service** (public through the gateway)

- `GET /wallet`: the caller's balance. The user comes from the token, and booking-service calls payment-service for it.
- `POST /bookings` takes `paymentMethod`: `CARD` (the default, `cardNumber` required) or `WALLET` (no card).
- Optional `POST /admin/wallets/{username}/reset`, to reset a balance for demos.

**api-gateway:** one new route, `GET /api/wallet` → booking-service.

**frontend:**

- Review step: choose Card or Wallet, with the balance shown. Wallet is disabled, with a reason, if the balance is below the total.
- Ticket: shows "Paid from wallet".
- Closing sentence: "The amount was returned to your wallet".

## Retry safety

- **Pay is still never retried.** The debit happens only inside the payment transaction, so a lost response can't debit twice.
- **Refund is retried by CompensationRunner.** The credit is tied to creating the refund row, which has unique `payment_id`. The `wallet_entry` unique key is a second guard. A retried refund returns 200 and credits nothing.
- **Two bookings at once for one user:** the conditional `UPDATE` makes the balance check and the debit one atomic statement, so the balance can't go negative.
- **Pay times out but the debit committed:** this is the same as today's card case. booking-service marks the payment step TECHNICAL and releases both reservations, but it has no payment id to refund. The money stays debited and the booking ends FAILED with compensation complete. This is an existing gap, and the wallet makes it visible. A follow-up could have payment-service look up payments by `bookingId` so booking-service can refund them. I'd suggest that only if you want it.

## Effect on existing tests

- **payment-service:** existing card tests stay as they are, because `method` defaults to CARD. New tests:
  - wallet debit
  - insufficient balance
  - refund credits exactly once
  - retried refund credits nothing
  - concurrent debits cannot overdraw
- **booking-service:**
  - Tests that capture `PaymentRequest` need the new fields; the assertions stay the same.
  - New tests: wallet success, insufficient balance (BUSINESS at PAYMENT, hotel and flight released), wallet refund after the fail-after-payment rule, and `GET /wallet` returning 401/200.
- **api-gateway:** one new route test for `/api/wallet`.
- **flight-service and hotel-service:** no change.
- **`scripts/demo-gateway.ps1`:** add the wallet scenarios.

## Schema and reset

The new tables and columns are added by `ddl-auto=update`. Existing payments become `method = CARD`
through a column default. No reset is required, but `payment_db` can be dropped for a clean demo.
