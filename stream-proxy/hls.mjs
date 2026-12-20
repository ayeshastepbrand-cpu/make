export function isHlsPlaylist(contentTypeHeader, pathname = "") {
  const mime = typeof contentTypeHeader === "string"
    ? contentTypeHeader.split(";")[0].trim().toLowerCase()
    : "";
  if (
    mime === "application/vnd.apple.mpegurl" ||
    mime === "application/x-mpegurl" ||
    mime === "audio/mpegurl" ||
    mime === "audio/x-mpegurl"
  ) {
    return true;
  }
  return pathname.toLowerCase().endsWith(".m3u8");
}

function resolveHttpUri(rawRef, baseUrl) {
  try {
    const resolved = new URL(rawRef, baseUrl);
    if (resolved.protocol !== "http:" && resolved.protocol !== "https:") {
      return null;
    }
    return resolved.toString();
  } catch {
    return null;
  }
}

/**
 * Rewrites every relative/absolute segment, variant playlist, and tag URI="..."
 * inside an HLS (.m3u8) manifest so the client only receives masked proxy links.
 */
export function rewriteHlsManifest(manifestText, baseUrl, buildMaskedUrl) {
  const lines = manifestText.split(/\r?\n/);
  return lines
    .map((line) => {
      const trimmed = line.trim();
      if (!trimmed) return line;
      if (trimmed.startsWith("#")) {
        return line.replace(/URI="([^"]+)"/g, (full, rawRef) => {
          const resolved = resolveHttpUri(rawRef.trim(), baseUrl);
          if (!resolved) return full;
          return `URI="${buildMaskedUrl(resolved)}"`;
        });
      }
      const resolved = resolveHttpUri(trimmed, baseUrl);
      if (!resolved) return line;
      return buildMaskedUrl(resolved);
    })
    .join("\n");
}
