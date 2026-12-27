export function Pager({ page, totalPages, onChange }) {
  if (totalPages <= 1) return null;
  const button = "rounded border border-slate-300 px-3 py-1 hover:bg-slate-100 disabled:opacity-40 disabled:hover:bg-transparent";
  return (
    <div className="flex items-center gap-3 text-sm">
      <button type="button" className={button} disabled={page === 0} onClick={() => onChange(page - 1)}>
        Prethodna
      </button>
      <span className="text-slate-600">
        Stranica {page + 1} od {totalPages}
      </span>
      <button type="button" className={button} disabled={page >= totalPages - 1} onClick={() => onChange(page + 1)}>
        Sledeća
      </button>
    </div>
  );
}
