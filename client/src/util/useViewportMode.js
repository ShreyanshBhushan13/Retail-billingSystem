import { useEffect, useState } from "react";

const MOBILE_MEDIA_QUERY = "(max-width: 767.98px)";
const TABLET_MEDIA_QUERY = "(min-width: 768px) and (max-width: 1024.98px)";

const detectDeviceMode = () => {
  if (typeof window === "undefined" || typeof window.matchMedia !== "function") {
    return "desktop";
  }
  if (window.matchMedia(MOBILE_MEDIA_QUERY).matches) return "mobile";
  if (window.matchMedia(TABLET_MEDIA_QUERY).matches) return "tablet";
  return "desktop";
};

export function useViewportMode() {
  const [device, setDevice] = useState(detectDeviceMode);

  useEffect(() => {
    if (typeof window === "undefined" || typeof window.matchMedia !== "function") {
      return undefined;
    }
    const mobileQuery = window.matchMedia(MOBILE_MEDIA_QUERY);
    const tabletQuery = window.matchMedia(TABLET_MEDIA_QUERY);
    const syncMode = () => {
      const next = detectDeviceMode();
      setDevice(next);
      if (typeof document !== "undefined") {
        document.documentElement.dataset.device = next;
      }
    };
    syncMode();
    mobileQuery.addEventListener("change", syncMode);
    tabletQuery.addEventListener("change", syncMode);
    return () => {
      mobileQuery.removeEventListener("change", syncMode);
      tabletQuery.removeEventListener("change", syncMode);
    };
  }, []);

  return {
    device,
    isMobile: device === "mobile",
    isTablet: device === "tablet",
    isDesktop: device === "desktop",
  };
}
