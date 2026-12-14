// Everything the page can do. An action calls the API, re-reads whatever the service may have
// changed along with it, and stores the result; views never call the API themselves.

import { api, ApiError } from './api.js';
import { rememberFocus } from './dom.js';
import { calendarDate, levelLabel, plural } from './format.js';

const SELECTED_LEARNER_KEY = 'waypoint.learner';
const AGENT_POLL_MILLIS = 10_000;

export function createActions(store) {
  /**
   * Runs one action at a time, with its busy state, its errors and the agent status afterwards.
   *
   * @param work does the action; may resolve to the message that tells its outcome
   * @returns the ApiError when the action failed, so that a form can mark its fields, else null
   */
  async function perform({ label, usesAgent = false, retry = null }, work) {
    if (store.state.busy) return null;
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
    const error = failure && { detail: failure.message, fieldErrors: failure.fieldErrors, retry };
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
    store.update(Object.fromEntries(parts.map((part, index) => [part, values[index]])));
  }

  async function open(id) {
    const [learner, gap, path] = await Promise.all([api.learner(id), api.gap(id), api.path(id)]);
    localStorage.setItem(SELECTED_LEARNER_KEY, id);
    store.update({
      learner,
      gap,
      path,
      coachNotice: null,
      creating: false,
      tab: path ? 'path' : 'gap',
    });
  }

  async function openFirstOrCreate() {
    const learners = await api.learners();
    store.update({ learners });
    const remembered = localStorage.getItem(SELECTED_LEARNER_KEY);
    const choice = learners.find(({ id }) => id === remembered) ?? learners[0];
    if (choice) {
      await open(choice.id);
    } else {
      localStorage.removeItem(SELECTED_LEARNER_KEY);
      store.update({ learner: null, gap: null, path: null, creating: true });
    }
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

  /** Runs a request that asks the LLM coach and keeps what the service says about the attempt. */
  async function coach(send) {
    const { learner, path: before } = store.state;
    const path = await send(learner.id);
    const tailoredBefore = new Set(tailoredSteps(before).map(({ id }) => id));
    const tailored = tailoredSteps(path).filter(({ id }) => !tailoredBefore.has(id)).length;
    store.update({
      path,
      coachNotice: path.notice ? { text: path.notice, fallback: tailored === 0 } : null,
      tab: 'path',
    });
    await reread(learner.id, 'gap');
    const replan = describeReplan(before, path);
    const outcome = [
      replan?.linkToChanges && replan.text,
      tailored > 0 && `The AI tailored ${plural(tailored, 'step')} to you.`,
    ].filter(Boolean);
    return outcome.length > 0
      ? { text: outcome.join(' '), linkToChanges: replan?.linkToChanges === true }
      : null;
  }

  const agentLabel = (withAgent, without) =>
    store.state.agent?.state === 'OFF' ? without : withAgent;

  const actions = {
    start() {
      setInterval(() => document.hidden || refreshAgent(), AGENT_POLL_MILLIS);
      return actions.load();
    },

    load: () =>
      perform({ label: 'Loading…', retry: () => actions.load() }, async () => {
        const [skills, templates] = await Promise.all([api.skills(), api.goalTemplates()]);
        store.update({ skills, templates });
        await openFirstOrCreate();
      }),

    selectLearner: (id) => perform({ label: 'Loading the learner…' }, () => open(id)),

    startCreating: () => store.update({ creating: true, error: null, message: null }),
    cancelCreating: () => store.update({ creating: false, error: null }),

    createLearner: (profile) =>
      perform({ label: 'Creating the profile…' }, async () => {
        const { id } = await api.createLearner(profile);
        store.update({ learners: await api.learners() });
        await open(id);
      }),

    updateLearner: (profile) =>
      perform({ label: 'Saving…' }, async () => {
        const { id } = store.state.learner;
        store.update({ learner: await api.updateLearner(id, profile) });
        store.update({ learners: await api.learners() });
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
        await api.deleteLearner(store.state.learner.id);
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
        store.update({ learner: await api.setGoal(learner.id, goal), coachNotice: null });
        await reread(learner.id, 'gap', 'path');
        store.update({ tab: 'gap', learners: await api.learners() });
        return describeReplan(before, store.state.path);
      });
    },

    requireSkill: (skillId, targetLevel) =>
      change('Updating the requirements…', (id) => api.requireSkill(id, skillId, targetLevel)),

    waiveSkill: (skillId) =>
      change('Updating the requirements…', (id) => api.waiveSkill(id, skillId)),

    generatePath: () =>
      perform(
        {
          label: agentLabel('Planning, then asking the AI to tailor your steps…', 'Planning…'),
          usesAgent: store.state.agent?.state !== 'OFF',
        },
        () => coach(api.generatePath),
      ),

    tailorPath: () =>
      perform({ label: 'Asking the AI to tailor your next steps…', usesAgent: true }, () =>
        coach(api.tailorPath),
      ),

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
    dismissCoachNotice: () => store.update({ coachNotice: null }),
  };
  return actions;
}

const tailoredSteps = (path) =>
  path?.steps.filter(({ guidance }) => guidance.source === 'AGENT') ?? [];

/** Says in one line what a change did to an existing path; null when there was no path before. */
function describeReplan(before, after) {
  if (!before || !after) return null;
  const idsBefore = new Set(before.steps.map(({ id }) => id));
  const idsAfter = new Set(after.steps.map(({ id }) => id));
  const added = [...idsAfter].filter((id) => !idsBefore.has(id)).length;
  const removed = [...idsBefore].filter((id) => !idsAfter.has(id)).length;
  if (added === 0 && removed === 0) {
    return { text: 'Your path still fits: no steps had to change.', linkToChanges: false };
  }
  const parts = [
    added > 0 && `${plural(added, 'step')} added`,
    removed > 0 && `${plural(removed, 'step')} removed`,
  ].filter(Boolean);
  return {
    text: `Path replanned to revision ${after.revision}: ${parts.join(', ')}.`,
    linkToChanges: true,
  };
}
