// src/context/AuthContext.jsx
import {
  createContext,
  useContext,
  useEffect,
  useState,
} from "react";
import { useNavigate, useLocation } from "react-router-dom";
import { setAuth, clearAuth, api } from "../services/api";
import {
  loginRequest,
  registerRequest,
  fetchRole,
  logoutRequest,
  passkeyLoginOptions,
  passkeyLoginVerify,
  recoveryLogin,
} from "../services/userService";
import { getPasskey, passkeyErrorMessage } from "../services/webauthn";

const AuthContext = createContext(null);
/** Gives access to the signed-in user and the login, register and logout actions. */
export const useAuth = () => useContext(AuthContext);

/** Keeps track of the signed-in user and provides login, register and logout to the rest of the app. */
export function AuthProvider({ children }) {
  const [user, setUser] = useState(null);
  const [loading, setLoading] = useState(true);
  const navigate = useNavigate();
  const location = useLocation();

  // When the page loads, restore a previous session by exchanging the refresh cookie for a new access token.
  useEffect(() => {
    const loggedInUser = localStorage.getItem("loggedInUser");
    const username = localStorage.getItem("username");

    if (loggedInUser !== "true" || !username) {
      setLoading(false);
      return;
    }

    (async () => {
      try {
        const res = await api.post("/api/user/refresh");
        const { token } = res.data;

        setAuth(token);

        const role = await fetchRole();
        setUser({ username, role, isAdmin: role === "ROLE_ADMIN" });

        const lastPath = localStorage.getItem("lastPath");
        if (location.pathname === "/login" || location.pathname === "/") {
          navigate(lastPath || "/dashboard", { replace: true });
        }
      } catch (err) {
        clearAuth();
        setUser(null);
      } finally {
        setLoading(false);
      }
    })();
  }, [navigate, location.pathname]);

  /** Stores the access token, remembers the username, and loads the user's role to finish signing in. */
  const startSession = async (token, username) => {
    setAuth(token);

    localStorage.setItem("loggedInUser", "true");
    localStorage.setItem("username", username);

    const role = await fetchRole();
    setUser({ username, role, isAdmin: role === "ROLE_ADMIN" });
  };

  /** Builds a failed result, with a "too many attempts" message when the server rate limited the request. */
  const failure = (err, fallback) => ({
    success: false,
    message:
      err.response?.status === 429
        ? "Too many attempts. Please try again later."
        : fallback,
  });

  /** Checks the password. Signs in, or reports that a passkey (second step) is needed. */
  const login = async (username, password) => {
    try {
      const res = await loginRequest(username, password);

      // Accounts with a passkey must prove the second factor before a session starts.
      if (res.mfaRequired) {
        return { success: false, mfaRequired: true, mfaToken: res.mfaToken, message: "" };
      }

      await startSession(res.token, username);
      return { success: true, message: "Logged in successfully" };
    } catch (err) {
      return failure(err, err.response?.status === 401 ? "Invalid credentials" : "Login failed");
    }
  };

  /** Second step: asks the browser for the passkey, has the server verify it, then signs in. */
  const loginWithPasskey = async (mfaToken, username) => {
    try {
      const options = await passkeyLoginOptions(mfaToken);
      const credential = await getPasskey(options);
      const res = await passkeyLoginVerify(mfaToken, credential);
      await startSession(res.token, username);
      return { success: true, message: "Logged in successfully" };
    } catch (err) {
      return failure(err, passkeyErrorMessage(err, "Passkey verification failed."));
    }
  };

  /** Second step for a lost passkey: signs in with a one-time recovery code. */
  const loginWithRecoveryCode = async (mfaToken, code, username) => {
    try {
      const res = await recoveryLogin(mfaToken, code);
      await startSession(res.token, username);
      return { success: true, message: "Logged in successfully" };
    } catch (err) {
      return failure(err, passkeyErrorMessage(err, "Recovery code was not accepted."));
    }
  };

  /** Creates an account and reports the server's message, such as why a password was rejected. */
  const register = async (username, password) => {
    try {
      const msg = await registerRequest(username, password);
      return { success: true, message: msg };
    } catch (err) {
      return {
        success: false,
        message: err.response?.data || "Registration failed",
      };
    }
  };

  /** Ends the session on the server, forgets the token locally, and returns to the login page. */
  const logout = async () => {
    try {
      await logoutRequest();
    } catch (e) {
      console.warn("Backend logout failed or already logged out");
    }

    clearAuth();
    setUser(null);
    localStorage.removeItem("lastPath");
    navigate("/login", { replace: true });
  };

  return (
    <AuthContext.Provider
      value={{
        user,
        setUser,
        loading,
        login,
        loginWithPasskey,
        loginWithRecoveryCode,
        register,
        logout,
      }}
    >
      {children}
    </AuthContext.Provider>
  );
}
