// Choosing a learner in the header, adding one (new, or made in another browser), and what to do
// when the service will not open one.

import { actionButton, button, field, showFieldErrors, submitButton } from '../components.js';
import { h, replace } from '../dom.js';
import { watch } from '../store.js';

export function mountLearnerPicker(container, store, actions) {
  const parts = ['profiles', 'learner', 'refused', 'creating'];
  watch(store, parts, ({ profiles, learner, refused, creating }) => {
    if (profiles.length === 0) {
      replace(container);
      return;
    }
    const selected = creating ? '' : ((learner ?? refused)?.id ?? '');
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
        profiles.map((profile) => h('option', { value: profile.id }, optionLabel(profile, profiles))),
      ),
      !creating &&
        button('Add learner', actions.startCreating, { focusKey: 'add-learner', kind: 'quiet' }),
    );
  });
}

const nameAndGoal = ({ displayName, goalTitle }) =>
  goalTitle ? `${displayName} (${goalTitle})` : displayName;

/** The name and goal, with the start of the id when two profiles have both in common. */
function optionLabel(profile, profiles) {
  const label = nameAndGoal(profile);
  const isShared = profiles.some(
    (other) => other.id !== profile.id && nameAndGoal(other) === label,
  );
  return isShared ? `${label}, ${profile.id.slice(0, 8)}` : label;
}

export function mountNewLearner(container, store, actions) {
  const { form, reset } = profileForm({
    submitLabel: 'Create profile',
    onsubmit: actions.createLearner,
  });
  const existing = existingProfileForm(actions.openExisting);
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
    existing.form,
  );
  watch(store, ['creating', 'learner', 'refused'], ({ creating, learner, refused }) => {
    const opening = creating && container.hidden;
    container.hidden = !creating;
    cancel.hidden = learner === null && refused === null;
    if (opening) {
      reset({ displayName: '', weeklyHours: 6 });
      existing.reset();
      form.elements.displayName.focus();
    }
  });
}

const ID_PATTERN = '[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}';
const KEY_PATTERN = 'wp_[0-9A-Za-z_\\-]{43}';

/** Opens a profile made in another browser from its id and key. */
function existingProfileForm(onsubmit) {
  const credential = { type: 'text', required: true, autocomplete: 'off', spellcheck: 'false' };
  const id = h('input', {
    ...credential,
    name: 'id',
    pattern: ID_PATTERN,
    title: 'An id such as 1b4e28ba-2fa1-11d2-883f-0016d3cca427',
  });
  const key = h('input', {
    ...credential,
    name: 'key',
    pattern: KEY_PATTERN,
    title: 'A key starts with wp_ and has 43 characters after that',
  });

  /** "Copy id and key" puts both on the clipboard, so pasting them fills both fields. */
  function pasteBoth(event) {
    const text = event.clipboardData.getData('text');
    const [pastedId, pastedKey] = [ID_PATTERN, KEY_PATTERN].map((p) => text.match(p)?.[0]);
    if (!pastedId || !pastedKey) return;
    event.preventDefault();
    id.value = pastedId;
    key.value = pastedKey;
  }
  const trim = ({ target }) => {
    target.value = target.value.trim();
  };

  const form = h(
    'form',
    {
      class: 'existing-profile',
      onpaste: pasteBoth,
      onchange: trim,
      onsubmit: async (event) => {
        event.preventDefault();
        showFieldErrors(form, await onsubmit(id.value, key.value));
      },
    },
    h('h2', {}, 'Open an existing profile'),
    h(
      'p',
      { class: 'muted' },
      'In the browser that has it, choose Edit, then “Copy id and key”. Paste them into either field.',
    ),
    field('Profile id', id),
    field('Access key', key),
    h('div', { class: 'form-actions' }, submitButton('Open profile', 'secondary')),
  );
  return {
    form,
    reset() {
      id.value = '';
      key.value = '';
      showFieldErrors(form, null);
    },
  };
}

const REFUSED_KEY =
  'The service does not accept the key this browser has for it. If you have the right key, choose ' +
  '“Add learner” and open the profile again with it.';

const REFUSAL_REASONS = {
  401: REFUSED_KEY,
  403: REFUSED_KEY,
  404: 'The service has no profile with this id. It may have been deleted from another browser.',
};

export function mountRefusedProfile(container, store, actions) {
  watch(store, ['refused', 'creating'], ({ refused, creating, profiles }) => {
    if (!refused || creating) {
      replace(container);
      return;
    }
    const { id, displayName, status } = refused;
    const stored = profiles.find((profile) => profile.id === id);
    replace(
      container,
      h('h1', {}, `“${displayName}” cannot be opened`),
      h('p', {}, REFUSAL_REASONS[status]),
      h('p', { class: 'muted' }, 'Removing it drops its name and key from this browser only.'),
      h(
        'div',
        { class: 'form-actions' },
        actionButton('Remove from this browser', () => actions.removeFromBrowser(id), {
          kind: 'primary',
        }),
        actionButton('Try again', () => actions.selectLearner(id), { focusKey: 'retry-profile' }),
      ),
      stored && accessCopier(stored),
    );
  });
}

/**
 * Copies what opens a profile in another browser. Where the browser does not allow copying, as on
 * a page served without HTTPS, it shows the text for the learner to copy instead.
 */
export function accessCopier({ id, accessKey }) {
  const text = `Profile id: ${id}\nAccess key: ${accessKey}`;
  const outcome = h('p', { class: 'hint', role: 'status' });
  const manual = h('textarea', {
    readonly: true,
    rows: 5,
    hidden: true,
    'aria-label': 'Profile id and access key',
    value: text,
  });

  async function copy() {
    try {
      await navigator.clipboard.writeText(text);
      outcome.textContent = 'Copied. Whoever has the key can open the profile, so keep it private.';
    } catch {
      manual.hidden = false;
      manual.select();
      outcome.textContent = 'Your browser did not allow copying. Copy the selected text yourself.';
    }
  }
  return h('div', { class: 'access-copier' }, button('Copy id and key', copy), outcome, manual);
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
