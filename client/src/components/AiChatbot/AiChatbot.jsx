import { useContext, useEffect, useRef, useState } from "react";
import { useNavigate } from "react-router-dom";
import toast from "react-hot-toast";
import { AppContext } from "../../context/AppContext";
import { sendMultimodalChat } from "../../service/AiService";
import "./AiChatbot.css";

const SUGGESTED_PROMPT_KEYS = ["chat_prompt_top", "chat_prompt_restock", "chat_prompt_gst", "chat_prompt_bundles"];

const renderInlineMarkdown = (text) =>
  text.split(/(\*\*.+?\*\*|`.+?`)/g).filter(Boolean).map((part, index) => {
    if (part.startsWith("**") && part.endsWith("**")) {
      return <strong key={index}>{part.slice(2, -2)}</strong>;
    }
    if (part.startsWith("`") && part.endsWith("`")) {
      return <code key={index}>{part.slice(1, -1)}</code>;
    }
    return part;
  });

const AssistantAnswer = ({ text }) => {
  const blocks = [];
  let paragraph = [];
  let list = null;
  const flushParagraph = () => {
    if (paragraph.length) blocks.push({ type: "paragraph", lines: paragraph });
    paragraph = [];
  };
  const flushList = () => {
    if (list) blocks.push(list);
    list = null;
  };

  for (const rawLine of String(text || "").split(/\r?\n/)) {
    const line = rawLine.trim();
    if (!line) {
      flushParagraph();
      flushList();
      continue;
    }
    const heading = line.match(/^#{1,3}\s+(.+)$/) || line.match(/^\*\*(.+)\*\*$/);
    const unordered = line.match(/^[-*•]\s+(.+)$/);
    const ordered = line.match(/^\d+[.)]\s+(.+)$/);
    if (heading) {
      flushParagraph();
      flushList();
      blocks.push({ type: "heading", text: heading[1].replace(/\*\*/g, "") });
    } else if (unordered || ordered) {
      flushParagraph();
      const type = ordered ? "ordered" : "unordered";
      if (!list || list.type !== type) {
        flushList();
        list = { type, items: [] };
      }
      list.items.push((unordered || ordered)[1]);
    } else {
      flushList();
      paragraph.push(line);
    }
  }
  flushParagraph();
  flushList();

  return (
    <div className="ai-answer-content">
      {blocks.map((block, index) => {
        if (block.type === "heading") {
          return <h6 key={index}>{renderInlineMarkdown(block.text)}</h6>;
        }
        if (block.type === "ordered" || block.type === "unordered") {
          const ListTag = block.type === "ordered" ? "ol" : "ul";
          return <ListTag key={index}>{block.items.map((item, itemIndex) => <li key={itemIndex}>{renderInlineMarkdown(item)}</li>)}</ListTag>;
        }
        return <p key={index}>{renderInlineMarkdown(block.lines.join(" "))}</p>;
      })}
    </div>
  );
};

