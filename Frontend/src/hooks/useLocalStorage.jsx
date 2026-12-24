// src/hooks/useLocalStorage.js
import { useState, useEffect } from "react";

/** Works like useState, but keeps the value in the browser's local storage so it survives page reloads. */
export default function useLocalStorage(key, defaultValue) {
  const [value, setValue] = useState(() => {
    try {
      const saved = localStorage.getItem(key);
      return saved ? JSON.parse(saved) : defaultValue;
    } catch {
      return defaultValue;
    }
  });

  useEffect(() => {
    try {
      localStorage.setItem(key, JSON.stringify(value));
    } catch {
      /* ignore storage-full and private-browsing errors */
    }
  }, [key, value]);

  return [value, setValue];
}
