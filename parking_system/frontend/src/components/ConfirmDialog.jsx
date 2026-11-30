import { useEffect, useRef } from "react";

// showModal() gives a top-layer modal: inert background, focus trap, Esc as a "cancel" event, focus returned on close.
export function ConfirmDialog({ open, title, message, confirmLabel, onConfirm, onCancel, busy, error }) {
  const dialogRef = useRef(null);
  const cancelRef = useRef(null);

  useEffect(() => {
    const dialog = dialogRef.current;
    if (open && !dialog.open) {
      dialog.showModal();
      cancelRef.current.focus();
    } else if (!open && dialog.open) {
      dialog.close();
    }
  }, [open]);

  function handleCancel(event) {
    event.preventDefault();
    if (!busy) onCancel();
  }

  // The browser may close the dialog without a cancelable "cancel" event (e.g. Esc pressed twice).
  function handleClose() {
    if (open) onCancel();
  }

  // A click on the backdrop targets the <dialog> itself; the inner div covers the whole content box.
  function handleClick(event) {
    if (event.target === dialogRef.current && !busy) onCancel();
  }

  return (
    <dialog
      ref={dialogRef}
      onCancel={handleCancel}
      onClose={handleClose}
      onClick={handleClick}
      aria-labelledby="confirm-dialog-title"
      className="m-auto w-full max-w-sm rounded bg-white p-0 text-slate-900 shadow-lg backdrop:bg-slate-900/50"
    >
      <div className="space-y-4 p-6">
        <h2 id="confirm-dialog-title" className="text-lg font-semibold">
          {title}
        </h2>
        <p className="text-sm text-slate-600">{message}</p>
        {error && (
          <p role="alert" className="text-sm text-red-600">
            {error}
          </p>
        )}
        <div className="flex justify-end gap-2">
          <button
            ref={cancelRef}
            type="button"
            onClick={onCancel}
            disabled={busy}
            className="rounded border border-slate-300 px-3 py-1 text-sm hover:bg-slate-100 disabled:opacity-50"
          >
            Cancel
          </button>
          <button
            type="button"
            onClick={onConfirm}
            disabled={busy}
            className="rounded bg-red-600 px-3 py-1 text-sm text-white hover:bg-red-700 disabled:opacity-50"
          >
            {confirmLabel}
          </button>
        </div>
      </div>
    </dialog>
  );
}
