// Capability 2, gap analysis: what the goal requires against what the learner knows, and the means
// to add, change or remove requirements.

import {
  actionButton,
  button,
  field,
  figure,
  levelMeter,
  levelSelect,
  removeButton,
  showFieldErrors,
  submitButton,
} from '../components.js';
import { h, replace } from '../dom.js';
import { hours, levelLabel } from '../format.js';
import { createSkillPicker } from '../skill-picker.js';
import { watch } from '../store.js';

const STATUS_LABELS = { MISSING: 'Missing', PARTIAL: 'Partial', MET: 'Met' };

const ORIGIN_LABELS = {
  AGENT: 'Chosen by the AI',
  RULES: 'Chosen by rules',
  TEMPLATE: 'From the template',
  MANUAL: 'Added by you',
  PREREQUISITE: 'Foundation',
};

export function mountGap(container, store, actions) {
  const summary = h('div', { class: 'section-head' });
  const items = h('div', {});
  container.append(summary, addRequirementForm(store, actions), items);

  watch(store, ['gap', 'path'], ({ gap, path }) => {
    if (!gap) return;
    replace(
      summary,
      h(
        'dl',
        { class: 'figures' },
        figure('Missing', gap.summary.missing),
        figure('Partial', gap.summary.partial),
        figure('Met', gap.summary.met),
        figure('To close the gap', hours(gap.summary.totalHours)),
      ),
      path
        ? button('Go to the path', () => actions.showTab('path'))
        : actionButton('Generate learning path', actions.generatePath, { kind: 'primary' }),
    );
    replace(
      items,
      gap.items.length === 0
        ? h('p', { class: 'empty' }, 'No skills are required yet. Add the ones this goal takes.')
        : requirementsTable(gap.items, actions),
    );
  });
}

const requirementsTable = (items, actions) =>
  h(
    'table',
    { class: 'gap-table' },
    h(
      'thead',
      {},
      h(
        'tr',
        {},
        h('th', { scope: 'col' }, 'Status'),
        h('th', { scope: 'col' }, 'Skill'),
        h('th', { scope: 'col' }, 'Your level'),
        h('th', { scope: 'col' }, 'Target'),
        h('th', { scope: 'col', class: 'number' }, 'Hours'),
        h('th', { scope: 'col' }, h('span', { class: 'visually-hidden' }, 'Remove')),
      ),
    ),
    h(
      'tbody',
      {},
      items.map((item) => requirementRow(item, actions)),
    ),
  );

function requirementRow(item, actions) {
  const { skillId, skillName, status, inferredFrom, currentLevel, targetLevel, rationale } = item;
  const origin = ORIGIN_LABELS[item.origin] ?? item.origin;
  return h(
    'tr',
    { class: `is-${status.toLowerCase()}` },
    h('td', { class: 'status' }, h('span', { class: 'status-mark' }), STATUS_LABELS[status] ?? status),
    h(
      'th',
      { scope: 'row' },
      skillName,
      h(
        'span',
        { class: 'hint' },
        // "Foundation for Spring Boot" already says what the origin would.
        !rationale?.startsWith(origin) &&
          h('span', { class: item.origin === 'AGENT' ? 'origin-agent' : null }, origin),
        rationale && !rationale.startsWith(origin) && ': ',
        rationale,
      ),
    ),
    h(
      'td',
      { class: 'current' },
      levelMeter(currentLevel, targetLevel),
      levelLabel(currentLevel),
      inferredFrom && h('span', { class: 'hint' }, `inferred from ${inferredFrom.skillName}`),
    ),
    h(
      'td',
      { class: 'target' },
      levelSelect(targetLevel, {
        'aria-label': `${skillName}: target level`,
        dataset: { action: '', focusKey: `target-${skillId}` },
        onchange: (event) => actions.requireSkill(skillId, event.target.value),
      }),
    ),
    h('td', { class: 'number' }, hours(item.estimatedHours)),
    h(
      'td',
      { class: 'remove' },
      removeButton(
        `Remove ${skillName} from the goal`,
        () => actions.waiveSkill(skillId),
        `waive-${skillId}`,
      ),
    ),
  );
}

function addRequirementForm(store, actions) {
  const picker = createSkillPicker({
    graph: () => store.state.skills,
    taken: () => store.state.gap?.items.map(({ skillId }) => skillId) ?? [],
  });
  const targetLevel = levelSelect('INTERMEDIATE', { name: 'targetLevel' });
  const form = h(
    'form',
    {
      class: 'add-requirement',
      onsubmit: async (event) => {
        event.preventDefault();
        const skill = picker.selected();
        if (!skill) return;
        const failure = await actions.requireSkill(skill.id, targetLevel.value);
        showFieldErrors(form, failure);
        if (failure) return;
        picker.clear();
        picker.input.focus();
      },
    },
    field('Require another skill', picker.input),
    field('Target level', targetLevel),
    submitButton('Add to goal', 'secondary'),
  );
  return form;
}
