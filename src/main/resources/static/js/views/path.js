// Capability 3, learning path: the steps in the order to take them, what the LLM coach made of
// them, and what the service said when the coach could not answer.

import {
  actionButton,
  button,
  effort,
  guidanceDetails,
  levelMeter,
  routeBar,
  sourceBadge,
  transferNote,
} from '../components.js';
import { h, icon, replace } from '../dom.js';
import { calendarDate, hours, levelLabel, moment, plural } from '../format.js';
import { watch } from '../store.js';

export function mountPath(container, store, actions) {
  const notice = h('div', { role: 'status' });
  const content = h('div', {});
  container.append(notice, content);

  /** Steps the learner opened or closed themselves; by default only the next one is open. */
  const toggled = new Map();

  watch(store, ['coachNotice', 'path', 'agent'], ({ coachNotice, path, agent }) =>
    replace(notice, path && coachNotice && coachBanner(coachNotice, canTailor(path, agent), actions)),
  );

  watch(store, ['path', 'learner', 'agent'], ({ path, learner, agent }) => {
    if (!path || !learner) {
      replace(content, emptyPath(actions));
      return;
    }
    replace(
      content,
      pathHead(path, learner, canTailor(path, agent), actions),
      path.steps.length > 0 && routeBar(path),
      h(
        'ol',
        { class: 'steps' },
        path.steps.map((step) =>
          step.status === 'DONE'
            ? finishedStep(step)
            : pendingStep(step, {
                isNew: path.revision > 1 && step.addedInRevision === path.revision,
                open: toggled.get(step.id) ?? step.next,
                onToggle: (open) => toggled.set(step.id, open),
                onDone: () => actions.completeStep(step),
              }),
        ),
      ),
    );
  });
}

/** Whether asking the AI makes sense: it is configured, and a pending step is still standard. */
const canTailor = ({ steps }, agent) =>
  agent?.state !== 'OFF' &&
  steps.some(({ status, guidance }) => status !== 'DONE' && guidance.source !== 'AGENT');

const emptyPath = (actions) =>
  h(
    'div',
    { class: 'empty' },
    h('p', {}, 'No path yet. Generate one to turn the open gaps into ordered steps with dates.'),
    actionButton('Generate learning path', actions.generatePath, { kind: 'primary' }),
  );

function pathHead({ progress, revision }, learner, tailorable, actions) {
  const schedule = progress.projectedCompletion
    ? `${hours(progress.hoursRemaining)} to go at ${learner.weeklyHours} h a week, ` +
      `done around ${calendarDate(progress.projectedCompletion)}`
    : 'Nothing left to do';
  return h(
    'div',
    { class: 'section-head' },
    h(
      'div',
      {},
      h('h2', {}, `${progress.completedSteps} of ${plural(progress.totalSteps, 'step')} done`),
      h('p', { class: 'muted' }, `${schedule}. Revision ${revision}.`),
    ),
    h(
      'div',
      { class: 'head-actions' },
      tailorable &&
        actionButton('Tailor with AI', actions.tailorPath, {
          kind: 'primary',
          focusKey: 'tailor-path',
        }),
      actionButton('Regenerate', actions.generatePath, { focusKey: 'generate-path' }),
    ),
  );
}

const coachBanner = ({ text, fallback }, tailorable, actions) =>
  h(
    'div',
    { class: fallback ? 'notice notice-fallback' : 'notice' },
    h(
      'p',
      {},
      h('strong', {}, fallback ? 'Standard guidance instead of the AI' : 'About the AI’s answer'),
      ' ',
      text,
    ),
    fallback &&
      tailorable &&
      actionButton('Ask the AI again', actions.tailorPath, { focusKey: 'retry-tailoring' }),
    button(icon('close'), actions.dismissCoachNotice, {
      kind: 'icon',
      'aria-label': 'Dismiss this notice',
    }),
  );

const stepTitle = ({ skillName, fromLevel, toLevel }) => [
  h('span', { class: 'step-skill' }, skillName),
  h(
    'span',
    { class: 'step-levels' },
    levelMeter(fromLevel, toLevel),
    `${levelLabel(fromLevel)} → ${levelLabel(toLevel)}`,
  ),
];

const finishedStep = (step) =>
  h(
    'li',
    { class: 'step is-done' },
    h('span', { class: 'waypoint' }, icon('check')),
    h(
      'div',
      { class: 'step-head' },
      h('div', { class: 'step-title' }, stepTitle(step)),
      h('span', { class: 'step-hours' }, effort(step)),
      h('span', { class: 'step-date' }, `Done ${moment(step.completedAt)}`),
    ),
  );

function pendingStep(step, { isNew, open, onToggle, onDone }) {
  const details = guidanceDetails(step.guidance);
  details.id = `guidance-${step.id}`;
  details.hidden = !open;
  const toggle = h(
    'button',
    {
      type: 'button',
      class: 'step-title',
      'aria-expanded': String(open),
      'aria-controls': details.id,
      dataset: { focusKey: `step-${step.id}` },
      onclick: () => {
        details.hidden = !details.hidden;
        toggle.setAttribute('aria-expanded', String(!details.hidden));
        onToggle(!details.hidden);
      },
    },
    icon('chevron'),
    stepTitle(step),
  );
  return h(
    'li',
    { class: step.next ? 'step is-next' : 'step', 'aria-current': step.next ? 'step' : null },
    h('span', { class: 'waypoint' }),
    h(
      'div',
      { class: 'step-head' },
      toggle,
      h(
        'span',
        { class: 'step-badges' },
        isNew && h('span', { class: 'badge badge-new' }, 'New'),
        sourceBadge('guidance', step.guidance.source),
      ),
      h('span', { class: 'step-hours' }, effort(step)),
      h(
        'span',
        { class: 'step-date' },
        h('span', { class: 'visually-hidden' }, 'projected finish '),
        step.projectedFinish && calendarDate(step.projectedFinish),
      ),
      actionButton('Mark as done', onDone, {
        kind: step.next ? 'primary' : 'secondary',
        // The same key for every next step, so focus moves on to the one that follows.
        focusKey: step.next ? 'complete-next' : `complete-${step.id}`,
        'aria-label': `Mark as done: ${step.skillName}, ${levelLabel(step.toLevel)}`,
      }),
    ),
    transferNote(step.guidance.transferNote),
    details,
  );
}
