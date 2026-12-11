import { useContext } from "react";
import { AppContext } from "../../context/AppContext";
import "./CardItems.css";

const CardItems = () => {
  const { CardItems, removeFromCart, updateQuantity, t } = useContext(AppContext);

  return (
    <div className="p-2 h-100 overflow-y-auto">
      {CardItems.length === 0 ? (
        <p className="text-center text-light mt-3">{t("pos_cart_empty")}</p>
      ) : (
        <div className="cart-item-list">
          {CardItems.map((item) => (
            <div key={item.itemId} className="cart-item mb-2 p-2 bg-dark rounded">
              <div className="d-flex justify-content-between align-items-center mb-1">
                <div>
                  <h6 className="mb-0 text-light">{item.name}</h6>
                  <small className="text-secondary">
                    ₹{Number(item.price).toFixed(2)} • GST {item.gstRate ?? 5}%
                  </small>
                </div>
                <p className="mb-0 text-light fw-bold">
                  ₹{(item.price * item.quantity).toFixed(2)}
                </p>
              </div>
              <div className="d-flex justify-content-between align-items-center">
                <div className="d-flex align-items-center gap-2">
                  <button
                    className="btn btn-danger btn-sm"
                    onClick={() => updateQuantity(item.itemId, item.quantity - 1)}
                    disabled={item.quantity === 1}
                  >
                    <i className="bi bi-dash"></i>
                  </button>
                  <span className="text-light">{item.quantity}</span>
                  <button
                    className="btn btn-primary btn-sm"
                    onClick={() => updateQuantity(item.itemId, item.quantity + 1)}
                    disabled={item.stockQuantity !== undefined && item.quantity >= item.stockQuantity}
                  >
                    <i className="bi bi-plus"></i>
                  </button>
                </div>
                <button
                  className="btn btn-outline-danger btn-sm"
                  style={{ width: "auto" }}
                  onClick={() => removeFromCart(item.itemId)}
                >
                  <i className="bi bi-trash"></i>
                </button>
              </div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
};

export default CardItems;
