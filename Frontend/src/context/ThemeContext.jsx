// src/context/ThemeContext.jsx
import { createContext, useContext, useEffect } from "react";
import useLocalStorage from "../hooks/useLocalStorage";

const ThemeContext = createContext(null);
/** Gives access to the current theme, the toggle, and choose(light, dark). */
export const useTheme = () => useContext(ThemeContext);

/** Provides the light or dark theme, a toggle, and choose(light, dark) to pick a value for the current theme. */
export default function ThemeProvider({ children }) {
  const [theme, setTheme] = useLocalStorage("theme", "light");
  /** Switches between the light and dark theme. */
  const toggle = () => setTheme((t) => (t === "light" ? "dark" : "light"));
  /** Returns the first value in the light theme and the second in the dark theme. */
  const choose = (light, dark) => (theme === "dark" ? dark : light);

  useEffect(() => {
    const root = document.documentElement;
    root.setAttribute("data-theme", theme);
    root.classList.toggle("dark", theme === "dark");
  }, [theme]);

  return (
    <ThemeContext.Provider value={{ theme, toggle, choose }}>
      {children}
    </ThemeContext.Provider>
  );
}
