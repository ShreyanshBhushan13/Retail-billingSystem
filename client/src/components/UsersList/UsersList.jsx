import { useState } from "react";
import { deleteUser, updateUserRole } from "../../service/UserService";
import toast from "react-hot-toast";

const UsersList = ({ users, setUsers }) => {
  const [searchTerm, setSearchTerm] = useState("");

  const filteredUsers = users.filter(
    (user) =>
      user.name.toLowerCase().includes(searchTerm.toLowerCase()) ||
      user.email.toLowerCase().includes(searchTerm.toLowerCase())
  );

  const deleteByUserId = async (id) => {
    try {
      await deleteUser(id);
      setUsers((prevUsers) => prevUsers.filter((user) => user.userId !== id));
      toast.success("User deleted");
    } catch (e) {
      console.error(e);
      toast.error("Unable to delete user");
    }
  };

  const handleToggleRole = async (user) => {
    const nextRole = user.role === "ROLE_ADMIN" ? "ROLE_USER" : "ROLE_ADMIN";
    try {
      const res = await updateUserRole(user.userId, nextRole);
      setUsers((prev) => prev.map((u) => (u.userId === user.userId ? res.data : u)));
      toast.success(`${user.name} is now ${nextRole === "ROLE_ADMIN" ? "Admin" : "Cashier"}`);
    } catch (error) {
      toast.error(error.response?.data?.message || "Failed to update role");
    }
  };

  return (
    <div className="category-list-container" style={{ height: "100%", overflowY: "auto", overflowX: "hidden" }}>
      <div className="row pe-2">
        <div className="input-group mb-3">
          <input
            type="text"
            name="keyword"
            id="keyword"
            placeholder="Search by name or email"
            className="form-control"
            onChange={(e) => setSearchTerm(e.target.value)}
            value={searchTerm}
          />
          <span className="input-group-text bg-warning">
            <i className="bi bi-search"></i>
          </span>
        </div>
      </div>

      <div className="row g-3 pe-2">
        {filteredUsers.map((user) => (
          <div key={user.userId} className="col-12">
            <div className="card p-3 bg-dark">
              <div className="d-flex align-items-center justify-content-between flex-wrap gap-2">
                <div className="flex-grow-1">
                  <h5 className="mb-1 text-white">
                    {user.name}{" "}
                    <span className={`badge ms-2 ${user.role === "ROLE_ADMIN" ? "bg-warning text-dark" : "bg-info text-dark"}`}>
                      {user.role === "ROLE_ADMIN" ? "ADMIN" : "CASHIER"}
                    </span>
                  </h5>
                  <p className="mb-0 text-secondary">{user.email}</p>
                </div>
                <div className="d-flex gap-2">
                  <button
                    className="btn btn-outline-warning btn-sm"
                    onClick={() => handleToggleRole(user)}
                  >
                    {user.role === "ROLE_ADMIN" ? "Set Cashier" : "Set Admin"}
                  </button>
                  <button
                    className="btn btn-danger btn-sm"
                    onClick={() => deleteByUserId(user.userId)}
                  >
                    <i className="bi bi-trash"></i>
                  </button>
                </div>
              </div>
            </div>
          </div>
        ))}
      </div>
    </div>
  );
};

export default UsersList;
