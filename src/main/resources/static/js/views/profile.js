// Capability 1, skill profile: who the learner is and what they already know.

import {
  actionButton,
  button,
  field,
  levelSelect,
  removeButton,
  showFieldErrors,
  submitButton,
} from '../components.js';
import { h, replace } from '../dom.js';
import { createSkillPicker } from '../skill-picker.js';
import { watch } from '../store.js';
import { isStorageKept } from '../storage.js';
import { accessCopier, profileForm } from './learners.js';

export function mountProfile(container, store, actions) {
  const keyNotice = h('div', {});
  const header = h('div', { class: 'section-head' });
  const editor = h('div', { class: 'profile-editor', hidden: true });
  const skills = h('div', {});
  container.append(keyNotice, header, editor, h('h3', {}, 'Skills'), addSkillForm(store, actions), skills);

  const { form, reset } = profileForm({
    submitLabel: 'Save',
    onsubmit: async (profile) => {
      const failure = await actions.updateLearner(profile);
      if (!failure) edit(false);
      return failure;
    },
  });
  form.querySelector('.form-actions').append(button('Cancel', () => edit(false), { kind: 'quiet' }));
  const access = h('div', { class: 'access' });
  const removal = twoStepAction({
    label: 'Remove from this browser…',
    question: () =>
      `Remove ${store.state.learner.displayName} from this browser? The service keeps the profile, ` +
      'but it opens again only with its id and key. Copy them above first, unless you have them.',
    confirmLabel: 'Remove from this browser',
    onconfirm: () => actions.removeFromBrowser(store.state.learner.id),
  });
  const deletion = twoStepAction({
    label: 'Delete this learner…',
    question: () =>
      `Delete ${store.state.learner.displayName} with their goal, path and history, for every ` +
      'browser?',
    confirmLabel: 'Delete',
    onconfirm: actions.deleteLearner,
  });
  editor.append(form, access, removal.element, deletion.element);

  function edit(open) {
    editor.hidden = !open;
    header.hidden = open;
    if (open) {
      reset(store.state.learner);
      replace(
        access,
        h('p', { class: 'hint' }, 'Another browser can open this profile with its id and key.'),
        openProfile() && accessCopier(openProfile()),
      );
      removal.reset();
      deletion.reset();
      form.elements.displayName.focus();
    } else {
      header.querySelector('button').focus();
    }
  }

  /** The open learner's entry with the key; undefined once another tab has forgotten it. */
  const openProfile = () =>
    store.state.profiles.find(({ id }) => id === store.state.learner.id);

  // Said once per browser, beside the first profile it opens, until the learner dismisses it.
  let explainedId = null;
  watch(store, ['keyExplained', 'learner'], ({ keyExplained, learner }) => {
    const id = keyExplained ? null : (learner?.id ?? null);
    if (id === explainedId) return;
    explainedId = id;
    replace(keyNotice, id && aboutTheKey(openProfile(), actions.dismissKeyNotice));
  });

  let shownId = null;
  watch(store, ['learner'], ({ learner }) => {
    if (!learner) return;
    replace(
      header,
      h(
        'div',
        {},
        h('h2', { id: 'profile-heading' }, learner.displayName),
        h('p', { class: 'muted' }, `${learner.weeklyHours} h of study a week`),
      ),
      button('Edit', () => edit(true), { kind: 'quiet', focusKey: 'edit-profile' }),
    );
    replace(
      skills,
      learner.skills.length === 0
        ? h('p', { class: 'muted' }, 'None yet. Add what you already know, so the path can skip it.')
        : h(
            'ul',
            { class: 'skill-list' },
            learner.skills.map((skill) => skillRow(skill, actions)),
          ),
    );
    if (learner.id !== shownId) {
      shownId = learner.id;
      editor.hidden = true;
      header.hidden = false;
    }
  });
}

/** A button for something that cannot be undone, which therefore takes a second, explicit click. */
function twoStepAction({ label, question, confirmLabel, onconfirm }) {
  const element = h('div', { class: 'two-step' });

  function ask() {
    const keep = button('Keep', () => reset().focus());
    replace(
      element,
      h('p', {}, question()),
      h(
        'div',
        { class: 'form-actions' },
        actionButton(confirmLabel, onconfirm, { kind: 'danger' }),
        keep,
      ),
    );
    keep.focus();
  }

  function reset() {
    const start = button(label, ask, { kind: 'quiet' });
    replace(element, start);
    return start;
  }
  return { element, reset };
}

const aboutTheKey = (profile, dismiss) =>
  h(
    'div',
    { class: 'notice key-notice' },
    h(
      'p',
      {},
      h('strong', {}, 'This profile opens with a key, not a password'),
      isStorageKept()
        ? 'The key is kept in this browser and cannot be recovered. Copy it to open the profile ' +
            'elsewhere or as a backup, now or later under Edit.'
        : 'This browser refused to keep the key, and it cannot be recovered. Copy it before you ' +
            'close this page.',
    ),
    profile && accessCopier(profile),
    button('Got it', dismiss, { kind: 'quiet' }),
  );

function skillRow(skill, actions) {
  const { skillId, skillName } = skill;
  const level = levelSelect(skill.level, {
    'aria-label': `${skillName}: level`,
    dataset: { action: '', focusKey: `skill-level-${skillId}` },
    onchange: save,
  });
  const years = h('input', {
    type: 'number',
    min: 0,
    max: 60,
    step: 'any',
    required: true,
    value: skill.yearsOfExperience,
    'aria-label': `${skillName}: years of experience`,
    dataset: { action: '', focusKey: `skill-years-${skillId}` },
    onchange: save,
  });

  function save() {
    if (years.reportValidity()) {
      actions.rateSkill(skillId, { level: level.value, yearsOfExperience: years.valueAsNumber });
    }
  }

  return h(
    'li',
    { class: 'skill-row' },
    h('span', { class: 'skill-name' }, skillName),
    level,
    h('span', { class: 'years' }, years, h('span', { 'aria-hidden': 'true' }, 'y')),
    removeButton(
      `Remove ${skillName} from the profile`,
      () => actions.forgetSkill(skillId),
      `skill-remove-${skillId}`,
    ),
  );
}

function addSkillForm(store, actions) {
  const picker = createSkillPicker({
    graph: () => store.state.skills,
    taken: () => store.state.learner?.skills.map(({ skillId }) => skillId) ?? [],
  });
  const level = levelSelect('INTERMEDIATE', { name: 'level' });
  const years = h('input', {
    name: 'yearsOfExperience',
    type: 'number',
    min: 0,
    max: 60,
    step: 'any',
    placeholder: '0',
  });
  const form = h(
    'form',
    {
      class: 'add-skill',
      onsubmit: async (event) => {
        event.preventDefault();
        const skill = picker.selected();
        if (!skill) return;
        const failure = await actions.rateSkill(skill.id, {
          level: level.value,
          yearsOfExperience: years.valueAsNumber || 0,
        });
        showFieldErrors(form, failure);
        if (failure) return;
        picker.clear();
        years.value = '';
        picker.input.focus();
      },
    },
    field('Add a skill', picker.input),
    field('Level', level),
    field('Years', years),
    submitButton('Add', 'secondary'),
  );
  return form;
}
