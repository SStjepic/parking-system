#!/usr/bin/env bash
# Helpers for trying the bank API by hand.
# Usage (from the repository root):  source bank/scripts/dev-api.sh
BANK_URL=${BANK_URL:-http://localhost:8081}
PSP_ID=${PSP_ID:-MRC-DEV-PSP}
PSP_KEY=${PSP_KEY:-dev-only-hmac-psp-key-32-bytes!!}
SELLER_TAX_ID=${SELLER_TAX_ID:-100000016}
PSP_TS="2026-11-25T09:00:00Z"

# Sets TS and SIG for: $1 method, $2 path with query, $3 body
_sign() {
  TS=$(date +%s)
  SIG=$(printf '%s\n%s\n%s\n%s' "$TS" "$1" "$2" "$3" | openssl dgst -sha256 -hmac "$PSP_KEY" -hex | sed 's/^.* //')
}

# new_payment [amount] [currency]  -> sets STAN and PAYMENT_ID, prints the bank's answer
new_payment() {
  local amount=${1:-250.00} currency=${2:-RSD} body
  STAN="CLI-$RANDOM$RANDOM"
  body=$(printf '{"merchantId":"%s","sellerTaxId":"%s","amount":"%s","currency":"%s","stan":"%s","pspTimestamp":"%s","method":"CARD","returnUrl":"http://localhost:5173/payments/return"}' \
    "$PSP_ID" "$SELLER_TAX_ID" "$amount" "$currency" "$STAN" "$PSP_TS")
  _sign POST /api/bank/payments "$body"
  RESPONSE=$(curl -s -X POST "$BANK_URL/api/bank/payments" -H "Content-Type: application/json" \
    -H "X-Merchant-Id: $PSP_ID" -H "X-Timestamp: $TS" -H "X-Signature: $SIG" -d "$body")
  case "$RESPONSE" in
    *paymentId*) PAYMENT_ID=$(echo "$RESPONSE" | sed -E 's/.*"paymentId":"([^"]+)".*/\1/') ;;
    *) PAYMENT_ID="" ;;
  esac
  echo "$RESPONSE"
}

# payment_status <stan>
payment_status() {
  local query="merchantId=$PSP_ID&stan=$1&pspTimestamp=$PSP_TS"
  _sign GET "/api/bank/payments/status?$query" ""
  curl -s -w "\nHTTP %{http_code}\n" "$BANK_URL/api/bank/payments/status?$query" \
    -H "X-Merchant-Id: $PSP_ID" -H "X-Timestamp: $TS" -H "X-Signature: $SIG"
}

# card_payload [email]  -> sets PAYLOAD from the seeded card printed in the bank's log (run from the repo root)
card_payload() {
  local email=${1:-rich@dev.local} name line pan exp cvv
  case "$email" in
    rich@dev.local) name="Petar Petrovic" ;;
    poor@dev.local) name="Ana Anic" ;;
    expired@dev.local) name="Marko Markovic" ;;
    shared@dev.local) name="Jovana Jovanovic" ;;
    *) echo "unknown seeded buyer: $email"; return 1 ;;
  esac
  line=$(docker compose logs bank-backend 2>/dev/null | grep "$email" | grep "PAN " | tail -1)
  pan=$(echo "$line" | sed -E 's/.*PAN ([0-9]+).*/\1/')
  exp=$(echo "$line" | sed -E 's/.* exp ([0-9]{2}\/[0-9]{2}).*/\1/')
  cvv=$(echo "$line" | sed -E 's/.*CVV ([0-9]{3}).*/\1/')
  PAYLOAD=$(printf '{"pan":"%s","expiry":"%s","securityCode":"%s","cardHolderName":"%s"}' "$pan" "$exp" "$cvv" "$name")
  echo "$PAYLOAD"
}

# pay_card <payment id> <payload>
pay_card() {
  curl -s -X POST "$BANK_URL/api/bank/pay/$1/card" -H "Content-Type: application/json" -d "$2"; echo
}

# reverse_payment <global transaction id> [reason]
reverse_payment() {
  local path="/api/bank/payments/$1/reversal" body
  body=$(printf '{"reason":"%s"}' "${2:-MANUAL_TEST}")
  _sign POST "$path" "$body"
  curl -s -w "\nHTTP %{http_code}\n" -X POST "$BANK_URL$path" -H "Content-Type: application/json" \
    -H "X-Merchant-Id: $PSP_ID" -H "X-Timestamp: $TS" -H "X-Signature: $SIG" -d "$body"
}

# payment_url [amount]  -> creates a payment and prints the address of the bank's payment page
payment_url() {
  new_payment "${1:-250.00}" > /dev/null
  echo "http://localhost:5171/pay/$PAYMENT_ID"
}