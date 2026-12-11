import { useEffect, useRef, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import ItemForm from "../../components/ItemForm/ItemForm";
import ItemList from "../../components/ItemList/ItemList";
import AiInventoryTools from "../../components/AiInventoryTools/AiInventoryTools";
import InventoryReports from "./InventoryReports";
import "./ManageItems.css";

const MIN_SPLIT = 35;
const MAX_SPLIT = 70;

const ManageItems = () => {
  const [leftPanelShare, setLeftPanelShare] = useState(57);
  const [resizing, setResizing] = useState(false);
  const containerRef = useRef(null);
  const [searchParams] = useSearchParams();
  const showAiInventory = searchParams.get("view") === "ai";
  const showReports = searchParams.get("view") === "reports";

  useEffect(() => {
    if (!showAiInventory) return;
    document.getElementById("ai-inventory-tools")?.scrollIntoView({ block: "start" });
  }, [showAiInventory]);

  const resizePanels = (event) => {
    if (!resizing || !containerRef.current) return;
    const bounds = containerRef.current.getBoundingClientRect();
    const nextShare = ((event.clientX - bounds.left) / bounds.width) * 100;
    setLeftPanelShare(Math.max(MIN_SPLIT, Math.min(MAX_SPLIT, nextShare)));
  };

  const onResizeKeyDown = (event) => {
    if (event.key !== "ArrowLeft" && event.key !== "ArrowRight") return;
    event.preventDefault();
    const delta = event.key === "ArrowLeft" ? -2 : 2;
    setLeftPanelShare((current) => Math.max(MIN_SPLIT, Math.min(MAX_SPLIT, current + delta)));
  };

  if (showAiInventory) {
    return (
      <main className="ai-inventory-page text-light">
        <div className="ai-inventory-page-content">
          <Link to="/items" className="btn btn-outline-info btn-sm mb-3">
            <i className="bi bi-arrow-left me-2" aria-hidden="true"></i>Back to Items
          </Link>
          <AiInventoryTools />
        </div>
      </main>
    );
  }

  if (showReports) return <InventoryReports />;

  return (
    <div
      ref={containerRef}
      className={`items-container text-light ${resizing ? "is-resizing" : ""}`}
      style={{
        "--manage-left-panel": `${leftPanelShare}fr`,
        "--manage-right-panel": `${100 - leftPanelShare}fr`,
      }}
      onPointerMove={resizePanels}
      onPointerUp={() => setResizing(false)}
      onPointerCancel={() => setResizing(false)}
    >
      <div className="left-column">
        <ItemForm />
      </div>

      <div
        className="manage-panel-resizer"
        role="separator"
        aria-label="Resize Manage panels"
        aria-orientation="vertical"
        aria-valuemin={MIN_SPLIT}
        aria-valuemax={MAX_SPLIT}
        aria-valuenow={Math.round(leftPanelShare)}
        tabIndex={0}
        onKeyDown={onResizeKeyDown}
        onPointerDown={(event) => {
          event.currentTarget.setPointerCapture(event.pointerId);
          setResizing(true);
        }}
        onLostPointerCapture={() => setResizing(false)}
        title="Drag to resize the item form and inventory list"
      >
        <span className="manage-panel-resizer-grip" aria-hidden="true" />
      </div>

      <div className="right-column">
        <ItemList />
      </div>
    </div>
  );
};

export default ManageItems;
