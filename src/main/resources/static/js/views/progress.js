// Capability 4, progress check: how far along, what comes next, and how the path has changed.

import {
  actionButton,
  effort,
  figure,
  guidanceDetails,
  routeBar,
  sourceBadge,
  transferNote,
} from '../components.js';
import { h, replace } from '../dom.js';
import { calendarDate, hours, levelLabel, moment } from '../format.js';
import { watch } from '../store.js';

const CHANGE_LABELS = {
  PATH_CREATED: 'Created',
  STEP_ADDED: 'Added',
  STEP_REMOVED: 'Removed',
  STEP_COMPLETED: 'Finished',
  EFFORT_ADJUSTED: 'Shortened',
};

export function mountProgress(container, store, actions) {
  watch(store, ['path', 'learner'], ({ path, learner }) => {
    if (!path || !learner) {
      replace(
        container,
        h('p', { class: 'empty' }, 'There is no path to follow yet. Generate one in the Path tab.'),
      );
      return;
    }
    replace(
      container,
      figures(path.progress),
      path.steps.length > 0 && routeBar(path),
      path.progress.complete ? finished(path.progress, learner) : nextStep(path, actions),
      history(path.changes),
    );
  });
}

const figures = (progress) =>
  h(
    'dl',
    { class: 'figures' },
    figure('Complete', `${progress.percentComplete}%`),
    figure('Steps done', `${progress.completedSteps} of ${progress.totalSteps}`),
    figure('Hours done', hours(progress.hoursCompleted)),
    figure('Hours to go', hours(progress.hoursRemaining)),
    progress.projectedCompletion &&
      figure('Projected finish', calendarDate(progress.projectedCompletion)),
  );

function nextStep({ steps, progress }, actions) {
  const step = steps.find(({ id }) => id === progress.nextStepId);
  return (
    step &&
    h(
      'div',
      { class: 'next-step' },
      h(
        'div',
        { class: 'section-head' },
        h(
          'div',
          {},
          h('p', { class: 'next-label' }, 'Next step'),
          h('h2', {}, `${step.skillName}: ${levelLabel(step.fromLevel)} → ${levelLabel(step.toLevel)}`),
          h(
            'p',
            { class: 'muted' },
            effort(step),
            step.projectedFinish && `, finish around ${calendarDate(step.projectedFinish)}`,
            ' ',
            sourceBadge('guidance', step.guidance.source),
          ),
        ),
        actionButton('Mark as done', () => actions.completeStep(step), {
          kind: 'primary',
          focusKey: 'progress-complete-next',
        }),
      ),
      transferNote(step.guidance.transferNote),
      guidanceDetails(step.guidance),
    )
  );
}

const finished = ({ totalSteps }, learner) =>
  h(
    'div',
    { class: 'finished' },
    h('h2', {}, totalSteps === 0 ? 'Nothing to learn' : 'Path finished'),
    h(
      'p',
      {},
      totalSteps === 0
        ? 'Your profile already meets every requirement of this goal.'
        : `Every step is done, and your profile meets the requirements of “${learner.goal?.title}”. ` +
            'Set a new goal or require another skill to continue.',
    ),
  );

const history = (changes) =>
  h(
    'div',
    { class: 'history', id: 'history', tabindex: -1 },
    h('h3', {}, 'What changed'),
    byRevision(changes).map(({ revision, entries }) =>
      h(
        'div',
        { class: 'revision' },
        h('h4', {}, `Revision ${revision}`),
        h('ul', {}, entries.map(historyEntry)),
      ),
    ),
  );

const historyEntry = ({ kind, reason, occurredAt, steps }) =>
  h(
    'li',
    {},
    h('span', { class: 'change-kind', dataset: { kind } }, CHANGE_LABELS[kind] ?? kind),
    h(
      'div',
      {},
      steps.length > 0 && h('p', {}, steps.join(', ')),
      h('p', { class: steps.length > 0 ? 'muted' : null }, reason),
    ),
    h('time', { class: 'muted', datetime: occurredAt }, moment(occurredAt)),
  );

/**
 * Groups the history by revision, newest first, and merges steps that one event added or removed:
 * a new goal is one change with ten steps, not ten changes.
 */
function byRevision(changes) {
  const revisions = [];
  for (const { revision, kind, skillName, toLevel, reason, occurredAt } of changes) {
    let group = revisions.at(-1);
    if (group?.revision !== revision) {
      group = { revision, entries: [] };
      revisions.push(group);
    }
    let entry = group.entries.find(
      (other) =>
        other.kind === kind && other.reason === reason && other.occurredAt === occurredAt,
    );
    if (!entry) {
      entry = { kind, reason, occurredAt, steps: [] };
      group.entries.push(entry);
    }
    // The history runs backwards; within one change the steps read better in path order.
    if (skillName) entry.steps.unshift(`${skillName} (${levelLabel(toLevel)})`);
  }
  return revisions;
}
