import "./Category.css";
import { resolveCatalogImageSrc } from "../../util/catalogVisual";

const Category = ({ categoryName, imgUrl, numberOfItems, bgColor, isSelected, onClick }) => {
  const fallbackSrc = resolveCatalogImageSrc("", categoryName);
  return (
    <div
      className={`d-flex align-items-center p-2 px-3 rounded-3 gap-2 position-relative category-hover ${
        isSelected ? "category-card-selected" : ""
      }`}
      style={{ backgroundColor: bgColor || "#495057", cursor: "pointer", minHeight: "76px" }}
      onClick={onClick}
    >
      <img
        src={resolveCatalogImageSrc(imgUrl, categoryName)}
        alt={categoryName}
        className="category-image"
        onError={(e) => {
          e.currentTarget.src = fallbackSrc;
        }}
      />
      <div className="overflow-hidden pe-3">
        <h6 className="text-white mb-0 text-truncate" title={categoryName}>
          {categoryName}
        </h6>
        <p className="text-white text-opacity-75 small mb-0">
          {numberOfItems} {numberOfItems === 1 ? "Item" : "Items"}
        </p>
      </div>
      {isSelected && (
        <div className="active-category" title="Selected">
          <i className="bi bi-check-lg"></i>
        </div>
      )}
    </div>
  );
};

export default Category;
