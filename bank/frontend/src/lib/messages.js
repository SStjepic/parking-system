export const messages = {
  loading: "Učitavanje podataka o plaćanju...",
  labels: {
    seller: "Prodavac",
    amount: "Iznos",
    amountRsd: "Dinarska protivvrednost",
    rate: "Kurs",
  },
  paymentTitle: "Plaćanje",
  notFound: {
    title: "Plaćanje nije pronađeno",
    text: "Proverite adresu ili se vratite na stranicu prodavca i pokrenite plaćanje ponovo.",
  },
  gone: {
    title: "Ova stranica više nije važeća",
    text: "Rok za plaćanje je istekao ili je pokušaj plaćanja već iskorišćen. Vratite se na stranicu prodavca i pokrenite plaćanje ponovo.",
  },
  network: {
    title: "Nema veze sa bankom",
    text: "Proverite internet vezu i osvežite stranicu.",
  },
  server: {
    title: "Došlo je do greške",
    text: "Plaćanje trenutno nije moguće. Pokušajte ponovo za nekoliko trenutaka.",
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
