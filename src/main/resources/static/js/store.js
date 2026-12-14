// The page's state: one frozen snapshot, replaced as a whole. Views read it and redraw when a part
// they depend on is replaced; only actions.js writes it.

export const INITIAL_STATE = {
  /** Reference data: the skill graph and the goal templates. */
  skills: [],
  templates: [],
  /** The profiles this browser has a key for: [{ id, displayName, goalTitle, accessKey }]. */
  profiles: [],
  /** A stored profile the service would not open, { id, displayName, status }, or null. */
  refused: null,
  /** Whether the learner has been told that a profile opens only with its key. */
  keyExplained: true,
  /** The selected learner (LearnerView) with their gap and path; null when there is none. */
  learner: null,
  gap: null,
  path: null,
  /**
   * The last request to the LLM coach, by learner id, because it outlives a change of learner:
   * { startedAt, stepIds } while it runs, with isFollowed when another page sent it, such as this
   * one before a reload; then { notice: { text, fallback } } if there is something to say about it.
   */
  coaching: {},
  agent: null,
  /** Which panel is open: 'gap', 'path' or 'progress'. */
  tab: 'gap',
  creating: false,
  /** The action in flight, { label, usesAgent, startedAt }, or null. At most one runs at a time. */
  busy: null,
  /** The outcome of the last action: { text, linkToChanges }, or null. */
  message: null,
  /** The last failure: { detail, fieldErrors, retry }, or null. */
  error: null,
};

export function createStore(initial = INITIAL_STATE) {
  let state = Object.freeze({ ...initial });
  const listeners = new Set();
  return {
    get state() {
      return state;
    },
    update(patch) {
      const previous = state;
      state = Object.freeze({ ...state, ...patch });
      listeners.forEach((listener) => listener(state, previous));
    },
    subscribe(listener) {
      listeners.add(listener);
    },
  };
}

/** Runs `render` now and again whenever one of the named parts of the state is replaced. */
export function watch(store, parts, render) {
  store.subscribe((state, previous) => {
    if (parts.some((part) => state[part] !== previous[part])) render(state);
  });
  render(store.state);
}
