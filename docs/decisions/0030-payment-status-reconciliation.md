# 0030: Recover payment status through existing lifecycle services

- **Status:** Proposed
- **Affects:** Bank, PSP, Parking

## Decision

Keep callbacks and webhooks as the usual delivery route. In the background the PSP
reads the bank's signed status for pending bank payments. Parking reads the PSP's
merchant-scoped status for open orders. The same locked lifecycle applies either
source at each hop. HTTP requests run before opening the transaction that applies
the result. A scheduled pass checks a bounded, rotating batch.

Use the bank's persisted state to decide finality. A display-only expiry cannot
establish that an in-flight payment failed. Transport errors leave payments open.
A bank 404 can close a PSP payment only after the PSP deadline and if the PSP has
never stored a form for the buyer. This check shares the transaction lock with
form completion. Unknown parking-to-PSP lookups do not imply payment failure.

The buyer may reopen the existing PSP link, check its status, and continue the
previously selected method. Any repeated bank initialization uses the saved
STAN and timestamp. The browser is not required for settling the reservation or
activating parking.

## Verification

Test retry after an outage, final expiry, recovery without a redirect and late
callback or webhook delivery after recovery. Run both CARD and IPS through the
same integration when testing with the full stack. A provider that does not use
the bank needs its own provider-side status lookup when introduced.
