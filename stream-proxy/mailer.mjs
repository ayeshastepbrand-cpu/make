import net from "node:net";
import tls from "node:tls";

const DEFAULT_SMTP_TIMEOUT_MS = 10_000;

function stripCrlf(value) {
  return String(value || "").replace(/[\r\n]+/g, " ").trim();
}

function readSmtpReply(socket, timeoutMs) {
  return new Promise((resolve, reject) => {
    let buffer = "";
    const timer = setTimeout(() => {
      cleanup();
      reject(new Error("SMTP server response timed out."));
    }, timeoutMs);

    const onData = (chunk) => {
      buffer += chunk.toString("utf8");
      const lines = buffer.split(/\r?\n/);
      // Keep the trailing incomplete line in buffer
      buffer = lines.pop() ?? "";
      for (const line of lines) {
        // Final line of SMTP reply has space at index 3 (e.g. "250 OK")
        if (/^\d{3} /.test(line)) {
          cleanup();
          resolve({ code: Number.parseInt(line.slice(0, 3), 10), line });
          return;
        }
      }
    };
    const onError = (err) => {
      cleanup();
      reject(err);
    };
    const onClose = () => {
      cleanup();
      reject(new Error("SMTP connection closed unexpectedly."));
    };
    const cleanup = () => {
      clearTimeout(timer);
      socket.off("data", onData);
      socket.off("error", onError);
      socket.off("close", onClose);
    };

    socket.on("data", onData);
    socket.on("error", onError);
    socket.on("close", onClose);
  });
}

async function sendSmtpCommand(socket, command, expectedCodes, timeoutMs) {
  const replyPromise = readSmtpReply(socket, timeoutMs);
  socket.write(`${command}\r\n`, "utf8");
  const reply = await replyPromise;
  if (!expectedCodes.includes(reply.code)) {
    throw new Error(`SMTP error ${reply.code}`);
  }
  return reply;
}

