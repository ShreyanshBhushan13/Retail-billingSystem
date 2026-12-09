import { useContext, useEffect, useRef, useState } from "react";
import toast from "react-hot-toast";
import { AppContext } from "../../context/AppContext";
import { sendMultimodalChat } from "../../service/AiService";

const SUGGESTED_PROMPTS = [
  "What are my top selling products and why?",
  "Which items need urgent restocking?",
  "What is standard GST slab on packaged snacks in India?",
  "Suggest 3 weekend bundle offers to boost store revenue",
];

const AiChatbot = ({ aiConfigured = true, compact = false }) => {
  const { language, languageMeta, t } = useContext(AppContext);
  const [messages, setMessages] = useState([
    {
      role: "assistant",
      text: t("chat_welcome"),
      isWelcome: true,
    },
  ]);
  const [input, setInput] = useState("");
  const [attachedFile, setAttachedFile] = useState(null);
  const [previewUrl, setPreviewUrl] = useState("");
  const [sending, setSending] = useState(false);

  // Voice recognition & speech synthesis
  const [listening, setListening] = useState(false);
  const [voiceReplyEnabled, setVoiceReplyEnabled] = useState(false);
  const recognitionRef = useRef(null);

  // Live Camera modal state
  const [cameraOpen, setCameraOpen] = useState(false);
  const videoRef = useRef(null);
  const streamRef = useRef(null);
  const fileInputRef = useRef(null);
  const chatEndRef = useRef(null);

  useEffect(() => {
    setMessages((prev) =>
      prev.map((m) => (m.isWelcome ? { ...m, text: t("chat_welcome") } : m))
    );
  }, [language, t]);

  useEffect(() => {
    chatEndRef.current?.scrollIntoView({ behavior: "smooth" });
  }, [messages]);

  useEffect(() => {
    return () => {
      if (streamRef.current) {
        streamRef.current.getTracks().forEach((t) => t.stop());
      }
      if (recognitionRef.current) {
        try {
          recognitionRef.current.stop();
        } catch {
          // ignore
        }
      }
    };
  }, []);

  const stopCamera = () => {
    if (streamRef.current) {
      streamRef.current.getTracks().forEach((t) => t.stop());
      streamRef.current = null;
    }
    setCameraOpen(false);
  };

  const openCamera = async () => {
    if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
      toast.error("Camera API not supported in this browser");
      return;
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        video: { facingMode: "environment" },
        audio: false,
      });
      streamRef.current = stream;
      setCameraOpen(true);
      setTimeout(() => {
        if (videoRef.current) {
          videoRef.current.srcObject = stream;
        }
      }, 60);
    } catch (err) {
      toast.error(err?.message || "Unable to access camera (check browser permissions)");
    }
  };

  const captureCameraFrame = () => {
    const video = videoRef.current;
    if (!video || !video.videoWidth) {
      toast.error("Camera feed not ready yet");
      return;
    }
    const canvas = document.createElement("canvas");
    canvas.width = video.videoWidth;
    canvas.height = video.videoHeight;
    const ctx = canvas.getContext("2d");
    ctx.drawImage(video, 0, 0, canvas.width, canvas.height);
    canvas.toBlob(
      (blob) => {
        if (!blob) {
          toast.error("Failed to capture image");
          return;
        }
        const file = new File([blob], `camera-${Date.now()}.png`, { type: "image/png" });
        setAttachedFile(file);
        setPreviewUrl(URL.createObjectURL(blob));
        stopCamera();
        toast.success("Camera photo attached — type or speak your question!");
      },
      "image/png"
    );
  };

  const handleFilePick = (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    setAttachedFile(file);
    setPreviewUrl(URL.createObjectURL(file));
    e.target.value = "";
  };

  const clearAttachment = () => {
    setAttachedFile(null);
    setPreviewUrl("");
  };

  const toggleVoiceInput = () => {
    const SpeechRec = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (!SpeechRec) {
      toast.error("Voice recognition is not supported in this browser (try Chrome or Edge)");
      return;
    }
    if (listening && recognitionRef.current) {
      recognitionRef.current.stop();
      setListening(false);
      return;
    }
    const recognition = new SpeechRec();
    recognition.lang = languageMeta?.speechLocale || "en-IN";
    recognition.interimResults = false;
    recognition.maxAlternatives = 1;
    recognition.onstart = () => setListening(true);
    recognition.onresult = (event) => {
      const transcript = event.results?.[0]?.[0]?.transcript || "";
      if (transcript) {
        setInput((prev) => (prev ? `${prev} ${transcript}` : transcript));
        toast.success(`Voice captured (${languageMeta?.nativeLabel || "EN"})`);
      }
    };
    recognition.onerror = (event) => {
      setListening(false);
      toast.error(`Voice error: ${event.error}`);
    };
    recognition.onend = () => setListening(false);
    recognitionRef.current = recognition;
    recognition.start();
  };

  const speakText = (text) => {
    if (!("speechSynthesis" in window) || !text) return;
    window.speechSynthesis.cancel();
    const utter = new SpeechSynthesisUtterance(text.slice(0, 500));
    utter.lang = languageMeta?.speechLocale || "en-IN";
    window.speechSynthesis.speak(utter);
  };

  const handleSend = async (customPrompt) => {
    const text = (customPrompt ?? input).trim();
    const fileToSend = attachedFile;
    const imgPreview = previewUrl;
    if (!text && !fileToSend) return;

    const historyText = messages
      .slice(-4)
      .map((m) => `${m.role === "user" ? "User" : "Assistant"}: ${m.text}`)
      .join("\n");

    setMessages((prev) => [
      ...prev,
      {
        role: "user",
        text: text || (fileToSend ? "Analyze this image" : ""),
        image: imgPreview || null,
      },
    ]);

    if (!customPrompt) setInput("");
    clearAttachment();
    setSending(true);

    try {
      const res = await sendMultimodalChat(
        fileToSend,
        text,
        historyText,
        languageMeta?.aiName || "English"
      );
      const reply = res.data?.answer || "No response generated.";
      setMessages((prev) => [...prev, { role: "assistant", text: reply }]);
      if (voiceReplyEnabled) {
        speakText(reply);
      }
    } catch (error) {
      const errMsg = error.response?.data?.message || "Failed to reach Gemini AI";
      toast.error(errMsg);
      setMessages((prev) => [...prev, { role: "assistant", text: `Error: ${errMsg}` }]);
    } finally {
      setSending(false);
    }
  };

  return (
    <div className="panel-card border border-info border-opacity-25 d-flex flex-column">
      <div className="d-flex flex-wrap justify-content-between align-items-center gap-2 mb-2">
        <h5 className="mb-0 text-white d-flex align-items-center gap-2">
          <i className="bi bi-robot text-warning"></i>
          <span>{t("chat_title")}</span>
        </h5>
        <div className="d-flex align-items-center gap-2">
          <span className="badge bg-info text-dark">
            🌐 {languageMeta?.nativeLabel || "English"}
          </span>
          <button
            type="button"
            className={`btn btn-sm py-0 px-2 ${voiceReplyEnabled ? "btn-info text-dark" : "btn-outline-secondary text-light"}`}
            onClick={() => {
              const next = !voiceReplyEnabled;
              setVoiceReplyEnabled(next);
              if (!next && "speechSynthesis" in window) window.speechSynthesis.cancel();
            }}
            title="Toggle spoken AI answers"
          >
            <i className={`bi ${voiceReplyEnabled ? "bi-volume-up-fill" : "bi-volume-mute"}`}></i>
          </button>
          <span
            className={`badge ${aiConfigured ? "bg-success" : "bg-secondary"}`}
            title={aiConfigured ? "An AI key is set on the server" : "AI setup is needed on the server"}
          >
            {aiConfigured ? "AI key set" : "Setup needed"}
          </span>
        </div>
      </div>

      {/* Quick Prompts */}
      <div className="d-flex flex-wrap gap-1 mb-2">
        {SUGGESTED_PROMPTS.map((q) => (
          <button
            key={q}
            type="button"
            className="btn btn-outline-light btn-sm py-0 px-2"
            style={{ fontSize: "0.73rem" }}
            onClick={() => handleSend(q)}
            disabled={sending}
          >
            {q}
          </button>
        ))}
      </div>

      {/* Chat Messages Thread */}
      <div
        className="bg-dark border border-secondary rounded p-2 mb-2 flex-grow-1"
        style={{
          minHeight: compact ? "190px" : "220px",
          maxHeight: compact ? "260px" : "300px",
          overflowY: "auto",
        }}
      >
        {messages.map((msg, idx) => (
          <div
            key={idx}
            className={`d-flex mb-2 ${msg.role === "user" ? "justify-content-end" : "justify-content-start"}`}
          >
            <div
              className={`rounded px-3 py-2 small ${
                msg.role === "user"
                  ? "bg-primary text-white"
                  : "bg-secondary bg-opacity-25 text-light border border-secondary"
              }`}
              style={{ maxWidth: "85%", whiteSpace: "pre-wrap" }}
            >
              {msg.image && (
                <img
                  src={msg.image}
                  alt="Attachment"
                  className="rounded mb-2 d-block border border-light border-opacity-25"
                  style={{ maxHeight: "130px", maxWidth: "100%", objectFit: "cover" }}
                />
              )}
              <div>{msg.text}</div>
              {msg.role === "assistant" && (
                <button
                  type="button"
                  className="btn btn-link btn-sm p-0 mt-1 text-info text-decoration-none"
                  style={{ fontSize: "0.72rem" }}
                  onClick={() => speakText(msg.text)}
                >
                  <i className="bi bi-volume-up me-1"></i>Listen ({languageMeta?.nativeLabel})
                </button>
              )}
            </div>
          </div>
        ))}
        {sending && (
          <div className="small text-info ps-1">
            <span className="spinner-border spinner-border-sm me-2"></span>
            Gemini is replying in {languageMeta?.aiName || "English"}...
          </div>
        )}
        <div ref={chatEndRef} />
      </div>

      {/* Pending image/camera attachment preview */}
      {previewUrl && (
        <div className="d-flex align-items-center gap-2 bg-dark border border-warning rounded p-2 mb-2">
          <img src={previewUrl} alt="Preview" width={48} height={48} className="rounded object-fit-cover" />
          <div className="small text-warning flex-grow-1 text-truncate">
            {attachedFile?.name || "Captured photo"} ready to send
          </div>
          <button type="button" className="btn btn-outline-danger btn-sm py-0" onClick={clearAttachment}>
            Remove
          </button>
        </div>
      )}

      {/* Input Controls: Text + Voice + Image + Camera */}
      <div className="input-group input-group-sm">
        <button
          type="button"
          className={`btn ${listening ? "btn-danger" : "btn-outline-light"}`}
          onClick={toggleVoiceInput}
          title={`Speak in ${languageMeta?.nativeLabel || "English"}`}
        >
          <i className={`bi ${listening ? "bi-mic-fill" : "bi-mic"}`}></i>
        </button>

        <button
          type="button"
          className="btn btn-outline-info"
          onClick={() => fileInputRef.current?.click()}
          title="Upload Image & Ask"
        >
          <i className="bi bi-image"></i>
        </button>
        <input
          ref={fileInputRef}
          type="file"
          accept="image/*"
          hidden
          onChange={handleFilePick}
        />

        <button
          type="button"
          className="btn btn-outline-warning"
          onClick={openCamera}
          title="Open Camera & Ask"
        >
          <i className="bi bi-camera"></i>
        </button>

        <input
          type="text"
          className="form-control bg-dark text-light border-secondary"
          placeholder={
            listening
              ? `Listening (${languageMeta?.nativeLabel || "EN"})... speak now`
              : t("chat_placeholder")
          }
          value={input}
          onChange={(e) => setInput(e.target.value)}
          onKeyDown={(e) => e.key === "Enter" && handleSend()}
        />

        <button
          type="button"
          className="btn btn-warning fw-semibold"
          onClick={() => handleSend()}
          disabled={sending || (!input.trim() && !attachedFile)}
        >
          {sending ? "..." : t("chat_send")}
        </button>
      </div>

      {/* Live Camera Capture Modal */}
      {cameraOpen && (
        <div className="receipt-popup-overlay text-dark" style={{ zIndex: 1080 }}>
          <div className="receipt-popup" style={{ maxWidth: "460px" }}>
            <div className="d-flex justify-content-between align-items-center mb-2">
              <h5 className="mb-0">
                <i className="bi bi-camera-video text-primary me-2"></i>
                Camera Question Capture
              </h5>
              <button type="button" className="btn-close" onClick={stopCamera}></button>
            </div>
            <div className="bg-dark rounded overflow-hidden mb-3 text-center">
              <video
                ref={videoRef}
                autoPlay
                playsInline
                muted
                style={{ width: "100%", maxHeight: "280px", objectFit: "cover" }}
              />
            </div>
            <div className="d-flex gap-2">
              <button type="button" className="btn btn-primary flex-grow-1" onClick={captureCameraFrame}>
                <i className="bi bi-camera me-1"></i>Capture Photo &amp; Attach
              </button>
              <button type="button" className="btn btn-outline-secondary" onClick={stopCamera}>
                Cancel
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

export default AiChatbot;
