export function isSafeRedirect(url) {
  if (typeof url !== "string" || url.length === 0 || url.length > 2048) {
    return false;
  }
  try {
    const parsed = new URL(url);
    return (
      (parsed.protocol === "http:" || parsed.protocol === "https:") &&
      parsed.username === "" &&
      parsed.password === ""
    );
  } catch {
    return false;
  }
}

export function redirectTo(url) {
  if (isSafeRedirect(url)) {
    window.location.assign(url);
  }
}
