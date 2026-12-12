import { useCallback, useEffect, useState } from "react";
import toast from "react-hot-toast";
import { closeShift, fetchCurrentShift, fetchShiftHistory, openShift } from "../../service/ShiftService";
import { formatInrExact } from "../../util/formatCurrency";

const ShiftDrawerModal = ({ open, onClose, initialTab = "drawer", onShiftChange }) => {
  const [tab, setTab] = useState(initialTab);
  const [currentShift, setCurrentShift] = useState(null);
  const [history, setHistory] = useState([]);
  const [loading, setLoading] = useState(false);
  const [busy, setBusy] = useState(false);
  const [openingCash, setOpeningCash] = useState("0");
  const [actualCash, setActualCash] = useState("");
  const [notes, setNotes] = useState("");
  const [lastClosedShift, setLastClosedShift] = useState(null);

  const loadData = useCallback(async () => {
    setLoading(true);
    try {
      const [curRes, histRes] = await Promise.all([
        fetchCurrentShift().catch(() => ({ data: null })),
        fetchShiftHistory().catch(() => ({ data: [] })),
      ]);
      const cur = curRes?.data || null;
      setCurrentShift(cur);
      setHistory(Array.isArray(histRes?.data) ? histRes.data : []);
      if (cur && cur.expectedCash !== undefined) {
        setActualCash(String(cur.expectedCash));
      }
      onShiftChange?.(cur);
    } finally {
      setLoading(false);
    }
  }, [onShiftChange]);

  useEffect(() => {
    if (!open) return;
    setTab(initialTab);
    setLastClosedShift(null);
    loadData();
  }, [open, initialTab, loadData]);

  if (!open) return null;

  const handleOpenShift = async (e) => {
    e.preventDefault();
    setBusy(true);
    try {
      const res = await openShift(Number(openingCash) || 0, notes);
      setCurrentShift(res.data);
      setNotes("");
      onShiftChange?.(res.data);
      toast.success(`Shift ${res.data.shiftId} opened`);
      await loadData();
    } catch (error) {
      toast.error(error.response?.data?.message || "Could not open cash shift");
    } finally {
      setBusy(false);
    }
  };

  const handleCloseShift = async (e) => {
    e.preventDefault();
    if (actualCash === "" || Number(actualCash) < 0) {
      toast.error("Enter the actual cash counted in the drawer");
      return;
    }
    setBusy(true);
    try {
      const res = await closeShift(Number(actualCash), notes);
      setLastClosedShift(res.data);
      setCurrentShift(null);
      setNotes("");
      onShiftChange?.(null);
      toast.success(`Shift ${res.data.shiftId} closed — Z-Report saved`);
      await loadData();
    } catch (error) {
      toast.error(error.response?.data?.message || "Could not close cash shift");
    } finally {
      setBusy(false);
    }
  };

  return (
    <div
      className="position-fixed top-0 start-0 w-100 h-100 d-flex align-items-center justify-content-center p-3"
      style={{ backgroundColor: "rgba(0, 0, 0, 0.75)", zIndex: 1065 }}
      onClick={() => !busy && onClose()}
    >
      <section
        className="card bg-dark text-light border border-warning rounded-4 shadow-lg w-100"
        style={{ maxWidth: 620, maxHeight: "88vh" }}
        role="dialog"
        aria-modal="true"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="card-body p-4 d-flex flex-column" style={{ maxHeight: "88vh" }}>
          <div className="d-flex justify-content-between align-items-center mb-3">
            <h5 className="mb-0 text-warning fw-bold">
              <i className="bi bi-cash-coin me-2"></i>Cash Drawer & Shift Z-Report
            </h5>
            <button
              type="button"
              className="btn-close btn-close-white"
              aria-label="Close"
              disabled={busy}
              onClick={onClose}
            />
          </div>

          <div className="btn-group btn-group-sm mb-3">
            <button
              type="button"
              className={`btn ${tab === "drawer" ? "btn-warning" : "btn-outline-warning"}`}
              onClick={() => setTab("drawer")}
            >
              Active Shift (X-Report)
            </button>
            <button
              type="button"
              className={`btn ${tab === "history" ? "btn-warning" : "btn-outline-warning"}`}
              onClick={() => setTab("history")}
            >
              Shift History (Z-Reports)
            </button>
          </div>

          <div className="overflow-y-auto flex-grow-1 pe-1">
            {loading ? (
              <div className="text-center py-4 text-secondary">Loading shift data...</div>
            ) : tab === "drawer" ? (
              <>
                {lastClosedShift && (
                  <div className="alert alert-info bg-info bg-opacity-10 border-info text-light mb-3">
                    <div className="fw-bold text-info mb-1">
                      Z-Report Closed: {lastClosedShift.shiftId}
                    </div>
                    <div className="small mb-1">
                      Expected: <strong>{formatInrExact(lastClosedShift.expectedCash)}</strong> • Actual:{" "}
                      <strong>{formatInrExact(lastClosedShift.actualCash)}</strong> • Variance:{" "}
                      <strong className={Number(lastClosedShift.variance) < 0 ? "text-danger" : "text-success"}>
                        {Number(lastClosedShift.variance) >= 0 ? "+" : ""}
                        {formatInrExact(lastClosedShift.variance)}
                      </strong>
                    </div>
                    {lastClosedShift.aiWatchdogNote && (
                      <div className="small text-warning">
                        <i className="bi bi-shield-check me-1"></i>
                        AI Watchdog: {lastClosedShift.aiWatchdogNote}
                      </div>
                    )}
                  </div>
                )}

                {currentShift ? (
                  <form onSubmit={handleCloseShift}>
                    <div className="row g-2 mb-3">
                      <div className="col-6 col-sm-3">
                        <div className="p-2 rounded-3 bg-secondary bg-opacity-10 border border-secondary">
                          <div className="text-secondary" style={{ fontSize: "0.72rem" }}>Opening Cash</div>
                          <div className="fw-bold text-light">{formatInrExact(currentShift.openingCash)}</div>
                        </div>
                      </div>
                      <div className="col-6 col-sm-3">
                        <div className="p-2 rounded-3 bg-secondary bg-opacity-10 border border-secondary">
                          <div className="text-secondary" style={{ fontSize: "0.72rem" }}>Cash Sales</div>
                          <div className="fw-bold text-success">{formatInrExact(currentShift.cashSales)}</div>
                        </div>
                      </div>
                      <div className="col-6 col-sm-3">
                        <div className="p-2 rounded-3 bg-secondary bg-opacity-10 border border-secondary">
                          <div className="text-secondary" style={{ fontSize: "0.72rem" }}>Cash Refunds</div>
                          <div className="fw-bold text-danger">-{formatInrExact(currentShift.cashRefunds)}</div>
                        </div>
                      </div>
                      <div className="col-6 col-sm-3">
                        <div className="p-2 rounded-3 bg-warning bg-opacity-10 border border-warning">
                          <div className="text-warning" style={{ fontSize: "0.72rem" }}>Expected Drawer</div>
                          <div className="fw-bold text-warning">{formatInrExact(currentShift.expectedCash)}</div>
                        </div>
                      </div>
                    </div>

                    <div className="small text-secondary mb-3">
                      Shift <strong>{currentShift.shiftId}</strong> • {currentShift.orderCount} completed bill(s) • UPI Sales:{" "}
                      {formatInrExact(currentShift.upiSales)}
                    </div>

                    <div className="mb-2">
                      <label className="form-label small fw-semibold">Actual Cash Counted in Drawer (₹)</label>
                      <input
                        type="number"
                        min="0"
                        step="0.01"
                        className="form-control bg-dark text-light border-secondary"
                        value={actualCash}
                        onChange={(e) => setActualCash(e.target.value)}
                        required
                      />
                    </div>
                    <div className="mb-3">
                      <label className="form-label small text-secondary">Closing Notes (Optional)</label>
                      <input
                        type="text"
                        className="form-control form-control-sm bg-dark text-light border-secondary"
                        value={notes}
                        onChange={(e) => setNotes(e.target.value)}
                        placeholder="Any handoff or drawer note"
                      />
                    </div>
                    <button type="submit" className="btn btn-warning w-100 fw-semibold" disabled={busy}>
                      {busy ? "Closing Shift..." : "Close Shift & Generate Z-Report"}
                    </button>
                  </form>
                ) : (
                  <form onSubmit={handleOpenShift}>
                    <div className="mb-2">
                      <label className="form-label small fw-semibold">Opening Drawer Cash (₹)</label>
                      <input
                        type="number"
                        min="0"
                        step="0.01"
                        className="form-control bg-dark text-light border-secondary"
                        value={openingCash}
                        onChange={(e) => setOpeningCash(e.target.value)}
                        required
                      />
                    </div>
                    <div className="mb-3">
                      <label className="form-label small text-secondary">Notes (Optional)</label>
                      <input
                        type="text"
                        className="form-control form-control-sm bg-dark text-light border-secondary"
                        value={notes}
                        onChange={(e) => setNotes(e.target.value)}
                        placeholder="Morning counter shift"
                      />
                    </div>
                    <button type="submit" className="btn btn-success w-100 fw-semibold" disabled={busy}>
                      {busy ? "Opening..." : "Open Cash Shift"}
                    </button>
                  </form>
                )}
              </>
            ) : history.length === 0 ? (
              <div className="text-center py-4 text-secondary">No shifts recorded yet.</div>
            ) : (
              <div className="d-flex flex-column gap-2">
                {history.map((s) => {
                  const variance = Number(s.variance || 0);
                  return (
                    <div key={s.shiftId} className="p-3 rounded-3 bg-secondary bg-opacity-10 border border-secondary">
                      <div className="d-flex justify-content-between align-items-center mb-1">
                        <span className="fw-bold text-warning small">
                          {s.shiftId} • {s.cashierName || s.cashierEmail}
                        </span>
                        <span className={`badge ${s.status === "OPEN" ? "bg-success" : "bg-secondary"}`}>
                          {s.status}
                        </span>
                      </div>
                      <div className="small text-light">
                        Opening: {formatInrExact(s.openingCash)} • Cash Sales: {formatInrExact(s.cashSales)} • Refunds:{" "}
                        {formatInrExact(s.cashRefunds)}
                      </div>
                      {s.status === "CLOSED" && (
                        <div className="small mt-1">
                          Expected: <strong>{formatInrExact(s.expectedCash)}</strong> • Actual:{" "}
                          <strong>{formatInrExact(s.actualCash)}</strong> • Variance:{" "}
                          <strong className={variance < 0 ? "text-danger" : "text-success"}>
                            {variance >= 0 ? "+" : ""}
                            {formatInrExact(variance)}
                          </strong>
                        </div>
                      )}
                      {s.aiWatchdogNote && (
                        <div className="small text-info mt-1">
                          <i className="bi bi-stars me-1"></i>
                          {s.aiWatchdogNote}
                        </div>
                      )}
                    </div>
                  );
                })}
              </div>
            )}
          </div>
        </div>
      </section>
    </div>
  );
};

export default ShiftDrawerModal;
