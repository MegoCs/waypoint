// Wires the store, the actions and the views to the page.

import { createActions } from './actions.js';
import { createStore, watch } from './store.js';
import { mountAgent } from './views/agent.js';
import { mountBusy, mountError, mountMessage } from './views/dock.js';
import { mountGap } from './views/gap.js';
import { mountGoal } from './views/goal.js';
import { mountLearnerPicker, mountNewLearner, mountRefusedProfile } from './views/learners.js';
import { mountPath } from './views/path.js';
import { mountProfile } from './views/profile.js';
import { mountProgress } from './views/progress.js';
import { mountTabs } from './views/tabs.js';

const element = (id) => document.getElementById(id);

const store = createStore();
const actions = createActions(store);

watch(store, ['learner', 'creating'], ({ learner, creating }) => {
  element('workspace').hidden = learner === null || creating;
});

mountLearnerPicker(element('learner-picker'), store, actions);
mountAgent(element('agent'), store, actions);
mountBusy(element('busy'), store);
mountMessage(element('message'), store, actions);
mountError(element('error'), store, actions);
mountNewLearner(element('new-learner'), store, actions);
mountRefusedProfile(element('refused'), store, actions);
mountProfile(element('profile'), store, actions);
mountGoal(element('goal'), store, actions);
mountGap(element('gap'), store, actions);
mountPath(element('path'), store, actions);
mountProgress(element('progress'), store, actions);
mountTabs(
  element('tabs'),
  { gap: element('gap'), path: element('path'), progress: element('progress') },
  store,
  actions,
);

new ResizeObserver(([{ target }]) =>
  document.documentElement.style.setProperty('--masthead-height', `${target.offsetHeight}px`),
).observe(element('masthead'));

// One action runs at a time: while it does, every control that would start another is disabled.
// Registered last, so that it also reaches the controls the views have just redrawn.
store.subscribe(({ busy }) => {
  document.body.setAttribute('aria-busy', String(busy !== null));
  for (const control of document.querySelectorAll('[data-action]')) {
    control.disabled = busy !== null;
  }
});

actions.start();
