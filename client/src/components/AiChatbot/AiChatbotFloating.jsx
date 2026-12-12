import { useState } from "react";
import { useLocation } from "react-router-dom";
import AiChatbot from "./AiChatbot";

const AiChatbotFloating = () => {
  const [open, setOpen] = useState(false);
  const [expanded, setExpanded] = useState(false);
  const isPosPage = useLocation().pathname === "/explore";

  const closeAssistant = () => {
    if ("speechSynthesis" in window) {
      window.speechSynthesis.cancel();
    }
    setOpen(false);
  };

  return (
    <div
      style={{
        position: "fixed",
        bottom: "16px",
        right: isPosPage ? "auto" : "16px",
        left: isPosPage ? "16px" : "auto",
        zIndex: 1050,
        maxWidth: "calc(100vw - 24px)",
        maxHeight: "calc(100vh - 76px)",
        display: "flex",
        flexDirection: "column",
        alignItems: isPosPage ? "flex-start" : "flex-end",
      }}
    >
      {open && (
        <div
          className="card bg-dark border border-warning shadow-lg mb-2"
          style={{
            width: expanded ? "min(880px, calc(100vw - 32px))" : "min(500px, calc(100vw - 24px))",
            height: expanded ? "calc(100vh - 90px)" : "min(620px, calc(100vh - 96px))",
            display: "flex",
            flexDirection: "column",
            overflow: "hidden",
            borderRadius: "16px",
            transition: "width 0.18s ease, height 0.18s ease",
          }}
        >
          <div
            className="d-flex justify-content-between align-items-center px-3 py-2 border-bottom border-secondary"
            style={{ flexShrink: 0 }}
          >
            <span className="small fw-bold text-warning">
              <i className="bi bi-robot me-1"></i>
              Quick AI Assistant
            </span>
            <div className="d-flex align-items-center gap-2">
              <button
                type="button"
                className="btn btn-outline-light btn-sm py-0 px-2 border-secondary"
                onClick={() => setExpanded((prev) => !prev)}
                title={expanded ? "Restore smaller view" : "Expand for easier reading"}
                aria-label={expanded ? "Restore smaller view" : "Expand AI Assistant"}
              >
                <i className={`bi ${expanded ? "bi-arrows-angle-contract" : "bi-arrows-angle-expand"}`}></i>
              </button>
              <button
                type="button"
                className="btn-close btn-close-white btn-sm"
                onClick={closeAssistant}
                aria-label="Close AI Assistant"
              ></button>
            </div>
          </div>
          <div
            className={expanded ? "p-3" : "p-2"}
            style={{
              flex: "1 1 auto",
              minHeight: 0,
              display: "flex",
              flexDirection: "column",
              overflow: "hidden",
            }}
          >
            <AiChatbot compact={!expanded} />
          </div>
        </div>
      )}

      <div className={`d-flex ${isPosPage ? "justify-content-start" : "justify-content-end"}`} style={{ flexShrink: 0 }}>
        <button
          type="button"
          className="btn btn-warning rounded-pill shadow fw-semibold px-3 py-2"
          onClick={() => (open ? closeAssistant() : setOpen(true))}
          title="Ask AI Assistant"
        >
          <i className={`bi ${open ? "bi-x-lg" : "bi-stars"} me-1`}></i>
          {open ? "Close AI" : "AI Assistant"}
        </button>
      </div>
    </div>
  );
};

export default AiChatbotFloating;
