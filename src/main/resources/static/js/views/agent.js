// Capability 5, the agent: whether the LLM is answering right now, its last failure, and the
// switch that simulates an outage when the service allows it.

import { h, replace } from '../dom.js';
import { moment } from '../format.js';
import { watch } from '../store.js';

const STATES = { ONLINE: 'AI online', DEGRADED: 'AI degraded', OFF: 'AI off' };
const FAULTS = { NONE: 'None', OUTAGE: 'Outage', TIMEOUT: 'Timeout' };

export function mountAgent(container, store, actions) {
  const status = h('div', { class: 'agent-status', role: 'status' });
  const simulation = h('div', {});
  container.append(status, simulation);

  watch(store, ['agent'], ({ agent }) => {
    container.dataset.state = agent?.state ?? 'UNKNOWN';
    replace(status, agent ? describe(agent) : h('span', { class: 'agent-pill' }, 'AI status unknown'));
    replace(simulation, agent?.faultInjection && faultControl(agent.faultInjection, actions));
  });
}

const describe = ({ state, model, detail, lastFailure }) => [
  h('span', { class: 'agent-pill' }, STATES[state] ?? state),
  state !== 'OFF' && h('span', { class: 'agent-model' }, model),
  h('span', { class: 'agent-detail', title: detail }, detail),
  lastFailure &&
    h(
      'span',
      { class: 'agent-failure', title: `${lastFailure.operation}: ${lastFailure.reason}` },
      `Last failure ${moment(lastFailure.at)}: ${lastFailure.reason}`,
    ),
];

const faultControl = (current, actions) =>
  h(
    'fieldset',
    { class: 'faults' },
    h('legend', {}, 'Simulate LLM failure'),
    Object.entries(FAULTS).map(([fault, label]) =>
      h(
        'label',
        {},
        h('input', {
          type: 'radio',
          name: 'fault',
          value: fault,
          checked: fault === current,
          dataset: { action: '', focusKey: `fault-${fault}` },
          onchange: () => actions.injectFault(fault),
        }),
        h('span', {}, label),
      ),
    ),
  );
