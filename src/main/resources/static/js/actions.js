// Everything the page can do. An action calls the API, re-reads whatever the service may have
// changed along with it, and stores the result; views never call the API themselves.

import { api, ApiError } from './api.js';
import {
  clearRequest,
  isTailored,
  mayStillRun,
  nextToTailor,
  noteRequest,
  requestUnderWay,
} from './coaching.js';
import { rememberFocus } from './dom.js';
import { calendarDate, levelLabel, plural } from './format.js';
import {
  accessKeyOf,
  forgetProfile,
  isKeyExplained,
  markKeyExplained,
  onProfilesChangedElsewhere,
  refreshProfile,
  rememberProfile,
  selectedProfileId,
  selectProfile,
  storedProfiles,
} from './profiles.js';

const AGENT_POLL_MILLIS = 10_000;
const COACH_POLL_MILLIS = 3_000;

/** What the service answers when it will not open a profile: no key, the wrong key, no such learner. */
const REFUSALS = [401, 403, 404];
const isRefusal = (error) => error instanceof ApiError && REFUSALS.includes(error.status);

const NO_LEARNER = { learner: null, gap: null, path: null };

export function createActions(store) {
  /** Settles, and never fails, when the last action is over. */
  let lastAction = Promise.resolve();

  /**
   * Runs one action at a time, with its busy state, its errors and the agent status afterwards.
   *
   * @param work does the action; may resolve to the message that tells its outcome
   * @returns the ApiError when the action failed, so that a form can mark its fields, else null
   */
  function perform(options, work) {
    if (store.state.busy) return Promise.resolve(null);
    const action = run(options, work);
    lastAction = action;
    return action;
  }

  async function run({ label, usesAgent = false, retry = null }, work) {
    const restoreFocus = rememberFocus();
    store.update({ busy: { label, usesAgent, startedAt: Date.now() } });
    let failure = null;
    let message = null;
    try {
      message = (await work()) ?? null;
    } catch (error) {
      if (!(error instanceof ApiError)) console.error(error);
      failure =
        error instanceof ApiError ? error : new ApiError(0, 'Something went wrong on this page.');
    }
    const openId = store.state.learner?.id;
    const refused = isRefusal(failure) && openId !== undefined && (await showIfRefused(openId));
    const error =
      failure && !refused
        ? { detail: failure.message, fieldErrors: failure.fieldErrors, retry }
        : null;
    // In one go, so that the page does not jump between the last outcome and this one.
    store.update({ busy: null, message, error });
    restoreFocus();
    refreshAgent();
    return failure;
  }

  async function refreshAgent() {
    const agent = await api.agent().catch(() => null);
    // Polling mostly returns the same status; keeping the old object avoids a needless redraw.
    if (JSON.stringify(agent) !== JSON.stringify(store.state.agent)) store.update({ agent });
  }

  /** Re-reads the parts named, which the service may have changed as a consequence. */
  async function reread(id, ...parts) {
    const values = await Promise.all(parts.map((part) => api[part](id)));
    const read = Object.fromEntries(parts.map((part, index) => [part, values[index]]));
    store.update(read.learner ? { ...read, ...current(read.learner) } : read);
  }

  /** The state for a learner as just read, with the picker's name and goal brought up to date. */
  function current(learner) {
    refreshProfile(learner);
    return { learner, profiles: storedProfiles() };
  }

  /** Shows the profile, or that the service refuses it; the learner then decides what to do. */
  async function open(id) {
    let learner;
    try {
      learner = await api.learner(id);
    } catch (error) {
      if (!isRefusal(error)) throw error;
      showRefusal(id, error.status);
      return;
    }
    // Both need a goal, so without one there is nothing to ask for.
    const [gap, path] = learner.goal
      ? await Promise.all([api.gap(id), api.path(id)])
      : [null, null];
    selectProfile(id);
    store.update({
      ...current(learner),
      refused: null,
      gap,
      path,
      creating: false,
      tab: path ? 'path' : 'gap',
    });
    followCoach(id);
  }

  function showRefusal(id, status) {
    const { displayName } =
      store.state.profiles.find((profile) => profile.id === id) ?? store.state.learner;
    store.update({ ...NO_LEARNER, creating: false, refused: { id, displayName, status } });
  }

  /**
   * Finds out what a refused request means: a 404 may be about one step or skill, or say that the
   * learner was deleted from another browser.
   */
  async function showIfRefused(id) {
    const refusal = await api.learner(id).then(
      () => null,
      (error) => (isRefusal(error) ? error : null),
    );
    if (refusal) showRefusal(id, refusal.status);
    return refusal !== null;
  }

  async function openFirstOrCreate() {
    const profiles = storedProfiles();
    store.update({ ...NO_LEARNER, refused: null, profiles });
    const remembered = selectedProfileId();
    const choice = profiles.find(({ id }) => id === remembered) ?? profiles[0];
    if (choice) await open(choice.id);
    else store.update({ creating: true });
  }

  /** Runs a change to the profile or the requirements and reports what it did to the path. */
  async function change(label, send) {
    const failure = await perform({ label }, async () => {
      const { learner, path: before } = store.state;
      await send(learner.id);
      await reread(learner.id, 'learner', 'gap', 'path');
      return describeReplan(before, store.state.path);
    });
    if (failure) {
      // The control that triggered this still shows the rejected value; redraw from the last state.
      const { learner, gap } = store.state;
      store.update({ learner: learner && { ...learner }, gap: gap && { ...gap } });
    }
    return failure;
  }

  const setCoaching = (id, request) =>
    store.update({ coaching: { ...store.state.coaching, [id]: request } });

  /** Drops what was said about the last tailoring, but not a tailoring that is still running. */
  function clearCoachNotice(id) {
    if (store.state.coaching[id]?.notice) setCoaching(id, undefined);
  }

  /**
   * Asks the LLM coach to tailor the next steps. Not an action like the others: it takes some 20
   * seconds, and the learner can read and change the plan meanwhile.
   */
  async function tailor(id) {
    const before = store.state.path;
    const stepIds = nextToTailor(before).map((step) => step.id);
    if (stepIds.length === 0 || store.state.coaching[id]?.startedAt) return;
    const request = { startedAt: Date.now(), stepIds };
    noteRequest(id, request);
    setCoaching(id, request);
    let notice = null;
    let path = null;
    try {
      const answer = await api.tailorPath(id);
      clearRequest(id);
      const tailored = answer.steps.some((step) => stepIds.includes(step.id) && isTailored(step));
      notice = answer.notice && { text: answer.notice, fallback: !tailored };
      path = await settledPath(id, before, answer);
    } catch (error) {
      if (!(error instanceof ApiError)) console.error(error);
      // Without any answer, which is also how a reload ends a request, it may still be running.
      if (error.status > 0) clearRequest(id);
      const isOpen = store.state.learner?.id === id;
      if (!(isRefusal(error) && isOpen && (await showIfRefused(id)))) {
        notice = {
          text: error instanceof ApiError ? error.message : 'Something went wrong on this page.',
          fallback: true,
        };
      }
    }
    showCoached(id, path, notice);
  }

  function showCoached(id, path, notice) {
    store.update({
      coaching: { ...store.state.coaching, [id]: notice ? { notice } : undefined },
      ...(path && { path }),
    });
    refreshAgent();
  }

  /**
   * Waits for a tailoring that another page of this browser asked for, such as this one before a
   * reload. Its answer went to that page, so the path is read until the steps are tailored or the
   * time the service gives the coach is over.
   */
  async function followCoach(id) {
    const before = store.state.path;
    const request = requestUnderWay(id);
    if (!request || !before || store.state.coaching[id]) return;
    const isAnswered = ({ steps }) =>
      steps.some((step) => request.stepIds.includes(step.id) && isTailored(step));
    if (isAnswered(before)) return;
    setCoaching(id, { ...request, isFollowed: true });
    let answer = null;
    while (!answer && mayStillRun(request) && accessKeyOf(id)) {
      await new Promise((resolve) => setTimeout(resolve, COACH_POLL_MILLIS));
      const path = await api.path(id).catch(() => null);
      if (path && isAnswered(path)) answer = path;
    }
    clearRequest(id);
    const path = answer && (await settledPath(id, before, answer).catch(() => null));
    const notice = { text: 'No answer from the AI coach has arrived.', fallback: true };
    showCoached(id, path, answer ? null : notice);
  }

  /**
   * The path with the coach's work in it. When the learner changed the path while the coach was
   * answering, the answer may be older than what is on screen; then the path is read again, at a
   * moment when no action is changing it.
   *
   * @returns null when another learner is open by now
   */
  async function settledPath(id, before, answer) {
    const isOpen = () => store.state.learner?.id === id;
    let seen = before;
    let path = answer;
    while (isOpen() && (store.state.busy || store.state.path !== seen)) {
      await lastAction;
      seen = store.state.path;
      path = await api.path(id);
    }
    return isOpen() ? path : null;
  }

  const actions = {
    start() {
      setInterval(() => document.hidden || refreshAgent(), AGENT_POLL_MILLIS);
      onProfilesChangedElsewhere(() => store.update({ profiles: storedProfiles() }));
      store.update({ keyExplained: isKeyExplained() });
      return actions.load();
    },

    load: () =>
      perform({ label: 'Loading…', retry: () => actions.load() }, async () => {
        const [skills, templates] = await Promise.all([api.skills(), api.goalTemplates()]);
        store.update({ skills, templates });
        await openFirstOrCreate();
      }),

    async selectLearner(id) {
      const failure = await perform({ label: 'Loading the learner…' }, () => open(id));
      // Nothing was opened, so the picker has to go back to the learner that still is.
      if (failure) store.update({ profiles: storedProfiles() });
    },

    startCreating: () => store.update({ creating: true, error: null, message: null }),
    cancelCreating: () => store.update({ creating: false, error: null }),

    createLearner: (profile) =>
      perform({ label: 'Creating the profile…' }, async () => {
        const { accessKey, learner } = await api.createLearner(profile).catch((error) => {
          throw error.status === 429 ? tooManyProfiles(error) : error;
        });
        rememberProfile(learner, accessKey);
        store.update({ profiles: storedProfiles() });
        await open(learner.id);
      }),

    /** Adds a profile made in another browser, once the service has accepted its key. */
    openExisting: (id, accessKey) =>
      perform({ label: 'Opening the profile…' }, async () => {
        const learner = await api.learnerWithKey(id, accessKey).catch((error) => {
          throw isRefusal(error) ? rejectedAccess(error) : error;
        });
        rememberProfile(learner, accessKey);
        store.update({ profiles: storedProfiles() });
        await open(learner.id);
      }),

    /** Drops a profile from this browser only; the service keeps it. */
    removeFromBrowser: (id) =>
      perform({ label: 'Loading…' }, async () => {
        forgetProfile(id);
        await openFirstOrCreate();
      }),

    dismissKeyNotice() {
      markKeyExplained();
      store.update({ keyExplained: true });
    },

    updateLearner: (profile) =>
      perform({ label: 'Saving…' }, async () => {
        const { id } = store.state.learner;
        store.update(current(await api.updateLearner(id, profile)));
        await reread(id, 'path');
        const completion = store.state.path?.progress.projectedCompletion;
        return (
          completion && {
            text: `At ${profile.weeklyHours} h a week you finish around ${calendarDate(completion)}.`,
            linkToChanges: false,
          }
        );
      }),

    deleteLearner: () =>
      perform({ label: 'Deleting…' }, async () => {
        const { id } = store.state.learner;
        await api.deleteLearner(id);
        forgetProfile(id);
        await openFirstOrCreate();
      }),

    rateSkill: (skillId, rating) =>
      change('Updating the profile…', (id) => api.rateSkill(id, skillId, rating)),

    forgetSkill: (skillId) => change('Updating the profile…', (id) => api.forgetSkill(id, skillId)),

    /** @param goal either `{ kind, title, description }` or `{ templateId }` */
    setGoal(goal) {
      const usesAgent = goal.templateId === undefined && store.state.agent?.state !== 'OFF';
      const label = usesAgent ? 'Asking the AI what this goal takes…' : 'Setting the goal…';
      return perform({ label, usesAgent }, async () => {
        const { learner, path: before } = store.state;
        store.update(current(await api.setGoal(learner.id, goal)));
        clearCoachNotice(learner.id);
        await reread(learner.id, 'gap', 'path');
        store.update({ tab: 'gap' });
        return describeReplan(before, store.state.path);
      });
    },

    requireSkill: (skillId, targetLevel) =>
      change('Updating the requirements…', (id) => api.requireSkill(id, skillId, targetLevel)),

    waiveSkill: (skillId) =>
      change('Updating the requirements…', (id) => api.waiveSkill(id, skillId)),

    generatePath: () =>
      perform({ label: 'Planning…' }, async () => {
        const { learner, path: before } = store.state;
        const path = await api.planPath(learner.id);
        store.update({ path, tab: 'path' });
        await reread(learner.id, 'gap');
        // Not awaited: the plan is complete without it, and it reports its own outcome.
        tailor(learner.id);
        return describeReplan(before, path);
      }),

    tailorPath() {
      // The button gives way to the coach's progress, so its keyboard focus needs a new place.
      const restoreFocus = rememberFocus();
      tailor(store.state.learner.id);
      restoreFocus();
    },

    completeStep: (step) =>
      perform({ label: 'Recording your progress…' }, async () => {
        const { learner, path: before } = store.state;
        const path = await api.completeStep(learner.id, step.id);
        const done = `${step.skillName} at ${levelLabel(step.toLevel)} is done and in your profile.`;
        const replan = describeReplan(before, path);
        store.update({ path });
        await reread(learner.id, 'learner', 'gap');
        return replan?.linkToChanges
          ? { text: `${done} ${replan.text}`, linkToChanges: true }
          : { text: done, linkToChanges: false };
      }),

    injectFault: (fault) =>
      perform({ label: 'Changing the simulation…' }, async () => {
        store.update({ agent: await api.injectFault(fault) });
      }),

    showTab: (tab) => store.update({ tab }),
    dismissMessage: () => store.update({ message: null }),
    dismissError: () => store.update({ error: null }),
    dismissCoachNotice: () => clearCoachNotice(store.state.learner.id),
  };
  return actions;
}

