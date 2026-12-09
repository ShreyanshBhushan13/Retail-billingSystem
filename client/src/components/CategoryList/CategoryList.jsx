import './CategoryList.css';
import { useContext, useState } from "react";
import { AppContext } from "../../context/AppContext";
import { deleteCategory } from '../../service/CategoryService';
import { toast } from 'react-hot-toast';
import { assets } from '../../assets/assets';

const CategoryList =() =>{
    const {categories,setCategories} =useContext(AppContext)
    const [searchTerm,setSearchTerm]=useState('');
//    functions 
    const filteredCategories=categories.filter(category => 
        category.name.toLowerCase().includes(searchTerm.toLowerCase())
    );

            const deleteByCategoryId = async (categoryId) => {
            try {
                const response = await deleteCategory(categoryId);

                if (response.status === 204) {
                const updatedCategories = categories.filter(
                    (category) => category.categoryId !== categoryId
                );
                setCategories(updatedCategories);

                // display toast msg
                toast.success("Category deleted");
                } else {
                toast.error("Unable to delete the category");
                }
            } catch (error) {
                console.error(error);
                toast.error(error.response?.data?.message || "Unable to delete the category");
            }
            };
    return(
        <div className="category-list-container" style={{height:'100%',overflowY:'auto',overflowX:'hidden'}}>
                
                  {/* search bar  */}
                <div className="row pe-2">
                     <div className="input-group mb-3">
                        <input type="text" 
                        name="keyword" 
                        id="keyword" 
                        placeholder='Search by keyword' 
                        className='form-control'
                        onChange={(e) => setSearchTerm(e.target.value)}
                        value={searchTerm}
                        />
                          <span className="input-group-text bg-warning">
                            <i className="bi bi-search"></i>
                          </span>
                     </div>
                </div>

                <div className="row g-3 pe-2">
                    {filteredCategories.map((category,index) =>(
                        <div key={index} className='col-12'>
                            <div className="card p-3" style={{backgroundColor:category.bgColor}}>
                             <div className="d-flex align-items-center">

                                <div style={{marginRight:'15px'}}>
                                      <img
                                        src={category.imgUrl || assets.device}
                                        alt={category.name}
                                        className='category-image'
                                        onError={(e) => {
                                          e.currentTarget.src = assets.device;
                                        }}
                                      />
                                </div>

                                <div className="flex-grow-1">
                                    <h5 className="text-white mb-1">{category.name}</h5>
                                    <p className="text-white mb-0">{category.items} Items</p>
                                </div>

                                <button className="btn btn-danger btn-sm"
                               onClick={() => deleteByCategoryId(category.categoryId)}
                                >
                                    <i className="bi bi-trash"></i>
                                </button>
                             </div>
                            </div>
                        </div>


                    ))}
                </div>
        </div>
    )
}
export default CategoryList;