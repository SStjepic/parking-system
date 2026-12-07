#!/usr/bin/env bash
# Helpers for trying the bank API by hand.
# Usage (from the repository root):  source bank/scripts/dev-api.sh
BANK_URL=${BANK_URL:-http://localhost:8081}
PSP_ID=${PSP_ID:-MRC-DEV-PSP}
PSP_KEY=${PSP_KEY:-dev-only-hmac-psp-key-32-bytes!!}
SELLER_TAX_ID=${SELLER_TAX_ID:-100000016}
PSP_TS=${PSP_TS:-$(date -u +%Y-%m-%dT%H:%M:%SZ)}

_require_local_bank() {
  local authority=${BANK_URL#http://} port
  authority=${authority%%/*}
  case "$authority" in
    localhost|127.0.0.1) ;;
    localhost:*|127.0.0.1:*)
      port=${authority#*:}
      if ! [[ "$port" =~ ^[0-9]+$ ]]; then
        printf 'dev-api.sh only sends requests to a localhost BANK_URL\n' >&2
        return 1
      fi
      ;;
    *) printf 'dev-api.sh only sends requests to a localhost BANK_URL\n' >&2; return 1 ;;
  esac
}

# Sets TS and SIG for: $1 method, $2 path with query, $3 body
_sign() {
  TS=$(date +%s)
  SIG=$(printf '%s\n%s\n%s\n%s' "$TS" "$1" "$2" "$3" | openssl dgst -sha256 -hmac "$PSP_KEY" -hex | sed 's/^.* //')
}

# new_payment [amount] [currency]  -> sets STAN and PAYMENT_ID, prints the bank's answer
new_payment() {
  local amount=${1:-250.00} currency=${2:-RSD} body
  _require_local_bank || return 1
  PAYMENT_ID=
  PAYMENT_URL=
  STAN="CLI-$RANDOM$RANDOM"
  body=$(printf '{"merchantId":"%s","sellerTaxId":"%s","amount":"%s","currency":"%s","stan":"%s","pspTimestamp":"%s","method":"CARD","returnUrl":"http://localhost:5173/payments/return"}' \
    "$PSP_ID" "$SELLER_TAX_ID" "$amount" "$currency" "$STAN" "$PSP_TS")
  _sign POST /api/bank/payments "$body"
  RESPONSE=$(curl -sS -X POST "$BANK_URL/api/bank/payments" -H "Content-Type: application/json" \
    -H "X-Merchant-Id: $PSP_ID" -H "X-Timestamp: $TS" -H "X-Signature: $SIG" -d "$body")
  PAYMENT_ID=$(printf '%s\n' "$RESPONSE" | sed -nE 's/.*"paymentId":"([^"]+)".*/\1/p')
  PAYMENT_URL=$(printf '%s\n' "$RESPONSE" | sed -nE 's/.*"paymentUrl":"([^"]+)".*/\1/p')
  if [ -z "$PAYMENT_ID" ]; then
    printf '%s\n' "$RESPONSE"
    return 1
  fi
  printf '%s\n' "$RESPONSE"
}

# payment_form [payment id]  -> prints the public bank form details
payment_form() {
  local payment_id=${1:-$PAYMENT_ID}
  _require_local_bank || return 1
  if [ -z "$payment_id" ]; then
    printf 'Create a payment first or pass a payment id\n' >&2
    return 1
  fi
  PAYMENT_FORM=$(curl -fsS "$BANK_URL/api/bank/pay/$payment_id") || return 1
  printf '%s\n' "$PAYMENT_FORM"
}

# payment_status [stan]  -> sets BANK_STATUS and GLOBAL_TRANSACTION_ID
payment_status() {
  local stan=${1:-$STAN}
  local query
  _require_local_bank || return 1
  if [ -z "$stan" ]; then
    printf 'Create a payment first or pass a STAN\n' >&2
    return 1
  fi
  query="merchantId=$PSP_ID&stan=$stan&pspTimestamp=$PSP_TS"
  _sign GET "/api/bank/payments/status?$query" ""
  STATUS_RESPONSE=$(curl -sS -w "\nHTTP %{http_code}\n" "$BANK_URL/api/bank/payments/status?$query" \
    -H "X-Merchant-Id: $PSP_ID" -H "X-Timestamp: $TS" -H "X-Signature: $SIG") || return 1
  BANK_STATUS=$(printf '%s\n' "$STATUS_RESPONSE" | sed -nE 's/.*"status":"([^"]+)".*/\1/p')
  GLOBAL_TRANSACTION_ID=$(printf '%s\n' "$STATUS_RESPONSE" | sed -nE 's/.*"globalTransactionId":"([^"]+)".*/\1/p')
  printf '%s\n' "$STATUS_RESPONSE"
}

# card_payload [email]  -> sets PAYLOAD from a fictional dev card in the bank log; never prints card data
card_payload() {
  local email=${1:-rich@dev.local} name line pan exp cvv
  _require_local_bank || return 1
  PAYLOAD=
  case "$email" in
    rich@dev.local) name="Petar Petrovic" ;;
    poor@dev.local) name="Ana Anic" ;;
    expired@dev.local) name="Marko Markovic" ;;
    shared@dev.local) name="Jovana Jovanovic" ;;
    *) echo "unknown seeded buyer: $email"; return 1 ;;
  esac
  line=$(docker compose logs --no-color bank-backend 2>/dev/null | grep "$email" | grep "PAN " | tail -1)
  if [ -z "$line" ]; then
    printf 'No seeded dev card found in bank-backend logs; check that dev seeding is enabled\n' >&2
    return 1
  fi
  pan=$(printf '%s\n' "$line" | sed -E 's/.*PAN ([0-9]+).*/\1/')
  exp=$(printf '%s\n' "$line" | sed -E 's/.* exp ([0-9]{2}\/[0-9]{2}).*/\1/')
  cvv=$(printf '%s\n' "$line" | sed -E 's/.*CVV ([0-9]{3}).*/\1/')
  if ! [[ "$pan" =~ ^[0-9]{16}$ && "$exp" =~ ^[0-9]{2}/[0-9]{2}$ && "$cvv" =~ ^[0-9]{3}$ ]]; then
    printf 'Seeded card details could not be read from bank-backend logs\n' >&2
    return 1
  fi
  PAYLOAD=$(printf '{"pan":"%s","expiry":"%s","securityCode":"%s","cardHolderName":"%s"}' "$pan" "$exp" "$cvv" "$name")
}

