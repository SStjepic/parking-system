# 0012: Time handling in the parking system

- **Status:** Accepted
- **Date:** 2026-11-30
- **Author:** student 3
- **Affects:** parking system

## Context

Sessions, orders and expiry are points in time. Tariffs and charging hours are wall-clock rules ("cheaper after 18:00", "weekdays") as written on the street signs in Serbia, which observes daylight saving time.

## Decision

- **Points in time** are `Instant` in Java and `TIMESTAMP WITH TIME ZONE` in the DB. The API uses ISO-8601 in UTC (`...Z`).
- **Rules** use local types: `LocalTime` for `timeFrom`/`timeTo` and `chargingFrom`/`chargingTo`, `LocalDate` for `validFrom`/`validTo`, `DayOfWeek` for days. They are evaluated by converting with `instant.atZone(zone)` inside the pricing and validation code only.
- **One time zone, hardcoded:** a `ZoneId` bean `Europe/Belgrade`, next to a `Clock` bean. No code calls `Instant.now()`, `ZoneId.systemDefault()` or relies on the JVM or container default time zone. Tests inject a fixed `Clock`.
- **Display:** the frontend formats times with `timeZone: 'Europe/Belgrade'` explicitly, so a visitor whose phone is set to another zone sees times that match the signs.

## Alternatives considered

- `ZonedDateTime` in entities: `TIMESTAMP WITH TIME ZONE` stores an instant, not a zone, so the zone is lost on the way back. Keeping it would need an extra column with the same value in every row. Its `equals` also compares zones, so the same moment in two zones is "not equal".
- Evaluating tariffs in UTC: windows would shift by an hour with DST, or admins would have to edit them twice a year.
- A configurable or per-zone time zone: all zones are in Serbia (YAGNI).

## Consequences

- Charging hours are daytime, so the DST gap and overlap (02:00–03:00) never fall inside a tariff window. Seed data keeps it that way.
- Tests cover a DST switch date to prove that "18:00" stays 18:00 local.
