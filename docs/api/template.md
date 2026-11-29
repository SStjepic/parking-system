# Consumer → Provider: API name

- **Provider:** system that exposes the API
- **Consumer(s):** systems that call it
- **Status:** Draft | Agreed | Implemented
- **Owners:** provider owner, consumer owner

## Authentication

How the caller is authenticated (API key header, HMAC signature over which fields, certificates), and how replays and stale requests are rejected.

## Endpoints

### `METHOD /api/path`

Purpose in one sentence. Idempotent: yes/no (on which key).

Request:

| Field | Type | Required | Description |
| --- | --- | --- | --- |

Response `2xx`:

| Field | Type | Description |
| --- | --- | --- |

Errors:

| Status | When |
| --- | --- |

## Statuses and state transitions

Values exchanged and what each means for the consumer.

## Timeouts, retries, failure handling

What the consumer does on timeout, 5xx or when the provider is down. What the provider does when the consumer doesn't acknowledge.

## Example

Request and response JSON.
