# 0016: Merchant API keys and signed webhooks between merchants and the PSP

- **Status:** Proposed
- **Date:** 2026-12-05
- **Author:** student 3
- **Affects:** PSP, parking system; [Parking → PSP](../api/parking-psp.md) and [PSP → Parking](../api/psp-parking.md) contracts

## Context

Spec Table 1 lists `MERCHANT_ID` and `MERCHANT_PASSWORD / API_KEY` for transaction initialization, and says the password "može da se posmatra i kao api-key" that authenticates every request from the merchant. Note (a) asks us to choose which data the merchant sends per request and which the PSP already holds. The PSP must also notify merchants of payment outcomes asynchronously ([ADR 0005](0005-status-notifications-outbox.md)), and a merchant's webhook endpoint is reachable by anyone. The data model's `Client` had only `apiKeyHash`, and a hash can't be used to sign webhooks.

## Decision

**Merchant → PSP: a bearer API key, with no merchant ID.**

- The PSP generates the key (`psp_sk_` + 32 bytes from `SecureRandom`, base64url) when it registers a client, and on "regenerate", which revokes the old key at once. The key is shown once, in the client portal or the seed setup.
- The PSP stores only the SHA-256 of the key and finds the client by that hash. The key is random and 256 bits long, so a leaked hash can't be reversed by guessing. A slow password hash (BCrypt) would add CPU cost to every API call. Because it is salted, it also can't be looked up, so it would force a separate client ID into every request.
- The merchant sends `Authorization: Bearer <key>` over TLS. The key alone identifies the client, so it covers Table 1's `MERCHANT_ID` and `MERCHANT_PASSWORD / API_KEY`. Business data (name, PIB, bank merchant data) and the return and webhook URLs stay in the PSP's client configuration and are never sent per request.
- The merchant keeps the key in an environment variable (`PSP_API_KEY` in parking).

**PSP → merchant: HMAC-SHA256 signed webhooks.**

- The PSP generates one webhook secret per client (`psp_whsec_` + 32 bytes from `SecureRandom`, base64url) and shows it once. The PSP has to sign with it, so it stores the secret encrypted at rest, with the encryption key in a PSP environment variable, as the bank does for merchant HMAC keys. The merchant keeps it in an environment variable (`PSP_WEBHOOK_SECRET` in parking).
- Each delivery attempt is signed over `timestamp + "\n" + "POST" + "\n" + path and query + "\n" + body`, the canonical form of [ADR 0015](0015-timestamped-hmac-for-psp-bank.md). Headers are `X-Event-Id`, `X-Timestamp` and `X-Signature`. The merchant rejects timestamps more than 300 seconds off and compares signatures in constant time.
- "Regenerate" replaces the secret at once, with no overlap period. Webhooks rejected in between are redelivered by the PSP's retries (at least 24 hours), signed with the new secret.

## Alternatives considered

- **Merchant ID + API key** (Adyen, Braintree): needed when one credential acts for several merchants, or when the stored key can't be looked up. Neither applies here, and it adds a "the ID and the key don't match" case. If the PSP later serves clients with several merchants (spec, "Visoka dostupnost i skaliranje"), an optional merchant field can be added without breaking anything.
- **BCrypt for the API key:** it protects guessable passwords, not random keys, and costs about 100 ms per call. Under performance scenario 1 (2,000 concurrent purchases), that load sits on the PSP's request path.
- **HMAC-signed merchant requests** (AWS SigV4 style, like PSP → bank in ADR 0015): more work for every merchant integration. For merchant → PSP, a bearer key over TLS is the common practice (Stripe, PayPal's OAuth client credentials). TLS authenticates the PSP and protects the request.
- **A shared token in a webhook header** (GitLab style): the secret travels with every message and can leak through logs or a wrong URL, and it protects neither the body nor against replays.
- **Asymmetric webhook signatures** (the merchant verifies with the PSP's public key and stores no secret): more machinery (key pairs, publication, rotation) for the same result between parties that already exchange a secret.
- **A receiver-chosen webhook secret** (GitHub style): its strength depends on what a person types in.
- **Rotation with an overlap period, sending two signatures** (Stripe, Standard Webhooks): zero downtime, but more code on both sides. It can be added later without breaking anything.

## Consequences

- The PSP data model's `Client` needs an encrypted webhook secret (e.g. `webhookSecretCiphertext`) next to `apiKeyHash`, and `callbackUrl` serves as the webhook URL. The diagram needs re-exporting.
- The PSP client portal (student 1) needs "show once" and "regenerate" for both credentials. Until it exists, the PSP seeds a dev client, and the values reach parking through its local `.env`.
- Students 1 and 2 (PSP and card payment) must agree before this becomes `Accepted`.
