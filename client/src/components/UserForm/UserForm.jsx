import { useState } from "react";
import toast from "react-hot-toast";
import { addUser } from "../../service/UserService";

const UserForm = ({ setUsers }) => {
  const [loading, setLoading] = useState(false);
  const [data, setData] = useState({
    name: "",
    email: "",
    password: "",
    role: "ROLE_USER",
  });

  const onchangeHandler = (e) => {
    const { name, value } = e.target;
    setData((prev) => ({ ...prev, [name]: value }));
  };

  const onSubmitHandler = async (e) => {
    e.preventDefault();
    setLoading(true);
    try {
      const response = await addUser(data);
      setUsers((prevUsers) => [...prevUsers, response.data]);
      toast.success("Employee added");
      setData({
        name: "",
        email: "",
        password: "",
        role: "ROLE_USER",
      });
    } catch (error) {
      console.error(error);
      toast.error(error.response?.data?.message || "Error adding user");
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="mx-2 mt-2">
      <div className="row">
        <div className="card col-md-12 form-container">
          <div className="card-body">
            <h5 className="mb-3">Add Employee & Assign Role</h5>
            <form onSubmit={onSubmitHandler}>
              <div className="mb-3">
                <label htmlFor="name" className="form-label">Name</label>
                <input
                  type="text"
                  name="name"
                  id="name"
                  className="form-control"
                  placeholder="Employee Name"
                  onChange={onchangeHandler}
                  value={data.name}
                  required
                />
              </div>
              <div className="mb-3">
                <label htmlFor="email" className="form-label">Email</label>
                <input
                  type="email"
                  name="email"
                  id="email"
                  className="form-control"
                  placeholder="employee@store.com"
                  onChange={onchangeHandler}
                  value={data.email}
                  required
                />
              </div>
              <div className="mb-3">
                <label htmlFor="password" className="form-label">Password</label>
                <input
                  type="password"
                  name="password"
                  id="password"
                  className="form-control"
                  placeholder="**********"
                  onChange={onchangeHandler}
                  value={data.password}
                  required
                />
              </div>
              <div className="mb-3">
                <label htmlFor="role" className="form-label">Role</label>
                <select
                  name="role"
                  id="role"
                  className="form-control"
                  value={data.role}
                  onChange={onchangeHandler}
                >
                  <option value="ROLE_USER">Cashier (ROLE_USER)</option>
                  <option value="ROLE_ADMIN">Admin (ROLE_ADMIN)</option>
                </select>
              </div>
              <button type="submit" className="btn btn-warning w-100" disabled={loading}>
                {loading ? "Saving..." : "Create Employee"}
              </button>
            </form>
          </div>
        </div>
      </div>
    </div>
  );
};

export default UserForm;
