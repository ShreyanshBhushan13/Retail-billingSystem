import { useEffect, useRef } from "react";
import "./ConfirmDialog.css";

const ConfirmDialog = ({
  title,
  message,
  confirmLabel = "Remove",
  cancelLabel = "Cancel",
  busyLabel = "Removing...",
  busy = false,
  confirmDisabled = false,
  children,
  onConfirm,
  onCancel,
}) => {
  const cancelButtonRef = useRef(null);
  const confirmButtonRef = useRef(null);

  useEffect(() => {
    const previouslyFocused = document.activeElement;
    cancelButtonRef.current?.focus();

    const handleKeyDown = (event) => {
      if (event.key === "Escape" && !busy) {
        event.preventDefault();
        onCancel();
        return;
      }
      if (event.key !== "Tab") return;

      const first = cancelButtonRef.current;
      const last = confirmButtonRef.current;
      if (event.shiftKey && document.activeElement === first) {
        event.preventDefault();
        last?.focus();
      } else if (!event.shiftKey && document.activeElement === last) {
        event.preventDefault();
        first?.focus();
      }
    };

    document.addEventListener("keydown", handleKeyDown);
    return () => {
      document.removeEventListener("keydown", handleKeyDown);
      if (previouslyFocused?.isConnected) previouslyFocused.focus();
    };
  }, [busy, onCancel]);

  return (
    <div className="confirm-dialog-backdrop" onMouseDown={(event) => event.target === event.currentTarget && !busy && onCancel()}>
      <section className="confirm-dialog" role="alertdialog" aria-modal="true" aria-labelledby="confirm-dialog-title" aria-describedby="confirm-dialog-message">
        <div className="confirm-dialog-icon"><i className="bi bi-trash3" aria-hidden="true"></i></div>
        <div className="confirm-dialog-copy">
          <h2 id="confirm-dialog-title">{title}</h2>
          <p id="confirm-dialog-message">{message}</p>
          {children}
        </div>
        <div className="confirm-dialog-actions">
          <button ref={cancelButtonRef} type="button" className="btn btn-outline-light" onClick={onCancel} disabled={busy}>{cancelLabel}</button>
          <button ref={confirmButtonRef} type="button" className="btn btn-danger" onClick={onConfirm} disabled={busy || confirmDisabled}>
            {busy ? busyLabel : confirmLabel}
          </button>
        </div>
      </section>
    </div>
  );
};

export default ConfirmDialog;
