import { useContext } from "react";
import "./DisplayItems.css";
import { AppContext } from "../../context/AppContext";
import Item from "../Item/Item";

const DisplayItems = ({ selectedCategory, searchText = "", onClearFilters }) => {
  const { itemsData } = useContext(AppContext);

  const filteredItems = itemsData
    .filter((item) => {
      if (!selectedCategory) return true;
      return item.categoryId === selectedCategory;
    })
    .filter((item) => {
      const q = searchText.trim().toLowerCase();
      if (!q) return true;
      return (
        item.name?.toLowerCase().includes(q) ||
        item.sku?.toLowerCase().includes(q) ||
        item.categoryName?.toLowerCase().includes(q) ||
        item.description?.toLowerCase().includes(q)
      );
    });

  return (
    <div className="p-2">
      <div className="d-flex justify-content-between align-items-center mb-2">
        <span className="small text-light text-opacity-75">
          Showing <strong>{filteredItems.length}</strong>{" "}
          {filteredItems.length === 1 ? "item" : "items"}
          {searchText.trim() ? ` matching "${searchText.trim()}"` : ""}
        </span>
        {(selectedCategory || searchText.trim()) && (
          <button
            type="button"
            className="btn btn-outline-warning btn-sm py-0 px-2"
            onClick={onClearFilters}
          >
            Reset Filter
          </button>
        )}
      </div>

      {filteredItems.length === 0 ? (
        <div className="text-center py-4 text-light text-opacity-75 border border-secondary border-dashed rounded">
          <i className="bi bi-search fs-3 d-block mb-2 text-warning"></i>
          <div>No matching items found.</div>
          {selectedCategory && (
            <button
              type="button"
              className="btn btn-warning btn-sm mt-2"
              onClick={onClearFilters}
            >
              Search Across All Items
            </button>
          )}
        </div>
      ) : (
        <div className="row g-3">
          {filteredItems.map((item) => (
            <div key={item.itemId} className="col-xxl-4 col-lg-6 col-md-6">
              <Item
                itemName={item.name}
                itemPrice={item.price}
                imgImage={item.imgUrl}
                itemId={item.itemId}
                stockQuantity={item.stockQuantity ?? 0}
                lowStock={item.lowStock}
                sku={item.sku}
                gstRate={item.gstRate ?? 5}
                itemDescription={item.description || ""}
              />
            </div>
          ))}
        </div>
      )}
    </div>
  );
};

export default DisplayItems;