function parseFromHeader(rawFrom, fallbackEmail) {
  const cleaned = stripCrlf(rawFrom);
  if (!cleaned) {
    const addr = stripCrlf(fallbackEmail);
    return { address: addr, header: addr ? `MakeMyTV Support <${addr}>` : "" };
  }
  const angleMatch = /^(.*?)<([^<>]+)>$/.exec(cleaned);
  if (angleMatch) {
    const display = angleMatch[1].trim().replace(/^"+|"+$/g, "").replace(/["\\]/g, "");
    const addr = angleMatch[2].trim();
    if (addr.includes("@")) {
      return {
        address: addr,
        header: display ? `"${display}" <${addr}>` : addr,
      };
    }
  }
  if (cleaned.includes("@")) {
    return {
      address: cleaned,
      header: `MakeMyTV Support <${cleaned}>`,
    };
  }
  const addr = stripCrlf(fallbackEmail);
  return { address: addr, header: addr ? `MakeMyTV Support <${addr}>` : "" };
}

export function loadSmtpConfigFromEnv(env = process.env) {
  const rawHost = typeof env.SMTP_HOST === "string" ? env.SMTP_HOST.trim() : "";
  const user = String(env.SMTP_USER || env.GMAIL_USER || "").trim().replace(/^["']|["']$/g, "");
  const isGmailUser = /@(gmail|googlemail)\.com$/i.test(user);
  // Auto-default to Gmail implicit TLS (465) when only a Gmail address + App Password are supplied.
  const host = rawHost || (isGmailUser ? "smtp.gmail.com" : "");
  const isGmailHost = /(^|\.)(gmail|googlemail)\.com$/i.test(host);
  const defaultPort = isGmailHost && !rawHost ? 465 : 587;
  const port = Number.parseInt(String(env.SMTP_PORT || defaultPort), 10) || defaultPort;
  const rawSecure = typeof env.SMTP_SECURE === "string" ? env.SMTP_SECURE.trim().toLowerCase() : "";
  const secure = rawSecure === "true" ? true : rawSecure === "false" ? false : port === 465;
  const rawPass = String(env.SMTP_PASS || env.GMAIL_APP_PASSWORD || "").trim();
  // Google displays 16-character App Passwords grouped with spaces; remove spaces/quotes so AUTH LOGIN succeeds.
  const pass = isGmailHost ? rawPass.replace(/^["']|["']$/g, "").replace(/\s+/g, "") : rawPass;
  const parsedFrom = parseFromHeader(env.SMTP_FROM, user);
  const configured = Boolean(host && user && pass && parsedFrom.address);
  return {
    host,
    port,
    secure,
    user,
    pass,
    from: parsedFrom.address,
    fromHeader: parsedFrom.header,
    configured,
  };
}

/**
 * Minimal zero-dependency SMTP client supporting implicit TLS (SMTP_SECURE=true / port 465)
 * and STARTTLS upgrade (SMTP_SECURE=false / port 587/25). All credentials stay server-side.
 */
export async function sendSmtpMail(smtpConfig, { to, subject, text, timeoutMs = DEFAULT_SMTP_TIMEOUT_MS }) {
  if (!smtpConfig || !smtpConfig.configured) {
    throw new Error("SMTP is not configured.");
  }
  const safeTo = stripCrlf(to);
  const safeFrom = stripCrlf(smtpConfig.from);
  const safeFromHeader = stripCrlf(smtpConfig.fromHeader) || `MakeMyTV Support <${safeFrom}>`;
  const safeSubject = stripCrlf(subject);
  if (!safeTo.includes("@") || !safeFrom.includes("@")) {
    throw new Error("Invalid email address.");
  }

  // Escape leading dots per RFC 5321 dot-stuffing.
  const bodyLines = String(text || "")
    .replace(/\r\n/g, "\n")
    .split("\n")
    .map((line) => (line.startsWith(".") ? `.${line}` : line))
    .join("\r\n");

  const useImplicitTls = typeof smtpConfig.secure === "boolean" ? smtpConfig.secure : smtpConfig.port === 465;
  let socket = await new Promise((resolve, reject) => {
    const onError = (err) => {
      clearTimeout(connectTimer);
      reject(err);
    };
    const s = useImplicitTls
      ? tls.connect({ host: smtpConfig.host, port: smtpConfig.port, servername: smtpConfig.host })
      : net.createConnection({ host: smtpConfig.host, port: smtpConfig.port });
    const connectTimer = setTimeout(() => {
      s.destroy(new Error("SMTP connection timed out."));
    }, timeoutMs);
    s.once("error", onError);
    s.once(useImplicitTls ? "secureConnect" : "connect", () => {
      clearTimeout(connectTimer);
      s.off("error", onError);
      resolve(s);
    });
  });

  try {
    const greeting = await readSmtpReply(socket, timeoutMs);
    if (greeting.code !== 220) {
      throw new Error(`Unexpected SMTP greeting ${greeting.code}`);
    }

    await sendSmtpCommand(socket, "EHLO makemytv.local", [250], timeoutMs);

    if (!useImplicitTls) {
      await sendSmtpCommand(socket, "STARTTLS", [220], timeoutMs);
      socket = await new Promise((resolve, reject) => {
        const secureSocket = tls.connect({
          socket,
          servername: smtpConfig.host,
        });
        secureSocket.once("error", reject);
        secureSocket.once("secureConnect", () => {
          secureSocket.off("error", reject);
          resolve(secureSocket);
        });
      });
      await sendSmtpCommand(socket, "EHLO makemytv.local", [250], timeoutMs);
    }

    await sendSmtpCommand(socket, "AUTH LOGIN", [334], timeoutMs);
    await sendSmtpCommand(socket, Buffer.from(smtpConfig.user, "utf8").toString("base64"), [334], timeoutMs);
    await sendSmtpCommand(socket, Buffer.from(smtpConfig.pass, "utf8").toString("base64"), [235], timeoutMs);

    await sendSmtpCommand(socket, `MAIL FROM:<${safeFrom}>`, [250], timeoutMs);
    await sendSmtpCommand(socket, `RCPT TO:<${safeTo}>`, [250, 251], timeoutMs);
    await sendSmtpCommand(socket, "DATA", [354], timeoutMs);

    const fromDomain = safeFrom.split("@")[1] || "makemytv.app";
    const messageId = `<${Date.now()}.${Math.random().toString(36).slice(2, 12)}@${fromDomain}>`;
    const encodedSubject = `=?UTF-8?B?${Buffer.from(safeSubject, "utf8").toString("base64")}?=`;
    const message = [
      `Date: ${new Date().toUTCString()}`,
      `Message-ID: ${messageId}`,
      `From: ${safeFromHeader}`,
      `To: <${safeTo}>`,
      `Subject: ${encodedSubject}`,
      "MIME-Version: 1.0",
      "Content-Type: text/plain; charset=utf-8",
      "Content-Transfer-Encoding: 8bit",
      "",
      bodyLines,
      ".",
    ].join("\r\n");

    await sendSmtpCommand(socket, message, [250], timeoutMs);
    await sendSmtpCommand(socket, "QUIT", [221], timeoutMs).catch(() => {});
  } finally {
    if (!socket.destroyed) socket.destroy();
  }
}