const tooManyProfiles = ({ retryAfter }) => {
  const wait = retryAfter === null ? 'in a moment' : `in ${plural(retryAfter, 'second')}`;
  return new ApiError(429, `Too many profiles are being created right now. Try again ${wait}.`);
};

/** Points a refused "open with id and key" at the field that is wrong. */
const rejectedAccess = ({ status }) =>
  new ApiError(400, 'The profile was not opened.', [
    status === 404
      ? { field: 'id', message: 'there is no profile with this id' }
      : { field: 'key', message: 'this key does not open the profile with this id' },
  ]);

/** Says in one line what a change did to an existing path; null when there was no path before. */
function describeReplan(before, after) {
  if (!before || !after) return null;
  const stepsBefore = new Map(before.steps.map((step) => [step.id, step]));
  const idsAfter = new Set(after.steps.map(({ id }) => id));
  const added = [...idsAfter].filter((id) => !stepsBefore.has(id)).length;
  const removed = [...stepsBefore.keys()].filter((id) => !idsAfter.has(id)).length;
  // Advice written for another goal or a higher level is withdrawn by the service.
  const untailored = after.steps.filter((step) => {
    const earlier = stepsBefore.get(step.id);
    return earlier && isTailored(earlier) && !isTailored(step);
  }).length;
  if (added === 0 && removed === 0 && untailored === 0) {
    return { text: 'Your path still fits: no steps had to change.', linkToChanges: false };
  }
  const changes = [
    added > 0 && `${plural(added, 'step')} added`,
    removed > 0 && `${plural(removed, 'step')} removed`,
  ].filter(Boolean);
  const sentences = [
    changes.length > 0 && `Path replanned to revision ${after.revision}: ${changes.join(', ')}.`,
    untailored > 0 &&
      `The AI’s earlier advice no longer applies to ${plural(untailored, 'step')}; you can have ` +
        'the path tailored again.',
  ].filter(Boolean);
  return { text: sentences.join(' '), linkToChanges: true };
}
