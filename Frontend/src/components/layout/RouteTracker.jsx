// src/components/layout/RouteTracker.jsx
import { useEffect } from "react";
import { useLocation } from "react-router-dom";

/** Saves the current page path whenever it changes so the app can return to it after a reload. Renders nothing. */
export default function RouteTracker() {
  const location = useLocation();

  useEffect(() => {
    localStorage.setItem("lastPath", location.pathname);
  }, [location.pathname]);

  return null;
}
