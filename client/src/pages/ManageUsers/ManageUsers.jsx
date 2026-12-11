import { useContext, useEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import UsersList from '../../components/UsersList/UsersList';
import './ManageUsers.css'
import toast from 'react-hot-toast';
import {fetchUsers} from '../../service/UserService';
import { AppContext } from '../../context/AppContext';
import { getShopTypeLabel } from '../../util/shopTypes';
const ManageUsers = () =>{

      const { t, storeSettings } = useContext(AppContext);
      const tRef = useRef(t);
      tRef.current = t;
      const [users,setUsers]=useState([]);
      const [loading,setLoading]=useState(false);

      useEffect( ()=>{
         async function loadUsers() {
            try{
                  setLoading(true);
                  const response=await fetchUsers();
                  setUsers(response.data);
            }catch(error){
                  console.log(error);
                  toast.error(tRef.current("role_load_error"));
            }finally{
                  setLoading(false);
            }
         }
         loadUsers();
      },[]);

    return(
    <div className="users-page text-light">
      <div className="users-page-header w-100 px-3 pt-3 pb-3 d-flex flex-wrap justify-content-between align-items-center gap-2">
        <h2 className="h4 mb-0 d-flex align-items-center gap-2">
          <i className="bi bi-people text-warning" aria-hidden="true" />
          {t("role_title")}
        </h2>
        {storeSettings?.shopName && (
          <div className="d-flex align-items-center gap-2 flex-wrap">
            <span className="badge bg-info text-dark">{getShopTypeLabel(storeSettings.shopType)}</span>
            <span className="badge bg-dark border border-warning text-warning px-3 py-2">
              {storeSettings.shopName}
            </span>
            <Link to="/settings#store-recovery-section" className="btn btn-sm btn-outline-warning">
              <i className="bi bi-shield-lock me-1" aria-hidden="true" />
              {storeSettings.recoveryCodeConfigured ? "Recovery Code" : "Set Recovery Code"}
            </Link>
          </div>
        )}
      </div>
      <div className="users-container text-light">
      <div className="right-column">
            {loading ? <div className="p-3">{t("common_loading")}</div> : <UsersList users={users} setUsers={setUsers}/>}
      </div>
      </div>
    </div>
    )
}
export default ManageUsers;