const formatForSpeech = (rawText) => {
  if (!rawText) return "";
  let text = String(rawText)
    // Strip markdown links [label](url) -> label
    .replace(/\[([^\]]+)\]\([^)]+\)/g, "$1")
    // Strip code blocks and inline backticks
    .replace(/```[\s\S]*?```/g, " ")
    .replace(/`([^`]*)`/g, "$1")
    // Strip markdown headings, bold/italic markers, blockquotes, and bullet symbols
    .replace(/^#{1,6}\s+/gm, "")
    .replace(/[*_~]+/g, "")
    .replace(/^\s*[-*•]+\s+/gm, "")
    .replace(/[•|]/g, ". ")
    .replace(/[—–]/g, ", ")
    // Remove numeric grouping commas (e.g. ₹10,58,527.20 -> 1058527.20 rupees) so TTS never says "comma"
    .replace(/₹\s*([0-9][0-9,]*\.?[0-9]*)/g, (_, num) => `${num.replace(/,/g, "")} rupees`)
    .replace(/(\d),(?=\d)/g, "$1")
    // Prevent standalone trailing punctuation from being spoken literally
    .replace(/\s*[,;]+\s*/g, ", ")
    .replace(/\r?\n+/g, ". ")
    .replace(/\.{2,}/g, ".")
    .replace(/\s*,\s*\./g, ".")
    .replace(/\s{2,}/g, " ")
    .trim();
  // Remove commas at start/end of clauses where some engines read "comma"
  text = text.replace(/,\s*$/g, "").replace(/^\s*,\s*/g, "");
  return text;
};

const splitSpeechChunks = (cleanText, maxLen = 175) => {
  if (!cleanText) return [];
  const sentences = cleanText
    .split(/(?<=[.!?।])\s+/)
    .map((s) => s.trim())
    .filter(Boolean);
  const chunks = [];
  for (const sentence of sentences) {
    if (sentence.length <= maxLen) {
      chunks.push(sentence);
      continue;
    }
    const parts = sentence.split(/,\s*/);
    let current = "";
    for (const part of parts) {
      const candidate = current ? `${current} ${part}` : part;
      if (candidate.length <= maxLen) {
        current = candidate;
      } else {
        if (current) chunks.push(current);
        if (part.length <= maxLen) {
          current = part;
        } else {
          for (let i = 0; i < part.length; i += maxLen) {
            chunks.push(part.slice(i, i + maxLen));
          }
          current = "";
        }
      }
    }
    if (current) chunks.push(current);
  }
  return chunks;
};

const pickVoiceForLocale = (locale) => {
  if (!("speechSynthesis" in window)) return null;
  const voices = window.speechSynthesis.getVoices() || [];
  if (!voices.length) return null;
  const target = (locale || "en-IN").toLowerCase();
  const base = target.split("-")[0];
  const score = (v) => {
    const lang = (v.lang || "").toLowerCase();
    const name = (v.name || "").toLowerCase();
    let s = 0;
    if (lang === target) s += 50;
    else if (lang.startsWith(base)) s += 25;
    if (name.includes("natural") || name.includes("google") || name.includes("online")) s += 12;
    if (v.localService) s += 3;
    return s;
  };
  const ranked = [...voices].sort((a, b) => score(b) - score(a));
  return score(ranked[0]) > 0 ? ranked[0] : null;
};

const AiChatbot = ({ compact = false }) => {
  const { language, languageMeta, t } = useContext(AppContext);
  const navigate = useNavigate();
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
  const [showSuggestions, setShowSuggestions] = useState(true);

  // Voice recognition & speech synthesis
  const [listening, setListening] = useState(false);
  const [voiceMode, setVoiceMode] = useState(false);
  const [voiceReplyEnabled, setVoiceReplyEnabled] = useState(false);
  const [isSpeaking, setIsSpeaking] = useState(false);
  const [speakingMsgIdx, setSpeakingMsgIdx] = useState(null);
  const [liveTranscript, setLiveTranscript] = useState("");
  const recognitionRef = useRef(null);
  const speechSessionRef = useRef(0);
  const mountedRef = useRef(true);
  const handleSendRef = useRef(null);
  const voiceModeRef = useRef(false);

  // Live Camera modal state
  const [cameraOpen, setCameraOpen] = useState(false);
  const videoRef = useRef(null);
  const streamRef = useRef(null);
  const fileInputRef = useRef(null);
  const chatThreadRef = useRef(null);

  const stopSpeech = () => {
    speechSessionRef.current += 1;
    if ("speechSynthesis" in window) {
      window.speechSynthesis.cancel();
    }
    if (mountedRef.current) {
      setIsSpeaking(false);
      setSpeakingMsgIdx(null);
    }
  };

  useEffect(() => {
    setMessages((prev) =>
      prev.map((m) => (m.isWelcome ? { ...m, text: t("chat_welcome") } : m))
    );
  }, [language, t]);

  useEffect(() => {
    voiceModeRef.current = voiceMode;
  }, [voiceMode]);

  useEffect(() => {
    if (messages.length <= 1 || !chatThreadRef.current) return;
    chatThreadRef.current.scrollTop = chatThreadRef.current.scrollHeight;
  }, [messages.length, sending, isSpeaking, liveTranscript]);

  useEffect(() => {
    mountedRef.current = true;
    const handlePageHide = () => {
      speechSessionRef.current += 1;
      if ("speechSynthesis" in window) window.speechSynthesis.cancel();
    };
    window.addEventListener("pagehide", handlePageHide);
    return () => {
      mountedRef.current = false;
      window.removeEventListener("pagehide", handlePageHide);
      speechSessionRef.current += 1;
      if ("speechSynthesis" in window) {
        window.speechSynthesis.cancel();
      }
      if (streamRef.current) {
        streamRef.current.getTracks().forEach((tr) => tr.stop());
      }
      if (recognitionRef.current) {
        try {
          recognitionRef.current.abort();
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

  const speakText = (text, msgIdx = null) => {
    if (!("speechSynthesis" in window) || !text) return;
    stopSpeech();
    const cleaned = formatForSpeech(text);
    const chunks = splitSpeechChunks(cleaned);
    if (chunks.length === 0) return;

    const session = speechSessionRef.current;
    const locale = languageMeta?.speechLocale || "en-IN";
    const voice = pickVoiceForLocale(locale);
    setIsSpeaking(true);
    setSpeakingMsgIdx(msgIdx);

    const speakChunk = (chunkIdx) => {
      if (!mountedRef.current || speechSessionRef.current !== session || chunkIdx >= chunks.length) {
        if (mountedRef.current && speechSessionRef.current === session) {
          setIsSpeaking(false);
          setSpeakingMsgIdx(null);
        }
        return;
      }
      const utter = new SpeechSynthesisUtterance(chunks[chunkIdx]);
      utter.lang = locale;
      if (voice) utter.voice = voice;
      utter.rate = 1.02;
      utter.pitch = 1.0;
      utter.onend = () => speakChunk(chunkIdx + 1);
      utter.onerror = () => {
        if (mountedRef.current && speechSessionRef.current === session) {
          setIsSpeaking(false);
          setSpeakingMsgIdx(null);
        }
      };
      window.speechSynthesis.speak(utter);
    };

    speakChunk(0);
  };

  const startListening = (autoSend = false) => {
    const SpeechRec = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (!SpeechRec) {
      toast.error("Voice recognition is not supported in this browser (try Chrome or Edge)");
      return;
    }
    stopSpeech();
    if (listening && recognitionRef.current) {
      recognitionRef.current.stop();
      setListening(false);
      setLiveTranscript("");
      return;
    }
    const recognition = new SpeechRec();
    recognition.lang = languageMeta?.speechLocale || "en-IN";
    recognition.interimResults = true;
    recognition.maxAlternatives = 1;
    let finalSpoken = "";
    recognition.onstart = () => {
      if (!mountedRef.current) return;
      setListening(true);
      setLiveTranscript("");
    };
    recognition.onresult = (event) => {
      if (!mountedRef.current) return;
      let interim = "";
      for (let i = event.resultIndex; i < event.results.length; i += 1) {
        const chunk = event.results[i][0]?.transcript || "";
        if (event.results[i].isFinal) {
          finalSpoken = `${finalSpoken} ${chunk}`.trim();
        } else {
          interim += chunk;
        }
      }
      setLiveTranscript((finalSpoken || interim).trim());
    };
    recognition.onerror = (event) => {
      if (!mountedRef.current) return;
      setListening(false);
      setLiveTranscript("");
      if (event.error !== "aborted" && event.error !== "no-speech") {
        toast.error(`Voice error: ${event.error}`);
      }
    };
    recognition.onend = () => {
      if (!mountedRef.current) return;
      setListening(false);
      const spoken = finalSpoken.trim();
      setLiveTranscript("");
      if (!spoken) return;
      if (autoSend || voiceModeRef.current) {
        handleSendRef.current?.(spoken, true);
      } else {
        setInput((prev) => (prev ? `${prev} ${spoken}` : spoken));
      }
    };
    recognitionRef.current = recognition;
    recognition.start();
  };

  const toggleVoiceInput = () => startListening(false);

  const toggleVoiceMode = () => {
    if (voiceMode) {
      setVoiceMode(false);
      setVoiceReplyEnabled(false);
      stopSpeech();
      if (listening && recognitionRef.current) {
        try {
          recognitionRef.current.stop();
        } catch {
          // ignore
        }
      }
      return;
    }
    setVoiceMode(true);
    setVoiceReplyEnabled(true);
    startListening(true);
  };

  const handleSend = async (customPrompt, spokenTrigger = false) => {
    if (sending) return;
    stopSpeech();
    const text = (customPrompt ?? input).trim();
    const fileToSend = attachedFile;
    const imgPreview = previewUrl;
    if (!text && !fileToSend) return;

    const historyText = messages
      .slice(-4)
      .map((m) => `${m.role === "user" ? "User" : "Assistant"}: ${m.text}`)
      .join("\n");

    const nextIdx = messages.length + 1;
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
    if (compact) setShowSuggestions(false);
    setSending(true);

    try {
      const res = await sendMultimodalChat(
        fileToSend,
        text,
        historyText,
        languageMeta?.aiName || "English"
      );
      if (!mountedRef.current) return;
      const reply = res.data?.answer || "No response generated.";
      const actions = Array.isArray(res.data?.actions) ? res.data.actions : [];
      setMessages((prev) => [...prev, { role: "assistant", text: reply, actions }]);
      if (voiceReplyEnabled || voiceModeRef.current || spokenTrigger) {
        speakText(reply, nextIdx);
      }
    } catch (error) {
      if (!mountedRef.current) return;
      const serverMsg = error.response?.data?.message;
      const errMsg = serverMsg || (!error.response || error.response?.status === 503 ? t("chat_ai_unavailable") : t("chat_ai_error"));
      toast.error(errMsg);
      setMessages((prev) => [...prev, { role: "assistant", text: errMsg, isError: true }]);
    } finally {
      if (mountedRef.current) setSending(false);
    }
  };

  useEffect(() => {
    handleSendRef.current = handleSend;
  });

  return (
    <div
      className={
        compact
          ? "d-flex flex-column h-100 px-1 pt-1"
          : "panel-card border border-info border-opacity-25 d-flex flex-column"
      }
      style={compact ? { minHeight: 0, overflow: "hidden" } : undefined}
    >
      <div className="d-flex flex-wrap justify-content-between align-items-center gap-2 mb-2" style={{ flexShrink: 0 }}>
        <h5 className="mb-0 text-white d-flex align-items-center gap-2">
          <i className="bi bi-robot text-warning"></i>
          <span>{t("chat_title")}</span>
        </h5>
        <div className="d-flex align-items-center gap-2">
          <span className="badge bg-info text-dark">
            🌐 {languageMeta?.nativeLabel || "English"}
          </span>
          {compact && messages.length > 1 && (
            <button
              type="button"
              className="btn btn-sm py-0 px-2 btn-outline-secondary text-light"
              onClick={() => setShowSuggestions((prev) => !prev)}
              title="Toggle suggested questions"
            >
              <i className={`bi ${showSuggestions ? "bi-chevron-up" : "bi-lightbulb"} me-1`}></i>
              {showSuggestions ? "Hide Ideas" : "Ideas"}
            </button>
          )}
          <button
            type="button"
            className={`btn btn-sm py-0 px-2 ${voiceMode ? "btn-warning text-dark fw-semibold" : "btn-outline-info text-info"}`}
            onClick={toggleVoiceMode}
            title="Hands-free Voice Assistant"
          >
            <i className="bi bi-soundwave me-1"></i>
            {voiceMode ? "Voice On" : "Voice Mode"}
          </button>
          <button
            type="button"
            className={`btn btn-sm py-0 px-2 ${voiceReplyEnabled ? "btn-info text-dark" : "btn-outline-secondary text-light"}`}
            onClick={() => {
              const next = !voiceReplyEnabled;
              setVoiceReplyEnabled(next);
              if (!next) stopSpeech();
            }}
            title="Auto-speak AI replies"
          >
            <i className={`bi ${voiceReplyEnabled ? "bi-volume-up-fill" : "bi-volume-mute"}`}></i>
          </button>
        </div>
      </div>

      {/* ChatGPT-style Live Voice Assistant Stage */}
      {(voiceMode || listening || isSpeaking) && (
        <div className={`ai-voice-stage mb-2 ${isSpeaking ? "speaking" : ""}`}>
          <button
            type="button"
            className={`ai-voice-orb ${listening ? "listening" : isSpeaking ? "speaking" : ""}`}
            onClick={() => {
              if (isSpeaking) stopSpeech();
              else startListening(true);
            }}
            title={isSpeaking ? "Stop speaking" : listening ? "Stop listening" : "Tap to speak"}
          >
            <i className={`bi ${isSpeaking ? "bi-stop-fill" : listening ? "bi-mic-fill" : "bi-soundwave"}`}></i>
          </button>
          <div className="flex-grow-1" style={{ minWidth: 0 }}>
            <div className="d-flex align-items-center gap-2 small fw-semibold text-white">
              <span>
                {listening
                  ? `Listening (${languageMeta?.nativeLabel || "English"})...`
                  : sending
                  ? "Thinking..."
                  : isSpeaking
                  ? "Speaking answer..."
                  : "Voice Assistant ready"}
              </span>
              {(listening || isSpeaking) && (
                <span className="ai-voice-bars text-warning" aria-hidden="true">
                  <i /><i /><i /><i />
                </span>
              )}
            </div>
            <div className="small text-light text-opacity-75 text-truncate">
              {liveTranscript
                ? `"${liveTranscript}"`
                : isSpeaking
                ? "Tap Stop anytime to pause audio"
                : listening
                ? "Speak your question naturally"
                : "Tap the circle to ask by voice"}
            </div>
          </div>
          <div className="d-flex gap-1">
            {isSpeaking && (
              <button type="button" className="btn btn-outline-warning btn-sm py-0 px-2" onClick={stopSpeech}>
                Stop
              </button>
            )}
            {voiceMode && (
              <button type="button" className="btn btn-outline-light btn-sm py-0 px-2" onClick={toggleVoiceMode}>
                End
              </button>
            )}
          </div>
        </div>
      )}

      {/* Quick Prompts */}
      {(!compact || showSuggestions) && (
        <div className={`ai-quick-prompts ${compact ? "compact" : ""} mb-2`} style={{ flexShrink: 0 }}>
          {SUGGESTED_PROMPT_KEYS.map((key) => (
            <button
              key={key}
              type="button"
              className="ai-prompt-chip"
              onClick={() => handleSend(t(key))}
              disabled={sending}
            >
              {t(key)}
            </button>
          ))}
        </div>
      )}

      {/* Chat Messages Thread */}
      <div
        ref={chatThreadRef}
        aria-busy={sending}
        className="ai-chat-thread mb-2 flex-grow-1"
        style={
          compact
            ? { flex: "1 1 auto", minHeight: 0, overflowY: "auto" }
            : { minHeight: "260px", maxHeight: "430px", overflowY: "auto" }
        }
      >
        {messages.map((msg, idx) => (
          <div
            key={idx}
            className={`d-flex ${msg.role === "user" ? "justify-content-end" : "justify-content-start"}`}
          >
            <div
              className={
                msg.role === "user"
                  ? "ai-msg-user"
                  : msg.isError
                  ? "ai-msg-error"
                  : "ai-msg-assistant"
              }
            >
              {msg.role === "assistant" && !msg.isError && (
                <div className="ai-msg-badge">
                  <i className="bi bi-stars"></i>
                  <span>{t("chat_title")}</span>
                </div>
              )}
              {msg.role === "assistant" && msg.isError && (
                <div className="d-flex align-items-center gap-1 fw-semibold mb-1">
                  <i className="bi bi-exclamation-circle-fill"></i>
                  <span>Assistant unavailable</span>
                </div>
              )}
              {msg.image && (
                <img
                  src={msg.image}
                  alt="Attachment"
                  className="rounded mb-2 d-block border border-light border-opacity-25"
                  style={{ maxHeight: "130px", maxWidth: "100%", objectFit: "cover" }}
                />
              )}
              {msg.role === "assistant" && !msg.isError ? (
                <AssistantAnswer text={msg.text} />
              ) : (
                <div className="ai-user-message">{msg.text}</div>
              )}
              {msg.role === "assistant" && !msg.isError && Array.isArray(msg.actions) && msg.actions.length > 0 && (
                <div className="d-flex flex-wrap gap-1 mt-2 mb-1">
                  {msg.actions.map((act, aIdx) => (
                    <button
                      key={`${act.route}-${aIdx}`}
                      type="button"
                      className="btn btn-outline-warning btn-sm py-0 px-2"
                      style={{ fontSize: "0.72rem" }}
                      onClick={() => navigate(act.route)}
                    >
                      <i className="bi bi-arrow-up-right-circle me-1"></i>
                      {act.label}
                    </button>
                  ))}
                </div>
              )}
              {msg.role === "assistant" && !msg.isError && (
                <button
                  type="button"
                  className="ai-listen-btn"
                  onClick={() => {
                    if (isSpeaking && speakingMsgIdx === idx) {
                      stopSpeech();
                    } else {
                      speakText(msg.text, idx);
                    }
                  }}
                >
                  {isSpeaking && speakingMsgIdx === idx ? (
                    <>
                      <span className="ai-voice-bars" aria-hidden="true"><i /><i /><i /></span>
                      <span>Stop</span>
                    </>
                  ) : (
                    <>
                      <i className="bi bi-volume-up"></i>
                      <span>{t("chat_listen").replace("{language}", languageMeta?.nativeLabel || "English")}</span>
                    </>
                  )}
                </button>
              )}
            </div>
          </div>
        ))}
        {sending && (
          <div className="ai-thinking-bubble" role="status" aria-live="polite">
            <span className="ai-thinking-icon"><i className="bi bi-stars" aria-hidden="true" /></span>
            <span>{t("chat_reviewing")}</span>
            <span className="ai-thinking-dots" aria-hidden="true"><i /><i /><i /></span>
          </div>
        )}
      </div>

      {/* Pending image/camera attachment preview */}
      {previewUrl && (
        <div className="d-flex align-items-center gap-2 bg-dark border border-warning rounded p-2 mb-2">
          <img src={previewUrl} alt="Preview" width={48} height={48} className="rounded object-fit-cover" />
          <div className="small text-warning flex-grow-1 text-truncate">
            {attachedFile?.name || t("chat_captured_photo")} {t("chat_photo_ready")}
          </div>
          <button type="button" className="btn btn-outline-danger btn-sm py-0" onClick={clearAttachment}>
            {t("chat_remove")}
          </button>
        </div>
      )}

      {/* Input Controls: Text + Voice + Image + Camera */}
      <div className="input-group input-group-sm" style={{ flexShrink: 0 }}>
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
