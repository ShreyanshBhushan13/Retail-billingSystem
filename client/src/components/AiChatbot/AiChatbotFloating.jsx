import { useState } from "react";
import AiChatbot from "./AiChatbot";

const AiChatbotFloating = () => {
  const [open, setOpen] = useState(false);

  return (
    <div style={{ position: "fixed", bottom: "18px", right: "18px", zIndex: 1050 }}>
      {open && (
        <div
          className="card bg-dark border border-warning shadow-lg mb-2"
          style={{ width: "min(410px, calc(100vw - 28px))" }}
        >
          <div className="d-flex justify-content-between align-items-center px-3 py-2 border-bottom border-secondary">
            <span className="small fw-bold text-warning">
              <i className="bi bi-robot me-1"></i>
              Quick AI Assistant
            </span>
            <button
              type="button"
              className="btn-close btn-close-white btn-sm"
              onClick={() => setOpen(false)}
            ></button>
          </div>
          <div className="p-2">
            <AiChatbot compact />
          </div>
        </div>
      )}

      <div className="d-flex justify-content-end">
        <button
          type="button"
          className="btn btn-warning rounded-pill shadow fw-semibold px-3 py-2"
          onClick={() => setOpen((v) => !v)}
          title="Ask AI (Text, Voice, Image, Camera)"
        >
          <i className={`bi ${open ? "bi-x-lg" : "bi-stars"} me-1`}></i>
          {open ? "Close AI" : "AI Assistant"}
        </button>
      </div>
    </div>
  );
};

export default AiChatbotFloating;
