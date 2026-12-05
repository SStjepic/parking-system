# 0011: Parking pricing

- **Status:** Accepted
- **Date:** 2026-11-30
- **Author:** student 3
- **Affects:** parking system

## Context

The spec: a zone has a price list, min and max duration, charging hours and extension rules. Prices may differ by zone or time. The system must prevent sessions that break the zone's rules, and "the price shown to the user must match the amount sent for payment". The user chooses the duration ("bira željeno trajanje parkiranja"). The data model has `Tariff` with a time and date window and `pricePerHour`, and `currency` on both `ParkingZone` and `Tariff`.

## Decision

- **Durations are whole hours**, between the zone's `minDurationMin` and `maxDurationMin`. Durations are stored in minutes and must be multiples of 60 (`CHECK` constraints on the zone and the order).
- **One tariff prices one order:** the tariff active at the start of the time the order buys, in local time (see [ADR 0012](0012-time-handling.md)).
  - Initial order: the start is the checkout time, when the order is created.
  - Extension order: the start is the session's current `endTime`, when the extra time begins.
  - `price = pricePerHour × hours`. The whole order uses that one tariff, even if it runs past a tariff boundary or past `chargingTo`.
- **The price is fixed when the order is created**, because the PSP doesn't accept an amount change afterwards. The session's time counts from payment confirmation ([ADR 0010](0010-parking-session-and-order-lifecycle.md)). A payment confirmed after a tariff boundary still pays the quoted price. This shift is accepted and bounded by the order TTL.
- **Starting outside charging hours is rejected** (400): parking is free then. This includes extensions whose start (`endTime`) is outside charging hours.
- **Inside charging hours, exactly one tariff must match.** Zero or several matching tariffs is a configuration error: the request fails with a 500 and the error is logged. The system never charges 0.
- **Money** is a value object `Money(BigDecimal amount, String currency)` (a record mapped as `@Embeddable`) used for `Tariff.pricePerHour` and `ParkingOrder.amount`. The currency lives on the tariff. `ParkingZone.currency` is removed.
- **No rounding step.** Tariff prices are stored at the currency's ISO 4217 scale (`Currency.getDefaultFractionDigits`, validated) and multiplied by whole hours, so the result is always exact.
- **Price shown = price charged** (special case 1): a quote endpoint shows the price. The checkout request sends the amount the user saw, and the server recomputes it. If the two differ (e.g. a tariff boundary passed), the server returns 409 with the new price and creates nothing. The user always pays an amount they saw, and the server's price always wins.
- No daily tickets or price caps.

## Alternatives considered

- Splitting an order at tariff boundaries: fairer to the minute, but more logic and tests. Tariff-at-start is common practice and simpler to explain.
- Pricing an extension at the time the user clicks "extend": it would charge the current rate for time that starts later, under a possibly different tariff.
- Starting the session at checkout time, to keep the price and the time consistent: the user loses the time it takes to pay.
- Refunding the difference when payment lands after a tariff boundary: it adds the refund flow to ordinary payments for a few minutes' difference.
- Charging only the minutes inside charging hours: needs splitting, and charging the full hour is simpler and predictable.
- Daily tickets or a daily cap: not required by the spec.

## Consequences

- Pricing is a pure function `price(zone, start, hours)` with no time or DB access, unit-tested on its own (boundaries, charging hours, missing and overlapping tariffs).
- Seed data must not contain overlapping tariff windows for a zone.
- The spec's "dozvoljene vremenske intervale" is read as the duration step (whole hours). This still needs confirmation (see [open questions](../open-questions.md)).
- Student 2 prices extensions with the same function, passing `endTime` as the start.
