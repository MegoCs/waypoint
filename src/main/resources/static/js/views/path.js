// Capability 3, learning path: the steps in the order to take them, and what the LLM coach made of
// them.

import {
  actionButton,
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
import { canTailor, coachBanner, createCoachStrip } from './coach.js';

export function mountPath(container, store, actions) {
  const notice = h('div', { role: 'status' });
  const head = h('div', {});
  const coach = createCoachStrip();
  const steps = h('div', {});
  container.append(notice, head, coach.element, steps);

  /** Steps the learner opened or closed themselves; by default only the next one is open. */
  const toggled = new Map();

  function render({ path, learner, agent, coaching }) {
    if (!path || !learner) {
      replace(notice);
      replace(head, emptyPath(actions));
      coach.render(agent, undefined);
      replace(steps);
      return;
    }
    const request = coaching[learner.id];
    const tailorable = canTailor(path, agent) && !request?.startedAt;
    replace(notice, request?.notice && coachBanner(request.notice, tailorable, actions));
    replace(head, pathHead(path, learner, tailorable, actions));
    coach.render(agent, request);
    replace(
      steps,
      path.steps.length > 0 && routeBar(path),
      h(
        'ol',
        { class: 'steps' },
        path.steps.map((step) =>
          step.status === 'DONE'
            ? finishedStep(step)
            : pendingStep(step, {
                isNew: path.revision > 1 && step.addedInRevision === path.revision,
                isBeingTailored: agent?.state !== 'OFF' && request?.stepIds?.includes(step.id),
                open: toggled.get(step.id) ?? step.next,
                onToggle: (open) => toggled.set(step.id, open),
                onDone: () => actions.completeStep(step),
              }),
        ),
      ),
    );
  }

  watch(store, ['path', 'learner', 'agent', 'coaching'], (state) =>
    keepPlace(container, () => render(state)),
  );
}

/**
 * Redraws without moving the step the learner is reading. The coach answers while they read, and
 * its notes make the steps above taller.
 */
function keepPlace(container, redraw) {
  const edge = document.querySelector('.dock').getBoundingClientRect().bottom;
  const top = (step) => step.getBoundingClientRect().top;
  // The step that crosses the upper edge of the view; none when the top of the list is in view.
  const reading = [...container.querySelectorAll('.step')].findLast((step) => top(step) < edge);
  const before = reading && top(reading);
  redraw();
  const redrawn = reading && document.getElementById(reading.id);
  if (redrawn) scrollBy(0, top(redrawn) - before);
}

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
    { class: 'step is-done', id: `step-${step.id}` },
    h('span', { class: 'waypoint' }, icon('check')),
    h(
      'div',
      { class: 'step-head' },
      h('div', { class: 'step-title' }, stepTitle(step)),
      h('span', { class: 'step-hours' }, effort(step)),
      h('span', { class: 'step-date' }, `Done ${moment(step.completedAt)}`),
    ),
  );

function pendingStep(step, { isNew, isBeingTailored, open, onToggle, onDone }) {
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
    {
      class: step.next ? 'step is-next' : 'step',
      id: `step-${step.id}`,
      'aria-current': step.next ? 'step' : null,
    },
    h('span', { class: 'waypoint' }),
    h(
      'div',
      { class: 'step-head' },
      toggle,
      h(
        'span',
        { class: 'step-badges' },
        isNew && h('span', { class: 'badge badge-new' }, 'New'),
        isBeingTailored
          ? h('span', { class: 'badge badge-agent' }, 'Tailoring…')
          : sourceBadge('guidance', step.guidance.source),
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
