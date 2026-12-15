import { useCallback, useContext, useEffect, useState } from "react";
import toast from "react-hot-toast";
import "./StockTransfers.css";
import { AppContext } from "../../context/AppContext";
import {
  approveStockTransfer,
  cancelStockTransfer,
  dispatchStockTransfer,
  fetchStockTransfers,
  fetchTransferStores,
  receiveStockTransfer,
  rejectStockTransfer,
  requestStockTransfer,
} from "../../service/StockTransferService";

const STATUS_STYLE = {
  REQUESTED: "warning",
  APPROVED: "info",
  IN_TRANSIT: "primary",
  PARTIALLY_RECEIVED: "warning",
  RECEIVED: "success",
  REJECTED: "danger",
  CANCELLED: "secondary",
};

const StockTransfers = () => {
  const { itemsData, storeSettings, refreshCatalog } = useContext(AppContext);
  const [stores, setStores] = useState([]);
  const [transfers, setTransfers] = useState([]);
  const [destinationStoreCode, setDestinationStoreCode] = useState("");
  const [transferLines, setTransferLines] = useState([{ sourceItemId: "", quantity: "" }]);
  const [notes, setNotes] = useState("");
  const [mappings, setMappings] = useState({});
  const [receipts, setReceipts] = useState({});
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const [transferResponse, storeResponse] = await Promise.all([fetchStockTransfers(), fetchTransferStores()]);
      setTransfers(transferResponse.data || []);
      setStores(storeResponse.data || []);
    } catch (error) {
      toast.error(error.response?.data?.message || "Could not load stock transfers");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { load(); }, [load]);

  const act = async (operation, successMessage) => {
    setSaving(true);
    try {
      await operation();
      toast.success(successMessage);
      await Promise.all([load(), refreshCatalog()]);
    } catch (error) {
      toast.error(error.response?.data?.message || "Could not update the stock transfer");
    } finally {
      setSaving(false);
    }
  };

  const createRequest = async (event) => {
    event.preventDefault();
    const lines = transferLines
      .filter((line) => line.sourceItemId && Number(line.quantity) > 0)
      .map((line) => ({ sourceItemId: line.sourceItemId, quantity: Number(line.quantity) }));
    if (!destinationStoreCode || !lines.length) {
      toast.error("Choose a destination store and at least one product quantity");
      return;
    }
    await act(() => requestStockTransfer({ destinationStoreCode, notes, lines }), "Transfer request sent");
    setTransferLines([{ sourceItemId: "", quantity: "" }]);
    setDestinationStoreCode("");
    setNotes("");
  };

  const lineMapping = (transfer) => (transfer.lines || []).map((line) => ({
    lineId: line.id,
    destinationItemId: mappings[transfer.transferNumber]?.[line.id] || "",
  }));

  const approve = (transfer) => act(
    () => approveStockTransfer(transfer.transferNumber, { lines: lineMapping(transfer) }),
    `${transfer.transferNumber} approved`,
  );

  const receive = (transfer) => {
    const lines = (transfer.lines || []).map((line) => ({
      lineId: line.id,
      receivedQuantity: Number(receipts[transfer.transferNumber]?.[line.id] || 0),
    })).filter((line) => line.receivedQuantity > 0);
    if (!lines.length) {
      toast.error("Enter at least one received quantity");
      return;
    }
    return act(() => receiveStockTransfer(transfer.transferNumber, { lines }), "Receipt recorded");
  };

  const currentStoreId = storeSettings?.storeId;
  const canReceive = (transfer) => transfer.destinationStoreId === currentStoreId;
  const canSend = (transfer) => transfer.sourceStoreId === currentStoreId;

  return (
    <main className="stock-transfers-page container-fluid py-4 px-3 px-lg-4">
      <div className="stock-transfers-content">
      <div className="d-flex flex-wrap align-items-center justify-content-between gap-3 mb-4">
        <div className="d-flex align-items-start gap-3">
          <span className="d-inline-flex align-items-center justify-content-center rounded-3 bg-info bg-opacity-10 border border-info border-opacity-25 text-info" style={{ width: 48, height: 48, flexShrink: 0 }} aria-hidden="true">
            <i className="bi bi-arrow-left-right fs-5" />
          </span>
          <div>
            <div className="small text-info text-uppercase fw-bold mb-1" style={{ letterSpacing: ".08em" }}>Inventory logistics</div>
            <h1 className="stock-transfers-heading h3 mb-1">Inter-store stock transfers</h1>
            <p className="stock-transfers-subtitle mb-0">Request stock from another store, approve incoming requests, and record dispatches and receipts.</p>
          </div>
        </div>
        <button className="btn btn-outline-info px-3" type="button" onClick={load} disabled={loading || saving}>
          <i className="bi bi-arrow-clockwise me-1" aria-hidden="true" /> Refresh
        </button>
      </div>

      <section className="card stock-transfer-panel mb-4">
        <div className="card-header d-flex align-items-center gap-2">
          <i className="bi bi-box-arrow-up-right text-info" aria-hidden="true" />
          <h2 className="h5 mb-0">Request a transfer</h2>
        </div>
        <form className="card-body" onSubmit={createRequest}>
          <div className="row g-3 mb-3">
            <div className="col-md-6">
              <label className="form-label stock-transfer-label" htmlFor="transfer-destination">Destination store</label>
              <select id="transfer-destination" className="form-select stock-transfer-control" value={destinationStoreCode} onChange={(event) => setDestinationStoreCode(event.target.value)} required>
                <option value="">Select a store</option>
                {stores.map((store) => <option key={store.storeCode} value={store.storeCode}>{store.shopName} ({store.storeCode})</option>)}
              </select>
            </div>
            <div className="col-md-6">
              <label className="form-label stock-transfer-label" htmlFor="transfer-notes">Notes</label>
              <input id="transfer-notes" className="form-control stock-transfer-control" maxLength={500} value={notes} onChange={(event) => setNotes(event.target.value)} placeholder="Optional instructions" />
            </div>
          </div>
          <div className="d-flex flex-column gap-2">
            {transferLines.map((line, index) => (
              <div className="stock-transfer-line row g-2 align-items-end" key={`request-line-${index}`}>
                <div className="col-md-8">
                  <label className="form-label stock-transfer-label" htmlFor={`transfer-item-${index}`}><span className="stock-transfer-line-number me-2">{String(index + 1).padStart(2, "0")}</span>Product</label>
                  <select id={`transfer-item-${index}`} className="form-select stock-transfer-control" value={line.sourceItemId} onChange={(event) => setTransferLines((current) => current.map((entry, position) => position === index ? { ...entry, sourceItemId: event.target.value } : entry))} required>
                    <option value="">Choose a product</option>
                    {itemsData.filter((item) => !item.archived).map((item) => <option key={item.itemId} value={item.itemId}>{item.name} · Stock: {item.stockQuantity}</option>)}
                  </select>
                </div>
                <div className="col-8 col-md-2">
                  <label className="form-label stock-transfer-label" htmlFor={`transfer-qty-${index}`}>Quantity</label>
                  <input id={`transfer-qty-${index}`} className="form-control stock-transfer-control" type="number" min="1" step="1" value={line.quantity} onChange={(event) => setTransferLines((current) => current.map((entry, position) => position === index ? { ...entry, quantity: event.target.value } : entry))} required />
                </div>
                <div className="col-4 col-md-2">
                  <button className="btn btn-outline-danger w-100" type="button" aria-label="Remove product" disabled={transferLines.length === 1} onClick={() => setTransferLines((current) => current.filter((_, position) => position !== index))}>
                    <i className="bi bi-trash" aria-hidden="true" />
                  </button>
                </div>
              </div>
            ))}
          </div>
          <div className="d-flex flex-wrap gap-2 mt-3 pt-1">
            <button className="btn btn-outline-info" type="button" onClick={() => setTransferLines((current) => [...current, { sourceItemId: "", quantity: "" }])}>
              <i className="bi bi-plus-lg me-1" aria-hidden="true" /> Add product
            </button>
            <button className="btn btn-warning" type="submit" disabled={saving}>{saving ? "Sending…" : "Send request"}</button>
          </div>
        </form>
      </section>

      <section>
        <div className="d-flex justify-content-between align-items-center mb-3">
          <div>
            <h2 className="h5 mb-1">Transfer activity</h2>
            <p className="small text-secondary mb-0">Track requests, dispatches, and incoming stock receipts.</p>
          </div>
          <span className="badge rounded-pill text-bg-secondary px-3 py-2">{transfers.length} transfer(s)</span>
        </div>
        {loading ? <div className="text-secondary py-4">Loading transfers…</div> : transfers.length === 0 ? (
          <div className="stock-transfer-empty"><i className="bi bi-inboxes fs-3 d-block mb-2 text-info" aria-hidden="true" />No stock transfers yet. Start by requesting stock from another store.</div>
        ) : (
          <div className="d-flex flex-column gap-3">
            {transfers.map((transfer) => (
              <article className="card stock-transfer-card" key={transfer.transferNumber}>
                <div className="card-header d-flex flex-wrap align-items-center justify-content-between gap-2">
                  <div className="d-flex flex-wrap align-items-center gap-2">
                    <strong>{transfer.transferNumber}</strong>
                    <span className="stock-transfer-store-route"><span className="text-secondary">{transfer.sourceShopName}</span><i className="bi bi-arrow-right mx-2" aria-hidden="true" /><span>{transfer.destinationShopName}</span></span>
                  </div>
                  <span className={`badge text-bg-${STATUS_STYLE[transfer.status] || "secondary"}`}>{transfer.status.replaceAll("_", " ")}</span>
                </div>
                <div className="card-body">
                  {transfer.notes && <p className="small text-secondary mb-3"><i className="bi bi-chat-left-text me-2" aria-hidden="true" />{transfer.notes}</p>}
                  <div className="table-responsive">
                    <table className="table table-sm align-middle stock-transfer-table mb-3">
                      <thead><tr><th>Product</th><th>Requested</th><th>Dispatched</th><th>Received</th>{canReceive(transfer) && transfer.status === "REQUESTED" && <th>Destination product</th>}{canReceive(transfer) && ["IN_TRANSIT", "PARTIALLY_RECEIVED"].includes(transfer.status) && <th>Receive now</th>}</tr></thead>
                      <tbody>{(transfer.lines || []).map((line) => {
                        const remaining = (line.dispatchedQuantity || 0) - (line.receivedQuantity || 0);
                        return <tr key={line.id}>
                          <td>{line.sourceItemName}{line.sku ? <span className="text-secondary small d-block">SKU {line.sku}</span> : null}</td>
                          <td>{line.requestedQuantity}</td><td>{line.dispatchedQuantity}</td><td>{line.receivedQuantity}</td>
                          {canReceive(transfer) && transfer.status === "REQUESTED" && <td><select className="form-select form-select-sm" aria-label={`Map ${line.sourceItemName} to a product`} value={mappings[transfer.transferNumber]?.[line.id] || ""} onChange={(event) => setMappings((current) => ({ ...current, [transfer.transferNumber]: { ...current[transfer.transferNumber], [line.id]: event.target.value } }))}><option value="">Choose catalog item</option>{itemsData.filter((item) => !item.archived).map((item) => <option key={item.itemId} value={item.itemId}>{item.name}{item.sku ? ` · ${item.sku}` : ""}</option>)}</select></td>}
                          {canReceive(transfer) && ["IN_TRANSIT", "PARTIALLY_RECEIVED"].includes(transfer.status) && <td><input className="form-control form-control-sm" aria-label={`Receive quantity for ${line.sourceItemName}`} type="number" min="0" max={remaining} value={receipts[transfer.transferNumber]?.[line.id] || ""} onChange={(event) => setReceipts((current) => ({ ...current, [transfer.transferNumber]: { ...current[transfer.transferNumber], [line.id]: event.target.value } }))} placeholder={`Up to ${remaining}`} /></td>}
                        </tr>;
                      })}</tbody>
                    </table>
                  </div>
                  <div className="d-flex flex-wrap gap-2">
                    {canReceive(transfer) && transfer.status === "REQUESTED" && <>
                      <button className="btn btn-sm btn-success" disabled={saving || (transfer.lines || []).some((line) => !mappings[transfer.transferNumber]?.[line.id])} onClick={() => approve(transfer)}>Approve & map products</button>
                      <button className="btn btn-sm btn-outline-danger" disabled={saving} onClick={() => act(() => rejectStockTransfer(transfer.transferNumber), "Transfer rejected")}>Reject</button>
                    </>}
                    {canSend(transfer) && transfer.status === "APPROVED" && <button className="btn btn-sm btn-primary" disabled={saving} onClick={() => act(() => dispatchStockTransfer(transfer.transferNumber), "Stock dispatched")}>Dispatch stock</button>}
                    {canReceive(transfer) && ["IN_TRANSIT", "PARTIALLY_RECEIVED"].includes(transfer.status) && <button className="btn btn-sm btn-success" disabled={saving} onClick={() => receive(transfer)}>Record receipt</button>}
                    {canSend(transfer) && ["REQUESTED", "APPROVED"].includes(transfer.status) && <button className="btn btn-sm btn-outline-secondary" disabled={saving} onClick={() => act(() => cancelStockTransfer(transfer.transferNumber), "Transfer cancelled")}>Cancel request</button>}
                  </div>
                </div>
              </article>
            ))}
          </div>
        )}
      </section>
      </div>
    </main>
  );
};

export default StockTransfers;
