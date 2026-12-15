import { useEffect, useState } from "react";

const MOBILE_MEDIA_QUERY = "(max-width: 767.98px)";

const getMatches = () => {
  if (typeof window === "undefined" || typeof window.matchMedia !== "function") {
    return false;
  }
  return window.matchMedia(MOBILE_MEDIA_QUERY).matches;
};

export function useViewportMode() {
  const [isMobile, setIsMobile] = useState(getMatches);

  useEffect(() => {
    if (typeof window === "undefined" || typeof window.matchMedia !== "function") {
      return undefined;
    }
    const media = window.matchMedia(MOBILE_MEDIA_QUERY);
    const syncMode = (matches) => {
      setIsMobile(matches);
      if (typeof document !== "undefined") {
        document.documentElement.dataset.device = matches ? "mobile" : "desktop";
      }
    };
    syncMode(media.matches);
    const onChange = (event) => syncMode(event.matches);
    media.addEventListener("change", onChange);
    return () => media.removeEventListener("change", onChange);
  }, []);

  return { isMobile };
}
