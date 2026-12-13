export function FormField({ label, error, ...inputProps }) {
  return (
    <label className="block">
      <span className="text-sm font-medium">{label}</span>
      <input
        {...inputProps}
        aria-invalid={Boolean(error)}
        className="mt-1 block w-full rounded border border-slate-300 px-3 py-2 aria-invalid:border-red-500"
      />
      {error && <span className="mt-1 block text-sm text-red-600">{error}</span>}
    </label>
  );
}
