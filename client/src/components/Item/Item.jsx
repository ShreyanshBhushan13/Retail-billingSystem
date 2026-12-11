import { useContext, useState } from "react";
import "./Item.css";
import { AppContext } from "../../context/AppContext";
import { resolveCatalogImageSrc } from "../../util/catalogVisual";

const Item = ({ itemName, itemPrice, imgImage, itemId, stockQuantity = 0, lowStock = false, sku = "", gstRate = 5, itemDescription = "" }) => {
  const { addToCart } = useContext(AppContext);
  const [showDetails, setShowDetails] = useState(false);
  const outOfStock = stockQuantity <= 0;
  const displayImg = resolveCatalogImageSrc(imgImage, itemName);
  const fallbackImg = resolveCatalogImageSrc("", itemName);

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
    <>
      <div
        className={`p-3 bg-dark rounded-3 shadow-sm h-100 d-flex align-items-center gap-2 item-card ${
          outOfStock ? "opacity-50" : ""
        }`}
        style={{ cursor: "pointer" }}
        onClick={() => setShowDetails(true)}
      >
        <img
          src={displayImg}
          alt={itemName}
          className="item-image"
          onError={(e) => {
            e.currentTarget.src = fallbackImg;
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

      {showDetails && (
        <div
          className="position-fixed top-0 start-0 w-100 h-100 d-flex align-items-center justify-content-center p-3"
          style={{ backgroundColor: "rgba(0, 0, 0, 0.72)", zIndex: 1060 }}
          onClick={() => setShowDetails(false)}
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
                    src={displayImg}
                    alt={itemName}
                    width={64}
                    height={64}
                    className="rounded-3 border border-secondary object-fit-cover flex-shrink-0"
                    onError={(e) => {
                      e.currentTarget.src = fallbackImg;
                    }}
                  />
                  <div className="min-w-0">
                    <h5 className="mb-1 fw-bold text-white text-truncate">{itemName}</h5>
                    {sku && <div className="small text-info">SKU: {sku}</div>}
                    <div className="text-warning fw-bold fs-5">₹{Number(itemPrice).toFixed(2)}</div>
                  </div>
                </div>
                <button
                  type="button"
                  className="btn-close btn-close-white flex-shrink-0"
                  aria-label="Close"
                  onClick={() => setShowDetails(false)}
                />
              </div>

              <div className="d-flex flex-wrap gap-2 mb-3">
                <span className={`badge ${outOfStock ? "bg-danger" : lowStock ? "bg-warning text-dark" : "bg-success"}`}>
                  {outOfStock ? "Out of Stock" : `Stock: ${stockQuantity}`}
                </span>
                <span className="badge bg-info text-dark">GST {gstRate}%</span>
              </div>

              <div className="bg-secondary bg-opacity-10 border border-secondary rounded-3 p-3 mb-4">
                <div className="small fw-semibold text-warning mb-1">Description</div>
                <p className="mb-0 small text-light text-opacity-90" style={{ lineHeight: 1.5 }}>
                  {itemDescription ? itemDescription : "No description added for this product yet."}
                </p>
              </div>

              <div className="d-flex gap-2">
                <button
                  type="button"
                  className="btn btn-success flex-grow-1 fw-semibold"
                  disabled={outOfStock}
                  onClick={() => {
                    handleAddToCart();
                    setShowDetails(false);
                  }}
                >
                  <i className="bi bi-cart-plus me-2"></i>Add to Cart
                </button>
                <button
                  type="button"
                  className="btn btn-outline-light"
                  onClick={() => setShowDetails(false)}
                >
                  Close
                </button>
              </div>
            </div>
          </section>
        </div>
      )}
    </>
  );
};

export default Item;
