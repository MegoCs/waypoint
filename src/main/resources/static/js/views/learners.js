// Choosing a learner in the header, and the form that creates one.

import { button, field, showFieldErrors, submitButton } from '../components.js';
import { h, replace } from '../dom.js';
import { watch } from '../store.js';

export function mountLearnerPicker(container, store, actions) {
  watch(store, ['learners', 'learner', 'creating'], ({ learners, learner, creating }) => {
    if (learners.length === 0) {
      replace(container);
      return;
    }
    const selected = creating ? '' : (learner?.id ?? '');
    replace(
      container,
      h('label', { for: 'learner-select' }, 'Learner'),
      h(
        'select',
        {
          id: 'learner-select',
          value: selected,
          dataset: { action: '', focusKey: 'learner-select' },
          onchange: (event) => actions.selectLearner(event.target.value),
        },
        selected === '' && h('option', { value: '', disabled: true }, 'Choose…'),
        learners.map(({ id, displayName, goalTitle }) =>
          h('option', { value: id }, goalTitle ? `${displayName} (${goalTitle})` : displayName),
        ),
      ),
      !creating &&
        button('New learner', actions.startCreating, { focusKey: 'new-learner', kind: 'quiet' }),
    );
  });
}

export function mountNewLearner(container, store, actions) {
  const { form, reset } = profileForm({
    submitLabel: 'Create profile',
    onsubmit: actions.createLearner,
  });
  const cancel = button('Cancel', actions.cancelCreating, { kind: 'quiet' });
  form.querySelector('.form-actions').append(cancel);
  container.append(
    h('h1', {}, 'Plan the way from what you know to what you want to do'),
    h(
      'p',
      { class: 'lead' },
      'Tell Waypoint which skills you have and set a goal. It works out what is missing, puts the ' +
        'steps in order, and tailors them to your background.',
    ),
    form,
  );
  watch(store, ['creating', 'learner'], ({ creating, learner }) => {
    const opening = creating && container.hidden;
    container.hidden = !creating;
    cancel.hidden = learner === null;
    if (opening) {
      reset({ displayName: '', weeklyHours: 6 });
      form.elements.displayName.focus();
    }
  });
}

/**
 * The name and weekly hours form, shared by creating and editing a profile.
 *
 * @param onsubmit receives `{ displayName, weeklyHours }`; resolves to the failure or null
 */
export function profileForm({ submitLabel, onsubmit }) {
  const displayName = h('input', {
    name: 'displayName',
    required: true,
    maxlength: 100,
    autocomplete: 'off',
  });
  const weeklyHours = h('input', {
    name: 'weeklyHours',
    type: 'number',
    required: true,
    min: 1,
    max: 80,
  });
  const form = h(
    'form',
    {
      class: 'profile-form',
      onsubmit: async (event) => {
        event.preventDefault();
        const profile = {
          displayName: displayName.value.trim(),
          weeklyHours: weeklyHours.valueAsNumber,
        };
        showFieldErrors(form, await onsubmit(profile));
      },
    },
    field('Name', displayName),
    field('Study hours a week', weeklyHours),
    h('div', { class: 'form-actions' }, submitButton(submitLabel)),
  );
  return {
    form,
    reset(profile) {
      displayName.value = profile.displayName;
      weeklyHours.value = profile.weeklyHours;
      showFieldErrors(form, null);
    },
  };
}
