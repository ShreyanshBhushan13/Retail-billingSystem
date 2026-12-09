import { useContext } from 'react';
import { assets } from '../../assets/assets.js';
import { AppContext } from '../../context/AppContext.jsx';
import Category from '../Category/Category.jsx';
import './DisplayCategory.css';

const DisplayCategory = ({ categories, setSelectedCategory, selectedCategory, searchText = "" }) => {
  const { t } = useContext(AppContext);
  const q = searchText.trim().toLowerCase();
  const visibleCategories = q
    ? categories.filter(
        (c) =>
          c.name?.toLowerCase().includes(q) ||
          c.description?.toLowerCase().includes(q)
      )
    : categories;

  return (
    <div className="row g-2" style={{ width: '100%', margin: 0 }}>
      <div key="all" className="col-xl-3 col-md-4 col-sm-6">
        <Category
          categoryName={t("pos_all_items")}
          imgUrl={assets.allItems}
          numberOfItems={categories.reduce((acc, cat) => acc + (cat.items || 0), 0)}
          bgColor="#4b5563"
          isSelected={selectedCategory === ""}
          onClick={() => setSelectedCategory("")}
        />
      </div>

      {visibleCategories.map((category) => (
        <div key={category.categoryId} className="col-xl-3 col-md-4 col-sm-6">
          <Category
            categoryName={category.name}
            imgUrl={category.imgUrl}
            numberOfItems={category.items}
            bgColor={category.bgColor}
            isSelected={selectedCategory === category.categoryId}
            onClick={() => setSelectedCategory(category.categoryId)}
          />
        </div>
      ))}
    </div>
  );
};

export default DisplayCategory;
