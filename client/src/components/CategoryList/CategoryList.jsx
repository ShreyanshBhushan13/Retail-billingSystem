import './CategoryList.css';
import { useContext, useRef, useState } from "react";
import { AppContext } from "../../context/AppContext";
import {
    aiAutofillCategory,
    deleteCategory,
    fetchArchivedCategories,
    generateMissingCategoryImages,
    permanentlyDeleteCategory,
    restoreCategory,
    updateCategory,
} from '../../service/CategoryService';
import { toast } from 'react-hot-toast';
import { assets } from '../../assets/assets';
import ConfirmDialog from "../ConfirmDialog/ConfirmDialog";
import { base64ToFile } from "../../util/base64ToFile";
import { resolveCatalogImageSrc } from "../../util/catalogVisual";

const CategoryList =() =>{
    const {categories,refreshCatalog,languageMeta} =useContext(AppContext)
    const [searchTerm,setSearchTerm]=useState('');
    const [pendingRemoval,setPendingRemoval]=useState(null);
    const [pendingPermanentDelete,setPendingPermanentDelete]=useState(null);
    const [removing,setRemoving]=useState(false);
    const deletionInProgressRef = useRef(false);
    const [showArchived,setShowArchived]=useState(false);
    const [archivedCategories,setArchivedCategories]=useState([]);
    const [restoring,setRestoring]=useState(false);
    const [editingCategory,setEditingCategory]=useState(null);
    const [viewingCategory,setViewingCategory]=useState(null);
    const [editPhoto,setEditPhoto]=useState(null);
    const [removePhoto,setRemovePhoto]=useState(false);
    const [savingEdit,setSavingEdit]=useState(false);
    const [aiFillingEdit,setAiFillingEdit]=useState(false);
    const [generatingMissing,setGeneratingMissing]=useState(false);

    const handleGenerateMissingPhotos = async () => {
        setGeneratingMissing(true);
        try {
            const res = await generateMissingCategoryImages();
            const count = res.data?.updatedCount ?? 0;
            await refreshCatalog();
            toast.success(count > 0 ? `Updated ${count} category photo(s)` : 'All categories already have photos');
        } catch (error) {
            toast.error(error.response?.data?.message || 'Could not generate category photos');
        } finally {
            setGeneratingMissing(false);
        }
    };
//    functions 
    const categoryRows=(showArchived?archivedCategories:categories).filter(category => 
        category.name.toLowerCase().includes(searchTerm.toLowerCase())
    );

    const toggleArchiveView = async () => {
        const next = !showArchived;
        setShowArchived(next);
        setSearchTerm('');
        if (next) {
            try {
                const response=await fetchArchivedCategories();
                setArchivedCategories(response.data || []);
            } catch(error) {
                toast.error(error.response?.data?.message || 'Could not load archived categories');
            }
        }
    };

    const restoreArchivedCategory = async (category) => {
        setRestoring(true);
        try {
            await restoreCategory(category.categoryId);
            await refreshCatalog();
            setArchivedCategories((current)=>current.filter((row)=>row.categoryId!==category.categoryId));
            toast.success(`${category.name} and its products restored`);
        } catch(error) {
            toast.error(error.response?.data?.message || 'Could not restore category');
        } finally { setRestoring(false); }
    };

            const openEditCategory = (category) => {
                setEditingCategory({
                    categoryId: category.categoryId,
                    name: category.name || '',
                    description: category.description || '',
                    bgColor: category.bgColor || '#2c2c2c',
                    imgUrl: category.imgUrl || '',
                });
                setEditPhoto(null);
                setRemovePhoto(false);
            };

            const handleAiFillCategory = async () => {
                if (!editingCategory?.name?.trim()) {
                    toast.error('Enter a category name first');
                    return;
                }
                setAiFillingEdit(true);
                try {
                    const response = await aiAutofillCategory(
                        editingCategory.name.trim(),
                        languageMeta?.aiName || 'English'
                    );
                    const ai = response.data || {};
                    if (ai.suggestedDescription) {
                        setEditingCategory((prev) => ({
                            ...prev,
                            description: String(ai.suggestedDescription).trim(),
                        }));
                    }
                    if (ai.generatedImageBase64 && ai.generatedImageMimeType) {
                        const generatedFile = base64ToFile(
                            ai.generatedImageBase64,
                            ai.generatedImageMimeType,
                            'category-image'
                        );
                        setEditPhoto(generatedFile);
                        setRemovePhoto(false);
                    }
                    toast.success('AI description & photo ready — click Save Changes');
                } catch (error) {
                    toast.error(error.response?.data?.message || 'AI suggestions are unavailable right now');
                } finally {
                    setAiFillingEdit(false);
                }
            };

            const handleSaveCategoryEdit = async (e) => {
                e.preventDefault();
                if (!editingCategory) return;
                setSavingEdit(true);
                try {
                    const fd = new FormData();
                    fd.append('category', JSON.stringify({
                        name: editingCategory.name,
                        description: editingCategory.description,
                        bgColor: editingCategory.bgColor,
                        ...(removePhoto && !editPhoto ? { imgUrl: '' } : {}),
                    }));
                    if (editPhoto) {
                        fd.append('file', editPhoto);
                    }
                    await updateCategory(editingCategory.categoryId, fd);
                    await refreshCatalog();
                    toast.success('Category updated');
                    setEditingCategory(null);
                    setEditPhoto(null);
                    setRemovePhoto(false);
                } catch (error) {
                    toast.error(error.response?.data?.message || 'Failed to update category');
                } finally {
                    setSavingEdit(false);
                }
            };

            const requestCategoryRemoval = (category) => {
            setPendingRemoval(category);
            };

            const deleteByCategoryId = async () => {
            if (!pendingRemoval || deletionInProgressRef.current) return;
            deletionInProgressRef.current = true;
            setRemoving(true);
            try {
                const response = await deleteCategory(pendingRemoval.categoryId);

                if (response.status === 204) {
                await refreshCatalog();
                toast.success("Category and its products archived. You can restore them later.");
                const archivedResponse=await fetchArchivedCategories();
                setArchivedCategories(archivedResponse.data || []);
                setPendingRemoval(null);
                } else {
                toast.error("Unable to delete the category");
                }
            } catch (error) {
                console.error(error);
                toast.error(error.response?.data?.message || "Unable to delete the category");
            } finally {
                deletionInProgressRef.current = false;
                setRemoving(false);
            }
            };

            const deleteArchivedCategoryForever = async () => {
                if (!pendingPermanentDelete || deletionInProgressRef.current) return;
                deletionInProgressRef.current = true;
                setRemoving(true);
                try {
                    await permanentlyDeleteCategory(pendingPermanentDelete.categoryId);
                    setArchivedCategories((current) =>
                        current.filter((row) => row.categoryId !== pendingPermanentDelete.categoryId)
                    );
                    toast.success(`${pendingPermanentDelete.name} permanently deleted`);
                    setPendingPermanentDelete(null);
                } catch (error) {
                    toast.error(error.response?.data?.message || "Unable to permanently delete category", { id: "category-permanent-delete-error" });
                } finally {
                    deletionInProgressRef.current = false;
                    setRemoving(false);
                }
            };
    return(
        <div className="category-list-container" style={{height:'100%',overflowY:'auto',overflowX:'hidden'}}>
                
                  {/* search bar  */}
                <div className="d-flex justify-content-between align-items-center gap-2 mb-3 flex-wrap">
                    <div className="btn-group btn-group-sm" role="group" aria-label="Category archive filter">
                        <button type="button" className={`btn ${!showArchived?'btn-warning':'btn-outline-warning'}`} onClick={()=>setShowArchived(false)}>Active</button>
                        <button type="button" className={`btn ${showArchived?'btn-warning':'btn-outline-warning'}`} onClick={toggleArchiveView}>Archive</button>
                    </div>
                    {showArchived ? (
                        <span className="small text-light text-opacity-75">Archived categories and products</span>
                    ) : (
                        <button
                            type="button"
                            className="btn btn-outline-info btn-sm"
                            onClick={handleGenerateMissingPhotos}
                            disabled={generatingMissing}
                        >
                            <i className="bi bi-images me-1"></i>
                            {generatingMissing ? 'Generating...' : 'Generate Missing Photos'}
                        </button>
                    )}
                </div>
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
                    {categoryRows.map((category) =>(
                        <div key={category.categoryId} className='col-12'>
                            <div
                                className="card p-3"
                                style={{backgroundColor:category.bgColor, cursor:'pointer'}}
                                onClick={() => setViewingCategory(category)}
                            >
                             <div className="d-flex align-items-center">

                                <div style={{marginRight:'15px'}}>
                                      <img
                                        src={resolveCatalogImageSrc(category.imgUrl, category.name)}
                                        alt={category.name}
                                        className='category-image'
                                        onError={(e) => {
                                          e.currentTarget.src = resolveCatalogImageSrc('', category.name);
                                        }}
                                      />
                                </div>

                                <div className="flex-grow-1 min-w-0">
                                    <h5 className="text-white mb-1 text-truncate">{category.name}</h5>
                                    <p className="text-white mb-0">{category.items} Items</p>
                                </div>

                                {showArchived ? (
                                    <div className="d-flex gap-2" onClick={(e) => e.stopPropagation()}>
                                        <button className="btn btn-outline-light btn-sm" onClick={() => restoreArchivedCategory(category)} disabled={restoring}>
                                            <i className="bi bi-arrow-counterclockwise me-1"></i>Restore
                                        </button>
                                        <button
                                            className="btn btn-danger btn-sm"
                                            onClick={() => setPendingPermanentDelete(category)}
                                            disabled={removing}
                                            title={`Permanently delete ${category.name}`}
                                        >
                                            <i className="bi bi-trash me-1"></i>Delete
                                        </button>
                                    </div>
                                ) : (
                                    <div className="d-flex gap-2" onClick={(e) => e.stopPropagation()}>
                                        <button
                                            className="btn btn-light btn-sm"
                                            onClick={() => openEditCategory(category)}
                                            aria-label={`Edit category ${category.name}`}
                                            title={`Edit ${category.name} & photo`}
                                        >
                                            <i className="bi bi-pencil-square"></i>
                                        </button>
                                        <button className="btn btn-danger btn-sm" onClick={() => requestCategoryRemoval(category)} aria-label={`Archive category ${category.name}`} title={`Archive ${category.name}`}>
                                            <i className="bi bi-archive"></i><span className="ms-1">Archive</span>
                                        </button>
                                    </div>
                                )}
                             </div>
                            </div>
                        </div>


                    ))}
                </div>
                {pendingRemoval && (
                    <ConfirmDialog
                        title="Archive this category and its products?"
                        confirmLabel="Archive category"
                        message={`This archives ${pendingRemoval.name} and ${Number(pendingRemoval.items) || 0} product(s). Stock and bill history are preserved, and you can restore the category later.`}
                        busy={removing}
                        onCancel={() => setPendingRemoval(null)}
                        onConfirm={deleteByCategoryId}
                    />
                )}
                {pendingPermanentDelete && (
                    <ConfirmDialog
                        title="Permanently delete this category?"
                        confirmLabel="Delete forever"
                        message={`This permanently removes ${pendingPermanentDelete.name} and its archived products from the catalog. Past bill receipts remain unchanged.`}
                        busy={removing}
                        onCancel={() => setPendingPermanentDelete(null)}
                        onConfirm={deleteArchivedCategoryForever}
                    />
                )}
                {viewingCategory && (
                    <div
                        className="position-fixed top-0 start-0 w-100 h-100 d-flex align-items-center justify-content-center p-3"
                        style={{ backgroundColor: 'rgba(0, 0, 0, 0.72)', zIndex: 1060 }}
                        onClick={() => setViewingCategory(null)}
                    >
                        <section
                            className="card bg-dark text-light border border-secondary rounded-4 shadow-lg w-100"
                            style={{ maxWidth: '430px' }}
                            role="dialog"
                            aria-modal="true"
                            onClick={(e) => e.stopPropagation()}
                        >
                            <div className="card-body p-4">
                                <div className="d-flex justify-content-between align-items-start gap-2 mb-3">
                                    <div className="d-flex align-items-center gap-3 min-w-0">
                                        <img
                                            src={viewingCategory.imgUrl || assets.device}
                                            alt={viewingCategory.name}
                                            width={64}
                                            height={64}
                                            className="rounded-3 border border-secondary object-fit-cover flex-shrink-0"
                                            onError={(e) => {
                                                e.currentTarget.src = assets.device;
                                            }}
                                        />
                                        <div className="min-w-0">
                                            <h5 className="mb-1 fw-bold text-white text-truncate">{viewingCategory.name}</h5>
                                            <span className="badge bg-info text-dark">{viewingCategory.items} Items</span>
                                        </div>
                                    </div>
                                    <button
                                        type="button"
                                        className="btn-close btn-close-white flex-shrink-0"
                                        aria-label="Close"
                                        onClick={() => setViewingCategory(null)}
                                    />
                                </div>
                                <div className="bg-secondary bg-opacity-10 border border-secondary rounded-3 p-3 mb-4">
                                    <div className="small fw-semibold text-warning mb-1">Description</div>
                                    <p className="mb-0 small text-light text-opacity-90" style={{ lineHeight: 1.5 }}>
                                        {viewingCategory.description || 'No description added for this category yet.'}
                                    </p>
                                </div>
                                <div className="d-flex gap-2">
                                    {!showArchived && (
                                        <button
                                            type="button"
                                            className="btn btn-warning flex-grow-1 fw-semibold"
                                            onClick={() => {
                                                const cat = viewingCategory;
                                                setViewingCategory(null);
                                                openEditCategory(cat);
                                            }}
                                        >
                                            <i className="bi bi-pencil-square me-2"></i>Edit Category
                                        </button>
                                    )}
                                    <button
                                        type="button"
                                        className="btn btn-outline-light"
                                        onClick={() => setViewingCategory(null)}
                                    >
                                        Close
                                    </button>
                                </div>
                            </div>
                        </section>
                    </div>
                )}
                {editingCategory && (
                    <div
                        className="position-fixed top-0 start-0 w-100 h-100 d-flex align-items-center justify-content-center p-3"
                        style={{ backgroundColor: 'rgba(0, 0, 0, 0.72)', zIndex: 1060 }}
                        onClick={() => {
                            setEditingCategory(null);
                            setEditPhoto(null);
                            setRemovePhoto(false);
                        }}
                    >
                        <section
                            className="card bg-dark text-light border border-warning rounded-4 shadow-lg w-100"
                            style={{ maxWidth: '460px' }}
                            role="dialog"
                            aria-modal="true"
                            onClick={(e) => e.stopPropagation()}
                        >
                            <div className="card-body p-4">
                                <div className="d-flex justify-content-between align-items-center mb-3">
                                    <h5 className="mb-0 text-warning fw-bold">Edit Category & Picture</h5>
                                    <button
                                        type="button"
                                        className="btn-close btn-close-white"
                                        aria-label="Close"
                                        onClick={() => {
                                            setEditingCategory(null);
                                            setEditPhoto(null);
                                            setRemovePhoto(false);
                                        }}
                                    />
                                </div>
                                <form onSubmit={handleSaveCategoryEdit}>
                                    <div className="d-flex flex-wrap align-items-center gap-2 mb-3">
                                        <img
                                            src={
                                                editPhoto
                                                    ? URL.createObjectURL(editPhoto)
                                                    : (!removePhoto && editingCategory.imgUrl) || assets.device
                                            }
                                            alt={editingCategory.name}
                                            width={56}
                                            height={56}
                                            className="rounded-3 border border-secondary object-fit-cover"
                                        />
                                        <label className="btn btn-outline-warning btn-sm mb-0">
                                            <i className="bi bi-folder2-open me-1"></i>Browse PC
                                            <input
                                                type="file"
                                                accept="image/*"
                                                hidden
                                                onChange={(e) => {
                                                    const f = e.target.files?.[0] || null;
                                                    setEditPhoto(f);
                                                    if (f) setRemovePhoto(false);
                                                }}
                                            />
                                        </label>
                                        <button
                                            type="button"
                                            className="btn btn-outline-info btn-sm"
                                            onClick={handleAiFillCategory}
                                            disabled={aiFillingEdit || savingEdit}
                                        >
                                            <i className="bi bi-stars me-1"></i>
                                            {aiFillingEdit ? 'AI Filling...' : 'AI Photo & Desc'}
                                        </button>
                                        {(editPhoto || (editingCategory.imgUrl && !removePhoto)) && (
                                            <button
                                                type="button"
                                                className="btn btn-outline-danger btn-sm"
                                                onClick={() => {
                                                    setEditPhoto(null);
                                                    setRemovePhoto(true);
                                                }}
                                            >
                                                <i className="bi bi-trash me-1"></i>Use General Image
                                            </button>
                                        )}
                                    </div>
                                    <div className="mb-2">
                                        <label className="form-label small text-light text-opacity-75">Category Name</label>
                                        <input
                                            type="text"
                                            className="form-control form-control-sm bg-dark text-light border-secondary"
                                            value={editingCategory.name}
                                            onChange={(e) => setEditingCategory({ ...editingCategory, name: e.target.value })}
                                            required
                                        />
                                    </div>
                                    <div className="mb-2">
                                        <label className="form-label small text-light text-opacity-75">Description</label>
                                        <textarea
                                            rows="2"
                                            className="form-control form-control-sm bg-dark text-light border-secondary"
                                            value={editingCategory.description}
                                            onChange={(e) => setEditingCategory({ ...editingCategory, description: e.target.value })}
                                        />
                                    </div>
                                    <div className="mb-3">
                                        <label className="form-label small text-light text-opacity-75">Background Color</label>
                                        <div>
                                            <input
                                                type="color"
                                                value={editingCategory.bgColor}
                                                onChange={(e) => setEditingCategory({ ...editingCategory, bgColor: e.target.value })}
                                            />
                                        </div>
                                    </div>
                                    <div className="d-flex gap-2">
                                        <button type="submit" className="btn btn-warning flex-grow-1 fw-semibold" disabled={savingEdit || aiFillingEdit}>
                                            {savingEdit ? 'Saving...' : 'Save Changes'}
                                        </button>
                                        <button
                                            type="button"
                                            className="btn btn-outline-light"
                                            onClick={() => {
                                                setEditingCategory(null);
                                                setEditPhoto(null);
                                                setRemovePhoto(false);
                                            }}
                                        >
                                            Cancel
                                        </button>
                                    </div>
                                </form>
                            </div>
                        </section>
                    </div>
                )}
        </div>
    )
}
export default CategoryList;
