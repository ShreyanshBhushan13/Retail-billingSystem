import { useContext, useEffect, useMemo, useState } from "react";
import toast from "react-hot-toast";
import { AppContext } from "../../context/AppContext";
import "./OfflineBills.css";

const money = (value) => `₹${Number(value || 0).toFixed(2)}`;
const paymentMode = (entry) => String(entry.payload?.paymentMethod || "UNKNOWN").toUpperCase();
const isManualReview = (entry) => ["UPI", "SPLIT"].includes(paymentMode(entry));

const OfflineBills = () => {
  const {
    isOnline,
    pendingOfflineOrders,
    syncedOfflineOrders,
    syncingOffline,
    syncOfflineOrders,
    reviewOfflineOrder,
  } = useContext(AppContext);
  const [selectedRef, setSelectedRef] = useState("");
  const [paymentReference, setPaymentReference] = useState("");
  const [paymentConfirmed, setPaymentConfirmed] = useState(false);
  const [reviewSaving, setReviewSaving] = useState(false);

  const reviewableBills = useMemo(() => pendingOfflineOrders.filter(isManualReview), [pendingOfflineOrders]);
  const selectedBill = reviewableBills.find((entry) => entry.offlineRef === selectedRef) || null;
  const cashBills = pendingOfflineOrders.filter((entry) => paymentMode(entry) === "CASH");
  const needsReviewCount = pendingOfflineOrders.filter((entry) => entry.status === "NEEDS_REVIEW").length;

  useEffect(() => {
    if (!selectedBill) return undefined;
    const previousOverflow = document.body.style.overflow;
    const closeOnEscape = (event) => {
      if (event.key === "Escape" && !reviewSaving) setSelectedRef("");
    };
    document.body.style.overflow = "hidden";
    window.addEventListener("keydown", closeOnEscape);
    return () => {
      document.body.style.overflow = previousOverflow;
      window.removeEventListener("keydown", closeOnEscape);
    };
  }, [selectedBill, reviewSaving]);

  const recordConfirmedPayment = async () => {
    if (!selectedBill || !paymentConfirmed || !paymentReference.trim()) return;
    setReviewSaving(true);
    try {
      await reviewOfflineOrder(selectedBill, "PAID", paymentReference);
      setSelectedRef("");
      setPaymentReference("");
      setPaymentConfirmed(false);
    } catch (error) {
      toast.error(error.response?.data?.message || "Could not record this offline payment");
    } finally {
      setReviewSaving(false);
    }
  };

  const voidBill = async () => {
    if (!selectedBill || !window.confirm("Void this offline bill as unpaid? It will be removed from the pending queue and will not create a sale.")) return;
    setReviewSaving(true);
    try {
      await reviewOfflineOrder(selectedBill, "VOIDED");
      setSelectedRef("");
      setPaymentReference("");
      setPaymentConfirmed(false);
    } catch (error) {
      toast.error(error.message || "Could not void this offline bill");
    } finally {
      setReviewSaving(false);
    }
  };

  return (
    <main className="offline-bills-page">
      <header className="offline-bills-header">
        <div>
          <h1>Offline bills</h1>
        </div>
        <div className={`offline-connection ${isOnline ? "is-online" : "is-offline"}`}>
          <span className="offline-connection-dot" />{isOnline ? "Connected" : "Offline"}
        </div>
      </header>

      <section className="offline-bills-stats" aria-label="Offline bill summary">
        <div className="offline-stat-card"><span>Waiting to sync</span><strong>{pendingOfflineOrders.length}</strong></div>
        <div className="offline-stat-card"><span>Need manual review</span><strong>{needsReviewCount}</strong></div>
        <div className="offline-stat-card"><span>Recently resolved</span><strong>{syncedOfflineOrders.length}</strong></div>
      </section>

      <section className="offline-sync-card">
        <div>
          <h2>Sync queue</h2>
        </div>
        <button
          type="button"
          className="btn btn-info fw-semibold"
          disabled={!isOnline || syncingOffline || cashBills.length === 0}
          onClick={syncOfflineOrders}
          title={!isOnline ? "Connect to the internet to sync bills" : "Sync queued cash bills"}
        >
          <i className={`bi ${syncingOffline ? "bi-arrow-repeat" : "bi-cloud-arrow-up"} me-2`} />
          {syncingOffline ? "Syncing…" : `Sync cash bills (${cashBills.length})`}
        </button>
      </section>

      {pendingOfflineOrders.length === 0 ? (
        <section className="offline-empty-state">
          <i className="bi bi-cloud-check" />
          <h2>Queue is clear</h2>
        </section>
      ) : (
        <section className="offline-queue-section">
          <div className="offline-section-heading">
            <div><h2>Pending queue</h2><span>{pendingOfflineOrders.length} bill(s)</span></div>
          </div>
          <div className="offline-queue-list">
            {pendingOfflineOrders.map((entry) => (
              <article className="offline-queue-item" key={entry.offlineRef}>
                <div className="offline-queue-item-main">
                  <div className="offline-queue-item-title">
                    <strong>{entry.displayRef || entry.offlineRef}</strong>
                    <span className={`offline-status-pill ${entry.status === "NEEDS_REVIEW" ? "needs-review" : "pending"}`}>
                      {entry.status === "NEEDS_REVIEW" ? "Needs review" : "Pending sync"}
                    </span>
                  </div>
                  <div className="offline-queue-item-meta">
                    <span>{paymentMode(entry)}</span><span>{money(entry.receiptPreview?.grandTotal ?? entry.payload?.grandTotal)}</span>
                    <span>{entry.createdAt ? new Date(entry.createdAt).toLocaleString() : "Time unavailable"}</span>
                  </div>
                  {entry.lastError && <p className="offline-queue-error mb-0">{entry.lastError}</p>}
                  <details className="offline-bill-details">
                    <summary>Bill details · {entry.payload?.cartItems?.length || 0} item(s)</summary>
                    <ul>
                      {(entry.payload?.cartItems || []).map((item, index) => (
                        <li key={`${item.itemId || item.name}-${index}`}>{item.quantity} × {item.name || item.itemId}</li>
                      ))}
                    </ul>
                  </details>
                </div>
                {isManualReview(entry) && (
                  <button type="button" className="btn btn-sm btn-outline-warning" onClick={() => { setSelectedRef(entry.offlineRef); setPaymentReference(""); setPaymentConfirmed(false); }}>
                    <i className="bi bi-clipboard-check me-1" />Review payment
                  </button>
                )}
              </article>
            ))}
          </div>
        </section>
      )}

      {selectedBill && (
        <div className="offline-review-backdrop" role="presentation" onMouseDown={(event) => {
          if (event.target === event.currentTarget && !reviewSaving) setSelectedRef("");
        }}>
          <section className="offline-review-card" role="dialog" aria-modal="true" aria-labelledby="offline-review-title" aria-describedby="offline-review-description">
            <div className="offline-review-heading">
              <div>
                <div className="offline-bills-eyebrow">PAYMENT VERIFICATION</div>
                <h2 id="offline-review-title">Review offline payment</h2>
                <p id="offline-review-description">Verify the transaction in your bank or merchant UPI app before recording it.</p>
              </div>
              <button type="button" className="btn-close btn-close-white" aria-label="Close review" disabled={reviewSaving} onClick={() => setSelectedRef("")} />
            </div>
            <div className="offline-review-order-summary">
              <div className="offline-review-detail-grid">
                <div><span>Bill number</span><strong>{selectedBill.displayRef || selectedBill.offlineRef}</strong></div>
                <div><span>Payment method</span><strong>{paymentMode(selectedBill)}</strong></div>
                <div><span>Total amount</span><strong>{money(selectedBill.receiptPreview?.grandTotal ?? selectedBill.payload?.grandTotal)}</strong></div>
                <div><span>Saved at</span><strong>{selectedBill.createdAt ? new Date(selectedBill.createdAt).toLocaleString() : "Time unavailable"}</strong></div>
                <div><span>Customer</span><strong>{selectedBill.payload?.customerName || selectedBill.receiptPreview?.customerName || "Walk-in Customer"}</strong></div>
                <div><span>Mobile</span><strong>{selectedBill.payload?.phoneNumber || selectedBill.receiptPreview?.phoneNumber || "Not provided"}</strong></div>
              </div>
              {(selectedBill.payload?.paymentMethod?.toUpperCase() === "SPLIT") && (
                <div className="offline-split-summary"><span>Cash {money(selectedBill.payload?.cashAmount)}</span><span>UPI {money(selectedBill.payload?.upiAmount)}</span></div>
              )}
              <div className="offline-review-items">
                <strong>Items in bill</strong>
                <ul>{(selectedBill.payload?.cartItems || []).map((item, index) => <li key={`${item.itemId || item.name}-${index}`}><span>{item.quantity} × {item.name || item.itemId}</span><span>{money((Number(item.price) || 0) * (Number(item.quantity) || 0))}</span></li>)}</ul>
              </div>
            </div>
            <p className="offline-review-warning">Recording a confirmed payment creates this sale and deducts stock.</p>
            <label className="form-label" htmlFor="offline-payment-reference">UPI transaction reference</label>
            <input id="offline-payment-reference" className="form-control" maxLength={120} value={paymentReference} onChange={(event) => setPaymentReference(event.target.value)} placeholder="Enter UPI reference / transaction ID" />
            <label className="form-check mt-3">
              <input className="form-check-input" type="checkbox" checked={paymentConfirmed} onChange={(event) => setPaymentConfirmed(event.target.checked)} />
              <span className="form-check-label">I verified this payment in the payment app</span>
            </label>
            <div className="offline-review-actions">
              <button type="button" className="btn btn-warning fw-semibold" disabled={reviewSaving || !paymentConfirmed || !paymentReference.trim()} onClick={recordConfirmedPayment}>
                {reviewSaving ? "Saving…" : "Record confirmed payment"}
              </button>
              <button type="button" className="btn btn-outline-danger" disabled={reviewSaving} onClick={voidBill}>Void as unpaid</button>
            </div>
          </section>
        </div>
      )}

      {syncedOfflineOrders.length > 0 && (
        <section className="offline-queue-section offline-history-section">
          <div className="offline-section-heading"><div><h2>Recently resolved</h2><span>{syncedOfflineOrders.length}</span></div></div>
          <div className="offline-history-list">
            {syncedOfflineOrders.map((entry) => (
              <div key={entry.offlineRef} className="offline-history-row">
                <span>{entry.displayRef || entry.offlineRef}</span>
                <span>{entry.status === "VOIDED" ? "Voided as unpaid" : entry.status === "MANUALLY_RECONCILED" ? `Payment recorded · ${entry.paymentReference || ""}` : `Synced · ${entry.serverOrderId || ""}`}</span>
              </div>
            ))}
          </div>
        </section>
      )}
    </main>
  );
};

export default OfflineBills;
