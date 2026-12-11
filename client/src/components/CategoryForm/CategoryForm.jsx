import { useContext, useState } from "react";
import { assets } from "../../assets/assets";
import toast from "react-hot-toast";
import { addCategory, aiAutofillCategory } from "../../service/CategoryService";
import { AppContext } from "../../context/AppContext";
import { base64ToFile } from "../../util/base64ToFile";

const CategoryForm = () => {
  const { categories, setCategories, languageMeta } = useContext(AppContext);
  const [loading, setLoading] = useState(false);
  const [generatingAi, setGeneratingAi] = useState(false);
  const [image, setimage] = useState(null);
  const [imagePreview, setImagePreview] = useState("");
  const [data, setData] = useState({
    name: "",
    description: "",
    bgColor: "#2c2c2c",
  });

  const onChangeHandler = (e) => {
    const { name, value } = e.target;
    setData((prev) => ({ ...prev, [name]: value }));
  };

  const runCategoryAiFill = async () => {
    if (!data.name.trim()) {
      toast.error("Enter a category name first");
      return;
    }
    setGeneratingAi(true);
    try {
      const response = await aiAutofillCategory(
        data.name.trim(),
        languageMeta?.aiName || "English"
      );
      const ai = response.data || {};
      const suggestedDescription = String(ai.suggestedDescription || "").trim();
      if (suggestedDescription) {
        setData((prev) => ({
          ...prev,
          description: prev.description?.trim() ? prev.description : suggestedDescription,
        }));
      }
      if (ai.generatedImageBase64 && ai.generatedImageMimeType) {
        const generatedFile = base64ToFile(
          ai.generatedImageBase64,
          ai.generatedImageMimeType,
          "category-image"
        );
        setimage(generatedFile);
        setImagePreview(URL.createObjectURL(generatedFile));
      }
      toast.success("AI description & illustration ready");
    } catch (error) {
      const reason = error.response?.data?.message || "AI suggestions are unavailable right now.";
      toast.error(reason);
    } finally {
      setGeneratingAi(false);
    }
  };

  const onSubmitHandler = async (e) => {
    e.preventDefault();
    setLoading(true);

    const formData = new FormData();
    formData.append("category", JSON.stringify(data));
    if (image) {
      formData.append("file", image);
    }

    try {
      const response = await addCategory(formData);
      if (response.status === 201 || response.status === 200) {
        setCategories([...categories, response.data]);
        toast.success("Category added");
        setData({
          name: "",
          description: "",
          bgColor: "#2c2c2c",
        });
        setimage(null);
        setImagePreview("");
      }
    } catch (error) {
      console.error(error);
      toast.error(error.response?.data?.message || "Error adding category");
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="mx-2 mt-2">
      <div className="row">
        <div className="card col-md-12 form-container">
          <div className="card-body">
            <form onSubmit={onSubmitHandler}>
              <div className="d-flex flex-wrap align-items-center gap-2 mb-3">
                <label htmlFor="image" className="form-label mb-0" style={{ cursor: "pointer" }}>
                  <img
                    src={imagePreview || assets.upload}
                    alt={imagePreview ? "Category image preview" : "Choose category image"}
                    width={56}
                    height={56}
                    className="rounded object-fit-cover border"
                  />
                </label>
                <input
                  type="file"
                  name="image"
                  id="image"
                  accept="image/*"
                  hidden
                  onChange={(e) => {
                    const file = e.target.files?.[0] || null;
                    setimage(file);
                    setImagePreview(file ? URL.createObjectURL(file) : "");
                  }}
                />
                <div className="flex-grow-1">
                  <div className="small fw-semibold">Category image <span className="text-muted">(optional)</span></div>
                </div>
                {imagePreview && (
                  <button
                    type="button"
                    className="btn btn-outline-secondary btn-sm"
                    onClick={() => {
                      setimage(null);
                      setImagePreview("");
                    }}
                  >
                    Clear
                  </button>
                )}
                <button type="button" className="btn btn-outline-primary btn-sm" onClick={runCategoryAiFill} disabled={generatingAi || loading || !data.name.trim()}>
                  <i className="bi bi-stars me-1"></i>{generatingAi ? "Auto-filling…" : "AI Auto-Fill"}
                </button>
              </div>

              <div className="mb-3">
                <label htmlFor="name" className="form-label">Name</label>
                <input
                  type="text"
                  name="name"
                  id="name"
                  className="form-control"
                  placeholder="Category Name"
                  onChange={onChangeHandler}
                  value={data.name}
                  required
                />
              </div>

              <div className="mb-3">
                <label htmlFor="description" className="form-label">Description</label>
                <textarea
                  rows="4"
                  name="description"
                  id="description"
                  className="form-control"
                  placeholder="Describe what belongs in this category (optional)"
                  onChange={onChangeHandler}
                  value={data.description}
                />
              </div>
              <div className="mb-3">
                <label htmlFor="bgcolor" className="form-label">Background color</label>
                <br />
                <input
                  type="color"
                  name="bgColor"
                  id="bgcolor"
                  onChange={onChangeHandler}
                  value={data.bgColor}
                />
              </div>
              <button type="submit" disabled={loading} className="btn btn-warning w-100">
                {loading ? "Saving..." : "Submit"}
              </button>
            </form>
          </div>
        </div>
      </div>
    </div>
  );
};

export default CategoryForm;
