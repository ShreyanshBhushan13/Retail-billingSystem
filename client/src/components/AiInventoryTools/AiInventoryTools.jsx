import { useContext, useEffect, useState } from "react";
import toast from "react-hot-toast";
import { AppContext } from "../../context/AppContext";
import ConfirmDialog from "../ConfirmDialog/ConfirmDialog";
import "./AiInventoryTools.css";
import {
  fetchCatalogAudit,
  generatePurchasePlan,
  receiveScannedInvoice,
  scanSupplierInvoice,
} from "../../service/AiService";
import { cancelPurchaseOrder, createPurchaseOrder, fetchPurchaseOrders, receivePurchaseOrder } from "../../service/InventoryAdminService";
import { formatInrCompact } from "../../util/formatCurrency";

const money = (amount) => amount == null ? "Not estimated" : formatInrCompact(amount, 2);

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
  const [supplierName, setSupplierName] = useState("");
  const [purchaseOrders, setPurchaseOrders] = useState([]);
  const [savingOrder, setSavingOrder] = useState(false);
  const [orderToReceive, setOrderToReceive] = useState(null);

  const refreshPurchaseOrders = async () => {
    try { const response = await fetchPurchaseOrders(); setPurchaseOrders(response.data || []); }
    catch (error) { toast.error(error.response?.data?.message || "Could not load purchase orders"); }
  };

  useEffect(() => { refreshPurchaseOrders(); }, []);

  const savePurchaseOrder = async () => {
    const lines = (purchasePlan?.recommendations || []).filter((line) => Number(line.suggestedQuantity) > 0)
      .map((line) => ({ itemId: line.itemId, quantity: Number(line.suggestedQuantity) }));
    if (!lines.length) { toast.error("Generate a plan with at least one suggested quantity first"); return; }
    setSavingOrder(true);
    try {
      await createPurchaseOrder({ supplierName, lines });
      await refreshPurchaseOrders();
      toast.success("Reviewed AI plan saved as a purchase order draft");
    } catch (error) { toast.error(error.response?.data?.message || "Could not save purchase order"); }
    finally { setSavingOrder(false); }
  };

  const updatePurchaseOrder = async (order, action) => {
    try {
      if (action === "receive") {
        await receivePurchaseOrder(order.orderNumber);
        await refreshCatalog();
      } else {
        await cancelPurchaseOrder(order.orderNumber);
      }
      await refreshPurchaseOrders();
      toast.success(action === "receive" ? "Purchase order received and stock updated" : "Purchase order cancelled");
    } catch (error) { toast.error(error.response?.data?.message || "Could not update purchase order"); }
  };

  const confirmReceiveOrder = async () => {
    if (!orderToReceive) return;
    setSavingOrder(true);
    await updatePurchaseOrder(orderToReceive, "receive");
    setSavingOrder(false);
    setOrderToReceive(null);
  };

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
        batchNumber: line.batchNumber?.trim() || null,
        expiryDate: line.expiryDate || null,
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
    <section id="ai-inventory-tools" className="card ai-inventory-tools mb-3">
      <div className="card-body p-3">
        <div className="d-flex align-items-start gap-2 mb-2">
          <span className="ai-inventory-tools-icon"><i className="bi bi-stars" aria-hidden="true"></i></span>
          <div>
            <h5 className="text-info mb-1">AI Inventory Tools</h5>
            <p className="text-light text-opacity-75 mb-0">Smart helpers for stock, invoices, and product data.</p>
          </div>
        </div>

        <details className="ai-inventory-tool mb-2">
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
                    <div className="col-6"><input className="form-control form-control-sm" value={line.batchNumber || ""} onChange={(event) => updateInvoiceLine(index, "batchNumber", event.target.value)} placeholder="Batch / lot number" aria-label="Batch or lot number" /></div>
                    <div className="col-6"><input className="form-control form-control-sm" type="date" value={line.expiryDate || ""} onChange={(event) => updateInvoiceLine(index, "expiryDate", event.target.value)} aria-label="Lot expiry date" /></div>
                  </div>
                </div>
              ))}
              <button type="button" className="btn btn-info btn-sm mt-2" onClick={receiveInvoice} disabled={receiving || !(invoice.lines || []).some((line) => line.itemId)}>
                {receiving ? "Receiving…" : "Confirm and update stock"}
              </button>
            </div>
          )}
        </details>

        <details className="ai-inventory-tool mb-2">
          <summary className="fw-semibold">Smart purchase assistant</summary>
          <p className="small text-light text-opacity-75 mt-2 mb-2">Uses database sales and current stock to suggest quantities. Review the lines before saving a supplier order draft.</p>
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
              <div className="row g-2 mt-2 align-items-end">
                <div className="col-sm-7"><label className="form-label small mb-1" htmlFor="purchase-supplier">Supplier (optional)</label><input id="purchase-supplier" className="form-control form-control-sm" value={supplierName} onChange={(event) => setSupplierName(event.target.value)} placeholder="Supplier name" /></div>
                <div className="col-sm-5"><button type="button" className="btn btn-info btn-sm w-100" onClick={savePurchaseOrder} disabled={savingOrder}>{savingOrder ? "Saving draft…" : "Save reviewed draft"}</button></div>
              </div>
            </div>
          )}
          <div className="mt-3 pt-3 border-top border-secondary">
            <h3 className="h6">Purchase order drafts</h3>
            {!purchaseOrders.length && <p className="small text-secondary mb-0">No purchase orders have been saved yet.</p>}
            {purchaseOrders.map((order) => <div key={order.orderNumber} className="d-flex flex-wrap align-items-center justify-content-between gap-2 border-top border-secondary py-2">
              <div><strong>{order.orderNumber}</strong> <span className="badge bg-secondary">{order.status}</span><div className="small text-secondary">{order.supplierName || "No supplier"} · {(order.lines || []).length} lines · {money(order.estimatedTotal)}</div></div>
              {order.status === "DRAFT" && <div className="d-flex gap-2"><button type="button" className="btn btn-outline-success btn-sm" onClick={() => setOrderToReceive(order)}>Receive stock</button><button type="button" className="btn btn-outline-danger btn-sm" onClick={() => updatePurchaseOrder(order, "cancel")}>Cancel</button></div>}
            </div>)}
          </div>
        </details>

        <details className="ai-inventory-tool">
          <summary className="fw-semibold">AI catalog quality check</summary>
          <p className="small text-light text-opacity-75 mt-2 mb-2">Checks product details for missing or unusual information and lists suggestions. It does not change your products.</p>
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
      {orderToReceive && <ConfirmDialog title="Receive purchase order?" message={`This will add the listed quantities from ${orderToReceive.orderNumber} to live stock.`} confirmLabel="Receive stock" busyLabel="Receiving…" busy={savingOrder} onConfirm={confirmReceiveOrder} onCancel={() => setOrderToReceive(null)} />}
    </section>
  );
};

export default AiInventoryTools;
