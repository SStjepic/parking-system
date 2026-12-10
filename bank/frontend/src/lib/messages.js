export const messages = {
  customer: {
    title: "Pregled računa",
    greeting: "Zdravo, {name}.",
    subtitle: "Pregled vašeg računa i raspoloživih sredstava.",
    refresh: "Osveži podatke",
    logout: "Odjavi se",
    loading: "Učitavanje podataka računa…",
    account: "Račun za plaćanje",
    accountNumber: "Broj računa",
    balance: "Stanje računa",
    available: "Raspoloživa sredstva",
    availableNote: "Iznos dostupan za plaćanje nakon rezervacija.",
    otherAccounts: "Ostali računi",
    accounts: "Vaši računi",
    noAccounts: "Trenutno nemate otvoren račun. Za otvaranje računa obratite se banci.",
    noRsd: "Nemate račun u RSD za IPS plaćanja. Za otvaranje računa obratite se banci.",
    paymentTitle: "IPS plaćanja",
    paymentNote: "Za plaćanje skenirajte QR kod u mobilnoj aplikaciji banke i tamo potvrdite uplatu.",
    expired: "Vaša sesija je istekla ili više nije važeća. Prijavite se ponovo.",
  },
  qr: {
    title: 'NBS IPS QR',
    instruction: 'Scan this code with your banking app and confirm the payment on your phone.',
    imageAlt: 'NBS IPS payment QR code',
    waiting: 'Waiting for payment confirmation…',
    connectionError: 'Unable to check the payment. No new payment has been submitted.',
    retry: 'Try again',
  },
  loading: "Učitavanje podataka o plaćanju...",
  labels: {
    seller: "Prodavac",
    amount: "Iznos",
    amountRsd: "Dinarska protivvrednost",
    rate: "Kurs",
  },
  paymentTitle: "Plaćanje",
  form: {
    title: "Podaci kartice",
    pan: "Broj kartice",
    expiry: "Važi do (MM/YY)",
    securityCode: "Sigurnosni kod (CVV)",
    holder: "Ime na kartici",
    acceptedCards: "Prihvaćene kartice",
    pay: "Plati",
    submitting: "Obrađujem plaćanje...",
    timeLeft: "Preostalo vreme za plaćanje",
    amountNote: "Iznos je određen unapred i ne može se menjati.",
  },
  fieldErrors: {
    pan: "Broj kartice nije ispravan.",
    expiry: "Datum nije ispravan. Unesite ga kao MM/YY.",
    securityCode: "Sigurnosni kod ima 3 cifre.",
    cardHolderName: "Ime na kartici nije ispravno.",
  },
  fieldDetails: {
    required: "Ovo polje je obavezno.",
    panLength: "Broj kartice ima 16 cifara.",
    panBrand: "Prihvatamo Visa, Mastercard i DinaCard kartice.",
    panLuhn: "Broj kartice nije ispravan. Proverite cifre.",
    expiryFormat: "Datum unesite kao MM/YY.",
    expiryPast: "Kartica je istekla.",
    expiryFuture: "Datum isteka nije ispravan.",
    codeFormat: "Sigurnosni kod ima 3 cifre.",
    nameFormat:
      "Ime sme da sadrži samo slova, razmak, tačku, apostrof i crticu (2–26 znakova).",
  },
  notices: {
    network:
      "Nema veze sa bankom. Podaci možda nisu stigli. Pokušajte ponovo. Ako se pojavi poruka da stranica više nije važeća, vratite se na stranicu prodavca da proverite ishod.",
    invalid: "Podaci nisu ispravni. Proverite polja i pokušajte ponovo.",
  },
  result: {
    success: {
      title: "Plaćanje je uspešno",
      text: "Sredstva su rezervisana. Vratite se na stranicu prodavca da biste nastavili.",
    },
    cardData: {
      title: "Plaćanje nije izvršeno",
      text: "Podaci kartice nisu ispravni. Pokušaj plaćanja je iskorišćen, pa se vratite na stranicu prodavca i pokrenite plaćanje ponovo.",
    },
    insufficientFunds: {
      title: "Plaćanje nije izvršeno",
      text: "Na računu nema dovoljno sredstava. Vratite se na stranicu prodavca i pokrenite plaćanje ponovo.",
    },
    failed: {
      title: "Plaćanje nije izvršeno",
      text: "Vratite se na stranicu prodavca i pokrenite plaćanje ponovo.",
    },
    continueNow: "Nastavi odmah",
  },
  notFound: {
    title: "Plaćanje nije pronađeno",
    text: "Proverite adresu ili se vratite na stranicu prodavca i pokrenite plaćanje ponovo.",
  },
  gone: {
    title: "Ova stranica više nije važeća",
    text: "Rok za plaćanje je istekao ili je pokušaj plaćanja već iskorišćen. Ako ste upravo platili, ishod ćete videti na stranici prodavca. U suprotnom se vratite tamo i pokrenite plaćanje ponovo.",
  },
  network: {
    title: "Nema veze sa bankom",
    text: "Proverite internet vezu i osvežite stranicu.",
  },
  server: {
    title: "Došlo je do greške",
    text: "Plaćanje trenutno nije moguće. Ako ste već poslali podatke, vratite se na stranicu prodavca da proverite ishod.",
  },
  pageNotFound: {
    title: "Stranica nije pronađena",
    text: "Ova adresa ne vodi ni na jednu stranicu banke.",
  },
};

export function messageForError(kind) {
  switch (kind) {
    case "not_found":
      return messages.notFound;
    case "gone":
      return messages.gone;
    case "network":
      return messages.network;
    default:
      return messages.server;
  }
}

export function resultMessage(result) {
  if (result?.outcome === "SUCCESS") {
    return messages.result.success;
  }
  if (result?.reason === "CARD_DATA") {
    return messages.result.cardData;
  }
  if (result?.reason === "INSUFFICIENT_FUNDS") {
    return messages.result.insufficientFunds;
  }
  return messages.result.failed;
}

export function fieldMessage(field, code) {
  return messages.fieldDetails[code] ?? messages.fieldErrors[field] ?? null;
}

export function redirectNotice(seconds) {
  return `Automatsko preusmeravanje na stranicu prodavca za ${seconds} s.`;
}
