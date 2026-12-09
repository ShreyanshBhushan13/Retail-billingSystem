import ItemForm from '../../components/ItemForm/ItemForm';
import ItemList from '../../components/ItemList/ItemList';
import AiInventoryTools from '../../components/AiInventoryTools/AiInventoryTools';
import './ManageItems.css';

const ManageItems = () =>{
    return(
        <div className="items-container text-light">
        
      <div className="left-column">
                <AiInventoryTools />
                <ItemForm/>
      </div>

      <div className="right-column">
              <ItemList/>
      </div>

    </div>
    )
}
export default ManageItems;
