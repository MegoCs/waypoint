// localStorage that never throws: when the browser refuses it, values last until the page closes.

const fallback = new Map();

export function read(key) {
  if (fallback.has(key)) return fallback.get(key);
  try {
    return localStorage.getItem(key);
  } catch {
    return null;
  }
}

/** Stores a value, or removes it when it is null. */
export function write(key, value) {
  try {
    if (value === null) localStorage.removeItem(key);
    else localStorage.setItem(key, value);
    fallback.delete(key);
  } catch {
    fallback.set(key, value);
  }
}

/** Reads what `writeJson` stored; `otherwise` when there is nothing readable. */
export function readJson(key, otherwise) {
  try {
    return JSON.parse(read(key)) ?? otherwise;
  } catch {
    return otherwise;
  }
}

export const writeJson = (key, value) => write(key, JSON.stringify(value));

/** False once the browser has refused to store something. */
export const isStorageKept = () => fallback.size === 0;
