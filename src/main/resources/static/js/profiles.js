// The profiles this browser can open: id, access key, and the name and goal to tell them apart,
// kept in localStorage. The service has no listing and cannot show a key twice, so losing an entry
// here loses the profile.

import { read, readJson, write, writeJson } from './storage.js';

const PROFILES_KEY = 'waypoint.profiles';
const SELECTED_KEY = 'waypoint.learner';
const EXPLAINED_KEY = 'waypoint.key-explained';

const isProfile = (entry) =>
  [entry?.id, entry?.displayName, entry?.accessKey].every((part) => typeof part === 'string');

// Always read again, never cached: another tab may have added a profile in the meantime, and
// writing back an older list would drop its key for good.
/** @returns `[{ id, displayName, goalTitle, accessKey }]` in the order they were added */
export function storedProfiles() {
  const stored = readJson(PROFILES_KEY, []);
  return Array.isArray(stored) ? stored.filter(isProfile) : [];
}

/** What is kept of a LearnerView; `goalTitle` is null while there is no goal. */
const labels = ({ displayName, goal }) => ({ displayName, goalTitle: goal?.title ?? null });

/** Adds a learner's profile, or replaces the one with the same id in place. */
export function rememberProfile(learner, accessKey) {
  const profiles = storedProfiles();
  const entry = { id: learner.id, ...labels(learner), accessKey };
  const index = profiles.findIndex(({ id }) => id === learner.id);
  if (index < 0) profiles.push(entry);
  else profiles[index] = entry;
  writeJson(PROFILES_KEY, profiles);
}

/** Follows a change of name or goal; does nothing when another tab has forgotten the profile. */
export function refreshProfile(learner) {
  const profiles = storedProfiles().map((profile) =>
    profile.id === learner.id ? { ...profile, ...labels(learner) } : profile,
  );
  writeJson(PROFILES_KEY, profiles);
}

export function forgetProfile(id) {
  writeJson(
    PROFILES_KEY,
    storedProfiles().filter((profile) => profile.id !== id),
  );
  if (selectedProfileId() === id) write(SELECTED_KEY, null);
}

export const accessKeyOf = (id) =>
  storedProfiles().find((profile) => profile.id === id)?.accessKey ?? null;

/** The profile that was open last, so that a reload returns to it. */
export const selectedProfileId = () => read(SELECTED_KEY);
export const selectProfile = (id) => write(SELECTED_KEY, id);

/** Whether the learner has been told that their profile opens only with a key. */
export const isKeyExplained = () => read(EXPLAINED_KEY) !== null;
export const markKeyExplained = () => write(EXPLAINED_KEY, 'yes');

/** Calls back when another tab adds, changes or forgets a profile. */
export const onProfilesChangedElsewhere = (callback) =>
  addEventListener('storage', ({ key }) => {
    if (key === PROFILES_KEY || key === null) callback();
  });
