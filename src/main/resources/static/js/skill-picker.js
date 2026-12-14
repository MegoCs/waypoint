// A searchable picker over the skill graph, following the ARIA combobox pattern: type to filter,
// arrow keys to move, Enter to choose, Escape to close.

import { h } from './dom.js';
import { uniqueId } from './components.js';

/** How well a name matches: 0 is the name itself, 1 starts with the text, 2 only contains it. */
function rank(name, typed) {
  const candidate = name.toLowerCase();
  if (candidate === typed) return 0;
  return candidate.startsWith(typed) ? 1 : 2;
}

/**
 * @param options.graph returns all skills, as `{ id, name, parentId }`
 * @param options.taken returns the ids of skills that are already listed and not offered again
 * @param options.name the request field the choice is sent as, for validation messages
 * @returns `input` (inside its wrapper), `selected()` for the chosen skill or null, and `clear()`
 */
export function createSkillPicker({ graph, taken, name = 'skillId', placeholder = 'Search skills' }) {
  const listId = uniqueId('skills');
  let chosen = null;
  let matches = [];
  let active = -1;

  const input = h('input', {
    type: 'text',
    name,
    placeholder,
    role: 'combobox',
    autocomplete: 'off',
    spellcheck: 'false',
    'aria-autocomplete': 'list',
    'aria-expanded': 'false',
    'aria-controls': listId,
    oninput: () => {
      chosen = null;
      input.setCustomValidity('');
      show();
    },
    onclick: () => show(),
    onblur: () => {
      chosen ??= exactMatch();
      hide();
    },
    onkeydown: navigate,
  });
  const list = h('ul', { id: listId, class: 'skill-options', role: 'listbox', hidden: true });
  h('div', { class: 'skill-picker' }, input, list);

  // The list is positioned against the window so that no scrolling container can clip it.
  addEventListener('scroll', (event) => event.target !== list && place(), { capture: true });
  addEventListener('resize', place);

  function offered() {
    const excluded = new Set(taken());
    return graph().filter((skill) => !excluded.has(skill.id));
  }

  function exactMatch() {
    const typed = input.value.trim().toLowerCase();
    return offered().find((skill) => skill.name.toLowerCase() === typed) ?? null;
  }

  function show() {
    const typed = chosen ? '' : input.value.trim().toLowerCase();
    matches = offered()
      .filter((skill) => skill.name.toLowerCase().includes(typed))
      .sort((a, b) => rank(a.name, typed) - rank(b.name, typed) || a.name.localeCompare(b.name));
    const names = new Map(graph().map((skill) => [skill.id, skill.name]));
    list.replaceChildren(
      ...matches.map((skill, index) =>
        h(
          'li',
          {
            id: `${listId}-${index}`,
            role: 'option',
            'aria-selected': 'false',
            // Pressing the mouse must not take focus from the input, which would close the list.
            onmousedown: (event) => event.preventDefault(),
            onclick: () => choose(skill),
          },
          skill.name,
          names.has(skill.parentId) &&
            h('span', { class: 'hint' }, ` builds on ${names.get(skill.parentId)}`),
        ),
      ),
    );
    if (matches.length === 0) list.append(h('li', { class: 'no-match' }, 'No matching skill'));
    list.hidden = false;
    input.setAttribute('aria-expanded', 'true');
    activate(typed && matches.length > 0 ? 0 : -1);
    place();
  }

  function hide() {
    list.hidden = true;
    input.setAttribute('aria-expanded', 'false');
    input.removeAttribute('aria-activedescendant');
    active = -1;
  }

  function place() {
    if (list.hidden) return;
    const box = input.getBoundingClientRect();
    list.style.left = `${box.left}px`;
    list.style.top = `${box.bottom + 2}px`;
    list.style.minWidth = `${box.width}px`;
    list.style.maxHeight = `${Math.max(120, Math.min(280, innerHeight - box.bottom - 12))}px`;
  }

  function activate(index) {
    list.children[active]?.setAttribute('aria-selected', 'false');
    active = index;
    if (index < 0) {
      input.removeAttribute('aria-activedescendant');
      return;
    }
    const option = list.children[index];
    option.setAttribute('aria-selected', 'true');
    option.scrollIntoView({ block: 'nearest' });
    input.setAttribute('aria-activedescendant', option.id);
  }

  function choose(skill) {
    chosen = skill;
    input.value = skill.name;
    input.setCustomValidity('');
    hide();
  }

  function navigate(event) {
    if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      event.preventDefault();
      if (list.hidden) show();
      const step = event.key === 'ArrowDown' ? 1 : -1;
      if (matches.length > 0) activate((active + step + matches.length) % matches.length);
    } else if (event.key === 'Enter' && !list.hidden && active >= 0) {
      event.preventDefault();
      choose(matches[active]);
    } else if (event.key === 'Escape') {
      hide();
    }
  }

  return {
    input,
    /** The chosen skill, or null after telling the user that they must choose one. */
    selected() {
      chosen ??= exactMatch();
      input.setCustomValidity(chosen ? '' : 'Choose a skill from the list.');
      input.reportValidity();
      return chosen;
    },
    clear() {
      chosen = null;
      input.value = '';
      hide();
    },
  };
}
