import { useContext, useState } from "react";
import { AppContext } from "../../context/AppContext";
import { aiAutofillItem, deleteItem, fetchArchivedItems, fetchInventoryLots, generateMissingItemImages, permanentlyDeleteItem, restoreItem, updateItem, updateItemStock } from "../../service/ItemService";
import { fetchExpiryAdvisor } from "../../service/AiService";
import { assets } from "../../assets/assets";
import { QRCodeSVG } from "qrcode.react";
import "./ItemList.css";
import toast from "react-hot-toast";
import ConfirmDialog from "../ConfirmDialog/ConfirmDialog";
import { base64ToFile } from "../../util/base64ToFile";
import { resolveCatalogImageSrc } from "../../util/catalogVisual";

const ItemList = () => {
  const { itemsData, setItemsData, categories, setCategories, refreshCatalog, languageMeta } = useContext(AppContext);
  const [searchTerm, setSearchTerm] = useState("");
  const [editingItem, setEditingItem] = useState(null);
  const [viewingItem, setViewingItem] = useState(null);
  const [editPhoto, setEditPhoto] = useState(null);
  const [savingEdit, setSavingEdit] = useState(false);
  const [aiFillingEdit, setAiFillingEdit] = useState(false);
  const [generatingMissing, setGeneratingMissing] = useState(false);
  const [expiryPanelOpen, setExpiryPanelOpen] = useState(false);
  const [expiryLoading, setExpiryLoading] = useState(false);
  const [expiryAdvisor, setExpiryAdvisor] = useState(null);

  const handleToggleExpiryAdvisor = async () => {
    const next = !expiryPanelOpen;
    setExpiryPanelOpen(next);
    if (next) {
      setExpiryLoading(true);
      try {
        const res = await fetchExpiryAdvisor(30);
        setExpiryAdvisor(res.data || null);
      } catch (error) {
        toast.error(error.response?.data?.message || "Could not load expiry advisor");
      } finally {
        setExpiryLoading(false);
      }
    }
  };

  const handleGenerateMissingPhotos = async () => {
    setGeneratingMissing(true);
    try {
      const res = await generateMissingItemImages();
      const count = res.data?.updatedCount ?? 0;
      await refreshCatalog();
      toast.success(count > 0 ? `Updated ${count} product photo(s)` : "All products already have photos");
    } catch (error) {
      toast.error(error.response?.data?.message || "Could not generate missing photos");
    } finally {
      setGeneratingMissing(false);
    }
  };
  const [pendingRemoval, setPendingRemoval] = useState(null);
  const [pendingPermanentDelete, setPendingPermanentDelete] = useState(null);
  const [removing, setRemoving] = useState(false);
  const [showArchived, setShowArchived] = useState(false);
  const [archivedItems, setArchivedItems] = useState([]);
  const [restoring, setRestoring] = useState(false);
  const [lotItem, setLotItem] = useState(null);
  const [lots, setLots] = useState([]);
  const [lotsLoading, setLotsLoading] = useState(false);

  const openLots = async (item) => {
    setLotItem(item);
    setLots([]);
    setLotsLoading(true);
    try {
      const response = await fetchInventoryLots(item.itemId);
      setLots(response.data || []);
    } catch (error) {
      toast.error(error.response?.data?.message || "Could not load inventory lots");
      setLotItem(null);
    } finally {
      setLotsLoading(false);
    }
  };

  const filteredItems = (showArchived ? archivedItems : itemsData).filter((item) => {
    const q = searchTerm.toLowerCase();
    return (
      item.name.toLowerCase().includes(q) ||
      (item.sku && item.sku.toLowerCase().includes(q)) ||
      (item.categoryName && item.categoryName.toLowerCase().includes(q))
    );
  });

  const toggleArchiveView = async () => {
    const next = !showArchived;
    setShowArchived(next);
    setSearchTerm("");
    if (next) {
      try {
        const response = await fetchArchivedItems();
        setArchivedItems(response.data || []);
      } catch (error) {
        toast.error(error.response?.data?.message || "Could not load archived products");
      }
    }
  };

  const handleRestoreItem = async (item) => {
    setRestoring(true);
    try {
      await restoreItem(item.itemId);
      await refreshCatalog();
      setArchivedItems((current) => current.filter((row) => row.itemId !== item.itemId));
      toast.success(`${item.name} restored`);
    } catch (error) {
      toast.error(error.response?.data?.message || "Could not restore product");
    } finally {
      setRestoring(false);
    }
  };

  const removeItem = async () => {
    const targetItem = pendingRemoval;
    if (!targetItem) return;
    setRemoving(true);
    try {
      const response = await deleteItem(targetItem.itemId);
      if (response.status === 204) {
        setItemsData((current) => current.filter((item) => item.itemId !== targetItem.itemId));
        if (targetItem.categoryId) {
          setCategories((current) => current.map((category) => (
            category.categoryId === targetItem.categoryId
              ? { ...category, items: Math.max(0, (category.items || 1) - 1) }
              : category
          )));
        }
        await refreshCatalog();
        toast.success("Product archived. You can restore it later.");
        const archivedResponse = await fetchArchivedItems();
        setArchivedItems(archivedResponse.data || []);
        setPendingRemoval(null);
      } else {
        toast.error("Unable to delete item");
      }
    } catch (error) {
      console.error(error);
      toast.error(error.response?.data?.message || "Unable to delete item");
    } finally {
      setRemoving(false);
    }
  };

  const deleteArchivedItemForever = async () => {
    if (!pendingPermanentDelete) return;
    setRemoving(true);
    try {
      await permanentlyDeleteItem(pendingPermanentDelete.itemId);
      setArchivedItems((current) =>
        current.filter((row) => row.itemId !== pendingPermanentDelete.itemId)
      );
      toast.success(`${pendingPermanentDelete.name} permanently deleted`);
      setPendingPermanentDelete(null);
    } catch (error) {
      toast.error(error.response?.data?.message || "Unable to permanently delete product");
    } finally {
      setRemoving(false);
    }
  };

  const handleQuickRestock = async (itemId, newQty) => {
    try {
      const res = await updateItemStock(itemId, Math.max(0, Number(newQty)), null);
      setItemsData((prev) => prev.map((it) => (it.itemId === itemId ? res.data : it)));
      toast.success(`Stock updated to ${res.data.stockQuantity}`);
    } catch (error) {
      toast.error(error.response?.data?.message || "Failed to update stock");
    }
  };

  const openEditModal = (item) => {
    setEditingItem({
      itemId: item.itemId,
      name: item.name,
      price: item.price,
      categoryId: item.categoryId || "",
      stockQuantity: item.stockQuantity ?? 0,
      lowStockThreshold: item.lowStockThreshold ?? 5,
      gstRate: item.gstRate ?? 5,
      hsnCode: item.hsnCode || "",
      batchNumber: item.batchNumber || "",
      expiryDate: item.expiryDate || "",
      baseUnit: item.baseUnit || "pcs",
      packUnit: item.packUnit || "",
      unitsPerPack: item.unitsPerPack ?? 1,
      description: item.description || "",
      imgUrl: item.imgUrl || "",
    });
    setEditPhoto(null);
  };

  const handleSaveEdit = async (e) => {
    e.preventDefault();
    if (!editingItem) return;
    setSavingEdit(true);
    try {
      const fd = new FormData();
      fd.append(
        "item",
        JSON.stringify({
          name: editingItem.name,
          price: Number(editingItem.price),
          categoryId: editingItem.categoryId,
          stockQuantity: Number(editingItem.stockQuantity),
          lowStockThreshold: Number(editingItem.lowStockThreshold),
          gstRate: Number(editingItem.gstRate),
          hsnCode: editingItem.hsnCode || "",
          batchNumber: editingItem.batchNumber || "",
          expiryDate: editingItem.expiryDate ? editingItem.expiryDate : null,
          baseUnit: editingItem.baseUnit || "pcs",
          packUnit: editingItem.packUnit || "",
          unitsPerPack: Math.max(1, Number(editingItem.unitsPerPack) || 1),
          description: editingItem.description,
        })
      );
      if (editPhoto) {
        fd.append("file", editPhoto);
      }
      const res = await updateItem(editingItem.itemId, fd);
      setItemsData((prev) =>
        prev.map((it) => (it.itemId === editingItem.itemId ? res.data : it))
      );
      toast.success("Item updated");
      setEditingItem(null);
      setEditPhoto(null);
    } catch (error) {
      toast.error(error.response?.data?.message || "Failed to update item");
    } finally {
      setSavingEdit(false);
    }
  };

  const handleAiFillEdit = async () => {
    if (!editingItem?.name?.trim() && !editPhoto) {
      toast.error("Enter an item name or choose a picture first");
      return;
    }
    setAiFillingEdit(true);
    try {
      const selectedCategory = categories.find((c) => c.categoryId === editingItem.categoryId);
      const res = await aiAutofillItem(
        editPhoto,
        editingItem.name || "",
        selectedCategory?.name || "",
        languageMeta?.aiName || "English"
      );
      const ai = res.data || {};
      const parsedGst =
        ai.suggestedGstRate !== undefined && ai.suggestedGstRate !== null
          ? parseInt(String(ai.suggestedGstRate).replace(/[^0-9]/g, ""), 10)
          : NaN;
      const validGstRate = [0, 5, 12, 18, 28].includes(parsedGst);
      const suggestedDescription = String(ai.suggestedDescription || "").trim();
      if (ai.generatedImageBase64 && ai.generatedImageMimeType) {
        setEditPhoto(base64ToFile(ai.generatedImageBase64, ai.generatedImageMimeType, "product-image"));
      }
      setEditingItem((prev) => ({
        ...prev,
        gstRate: validGstRate ? parsedGst : prev.gstRate,
        description: suggestedDescription || prev.description,
      }));
      toast.success("AI description & photo ready — click Save Changes");
    } catch (error) {
      toast.error(error.response?.data?.message || "AI suggestions are unavailable right now");
    } finally {
      setAiFillingEdit(false);
    }
  };

  return (
    <div className="category-list-container" style={{ height: "100%", overflowY: "auto", overflowX: "hidden" }}>
      <div className="d-flex justify-content-between align-items-center gap-2 mb-3 flex-wrap">
        <div className="btn-group btn-group-sm" role="group" aria-label="Product archive filter">
          <button type="button" className={`btn ${!showArchived ? "btn-warning" : "btn-outline-warning"}`} onClick={() => setShowArchived(false)}>Active</button>
          <button type="button" className={`btn ${showArchived ? "btn-warning" : "btn-outline-warning"}`} onClick={toggleArchiveView}>Archive</button>
        </div>
        {showArchived ? (
          <span className="small text-light text-opacity-75">Archived products</span>
        ) : (
          <div className="d-flex flex-wrap gap-2">
            <button
              type="button"
              className={`btn btn-sm ${expiryPanelOpen ? "btn-warning" : "btn-outline-warning"}`}
              onClick={handleToggleExpiryAdvisor}
            >
              <i className="bi bi-calendar-exclamation me-1"></i>
              Expiry &amp; AI Advisor
            </button>
            <button
              type="button"
              className="btn btn-outline-info btn-sm"
              onClick={handleGenerateMissingPhotos}
              disabled={generatingMissing}
            >
              <i className="bi bi-images me-1"></i>
              {generatingMissing ? "Generating..." : "Generate Missing Photos"}
            </button>
          </div>
        )}
      </div>
      {expiryPanelOpen && !showArchived && (
        <div className="card bg-dark border border-warning rounded-3 p-3 mb-3">
          <div className="d-flex justify-content-between align-items-center mb-2">
            <span className="fw-bold text-warning small">
              <i className="bi bi-stars me-1"></i>AI Expiry &amp; Markdown Advisor (Next 30 Days)
            </span>
            <button type="button" className="btn-close btn-close-white btn-sm" onClick={() => setExpiryPanelOpen(false)} />
          </div>
          {expiryLoading ? (
            <div className="small text-secondary">Checking batch expiry dates...</div>
          ) : (
            <>
              {expiryAdvisor?.advice && (
                <div className="small text-info mb-2">{expiryAdvisor.advice}</div>
              )}
              {(expiryAdvisor?.items || []).length > 0 && (
                <div className="d-flex flex-wrap gap-2">
                  {expiryAdvisor.items.map((it) => (
                    <span
                      key={it.itemId}
                      className={`badge ${it.expiryStatus === "EXPIRED" ? "bg-danger" : "bg-warning text-dark"}`}
                    >
                      {it.name} {it.batchNumber ? `(${it.batchNumber})` : ""} •{" "}
                      {it.daysToExpiry < 0 ? "EXPIRED" : `${it.daysToExpiry}d left`} • Sugg: {it.suggestedDiscountPercent}% off
                    </span>
                  ))}
                </div>
              )}
            </>
          )}
        </div>
      )}
      <div className="row pe-2">
        <div className="input-group mb-3">
          <input
            type="text"
            name="keyword"
            id="keyword"
            placeholder="Search by name, SKU, or category"
            className="form-control"
            onChange={(e) => setSearchTerm(e.target.value)}
            value={searchTerm}
          />
          <span className="input-group-text bg-warning">
            <i className="bi bi-search"></i>
          </span>
        </div>
      </div>

      <div className="row g-3 pe-2">
        {filteredItems.map((item) => (
          <div key={item.itemId} className="col-12">
            <div
              className="card p-3 bg-dark"
              style={{ cursor: "pointer" }}
              onClick={() => setViewingItem(item)}
            >
              <div className="d-flex align-items-center flex-wrap gap-2">
                <div style={{ marginRight: "10px" }}>
                  <img
                    src={resolveCatalogImageSrc(item.imgUrl, item.name)}
                    alt={item.name}
                    className="item-image"
                    onError={(e) => {
                      e.currentTarget.src = resolveCatalogImageSrc("", item.name);
                    }}
                  />
                </div>
                <div className="flex-grow-1 min-w-0">
                  <h6 className="mb-1 text-white">
                    {item.name}{" "}
                    {item.sku && <small className="text-info ms-1">({item.sku})</small>}
                  </h6>
                  <p className="mb-1 text-secondary small">
                    Category: {item.categoryName} • GST {item.gstRate ?? 5}%
                  </p>
                  <div className="d-flex flex-wrap align-items-center gap-2">
                    <span className="badge rounded-pill text-bg-warning">
                      ₹ {item.price}
                    </span>
                    <span
                      className={`badge rounded-pill ${
                        (item.stockQuantity ?? 0) <= 0
                          ? "bg-danger"
                          : item.lowStock
                          ? "bg-warning text-dark"
                          : "bg-success"
                      }`}
                    >
                      Stock: {item.stockQuantity ?? 0} {item.baseUnit || "pcs"}
                    </span>
                    {item.packUnit && Number(item.unitsPerPack) > 1 && (
                      <span className="badge rounded-pill bg-info text-dark">
                        1 {item.packUnit} = {item.unitsPerPack} {item.baseUnit || "pcs"}
                      </span>
                    )}
                    {item.expiryDate && (
                      <span
                        className={`badge rounded-pill ${
                          item.expiryStatus === "EXPIRED"
                            ? "bg-danger"
                            : item.expiryStatus === "EXPIRING_SOON"
                            ? "bg-warning text-dark"
                            : "bg-secondary"
                        }`}
                      >
                        {item.expiryStatus === "EXPIRED"
                          ? "EXPIRED"
                          : item.daysToExpiry !== null && item.daysToExpiry !== undefined
                          ? `Exp in ${item.daysToExpiry}d`
                          : `Exp ${item.expiryDate}`}
                      </span>
                    )}
                  </div>
                </div>

                {item.sku && (
                  <div className="item-barcode-label" title={`Scan this code to add ${item.name} to a bill`}>
                    <QRCodeSVG value={item.sku} size={64} level="M" includeMargin />
                    <span>Scan to bill</span>
                    <code>{item.sku}</code>
                  </div>
                )}

                <div className="d-flex align-items-center gap-1" onClick={(e) => e.stopPropagation()}>
                  {showArchived ? (
                    <>
                      <button className="btn btn-outline-light btn-sm" onClick={() => handleRestoreItem(item)} disabled={restoring}>
                        <i className="bi bi-arrow-counterclockwise me-1"></i>Restore
                      </button>
                      <button
                        className="btn btn-danger btn-sm"
                        onClick={() => setPendingPermanentDelete(item)}
                        disabled={removing}
                        title={`Permanently delete ${item.name}`}
                      >
                        <i className="bi bi-trash me-1"></i>Delete
                      </button>
                    </>
                  ) : <>
                  <button
                    className="btn btn-outline-light btn-sm"
                    onClick={() => openLots(item)}
                    title={`View batch and expiry lots for ${item.name}`}
                  >
                    Lots
                  </button>
                  <button
                    className="btn btn-outline-info btn-sm"
                    onClick={() => handleQuickRestock(item.itemId, (item.stockQuantity ?? 0) + 10)}
                    title="Quick restock +10"
                  >
                    +10
                  </button>
                  <button
                    className="btn btn-outline-warning btn-sm"
                    onClick={() => openEditModal(item)}
                    title="Edit name, price, photo, stock"
                  >
                    <i className="bi bi-pencil"></i>
                  </button>
                  <button
                    className="btn btn-danger btn-sm"
                    onClick={() => setPendingRemoval(item)}
                    title={`Remove ${item.name}`}
                    aria-label={`Remove ${item.name}`}
                  >
                    <i className="bi bi-archive"></i>
                    <span className="ms-1">Archive</span>
                  </button>
                  </>}
                </div>
              </div>
            </div>
          </div>
        ))}
      </div>

      {/* Edit Item Name / Price / Photo / Stock Modal */}
      {pendingRemoval && (
        <ConfirmDialog
          title="Archive this product?"
          confirmLabel="Archive product"
          message={`${pendingRemoval.name} will be hidden from POS and active inventory. Its stock and bill history are preserved, and it can be restored later.`}
          busy={removing}
          onCancel={() => setPendingRemoval(null)}
          onConfirm={removeItem}
        />
      )}
      {pendingPermanentDelete && (
        <ConfirmDialog
          title="Permanently delete this product?"
          confirmLabel="Delete forever"
          message={`This permanently removes ${pendingPermanentDelete.name} from the catalog. Past bill receipts remain unchanged.`}
          busy={removing}
          onCancel={() => setPendingPermanentDelete(null)}
          onConfirm={deleteArchivedItemForever}
        />
      )}
      {viewingItem && (
        <div
          className="position-fixed top-0 start-0 w-100 h-100 d-flex align-items-center justify-content-center p-3"
          style={{ backgroundColor: "rgba(0, 0, 0, 0.72)", zIndex: 1060 }}
          onClick={() => setViewingItem(null)}
        >
          <section
            className="card bg-dark text-light border border-secondary rounded-4 shadow-lg w-100"
            style={{ maxWidth: "430px" }}
            role="dialog"
            aria-modal="true"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="card-body p-4">
              <div className="d-flex justify-content-between align-items-start gap-2 mb-3">
                <div className="d-flex align-items-center gap-3 min-w-0">
                  <img
                    src={viewingItem.imgUrl || assets.device}
                    alt={viewingItem.name}
                    width={64}
                    height={64}
                    className="rounded-3 border border-secondary object-fit-cover flex-shrink-0"
                    onError={(e) => {
                      e.currentTarget.src = assets.device;
                    }}
                  />
                  <div className="min-w-0">
                    <h5 className="mb-1 fw-bold text-white text-truncate">{viewingItem.name}</h5>
                    {viewingItem.sku && <div className="small text-info">SKU: {viewingItem.sku}</div>}
                    <div className="text-warning fw-bold fs-5">₹{Number(viewingItem.price).toFixed(2)}</div>
                  </div>
                </div>
                <button
                  type="button"
                  className="btn-close btn-close-white flex-shrink-0"
                  aria-label="Close"
                  onClick={() => setViewingItem(null)}
                />
              </div>

              <div className="d-flex flex-wrap gap-2 mb-3">
                <span className="badge bg-secondary">{viewingItem.categoryName}</span>
                <span className={`badge ${(viewingItem.stockQuantity ?? 0) <= 0 ? "bg-danger" : viewingItem.lowStock ? "bg-warning text-dark" : "bg-success"}`}>
                  Stock: {viewingItem.stockQuantity ?? 0}
                </span>
                <span className="badge bg-info text-dark">GST {viewingItem.gstRate ?? 5}%</span>
              </div>

              <div className="bg-secondary bg-opacity-10 border border-secondary rounded-3 p-3 mb-4">
                <div className="small fw-semibold text-warning mb-1">Description</div>
                <p className="mb-0 small text-light text-opacity-90" style={{ lineHeight: 1.5 }}>
                  {viewingItem.description || "No description added for this product yet."}
                </p>
              </div>

              <div className="d-flex gap-2">
                {!showArchived && (
                  <button
                    type="button"
                    className="btn btn-warning flex-grow-1 fw-semibold"
                    onClick={() => {
                      const target = viewingItem;
                      setViewingItem(null);
                      openEditModal(target);
                    }}
                  >
                    <i className="bi bi-pencil me-2"></i>Edit Item
                  </button>
                )}
                <button
                  type="button"
                  className="btn btn-outline-light"
                  onClick={() => setViewingItem(null)}
                >
                  Close
                </button>
              </div>
            </div>
          </section>
        </div>
      )}
      {lotItem && (
        <div className="position-fixed top-0 start-0 w-100 h-100 d-flex align-items-center justify-content-center p-3" style={{ backgroundColor: "rgba(0,0,0,.72)", zIndex: 1070 }} onClick={() => setLotItem(null)}>
          <section className="card bg-dark text-light border border-secondary rounded-4 shadow-lg w-100" style={{ maxWidth: 560 }} role="dialog" aria-modal="true" aria-labelledby="inventory-lots-title" onClick={(event) => event.stopPropagation()}>
            <div className="card-body p-4">
              <div className="d-flex justify-content-between align-items-start gap-3 mb-3">
                <div><h2 id="inventory-lots-title" className="h5 mb-1">Stock lots</h2><p className="small text-secondary mb-0">{lotItem.name} · FEFO sells the earliest unexpired lot first.</p></div>
                <button type="button" className="btn-close btn-close-white" aria-label="Close lots" onClick={() => setLotItem(null)} />
              </div>
              {lotsLoading ? <p className="small text-secondary mb-0">Loading lots…</p> : lots.length ? (
                <div className="table-responsive"><table className="table table-dark table-sm align-middle mb-0"><thead><tr><th>Batch</th><th>Expiry</th><th>Remaining</th><th>Received</th></tr></thead><tbody>
                  {lots.map((lot) => <tr key={lot.id}><td>{lot.batchNumber || "Unlabelled"}</td><td>{lot.expiryDate || "No expiry"}</td><td>{lot.quantity} {lotItem.baseUnit || "pcs"}</td><td>{lot.receivedAt ? new Date(lot.receivedAt).toLocaleDateString() : "—"}</td></tr>)}
                </tbody></table></div>
              ) : <p className="small text-secondary mb-0">No lot records were found for this product.</p>}
            </div>
          </section>
        </div>
      )}
      {editingItem && (
        <div
          className="position-fixed top-0 start-0 w-100 h-100 d-flex align-items-center justify-content-center p-3"
          style={{ backgroundColor: "rgba(0, 0, 0, 0.72)", zIndex: 1060 }}
          onClick={() => setEditingItem(null)}
        >
          <section
            className="card bg-dark text-light border border-warning rounded-4 shadow-lg w-100"
            style={{ maxWidth: "540px", maxHeight: "90vh", display: "flex", flexDirection: "column", overflow: "hidden" }}
            role="dialog"
            aria-modal="true"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="d-flex justify-content-between align-items-center px-4 py-3 border-bottom border-secondary" style={{ flexShrink: 0 }}>
              <h5 className="mb-0 text-warning fw-bold">Edit Item & Picture</h5>
              <button
                type="button"
                className="btn-close btn-close-white"
                aria-label="Close"
                onClick={() => setEditingItem(null)}
              />
            </div>
            <form onSubmit={handleSaveEdit} className="d-flex flex-column flex-grow-1" style={{ minHeight: 0 }}>
              <div className="p-4 overflow-y-auto flex-grow-1">
                <div className="d-flex flex-wrap align-items-center gap-2 mb-3">
                  <img
                    src={
                      editPhoto
                        ? URL.createObjectURL(editPhoto)
                        : resolveCatalogImageSrc(editingItem.imgUrl, editingItem.name)
                    }
                    alt={editingItem.name}
                    width={56}
                    height={56}
                    className="rounded-3 border border-secondary object-fit-cover"
                  />
                  <label className="btn btn-outline-warning btn-sm mb-0">
                    <i className="bi bi-camera me-1"></i>Change Picture
                    <input
                      type="file"
                      accept="image/*"
                      hidden
                      onChange={(e) => setEditPhoto(e.target.files?.[0] || null)}
                    />
                  </label>
                  <button
                    type="button"
                    className="btn btn-outline-info btn-sm"
                    onClick={handleAiFillEdit}
                    disabled={aiFillingEdit || savingEdit}
                  >
                    <i className="bi bi-stars me-1"></i>
                    {aiFillingEdit ? "AI Filling..." : "AI Photo & Desc"}
                  </button>
                </div>

                <div className="row g-2 mb-2">
                  <div className="col-6">
                    <label className="form-label small text-light text-opacity-75">Item Name</label>
                    <input
                      type="text"
                      className="form-control form-control-sm bg-dark text-light border-secondary"
                      value={editingItem.name}
                      onChange={(e) => setEditingItem({ ...editingItem, name: e.target.value })}
                      required
                    />
                  </div>
                  <div className="col-6">
                    <label className="form-label small text-light text-opacity-75">HSN / SAC (Optional)</label>
                    <input
                      type="text"
                      maxLength={16}
                      className="form-control form-control-sm bg-dark text-light border-secondary"
                      value={editingItem.hsnCode || ""}
                      placeholder="e.g. 8418"
                      onChange={(e) => setEditingItem({ ...editingItem, hsnCode: e.target.value })}
                    />
                  </div>
                </div>

                <div className="row g-2 mb-2">
                  <div className="col-6">
                    <label className="form-label small text-light text-opacity-75">Category</label>
                    <select
                      className="form-select form-select-sm bg-dark text-light border-secondary"
                      value={editingItem.categoryId}
                      onChange={(e) => setEditingItem({ ...editingItem, categoryId: e.target.value })}
                    >
                      {categories.map((cat) => (
                        <option key={cat.categoryId} value={cat.categoryId}>
                          {cat.name}
                        </option>
                      ))}
                    </select>
                  </div>
                  <div className="col-6">
                    <label className="form-label small text-light text-opacity-75">Price (₹)</label>
                    <input
                      type="number"
                      step="0.01"
                      className="form-control form-control-sm bg-dark text-light border-secondary"
                      value={editingItem.price}
                      onChange={(e) => setEditingItem({ ...editingItem, price: e.target.value })}
                      required
                    />
                  </div>
                </div>

                <div className="row g-2 mb-2">
                  <div className="col-4">
                    <label className="form-label small text-light text-opacity-75">Stock</label>
                    <input
                      type="number"
                      min="0"
                      className="form-control form-control-sm bg-dark text-light border-secondary"
                      value={editingItem.stockQuantity}
                      onChange={(e) => setEditingItem({ ...editingItem, stockQuantity: e.target.value })}
                    />
                  </div>
                  <div className="col-4">
                    <label className="form-label small text-light text-opacity-75">Alert Min</label>
                    <input
                      type="number"
                      min="0"
                      className="form-control form-control-sm bg-dark text-light border-secondary"
                      value={editingItem.lowStockThreshold}
                      onChange={(e) => setEditingItem({ ...editingItem, lowStockThreshold: e.target.value })}
                    />
                  </div>
                  <div className="col-4">
                    <label className="form-label small text-light text-opacity-75">GST %</label>
                    <select
                      className="form-select form-select-sm bg-dark text-light border-secondary"
                      value={editingItem.gstRate}
                      onChange={(e) => setEditingItem({ ...editingItem, gstRate: e.target.value })}
                    >
                      <option value={0}>0%</option>
                      <option value={5}>5%</option>
                      <option value={12}>12%</option>
                      <option value={18}>18%</option>
                      <option value={28}>28%</option>
                    </select>
                  </div>
                </div>

                <div className="row g-2 mb-2">
                  <div className="col-6">
                    <label className="form-label small text-light text-opacity-75">Batch No.</label>
                    <input
                      type="text"
                      maxLength={64}
                      className="form-control form-control-sm bg-dark text-light border-secondary"
                      value={editingItem.batchNumber || ""}
                      onChange={(e) => setEditingItem({ ...editingItem, batchNumber: e.target.value })}
                    />
                  </div>
                  <div className="col-6">
                    <label className="form-label small text-light text-opacity-75">Expiry Date</label>
                    <input
                      type="date"
                      className="form-control form-control-sm bg-dark text-light border-secondary"
                      value={editingItem.expiryDate || ""}
                      onChange={(e) => setEditingItem({ ...editingItem, expiryDate: e.target.value })}
                    />
                  </div>
                </div>

                <div className="row g-2 mb-2">
                  <div className="col-4">
                    <label className="form-label small text-light text-opacity-75">Sell Unit</label>
                    <input
                      type="text"
                      maxLength={24}
                      className="form-control form-control-sm bg-dark text-light border-secondary"
                      value={editingItem.baseUnit || "pcs"}
                      onChange={(e) => setEditingItem({ ...editingItem, baseUnit: e.target.value })}
                    />
                  </div>
                  <div className="col-4">
                    <label className="form-label small text-light text-opacity-75">Pack Unit</label>
                    <input
                      type="text"
                      maxLength={24}
                      placeholder="Box"
                      className="form-control form-control-sm bg-dark text-light border-secondary"
                      value={editingItem.packUnit || ""}
                      onChange={(e) => setEditingItem({ ...editingItem, packUnit: e.target.value })}
                    />
                  </div>
                  <div className="col-4">
                    <label className="form-label small text-light text-opacity-75">Units/Pack</label>
                    <input
                      type="number"
                      min="1"
                      className="form-control form-control-sm bg-dark text-light border-secondary"
                      value={editingItem.unitsPerPack ?? 1}
                      onChange={(e) => setEditingItem({ ...editingItem, unitsPerPack: e.target.value })}
                    />
                  </div>
                </div>

                <div className="mb-2">
                  <label className="form-label small text-light text-opacity-75">Description</label>
                  <textarea
                    rows="2"
                    className="form-control form-control-sm bg-dark text-light border-secondary"
                    value={editingItem.description}
                    onChange={(e) => setEditingItem({ ...editingItem, description: e.target.value })}
                  />
                </div>
              </div>

              <div className="d-flex gap-2 px-4 py-3 border-top border-secondary bg-dark" style={{ flexShrink: 0 }}>
                <button type="submit" className="btn btn-warning flex-grow-1 fw-semibold" disabled={savingEdit || aiFillingEdit}>
                  {savingEdit ? "Saving..." : "Save Changes"}
                </button>
                <button
                  type="button"
                  className="btn btn-outline-light"
                  onClick={() => setEditingItem(null)}
                >
                  Cancel
                </button>
              </div>
            </form>
          </section>
        </div>
      )}
    </div>
  );
};

export default ItemList;
