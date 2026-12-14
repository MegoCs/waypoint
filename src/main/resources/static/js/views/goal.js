// The learner's goal: stated in their own words, which the LLM interprets, or taken from a template.
// Once set, it shows who worked out the requirements and, always, the service's notice about it.

import {
  actionButton,
  button,
  field,
  showFieldErrors,
  sourceBadge,
  submitButton,
} from '../components.js';
import { h, replace } from '../dom.js';
import { GOAL_KINDS } from '../format.js';
import { watch } from '../store.js';

export function mountGoal(container, store, actions) {
  const summary = h('div', { class: 'goal-summary' });
  const notice = h('div', { role: 'status' });
  const editor = h('div', { class: 'goal-editor' });
  container.append(summary, notice, editor);

  const setGoal = async (goal) => {
    const failure = await actions.setGoal(goal);
    if (!failure) edit(false);
    return failure;
  };
  const cancel = button('Keep the current goal', () => edit(false), { kind: 'quiet' });
  const form = goalForm(setGoal);
  const templates = h('div', { class: 'templates' });
  const consequence = h(
    'p',
    { class: 'muted' },
    'A different goal starts from its own requirements. Setting the same goal again, unchanged, ' +
      'works them out anew but keeps the ones you set or removed yourself.',
  );
  editor.append(
    h('div', { class: 'section-head' }, h('h2', {}, 'What do you want to be able to do?'), cancel),
    consequence,
    h('div', { class: 'goal-choices' }, form.element, templates),
  );

  function edit(open) {
    const { goal } = store.state.learner;
    editor.hidden = !open;
    summary.hidden = open;
    cancel.hidden = goal === null;
    consequence.hidden = goal === null;
    if (open) form.fill(goal);
  }

  let shownId = null;
  watch(store, ['learner'], ({ learner }) => {
    if (!learner) return;
    replace(summary, learner.goal && goalSummary(learner.goal, () => edit(true)));
    if (learner.id !== shownId) {
      shownId = learner.id;
      edit(learner.goal === null);
    }
  });

  // The fallback must never go unnoticed, so its notice stays for as long as the goal does.
  watch(store, ['learner', 'agent'], ({ learner, agent }) =>
    replace(notice, learner?.goal?.analysis.notice && goalNotice(learner.goal, agent, setGoal)),
  );

  watch(store, ['templates'], (state) =>
    replace(
      templates,
      h('h3', {}, 'Or start from a template'),
      h(
        'ul',
        {},
        state.templates.map((template) => templateChoice(template, setGoal)),
      ),
    ),
  );

  watch(store, ['agent'], ({ agent }) => form.describeAgent(agent?.state));
}

const goalSummary = ({ kind, title, description, analysis }, onchange) => [
  h(
    'div',
    { class: 'section-head' },
    h('div', {}, h('p', { class: 'muted' }, `Goal: ${GOAL_KINDS[kind] ?? kind}`), h('h1', {}, title)),
    button('Change goal', onchange, { kind: 'quiet', focusKey: 'change-goal' }),
  ),
  description && h('p', { class: 'goal-description', title: description }, description),
  h('p', { class: 'analysis' }, sourceBadge('goal', analysis.source), ' ', analysis.summary),
];

function goalNotice({ kind, title, description, analysis }, agent, setGoal) {
  const fallback = analysis.source === 'RULES';
  const canRetry = fallback && agent?.state !== 'OFF';
  return h(
    'div',
    { class: fallback ? 'notice notice-fallback' : 'notice' },
    h(
      'p',
      {},
      h('strong', {}, fallback ? 'Rules answered instead of the AI' : 'About the AI’s answer'),
      ' ',
      analysis.notice,
      canRetry && ' Asking again keeps the requirements you set or removed yourself.',
    ),
    canRetry &&
      actionButton('Ask the AI again', () => setGoal({ kind, title, description }), {
        focusKey: 'retry-goal',
      }),
  );
}

const templateChoice = ({ id, title, skills }, setGoal) =>
  h(
    'li',
    {},
    h(
      'button',
      {
        type: 'button',
        class: 'template',
        dataset: { action: '' },
        onclick: () => setGoal({ templateId: id }),
      },
      h('strong', {}, title),
      h('span', { class: 'hint' }, skills.map(({ skillName }) => skillName).join(', ')),
    ),
  );

const AGENT_HINTS = {
  ONLINE: 'The AI reads your goal and picks the skills it takes.',
  DEGRADED: 'The AI has been failing. If it still does, rules work out the skills instead.',
  OFF: 'No AI is available. Rules work out the skills from the words you use.',
};

function goalForm(submit) {
  const kind = h(
    'select',
    { name: 'kind' },
    Object.entries(GOAL_KINDS).map(([value, label]) => h('option', { value }, label)),
  );
  const title = h('input', {
    name: 'title',
    required: true,
    maxlength: 200,
    autocomplete: 'off',
    placeholder: 'Backend engineer on a payments team',
  });
  const description = h('textarea', {
    name: 'description',
    rows: 5,
    maxlength: 4000,
    placeholder: 'What you will build or work on, and with which technologies if you know them.',
  });
  const hint = h('p', { class: 'hint' });
  const element = h(
    'form',
    {
      class: 'goal-form',
      onsubmit: async (event) => {
        event.preventDefault();
        const goal = {
          kind: kind.value,
          title: title.value.trim(),
          description: description.value.trim(),
        };
        showFieldErrors(element, await submit(goal));
      },
    },
    h('h3', {}, 'Describe it in your own words'),
    h('div', { class: 'field-row' }, field('Kind', kind), field('Goal', title)),
    field('Description', description, { hint: 'optional' }),
    h('div', { class: 'form-actions' }, submitButton('Set goal'), hint),
  );
  return {
    element,
    fill(goal) {
      kind.value = goal?.kind ?? 'ROLE';
      title.value = goal?.title ?? '';
      description.value = goal?.description ?? '';
      showFieldErrors(element, null);
    },
    describeAgent(state) {
      hint.textContent = AGENT_HINTS[state] ?? '';
    },
  };
}
