import { useState } from "react";
import { depositToAccount } from "../../api/employeeApi.js";
import {
  DataValue,
  ErrorMessage,
  InfoMessage,
  Modal,
  PrimaryButton,
  TextField,
} from "./EmployeeUi.jsx";

function amountStep(currency) {
  try {
    const digits = new Intl.NumberFormat("en", {
      style: "currency",
      currency,
    }).resolvedOptions().maximumFractionDigits;
    return digits === 0 ? "1" : `0.${"0".repeat(digits - 1)}1`;
  } catch {
    return "0.01";
  }
}

export default function AccountDepositModal({
  token,
  account,
  customerName,
  onClose,
  onPosted,
}) {
  const [amount, setAmount] = useState("");
  const [description, setDescription] = useState("");
  const [stepUpCode, setStepUpCode] = useState("");
  const [deposit, setDeposit] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const [idempotencyKey] = useState(
    () => globalThis.crypto?.randomUUID?.() ?? "",
  );
  const step = amountStep(account.currency);

  function close() {
    if (!busy) {
      onClose();
    }
  }

  async function submit(event) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    try {
      if (!idempotencyKey) {
        throw new Error(
          "Ovaj browser ne podržava bezbedno generisanje ključa zahteva.",
        );
      }
      const result = await depositToAccount(
        token,
        account.id,
        { amount, currency: account.currency, description: description.trim() },
        { idempotencyKey, stepUpCode },
      );
      setDeposit(result);
      setStepUpCode("");
      onPosted();
    } catch (requestError) {
      setError(requestError);
    } finally {
      setBusy(false);
    }
  }

  return (
    <Modal
      title={deposit ? "Uplata je proknjižena" : "Uplata na račun"}
      onClose={close}
    >
      {deposit ? (
        <div className="space-y-4">
          <InfoMessage tone="success">
            Uplata je evidentirana. Knjigovodstveno stanje računa je ažurirano.
          </InfoMessage>
          <dl className="grid gap-4 sm:grid-cols-2">
            <DataValue label="Klijent" value={customerName} />
            <DataValue label="Račun" value={account.accountNumber} />
            <DataValue
              label="Uplaćeno"
              value={`${deposit.amount} ${deposit.currency}`}
            />
            <DataValue
              label="Novo knjigovodstveno stanje"
              value={`${deposit.balanceAfter} ${deposit.currency}`}
            />
            <DataValue label="ID uplate" value={deposit.depositId} compact />
          </dl>
        </div>
      ) : (
        <form className="space-y-4" onSubmit={submit}>
          <dl className="grid gap-4 sm:grid-cols-2">
            <DataValue label="Klijent" value={customerName} />
            <DataValue
              label="Račun"
              value={`${account.accountNumber} · ${account.currency}`}
            />
            <DataValue
              label="Stanje pre uplate"
              value={`${account.balance} ${account.currency}`}
            />
          </dl>
          <TextField
            label={`Iznos uplate (${account.currency})`}
            type="number"
            min={step}
            step={step}
            required
            value={amount}
            onChange={(event) => setAmount(event.target.value)}
          />
          <TextField
            label="Obrazloženje ili referenca"
            maxLength={250}
            required
            value={description}
            onChange={(event) => setDescription(event.target.value)}
          />
          <TextField
            label="Svež MFA kod zaposlenog (6 cifara)"
            type="text"
            inputMode="numeric"
            autoComplete="one-time-code"
            pattern="[0-9]{6}"
            maxLength={6}
            required
            value={stepUpCode}
            onChange={(event) =>
              setStepUpCode(event.target.value.replace(/\D/g, "").slice(0, 6))
            }
          />
          <ErrorMessage error={error} />
          <PrimaryButton
            type="submit"
            disabled={busy || stepUpCode.length !== 6}
          >
            {busy ? "Knjiženje…" : "Potvrdi uplatu"}
          </PrimaryButton>
        </form>
      )}
    </Modal>
  );
}
