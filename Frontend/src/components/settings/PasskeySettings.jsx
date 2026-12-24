// src/components/settings/PasskeySettings.jsx
import { useCallback, useEffect, useState } from "react";
import { KeyRound, Trash2, Copy, Download } from "lucide-react";

import { useTheme } from "../../context/ThemeContext";
import {
  listPasskeys,
  startPasskeyRegistration,
  finishPasskeyRegistration,
  removePasskey,
  regenerateRecoveryCodes,
} from "../../services/userService";
import {
  createPasskey,
  passkeyErrorMessage,
  passkeysSupported,
} from "../../services/webauthn";

import Button from "../ui/Button";
import InputField from "../ui/InputField";
import Modal from "../ui/Modal";
import PasswordField from "../ui/PasswordField";

/** Formats a date for display, or "never" when there is none. */
const formatDate = (iso) => (iso ? new Date(iso).toLocaleDateString() : "never");

/** Settings section for adding and removing passkeys and for creating recovery codes. */
export default function PasskeySettings() {
  const { choose } = useTheme();
  const supported = passkeysSupported();

  const [data, setData] = useState({ passkeys: [], recoveryCodesRemaining: 0 });
  const [loaded, setLoaded] = useState(false);
  const [dialog, setDialog] = useState(null); // { kind: "add" | "remove" | "regen", id?, nickname? }
  const [password, setPassword] = useState("");
  const [nickname, setNickname] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [codes, setCodes] = useState(null);
  const [copied, setCopied] = useState(false);

  /** Reloads the passkey list and the number of recovery codes left. */
  const refresh = useCallback(async () => {
    try {
      setData(await listPasskeys());
    } catch {
      setError("Could not load your passkeys.");
    } finally {
      setLoaded(true);
    }
  }, []);

  useEffect(() => {
    refresh();
  }, [refresh]);

  /** Closes the password dialog and clears what was typed. */
  const closeDialog = () => {
    setDialog(null);
    setPassword("");
    setNickname("");
    setError("");
  };

  /** Carries out the chosen action (add a passkey, remove one, or create recovery codes) after the password is entered. */
  const submit = async (e) => {
    e.preventDefault();
    if (!password || busy) return;
    setBusy(true);
    setError("");
    try {
      if (dialog.kind === "add") {
        const start = await startPasskeyRegistration(password);
        const credential = await createPasskey(start.options);
        const done = await finishPasskeyRegistration(start.ceremonyId, credential, nickname);
        if (done.recoveryCodes?.length) setCodes(done.recoveryCodes);
      } else if (dialog.kind === "remove") {
        await removePasskey(dialog.id, password);
      } else {
        const result = await regenerateRecoveryCodes(password);
        setCodes(result.recoveryCodes);
      }
      closeDialog();
      await refresh();
    } catch (err) {
      setError(passkeyErrorMessage(err));
    } finally {
      setBusy(false);
    }
  };

  /** Copies all recovery codes to the clipboard. */
  const copyCodes = async () => {
    try {
      await navigator.clipboard.writeText(codes.join("\n"));
      setCopied(true);
      setTimeout(() => setCopied(false), 2000);
    } catch {
      setError("Could not copy. Select the codes and copy them manually.");
    }
  };

  /** Saves the recovery codes as a text file. */
  const downloadCodes = () => {
    const blob = new Blob([codes.join("\n") + "\n"], { type: "text/plain" });
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = "securevault-recovery-codes.txt";
    link.click();
    URL.revokeObjectURL(url);
  };

  const muted = choose("text-gray-600", "text-gray-400");
  const heading = choose("text-gray-800", "text-gray-200");
  const primaryBtn =
    "px-4 py-2 rounded-lg font-semibold text-white bg-gradient-to-r from-green-500 to-blue-600 hover:from-green-600 hover:to-blue-700 disabled:opacity-50";
  const neutralBtn = `px-4 py-2 rounded-lg font-semibold ${choose(
    "bg-gray-200 hover:bg-gray-300 text-gray-900",
    "bg-gray-700 hover:bg-gray-600 text-gray-100"
  )}`;

  const dialogTitle = {
    add: "Add a passkey",
    remove: `Remove ${dialog?.nickname ?? "passkey"}?`,
    regen: "Create new recovery codes",
  }[dialog?.kind];

  return (
    <div className={`mt-8 p-6 rounded-xl shadow-sm max-w-xl space-y-4 ${choose("bg-white", "bg-gray-800")}`}>
      <div className="flex items-center justify-between gap-4">
        <h3 className={`font-medium ${heading}`}>Passkeys</h3>
        {supported && (
          <Button onClick={() => setDialog({ kind: "add" })} className={primaryBtn}>
            Add a passkey
          </Button>
        )}
      </div>

      <p className={`text-sm ${muted}`}>
        A passkey is a second step after your password: your fingerprint, face, screen lock or
        a security key. Someone who learns your password still cannot sign in without it.
      </p>

      {!supported && (
        <p className="text-sm text-red-600">
          This browser does not support passkeys. Try a current version of Chrome, Edge, Firefox or Safari.
        </p>
      )}

      {loaded && data.passkeys.length === 0 && (
        <p className={`text-sm ${muted}`}>No passkeys yet. Your account is protected by your password only.</p>
      )}

      <ul className="space-y-2">
        {data.passkeys.map((p) => (
          <li
            key={p.id}
            className={`flex items-center justify-between gap-3 rounded-lg px-4 py-3 ${choose("bg-gray-50", "bg-gray-700")}`}
          >
            <div className="flex items-center gap-3 min-w-0">
              <KeyRound className="w-5 h-5 shrink-0" />
              <div className="min-w-0">
                <p className={`font-medium truncate ${heading}`}>{p.nickname}</p>
                <p className={`text-xs ${muted}`}>
                  Added {formatDate(p.createdAt)} · last used {formatDate(p.lastUsedAt)}
                </p>
              </div>
            </div>
            <button
              type="button"
              aria-label={`Remove ${p.nickname}`}
              onClick={() => setDialog({ kind: "remove", id: p.id, nickname: p.nickname })}
              className={choose("text-red-600 hover:bg-red-50 p-1 rounded", "text-red-400 hover:bg-red-900/20 p-1 rounded")}
            >
              <Trash2 className="w-4 h-4" />
            </button>
          </li>
        ))}
      </ul>

      {data.passkeys.length > 0 && (
        <div className="flex items-center justify-between gap-4">
          <p className={`text-sm ${muted}`}>
            {data.recoveryCodesRemaining} recovery {data.recoveryCodesRemaining === 1 ? "code" : "codes"} left
          </p>
          <Button onClick={() => setDialog({ kind: "regen" })} className={neutralBtn}>
            New recovery codes
          </Button>
        </div>
      )}

      {error && !dialog && <p className="text-sm text-red-600">{error}</p>}

      {/* confirm with password */}
      <Modal isOpen={!!dialog} onClose={closeDialog} panelClass={choose("bg-white", "bg-gray-800")}>
        <form onSubmit={submit} className="space-y-4">
          <h2 className={`text-xl font-bold ${heading}`}>{dialogTitle}</h2>
          {dialog?.kind === "add" && (
            <InputField
              id="passkey-nickname"
              label="Name (for example, Work laptop)"
              icon={null}
              value={nickname}
              onChange={setNickname}
              placeholder="Passkey"
              autoComplete="off"
            />
          )}
          {dialog?.kind === "regen" && (
            <p className={`text-sm ${muted}`}>Your old recovery codes stop working as soon as you create new ones.</p>
          )}
          <PasswordField
            id="passkey-password"
            label="Confirm with your password"
            value={password}
            onChange={setPassword}
          />
          {error && <p className="text-sm text-red-600">{error}</p>}
          <div className="flex justify-end gap-3">
            <Button onClick={closeDialog} className={neutralBtn}>
              Cancel
            </Button>
            <Button type="submit" loading={busy} disabled={!password} className={primaryBtn}>
              {dialog?.kind === "remove" ? "Remove" : "Continue"}
            </Button>
          </div>
        </form>
      </Modal>

      {/* recovery codes, shown once */}
      <Modal
        isOpen={!!codes}
        onClose={() => {}}
        outsideClosable={false}
        panelClass={choose("bg-white", "bg-gray-800")}
      >
        <h2 className={`text-xl font-bold mb-2 ${heading}`}>Save your recovery codes</h2>
        <p className={`text-sm mb-4 ${muted}`}>
          Each code works once if you lose your passkey. They are shown only now. Store them
          somewhere safe, such as a password manager that is not this app.
        </p>
        <ul className={`grid grid-cols-2 gap-2 font-mono text-sm rounded-lg p-4 ${choose("bg-gray-50 text-gray-900", "bg-gray-700 text-gray-100")}`}>
          {codes?.map((code) => (
            <li key={code}>{code}</li>
          ))}
        </ul>
        <div className="flex flex-wrap gap-3 mt-4">
          <Button onClick={copyCodes} className={neutralBtn}>
            <Copy className="inline w-4 h-4 mr-1" />
            {copied ? "Copied" : "Copy"}
          </Button>
          <Button onClick={downloadCodes} className={neutralBtn}>
            <Download className="inline w-4 h-4 mr-1" />
            Download
          </Button>
          <Button onClick={() => setCodes(null)} className={`${primaryBtn} ml-auto`}>
            I have saved them
          </Button>
        </div>
      </Modal>
    </div>
  );
}
