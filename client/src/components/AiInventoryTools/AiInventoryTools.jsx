import { useContext, useState } from "react";
import toast from "react-hot-toast";
import { AppContext } from "../../context/AppContext";
import {
  fetchCatalogAudit,
  generatePurchasePlan,
  receiveScannedInvoice,
  scanSupplierInvoice,
} from "../../service/AiService";

const money = (amount) => amount == null ? "Not estimated" : `₹${Number(amount).toFixed(2)}`;

const AiInventoryTools = () => {
  const { itemsData, refreshCatalog, languageMeta } = useContext(AppContext);
  const [invoiceFile, setInvoiceFile] = useState(null);
  const [invoice, setInvoice] = useState(null);
  const [scanning, setScanning] = useState(false);
  const [receiving, setReceiving] = useState(false);
  const [budget, setBudget] = useState("");
  const [leadTimeDays, setLeadTimeDays] = useState(7);
  const [purchasePlan, setPurchasePlan] = useState(null);
  const [planning, setPlanning] = useState(false);
  const [catalogAudit, setCatalogAudit] = useState(null);
  const [auditing, setAuditing] = useState(false);

  const scanInvoice = async () => {
    if (!invoiceFile) {
      toast.error("Choose an invoice image or PDF");
      return;
    }
    setScanning(true);
    try {
      const response = await scanSupplierInvoice(invoiceFile);
      setInvoice(response.data);
      toast.success("Invoice scanned. Review every line before receiving stock.");
    } catch (error) {
      toast.error(error.response?.data?.message || "Invoice scan failed");
    } finally {
      setScanning(false);
    }
  };

  const updateInvoice = (field, value) => setInvoice((current) => ({ ...current, [field]: value }));
  const updateInvoiceLine = (index, field, value) => setInvoice((current) => ({
    ...current,
    lines: current.lines.map((line, lineIndex) => lineIndex === index
      ? { ...line, [field]: value, ...(field === "itemId" ? { matchStatus: value ? "MATCHED" : "REVIEW" } : {}) }
      : line),
  }));

  const receiveInvoice = async () => {
    const lines = (invoice?.lines || [])
      .filter((line) => line.itemId && Number(line.quantity) > 0)
      .map((line) => ({
        itemId: line.itemId,
        quantity: Number(line.quantity),
        unitCost: line.unitCost === "" || Number(line.unitCost) <= 0 ? null : Number(line.unitCost),
      }));
    if (!lines.length) {
      toast.error("Match at least one invoice line and enter its quantity");
      return;
    }
    setReceiving(true);
    try {
      const response = await receiveScannedInvoice({
        supplierName: invoice.supplierName,
        invoiceNumber: invoice.invoiceNumber,
        lines,
      });
      await refreshCatalog();
      toast.success(`${response.data.receivedLineCount} invoice lines added to stock`);
      setInvoice(null);
      setInvoiceFile(null);
    } catch (error) {
      toast.error(error.response?.data?.message || "Could not receive invoice stock");
    } finally {
      setReceiving(false);
    }
  };

  const runPurchasePlan = async () => {
    setPlanning(true);
    try {
      const response = await generatePurchasePlan(budget, leadTimeDays, languageMeta?.aiName || "English");
      setPurchasePlan(response.data);
    } catch (error) {
      toast.error(error.response?.data?.message || "Purchase plan could not be generated");
    } finally {
      setPlanning(false);
    }
  };

  const runCatalogAudit = async () => {
    setAuditing(true);
    try {
      const response = await fetchCatalogAudit();
      setCatalogAudit(response.data);
    } catch (error) {
      toast.error(error.response?.data?.message || "Catalog audit failed");
    } finally {
      setAuditing(false);
    }
  };

  return (
    <section className="card bg-dark text-light border-info mb-3">
      <div className="card-body p-3">
        <h5 className="text-info mb-3"><i className="bi bi-stars me-2"></i>AI Inventory Tools</h5>

        <details className="mb-3" open>
          <summary className="fw-semibold">Supplier invoice scanner</summary>
          <p className="small text-light text-opacity-75 mt-2 mb-2">Extract invoice lines, match catalog items, review, then receive stock.</p>
          <div className="d-flex flex-wrap gap-2">
            <input
              type="file"
              className="form-control form-control-sm"
              accept="application/pdf,image/*"
              onChange={(event) => setInvoiceFile(event.target.files?.[0] || null)}
              disabled={scanning || receiving}
            />
            <button type="button" className="btn btn-outline-info btn-sm" onClick={scanInvoice} disabled={scanning || !invoiceFile}>
              {scanning ? "Scanning…" : "Scan invoice"}
            </button>
          </div>
          {invoice && (
            <div className="mt-3">
              <div className="row g-2 mb-2">
                <div className="col-sm-6"><input className="form-control form-control-sm" value={invoice.supplierName || ""} onChange={(event) => updateInvoice("supplierName", event.target.value)} placeholder="Supplier" /></div>
                <div className="col-sm-6"><input className="form-control form-control-sm" value={invoice.invoiceNumber || ""} onChange={(event) => updateInvoice("invoiceNumber", event.target.value)} placeholder="Invoice number" /></div>
              </div>
              {(invoice.lines || []).map((line, index) => (
                <div key={`${line.lineNumber}-${index}`} className="border-top border-secondary py-2">
                  <div className="small mb-1">{line.itemName || `Invoice line ${index + 1}`} {line.sku && <span className="text-secondary">({line.sku})</span>}</div>
                  <div className="row g-2">
                    <div className="col-12">
                      <select className="form-select form-select-sm" value={line.itemId || ""} onChange={(event) => updateInvoiceLine(index, "itemId", event.target.value)}>
                        <option value="">Choose matching catalog item</option>
                        {itemsData.map((item) => <option key={item.itemId} value={item.itemId}>{item.name} — {item.sku}</option>)}
                      </select>
                    </div>
                    <div className="col-6"><input className="form-control form-control-sm" type="number" min="1" value={line.quantity} onChange={(event) => updateInvoiceLine(index, "quantity", event.target.value)} aria-label="Received quantity" /></div>
                    <div className="col-6"><input className="form-control form-control-sm" type="number" min="0" step="0.01" value={line.unitCost ?? ""} onChange={(event) => updateInvoiceLine(index, "unitCost", event.target.value)} placeholder="Unit purchase cost" aria-label="Unit purchase cost" /></div>
                  </div>
                </div>
              ))}
              <button type="button" className="btn btn-info btn-sm mt-2" onClick={receiveInvoice} disabled={receiving || !(invoice.lines || []).some((line) => line.itemId)}>
                {receiving ? "Receiving…" : "Confirm and update stock"}
              </button>
            </div>
          )}
        </details>

        <details className="mb-3">
          <summary className="fw-semibold">Smart purchase assistant</summary>
          <div className="row g-2 mt-2">
            <div className="col-7"><label className="form-label small mb-1" htmlFor="purchase-budget">Budget (₹, optional)</label><input id="purchase-budget" className="form-control form-control-sm" type="number" min="0" value={budget} onChange={(event) => setBudget(event.target.value)} placeholder="No budget limit" /></div>
            <div className="col-5"><label className="form-label small mb-1" htmlFor="lead-time">Lead time (days)</label><input id="lead-time" className="form-control form-control-sm" type="number" min="0" max="90" value={leadTimeDays} onChange={(event) => setLeadTimeDays(event.target.value)} /></div>
          </div>
          <button type="button" className="btn btn-outline-info btn-sm mt-2" onClick={runPurchasePlan} disabled={planning}>{planning ? "Planning…" : "Build purchase plan"}</button>
          {purchasePlan && (
            <div className="small mt-3">
              <p className="mb-2">{purchasePlan.summary}</p>
              <p className="mb-2">Estimated spend: <strong>{money(purchasePlan.estimatedSpend)}</strong>{purchasePlan.budget != null && ` / ₹${Number(purchasePlan.budget).toFixed(2)}`}</p>
              {(purchasePlan.recommendations || []).map((line) => (
                <div key={line.itemId} className="border-top border-secondary py-2">
                  <strong>{line.itemName}</strong>: order {line.suggestedQuantity} of {line.neededQuantity} needed
                  <div className="text-light text-opacity-75">{line.budgetNote}; {money(line.estimatedSpend)}</div>
                </div>
              ))}
              {purchasePlan.missingPurchaseCostItems?.length > 0 && <div className="text-warning mt-2">Add purchase costs for: {purchasePlan.missingPurchaseCostItems.join(", ")}</div>}
              <div className="text-warning mt-2">Review and approve quantities before placing an order.</div>
            </div>
          )}
        </details>

        <details>
          <summary className="fw-semibold">AI catalog quality check</summary>
          <button type="button" className="btn btn-outline-info btn-sm mt-2" onClick={runCatalogAudit} disabled={auditing}>{auditing ? "Checking…" : "Check catalog"}</button>
          {catalogAudit && (
            <div className="small mt-2">
              <div>{catalogAudit.catalogItemCount} items checked; {catalogAudit.issues?.length || 0} rule-based issue(s).</div>
              {[...(catalogAudit.issues || []), ...(catalogAudit.aiReviewSuggestions || []).map((suggestion) => ({ ...suggestion, code: "AI_REVIEW", itemName: suggestion.itemIds?.join(", ") }))].slice(0, 20).map((issue, index) => (
                <div key={`${issue.code}-${issue.itemId || issue.itemName}-${index}`} className="border-top border-secondary py-2">
                  <span className="badge bg-warning text-dark me-1">{issue.code}</span>
                  {issue.itemName || issue.itemId}: {issue.detail || issue.reason}
                </div>
              ))}
              {catalogAudit.issues?.length === 0 && catalogAudit.aiReviewSuggestions?.length === 0 && <div className="text-success mt-2">No catalog issues were found.</div>}
              <div className="text-light text-opacity-50 mt-1">Review suggestions before editing product data.</div>
            </div>
          )}
        </details>
      </div>
    </section>
  );
};

export default AiInventoryTools;
