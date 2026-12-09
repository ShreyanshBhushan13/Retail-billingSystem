import { useContext } from "react";
import "./Item.css";
import { AppContext } from "../../context/AppContext";
import { assets } from "../../assets/assets";

const Item = ({ itemName, itemPrice, imgImage, itemId, stockQuantity = 0, lowStock = false, sku = "", gstRate = 5 }) => {
  const { addToCart } = useContext(AppContext);
  const outOfStock = stockQuantity <= 0;

  const handleAddToCart = () => {
    if (outOfStock) return;
    addToCart({
      name: itemName,
      price: itemPrice,
      quantity: 1,
      itemId,
      stockQuantity,
      gstRate,
      sku,
    });
  };

  return (
    <div
      className={`p-3 bg-dark rounded-3 shadow-sm h-100 d-flex align-items-center gap-2 item-card ${
        outOfStock ? "opacity-50" : ""
      }`}
      style={{ cursor: outOfStock ? "not-allowed" : "pointer" }}
      onClick={handleAddToCart}
    >
      <img
        src={imgImage || assets.device}
        alt={itemName}
        className="item-image"
        onError={(e) => {
          e.currentTarget.src = assets.device;
        }}
      />

      <div className="flex-grow-1" style={{ minWidth: 0 }}>
        <h6 className="text-light mb-1 text-truncate" title={itemName}>
          {itemName}
        </h6>
        <div className="text-warning fw-bold mb-1">₹{Number(itemPrice).toFixed(2)}</div>
        <div className="d-flex flex-wrap gap-1">
          <span
            className={`badge ${
              outOfStock ? "bg-danger" : lowStock ? "bg-warning text-dark" : "bg-secondary"
            }`}
            style={{ fontSize: "0.68rem" }}
          >
            {outOfStock ? "Out of Stock" : `Stock: ${stockQuantity}`}
          </span>
          <span className="badge bg-info text-dark" style={{ fontSize: "0.68rem" }}>
            GST {gstRate}%
          </span>
        </div>
      </div>

      <div className="flex-shrink-0 d-flex flex-column align-items-center justify-content-center gap-1">
        <button
          type="button"
          className="btn btn-success btn-sm px-2 py-1"
          onClick={(e) => {
            e.stopPropagation();
            handleAddToCart();
          }}
          disabled={outOfStock}
          title={outOfStock ? "Out of stock" : "Add to cart"}
        >
          <i className="bi bi-cart-plus me-1"></i>+
        </button>
      </div>
    </div>
  );
};

export default Item;
