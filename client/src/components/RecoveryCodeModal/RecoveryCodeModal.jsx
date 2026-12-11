import { useState } from "react";
import toast from "react-hot-toast";

const downloadRecoveryFile = (code, accountLabel) => {
  try {
    const lines = [
      "HisabKitab Store Recovery Code",
      "==============================",
      accountLabel ? `Account / Store: ${accountLabel}` : null,
      `Recovery Code: ${code}`,
      `Generated: ${new Date().toLocaleString()}`,
      "",
      "Keep this file private. Each code works once to reset the store admin password.",
    ].filter(Boolean);

    const blob = new Blob([lines.join("\n")], { type: "text/plain;charset=utf-8" });
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = "hisabkitab-recovery-code.txt";
    document.body.appendChild(link);
    link.click();
    link.remove();
    URL.revokeObjectURL(url);
    toast.success("Recovery code file downloaded");
  } catch {
    toast.error("Could not download recovery file. Please copy the code instead.");
  }
};

const RecoveryCodeModal = ({
  code,
  accountLabel = "",
  title = "Save your Store Recovery Code",
  subtitle = "Use this code with your admin email if you forget the store admin password. It is shown only once; store it somewhere private.",
  confirmLabel = "Done",
  titleId = "recovery-code-modal-title",
  onConfirm,
}) => {
  const [copied, setCopied] = useState(false);

  if (!code) return null;

  const handleCopy = async () => {
    try {
      await navigator.clipboard.writeText(code);
      setCopied(true);
      toast.success("Recovery code copied");
    } catch {
      toast.error("Clipboard access is unavailable. Select and copy the code.");
    }
  };

  return (
    <div
      className="position-fixed top-0 start-0 w-100 h-100 d-flex align-items-center justify-content-center p-3"
      style={{ zIndex: 2000, background: "rgba(0,0,0,.72)" }}
      role="presentation"
    >
      <section
        className="card bg-dark text-light border-warning shadow-lg w-100"
        style={{ maxWidth: 520 }}
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
      >
        <div className="card-body p-4">
          <h2 id={titleId} className="h4 text-warning mb-2">
            <i className="bi bi-shield-lock me-2" aria-hidden="true" />
            {title}
          </h2>
          <p className="small text-light text-opacity-75 mb-3">{subtitle}</p>
          <div
            className="form-control bg-black text-warning text-center fs-4 fw-bold font-monospace py-3 mb-3 user-select-all"
            aria-label="Store recovery code"
          >
            {code}
          </div>
          <div className="d-flex flex-wrap justify-content-end gap-2">
            <button type="button" className="btn btn-outline-light" onClick={handleCopy}>
              <i className="bi bi-clipboard me-1" aria-hidden="true" />
              {copied ? "Copied" : "Copy code"}
            </button>
            <button
              type="button"
              className="btn btn-outline-info"
              onClick={() => downloadRecoveryFile(code, accountLabel)}
            >
              <i className="bi bi-download me-1" aria-hidden="true" />
              Download .txt
            </button>
            <button type="button" className="btn btn-warning fw-semibold" onClick={onConfirm}>
              {confirmLabel}
            </button>
          </div>
        </div>
      </section>
    </div>
  );
};

export default RecoveryCodeModal;
