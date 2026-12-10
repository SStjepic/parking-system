import { useEffect, useState } from "react";
import { listCustomerDirectory } from "../../api/employeeApi.js";
import AccountDepositModal from "./AccountDepositModal.jsx";
import {
  DataValue,
  ErrorMessage,
  PageHeading,
  SecondaryButton,
  SelectField,
  TextField,
} from "./EmployeeUi.jsx";

const PAGE_SIZE = 20;

function displayDate(value) {
  return value
    ? new Intl.DateTimeFormat("sr-RS", { dateStyle: "medium" }).format(
        new Date(value),
      )
    : "—";
}

export default function CustomerDirectoryPanel({ token }) {
  const [searchInput, setSearchInput] = useState("");
  const [filters, setFilters] = useState({ q: "", type: "" });
  const [page, setPage] = useState(0);
  const [response, setResponse] = useState(null);
  const [failure, setFailure] = useState(null);
  const [refreshVersion, setRefreshVersion] = useState(0);
  const [selectedAccount, setSelectedAccount] = useState(null);
  const requestKey = JSON.stringify([token, page, filters.q, filters.type, refreshVersion]);
  const result = response?.requestKey === requestKey ? response.data : null;
  const error = failure?.requestKey === requestKey ? failure.error : null;
  const loading = result === null && error === null;

  useEffect(() => {
    const controller = new AbortController();
    let active = true;
    listCustomerDirectory(token, {
      ...filters,
      page,
      size: PAGE_SIZE,
      signal: controller.signal,
    })
      .then((data) => {
        if (active) {
          setResponse({ requestKey, data });
        }
      })
      .catch((requestError) => {
        if (active && requestError.name !== "AbortError") {
          setFailure({ requestKey, error: requestError });
        }
      });
    return () => {
      active = false;
      controller.abort();
    };
  }, [filters, page, requestKey, token]);

  function submitSearch(event) {
    event.preventDefault();
    setFilters((current) => ({ ...current, q: searchInput.trim() }));
    setPage(0);
  }

  function changeType(event) {
    const type = event.target.value;
    setFilters((current) => ({ ...current, type }));
    setPage(0);
  }

  return (
    <div>
      <PageHeading title="Klijenti banke" />
      <form
        className="mb-5 grid items-end gap-3 rounded-xl border border-slate-200 bg-white p-4 sm:grid-cols-[minmax(0,1fr)_12rem_auto]"
        onSubmit={submitSearch}
      >
        <TextField
          label="Ime ili email"
          type="search"
          maxLength={100}
          value={searchInput}
          onChange={(event) => setSearchInput(event.target.value)}
        />
        <SelectField
          label="Tip klijenta"
          value={filters.type}
          onChange={changeType}
        >
          <option value="">Svi tipovi</option>
          <option value="INDIVIDUAL">Fizičko lice</option>
          <option value="BUSINESS">Pravno lice</option>
        </SelectField>
        <SecondaryButton type="submit">Pretraži</SecondaryButton>
      </form>

      <ErrorMessage error={error} />
      {loading ? (
        <p className="py-6 text-center text-sm text-slate-600">
          Učitavanje klijenata…
        </p>
      ) : null}
      {!loading && result?.items.length === 0 ? (
        <p className="rounded-xl border border-dashed border-slate-300 bg-white px-4 py-8 text-center text-sm text-slate-600">
          Nema klijenata za izabranu pretragu.
        </p>
      ) : null}

      {!loading && result?.items.length > 0 ? (
        <>
          <p className="mb-3 text-sm text-slate-600">
            Ukupno klijenata: {result.totalElements}
          </p>
          <div className="overflow-x-auto rounded-xl border border-slate-200 bg-white">
            <table className="w-full min-w-[760px] border-collapse text-left text-sm">
              <thead className="bg-slate-50 text-xs uppercase tracking-wide text-slate-500">
                <tr>
                  <th scope="col" className="px-4 py-3">
                    Klijent
                  </th>
                  <th scope="col" className="px-4 py-3">
                    Tip / datum
                  </th>
                  <th scope="col" className="px-4 py-3">
                    Računi i stanje
                  </th>
                </tr>
              </thead>
              <tbody>
                {result.items.map((customer) => (
                  <tr
                    key={customer.id}
                    className="border-t border-slate-100 align-top"
                  >
                    <td className="max-w-xs px-4 py-4">
                      <p className="font-semibold text-slate-900">
                        {customer.fullName}
                      </p>
                      <p className="mt-1 break-all text-slate-600">
                        {customer.email}
                      </p>
                    </td>
                    <td className="px-4 py-4 text-slate-700">
                      <p>
                        {customer.customerType === "INDIVIDUAL"
                          ? "Fizičko lice"
                          : "Pravno lice"}
                      </p>
                      <p className="mt-1 text-slate-500">
                        {displayDate(customer.createdAt)}
                      </p>
                    </td>
                    <td className="px-4 py-4">
                      {customer.accounts.length === 0 ? (
                        <span className="text-slate-500">Nema računa</span>
                      ) : (
                        <ul className="space-y-3">
                          {customer.accounts.map((account) => (
                            <li
                              key={account.id}
                              className="rounded-lg border border-slate-200 p-3"
                            >
                              <p className="font-medium text-slate-900">
                                Račun {account.accountNumber} ·{" "}
                                {account.currency}
                              </p>
                              <p className="mt-1 text-slate-600">
                                Knjigovodstveno: {account.balance}{" "}
                                {account.currency} · Raspoloživo:{" "}
                                {account.availableBalance} {account.currency}
                              </p>
                              <DataValue
                                label="ID računa"
                                value={account.id}
                                compact
                              />
                              <SecondaryButton
                                className="mt-3"
                                type="button"
                                onClick={() =>
                                  setSelectedAccount({
                                    ...account,
                                    customerName: customer.fullName,
                                  })
                                }
                              >
                                Uplati na račun
                              </SecondaryButton>
                            </li>
                          ))}
                        </ul>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <div className="mt-4 flex items-center justify-between gap-3">
            <p className="text-sm text-slate-600">
              Strana {result.page + 1} od {Math.max(result.totalPages, 1)}
            </p>
            <div className="flex gap-2">
              <SecondaryButton
                type="button"
                disabled={page === 0 || loading}
                onClick={() => setPage((value) => value - 1)}
              >
                Prethodna
              </SecondaryButton>
              <SecondaryButton
                type="button"
                disabled={!result.hasNext || loading}
                onClick={() => setPage((value) => value + 1)}
              >
                Sledeća
              </SecondaryButton>
            </div>
          </div>
        </>
      ) : null}
      {selectedAccount ? (
        <AccountDepositModal
          token={token}
          account={selectedAccount}
          customerName={selectedAccount.customerName}
          onClose={() => setSelectedAccount(null)}
          onPosted={() => setRefreshVersion((version) => version + 1)}
        />
      ) : null}
    </div>
  );
}
