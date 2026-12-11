export const base64ToFile = (base64, mimeType = "image/png", prefix = "ai-image") => {
  const bytes = Uint8Array.from(window.atob(base64), (char) => char.charCodeAt(0));
  const extension = mimeType.includes("jpeg") ? "jpg" : "png";
  return new File([bytes], `${prefix}-${Date.now()}.${extension}`, { type: mimeType });
};
