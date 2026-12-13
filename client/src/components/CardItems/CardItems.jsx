import { useContext, useState } from "react";
import { AppContext } from "../../context/AppContext";
import "./CardItems.css";

const CardItems = () => {
  const { CardItems, removeFromCart, updateQuantity, toggleCartItemUnit, updateCartLine, auth, t } = useContext(AppContext);
  const isAdmin = auth?.role === "ROLE_ADMIN";
  const [editingLineId, setEditingLineId] = useState(null);

  return (
    <div className="p-2">
      {CardItems.length === 0 ? (
        <p className="text-center text-light mt-3">{t("pos_cart_empty")}</p>
      ) : (
        <div className="cart-item-list">
          {CardItems.map((item) => {
            const lineGross = (Number(item.price) || 0) * (Number(item.quantity) || 0);
            const lineDiscount = Math.min(lineGross, Math.max(0, Number(item.lineDiscountAmount) || 0));
            const lineNet = Math.max(0, lineGross - lineDiscount);
            const isEditing = isAdmin && editingLineId === item.itemId;
            const hasPack = Boolean(item.packUnit && Number(item.unitsPerPack) > 1);
            const mult = item.soldInPack && hasPack ? Number(item.unitsPerPack) : 1;
            const activeUnit = item.soldInPack && hasPack ? item.packUnit : (item.baseUnit || "pcs");
            return (
              <div key={item.itemId} className="cart-item mb-2 p-2 bg-dark rounded">
                <div className="d-flex justify-content-between align-items-center mb-1">
                  <div>
                    <h6 className="mb-0 text-light">{item.name}</h6>
                    <small className="text-secondary">
                      ₹{Number(item.price).toFixed(2)} / {activeUnit} • GST {item.gstRate ?? 5}%
                      {lineDiscount > 0 && <span className="text-success ms-1">• -₹{lineDiscount.toFixed(2)}</span>}
                    </small>
                  </div>
                  <p className="mb-0 text-light fw-bold">
                    ₹{lineNet.toFixed(2)}
                  </p>
                </div>
                {isEditing && (
                  <div className="row g-2 mb-2 pt-1 border-top border-secondary">
                    <div className="col-6">
                      <label className="form-label mb-0 text-secondary" style={{ fontSize: "0.7rem" }}>
                        Unit Price (₹)
                      </label>
                      <input
                        type="number"
                        min="0"
                        step="0.01"
                        className="form-control form-control-sm bg-black text-light border-secondary"
                        value={item.price}
                        onChange={(e) => {
                          const val = Math.max(0, Number(e.target.value) || 0);
                          updateCartLine(item.itemId, { price: val, customUnitPrice: val });
                        }}
                      />
                    </div>
                    <div className="col-6">
                      <label className="form-label mb-0 text-secondary" style={{ fontSize: "0.7rem" }}>
                        Line Discount (₹)
                      </label>
                      <input
                        type="number"
                        min="0"
                        max={lineGross}
                        step="0.01"
                        className="form-control form-control-sm bg-black text-light border-secondary"
                        value={item.lineDiscountAmount ?? ""}
                        placeholder="0.00"
                        onChange={(e) => {
                          const val = Math.min(lineGross, Math.max(0, Number(e.target.value) || 0));
                          updateCartLine(item.itemId, { lineDiscountAmount: val });
                        }}
                      />
                    </div>
                  </div>
                )}
                <div className="d-flex justify-content-between align-items-center">
                  <div className="d-flex align-items-center gap-2">
                    <button
                      className="btn btn-danger btn-sm"
                      onClick={() => updateQuantity(item.itemId, item.quantity - 1)}
                      aria-label={`Remove one ${item.name} from the bill`}
                      title={item.quantity === 1 ? "Remove this item from the bill" : "Decrease quantity"}
                    >
                      <i className="bi bi-dash"></i>
                    </button>
                    <span className="text-light">{item.quantity}</span>
                    <button
                      className="btn btn-primary btn-sm"
                      onClick={() => updateQuantity(item.itemId, item.quantity + 1)}
                      disabled={item.stockQuantity !== undefined && (item.quantity + 1) * mult > item.stockQuantity}
                      aria-label={`Add one ${item.name} to the bill`}
                      title="Increase quantity"
                    >
                      <i className="bi bi-plus"></i>
                    </button>
                    {hasPack && (
                      <button
                        type="button"
                        className={`btn btn-sm ${item.soldInPack ? "btn-info text-dark fw-semibold" : "btn-outline-info"}`}
                        style={{ fontSize: "0.7rem", padding: "2px 6px" }}
                        onClick={() => toggleCartItemUnit(item.itemId)}
                        title={`Switch between ${item.baseUnit || "pcs"} and ${item.packUnit} (${item.unitsPerPack} ${item.baseUnit || "pcs"})`}
                      >
                        {item.soldInPack ? `${item.packUnit} (${item.unitsPerPack})` : (item.baseUnit || "pcs")}
                      </button>
                    )}
                  </div>
                  <div className="d-flex align-items-center gap-1">
                    {isAdmin && (
                      <button
                        type="button"
                        className={`btn btn-sm ${isEditing ? "btn-warning" : "btn-outline-warning"}`}
                        onClick={() => setEditingLineId(isEditing ? null : item.itemId)}
                        title="Admin: adjust price or line discount"
                      >
                        <i className="bi bi-tag"></i>
                      </button>
                    )}
                    <button
                      className="btn btn-outline-danger btn-sm"
                      style={{ width: "auto" }}
                      onClick={() => removeFromCart(item.itemId)}
                      aria-label={`Remove ${item.name} from the bill`}
                      title={`Remove ${item.name} from the bill`}
                    >
                      <i className="bi bi-trash"></i>
                    </button>
                  </div>
                </div>
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
};

export default CardItems;
