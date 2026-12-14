// Switches between the gap, the path and the progress, following the ARIA tabs pattern: arrow keys
// move between tabs, and only the open tab is in the tab order.

import { h, replace } from '../dom.js';
import { plural } from '../format.js';
import { watch } from '../store.js';

const TABS = [
  {
    id: 'gap',
    label: 'Gap',
    count: ({ gap }) => gap && `${gap.summary.missing + gap.summary.partial} open`,
  },
  {
    id: 'path',
    label: 'Path',
    count: ({ path }) => path && plural(path.progress.totalSteps, 'step'),
  },
  {
    id: 'progress',
    label: 'Progress',
    count: ({ path }) => path && `${path.progress.percentComplete}%`,
  },
];

/** @param panels the panel element of each tab, by tab id */
export function mountTabs(container, panels, store, actions) {
  container.setAttribute('role', 'tablist');
  container.setAttribute('aria-label', 'Gap, path and progress');
  for (const { id } of TABS) {
    panels[id].setAttribute('role', 'tabpanel');
    panels[id].setAttribute('aria-labelledby', `tab-${id}`);
  }

  function move(event) {
    const offset = { ArrowRight: 1, ArrowLeft: -1 }[event.key];
    if (!offset) return;
    event.preventDefault();
    const index = TABS.findIndex(({ id }) => id === store.state.tab);
    const { id } = TABS[(index + offset + TABS.length) % TABS.length];
    actions.showTab(id);
    document.getElementById(`tab-${id}`).focus();
  }

  watch(store, ['tab', 'gap', 'path'], (state) => {
    const hasGoal = state.gap !== null;
    container.hidden = !hasGoal;
    for (const { id } of TABS) panels[id].hidden = !hasGoal || id !== state.tab;
    replace(
      container,
      TABS.map(({ id, label, count }) =>
        h(
          'button',
          {
            type: 'button',
            id: `tab-${id}`,
            role: 'tab',
            'aria-selected': String(id === state.tab),
            'aria-controls': id,
            tabindex: id === state.tab ? 0 : -1,
            dataset: { focusKey: `tab-${id}` },
            onclick: () => actions.showTab(id),
            onkeydown: move,
          },
          label,
          h('span', { class: 'tab-count' }, count(state)),
        ),
      ),
    );
  });
}
