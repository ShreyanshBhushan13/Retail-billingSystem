import { useContext, useState } from "react";
import { AppContext } from "../../context/AppContext";
import { deleteItem, updateItem, updateItemStock } from "../../service/ItemService";
import { assets } from "../../assets/assets";
import { QRCodeSVG } from "qrcode.react";
import "./ItemList.css";
import toast from "react-hot-toast";

const ItemList = () => {
  const { itemsData, setItemsData, categories, setCategories } = useContext(AppContext);
  const [searchTerm, setSearchTerm] = useState("");
  const [editingItem, setEditingItem] = useState(null);
  const [editPhoto, setEditPhoto] = useState(null);
  const [savingEdit, setSavingEdit] = useState(false);

  const filteredItems = itemsData.filter((item) => {
    const q = searchTerm.toLowerCase();
    return (
      item.name.toLowerCase().includes(q) ||
      (item.sku && item.sku.toLowerCase().includes(q)) ||
      (item.categoryName && item.categoryName.toLowerCase().includes(q))
    );
  });

  const removeItem = async (itemId) => {
    const targetItem = itemsData.find((item) => item.itemId === itemId);
    try {
      const response = await deleteItem(itemId);
      if (response.status === 204) {
        setItemsData(itemsData.filter((item) => item.itemId !== itemId));
        if (targetItem?.categoryId) {
          setCategories((prev) =>
            prev.map((cat) =>
              cat.categoryId === targetItem.categoryId
                ? { ...cat, items: Math.max(0, (cat.items || 1) - 1) }
                : cat
            )
          );
        }
        toast.success("Item deleted");
      } else {
        toast.error("Unable to delete item");
      }
    } catch (error) {
      console.error(error);
      toast.error(error.response?.data?.message || "Unable to delete item");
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

  return (
    <div className="category-list-container" style={{ height: "100%", overflowY: "auto", overflowX: "hidden" }}>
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
            <div className="card p-3 bg-dark">
              <div className="d-flex align-items-center flex-wrap gap-2">
                <div style={{ marginRight: "10px" }}>
                  <img
                    src={item.imgUrl || assets.device}
                    alt={item.name}
                    className="item-image"
                    onError={(e) => {
                      e.currentTarget.src = assets.device;
                    }}
                  />
                </div>
                <div className="flex-grow-1">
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
                      Stock: {item.stockQuantity ?? 0}
                    </span>
                  </div>
                </div>

                {item.sku && (
                  <div className="item-barcode-label" title={`Scan this code to add ${item.name} to a bill`}>
                    <QRCodeSVG value={item.sku} size={64} level="M" includeMargin />
                    <span>Scan to bill</span>
                    <code>{item.sku}</code>
                  </div>
                )}

                <div className="d-flex align-items-center gap-1">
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
                    onClick={() => removeItem(item.itemId)}
                    title="Delete item"
                  >
                    <i className="bi bi-trash"></i>
                  </button>
                </div>
              </div>
            </div>
          </div>
        ))}
      </div>

      {/* Edit Item Name / Price / Photo / Stock Modal */}
      {editingItem && (
        <div className="receipt-popup-overlay text-dark">
          <div className="receipt-popup" style={{ maxWidth: "460px" }}>
            <h5 className="mb-3">Edit Item & Picture</h5>
            <form onSubmit={handleSaveEdit}>
              <div className="d-flex align-items-center gap-3 mb-3">
                <img
                  src={
                    editPhoto
                      ? URL.createObjectURL(editPhoto)
                      : editingItem.imgUrl || assets.device
                  }
                  alt={editingItem.name}
                  width={56}
                  height={56}
                  className="rounded border"
                />
                <label className="btn btn-outline-primary btn-sm mb-0">
                  <i className="bi bi-camera me-1"></i>Change Picture
                  <input
                    type="file"
                    accept="image/*"
                    hidden
                    onChange={(e) => setEditPhoto(e.target.files?.[0] || null)}
                  />
                </label>
              </div>

              <div className="mb-2">
                <label className="form-label small fw-bold">Item Name</label>
                <input
                  type="text"
                  className="form-control form-control-sm"
                  value={editingItem.name}
                  onChange={(e) => setEditingItem({ ...editingItem, name: e.target.value })}
                  required
                />
              </div>

              <div className="row g-2 mb-2">
                <div className="col-6">
                  <label className="form-label small fw-bold">Category</label>
                  <select
                    className="form-control form-control-sm"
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
                  <label className="form-label small fw-bold">Price (₹)</label>
                  <input
                    type="number"
                    step="0.01"
                    className="form-control form-control-sm"
                    value={editingItem.price}
                    onChange={(e) => setEditingItem({ ...editingItem, price: e.target.value })}
                    required
                  />
                </div>
              </div>

              <div className="row g-2 mb-2">
                <div className="col-4">
                  <label className="form-label small fw-bold">Stock</label>
                  <input
                    type="number"
                    min="0"
                    className="form-control form-control-sm"
                    value={editingItem.stockQuantity}
                    onChange={(e) => setEditingItem({ ...editingItem, stockQuantity: e.target.value })}
                  />
                </div>
                <div className="col-4">
                  <label className="form-label small fw-bold">Alert Min</label>
                  <input
                    type="number"
                    min="0"
                    className="form-control form-control-sm"
                    value={editingItem.lowStockThreshold}
                    onChange={(e) => setEditingItem({ ...editingItem, lowStockThreshold: e.target.value })}
                  />
                </div>
                <div className="col-4">
                  <label className="form-label small fw-bold">GST %</label>
                  <select
                    className="form-control form-control-sm"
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

              <div className="mb-3">
                <label className="form-label small fw-bold">Description</label>
                <textarea
                  rows="2"
                  className="form-control form-control-sm"
                  value={editingItem.description}
                  onChange={(e) => setEditingItem({ ...editingItem, description: e.target.value })}
                />
              </div>

              <div className="d-flex gap-2">
                <button type="submit" className="btn btn-warning flex-grow-1" disabled={savingEdit}>
                  {savingEdit ? "Saving..." : "Save Changes"}
                </button>
                <button
                  type="button"
                  className="btn btn-outline-secondary"
                  onClick={() => setEditingItem(null)}
                >
                  Cancel
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
};

export default ItemList;
