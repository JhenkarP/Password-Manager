// src/hooks/useCopyToClipboard.jsx
import { useEffect, useRef, useState } from "react";

/** Returns [copied, copy]: copy(text) puts text on the clipboard and sets copied to true for 1.5 seconds. */
export default function useCopyToClipboard() {
  const [copied, setCopied] = useState(false);
  const timer = useRef(null);

  /** Copies text to the clipboard and marks it as copied for a moment. */
  const copy = async (text) => {
    try {
      await navigator.clipboard.writeText(text);
      setCopied(true);
      timer.current = setTimeout(() => setCopied(false), 1500);
    } catch {
      setCopied(false);
    }
  };

  useEffect(() => () => clearTimeout(timer.current), []);

  return [copied, copy];
}
