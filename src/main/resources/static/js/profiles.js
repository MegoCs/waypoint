// The profiles this browser can open: id, name and access key, kept in localStorage. The service
// has no listing and cannot show a key twice, so losing an entry here loses the profile.

const PROFILES_KEY = 'waypoint.profiles';
const SELECTED_KEY = 'waypoint.learner';
const EXPLAINED_KEY = 'waypoint.key-explained';

/** Used when the browser refuses storage, so that the page still works until it is closed. */
const fallback = new Map();

function read(key) {
  if (fallback.has(key)) return fallback.get(key);
  try {
    return localStorage.getItem(key);
  } catch {
    return null;
  }
}

/** Stores a value, or removes it when it is null. */
function write(key, value) {
  try {
    if (value === null) localStorage.removeItem(key);
    else localStorage.setItem(key, value);
  } catch {
    fallback.set(key, value);
  }
}

const isProfile = (entry) =>
  [entry?.id, entry?.displayName, entry?.accessKey].every((part) => typeof part === 'string');

// Always read again, never cached: another tab may have added a profile in the meantime, and
// writing back an older list would drop its key for good.
/** @returns `[{ id, displayName, accessKey }]` in the order they were added */
export function storedProfiles() {
  try {
    return JSON.parse(read(PROFILES_KEY) ?? '[]').filter(isProfile);
  } catch {
    return [];
  }
}

/** Adds a profile, or updates the one with the same id in place. */
export function rememberProfile({ id, displayName, accessKey }) {
  const profiles = storedProfiles();
  const entry = { id, displayName, accessKey };
  const index = profiles.findIndex((profile) => profile.id === id);
  if (index < 0) profiles.push(entry);
  else profiles[index] = entry;
  write(PROFILES_KEY, JSON.stringify(profiles));
}

/** Follows a change of name; does nothing when another tab has forgotten the profile. */
export function renameProfile(id, displayName) {
  const profiles = storedProfiles();
  const renamed = profiles.map((profile) =>
    profile.id === id ? { ...profile, displayName } : profile,
  );
  write(PROFILES_KEY, JSON.stringify(renamed));
}

export function forgetProfile(id) {
  write(PROFILES_KEY, JSON.stringify(storedProfiles().filter((profile) => profile.id !== id)));
  if (selectedProfileId() === id) write(SELECTED_KEY, null);
}

export const accessKeyOf = (id) =>
  storedProfiles().find((profile) => profile.id === id)?.accessKey ?? null;

/** The profile that was open last, so that a reload returns to it. */
export const selectedProfileId = () => read(SELECTED_KEY);
export const selectProfile = (id) => write(SELECTED_KEY, id);

/** False when the browser refused to store something, so the keys are gone once the page closes. */
export const isStorageKept = () => fallback.size === 0;

/** Whether the learner has been told that their profile opens only with a key. */
export const isKeyExplained = () => read(EXPLAINED_KEY) !== null;
export const markKeyExplained = () => write(EXPLAINED_KEY, 'yes');

/** Calls back when another tab adds, renames or forgets a profile. */
export const onProfilesChangedElsewhere = (callback) =>
  addEventListener('storage', ({ key }) => {
    if (key === PROFILES_KEY || key === null) callback();
  });