# pay_card <payment id> [payload]  -> uses PAYLOAD when omitted
pay_card() {
  local payment_id=${1:-$PAYMENT_ID} payload=${2:-$PAYLOAD}
  _require_local_bank || return 1
  if [ -z "$payment_id" ] || [ -z "$payload" ]; then
    printf 'Payment id and card payload are required\n' >&2
    return 1
  fi
  PAYMENT_RESULT=$(printf '%s' "$payload" | curl -fsS -X POST "$BANK_URL/api/bank/pay/$payment_id/card" \
    -H "Content-Type: application/json" --data-binary @-) || return 1
  printf '%s\n' "$PAYMENT_RESULT"
}

# card_payment_flow [amount] [currency] [seeded buyer email]  -> runs a local CARD payment end to end
card_payment_flow() {
  local amount=${1:-250.00} currency=${2:-RSD} email=${3:-rich@dev.local}
  new_payment "$amount" "$currency" || return 1
  payment_form "$PAYMENT_ID" || return 1
  card_payload "$email" || return 1
  pay_card "$PAYMENT_ID" "$PAYLOAD" || return 1
  payment_status "$STAN"
}

# reverse_payment <global transaction id> [reason]
reverse_payment() {
  local path="/api/bank/payments/$1/reversal" body
  _require_local_bank || return 1
  if [ -z "$1" ]; then
    printf 'A global transaction id is required\n' >&2
    return 1
  fi
  body=$(printf '{"reason":"%s"}' "${2:-MANUAL_TEST}")
  _sign POST "$path" "$body"
  curl -sS -w "\nHTTP %{http_code}\n" -X POST "$BANK_URL$path" -H "Content-Type: application/json" \
    -H "X-Merchant-Id: $PSP_ID" -H "X-Timestamp: $TS" -H "X-Signature: $SIG" -d "$body"
}

# payment_url [amount] [currency]  -> creates a payment and prints the bank form URL
payment_url() {
  new_payment "${1:-250.00}" "${2:-RSD}" > /dev/null || return 1
  printf '%s\n' "$PAYMENT_URL"
}