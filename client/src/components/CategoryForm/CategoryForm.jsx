import { useContext, useState } from "react";
import { assets } from "../../assets/assets";
import toast from "react-hot-toast";
import { addCategory } from "../../service/CategoryService";
import { AppContext } from "../../context/AppContext";

const CategoryForm = () => {
  const { categories, setCategories } = useContext(AppContext);
  const [loading, setLoading] = useState(false);
  const [image, setimage] = useState(null);
  const [data, setData] = useState({
    name: "",
    description: "",
    bgColor: "#2c2c2c",
  });

  const onChangeHandler = (e) => {
    const { name, value } = e.target;
    setData((prev) => ({ ...prev, [name]: value }));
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
              <div className="d-flex align-items-center gap-2 mb-3">
                <label htmlFor="image" className="form-label mb-0" style={{ cursor: "pointer" }}>
                  <img
                    src={image ? URL.createObjectURL(image) : assets.upload}
                    alt=""
                    width={48}
                    className="rounded"
                  />
                </label>
                <input
                  type="file"
                  name="image"
                  id="image"
                  accept="image/*"
                  hidden
                  onChange={(e) => setimage(e.target.files[0])}
                />
                <div>
                  <div className="small fw-semibold">Category Photo (Optional)</div>
                  <div className="small text-muted">Auto-matches category icon if left blank</div>
                </div>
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
                  placeholder="Write content here.."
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
