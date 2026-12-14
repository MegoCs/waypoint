// Pieces that several views share.

import { h, icon } from './dom.js';
import { hours, LEVELS, levelLabel, levelRank } from './format.js';

let nextId = 0;

/** A document-wide unique id, for tying labels and descriptions to controls. */
export const uniqueId = (prefix) => `${prefix}-${++nextId}`;

/**
 * A button that changes only this page, such as opening a form.
 *
 * @param focusKey identifies the button across redraws, so that it can keep keyboard focus
 */
export function button(label, onclick, { focusKey, kind = 'secondary', ...attributes } = {}) {
  return h(
    'button',
    {
      type: 'button',
      class: `button button-${kind}`,
      onclick,
      dataset: focusKey ? { focusKey } : {},
      ...attributes,
    },
    label,
  );
}

/** A button that calls the API. Marked with data-action, which disables it while a call runs. */
export function actionButton(label, onclick, options) {
  const node = button(label, onclick, options);
  node.dataset.action = '';
  return node;
}

/** The button that submits a form which calls the API. */
export const submitButton = (label, kind = 'primary') =>
  h('button', { class: `button button-${kind}`, dataset: { action: '' } }, label);

/** A small "×" button; `label` says what it removes. */
export const removeButton = (label, onclick, focusKey) =>
  actionButton(icon('close'), onclick, {
    kind: 'icon',
    focusKey,
    'aria-label': label,
    title: label,
  });

/**
 * A labelled control with room for a validation message.
 *
 * @param name the field's name in the request body, which is how the API reports errors on it
 */
export function field(label, control, { name = control.name, hint } = {}) {
  control.id ||= uniqueId('field');
  const errorId = `${control.id}-error`;
  control.setAttribute('aria-describedby', errorId);
  return h(
    'div',
    { class: 'field', dataset: { field: name } },
    h('label', { for: control.id }, label, hint && h('span', { class: 'hint' }, ` ${hint}`)),
    control.parentElement ?? control,
    h('p', { class: 'field-error', id: errorId }),
  );
}

/** Puts each field error of a failed request under its input; clears them when `failure` is null. */
export function showFieldErrors(form, failure) {
  const messages = new Map((failure?.fieldErrors ?? []).map((e) => [e.field, e.message]));
  let firstInvalid = null;
  for (const container of form.querySelectorAll('[data-field]')) {
    const message = messages.get(container.dataset.field);
    const control = container.querySelector('input, select, textarea');
    container.querySelector('.field-error').textContent = message ?? '';
    if (message) control.setAttribute('aria-invalid', 'true');
    else control.removeAttribute('aria-invalid');
    if (message) firstInvalid ??= control;
  }
  firstInvalid?.focus();
}

export const levelSelect = (selected, attributes = {}) =>
  h(
    'select',
    { ...attributes, value: selected },
    LEVELS.map((level) => h('option', { value: level }, levelLabel(level))),
  );

/** Four pips: levels already held are solid, levels still to gain are outlined in route colour. */
export function levelMeter(current, target) {
  const [have, want] = [levelRank(current), levelRank(target)];
  return h(
    'span',
    { class: 'level-meter', 'aria-hidden': 'true' },
    LEVELS.map((_, index) =>
      h('span', { class: index < have ? 'pip is-held' : index < want ? 'pip is-wanted' : 'pip' }),
    ),
  );
}

const SOURCE_BADGES = {
  goal: { AGENT: 'AI', RULES: 'Rules', TEMPLATE: 'Template' },
  guidance: { AGENT: 'AI-tailored', RULES: 'Standard' },
};

/** Says who produced something: the LLM, the rules or a template. `of` is 'goal' or 'guidance'. */
export const sourceBadge = (of, source) =>
  h(
    'span',
    { class: source === 'AGENT' ? 'badge badge-agent' : 'badge' },
    SOURCE_BADGES[of][source] ?? source,
  );

/** The learner's estimate, with the standard one struck through when theirs is lower. */
export function effort({ baseHours, estimatedHours }) {
  if (estimatedHours >= baseHours) return h('span', { class: 'effort' }, hours(estimatedHours));
  return h(
    'span',
    { class: 'effort' },
    h('span', { class: 'visually-hidden' }, 'normally '),
    h('s', {}, hours(baseHours)),
    h('span', { class: 'visually-hidden' }, ', for you'),
    ' ',
    h('strong', {}, hours(estimatedHours)),
  );
}

/** What to study, what to build and how to tell that the step is done. */
export const guidanceDetails = ({ focus, practice, doneWhen }) =>
  h(
    'div',
    { class: 'guidance' },
    h('div', {}, h('h4', {}, 'Focus on'), h('ul', {}, focus.map((point) => h('li', {}, point)))),
    h('div', {}, h('h4', {}, 'Practise'), h('p', {}, practice)),
    h('div', {}, h('h4', {}, 'Done when'), h('p', {}, doneWhen)),
  );

export const transferNote = (note) =>
  note && h('p', { class: 'transfer' }, h('strong', {}, 'What you can skip'), ' ', note);

/**
 * The whole path as one line: a stretch per step, as long as its hours, filled when it is done.
 */
export function routeBar({ steps, progress }) {
  return h(
    'div',
    {
      class: 'route-bar',
      role: 'progressbar',
      'aria-label': 'Path progress',
      'aria-valuemin': 0,
      'aria-valuemax': 100,
      'aria-valuenow': progress.percentComplete,
    },
    steps.map((step) => {
      const state = step.status === 'DONE' ? ' is-done' : step.next ? ' is-next' : '';
      const stretch = h('span', {
        class: `stretch${state}`,
        title: `${step.skillName}, ${levelLabel(step.toLevel)}: ${hours(step.estimatedHours)}`,
      });
      stretch.style.flexGrow = step.estimatedHours;
      return stretch;
    }),
  );
}

/** One labelled number; goes inside a `<dl class="figures">`. */
export const figure = (label, value) =>
  h('div', { class: 'figure' }, h('dt', {}, label), h('dd', {}, value));
