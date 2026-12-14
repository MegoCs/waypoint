// What is happening and what just happened, kept in view under the header: the action in flight,
// the outcome of the last one, and errors.

import { actionButton, button } from '../components.js';
import { h, icon, replace } from '../dom.js';
import { watch } from '../store.js';

/** Quick requests finish before this, so they never flash a busy message. */
const BUSY_DELAY_MILLIS = 400;

export function mountBusy(container, store) {
  let timer = null;
  watch(store, ['busy'], ({ busy }) => {
    clearInterval(timer);
    clearTimeout(timer);
    replace(container);
    if (!busy) return;
    if (!busy.usesAgent) {
      const show = () => replace(container, h('div', { class: 'busy' }, h('strong', {}, busy.label)));
      timer = setTimeout(show, BUSY_DELAY_MILLIS);
      return;
    }
    // Hidden from assistive technology, which would otherwise announce every second.
    const seconds = h('span', { class: 'elapsed', 'aria-hidden': 'true' }, '0 s');
    timer = setInterval(() => {
      seconds.textContent = `${Math.floor((Date.now() - busy.startedAt) / 1000)} s`;
    }, 1000);
    replace(
      container,
      h(
        'div',
        { class: 'busy busy-agent' },
        h('strong', {}, busy.label),
        h('span', {}, 'This can take up to 45 seconds. If the AI does not answer, rules take over.'),
        seconds,
      ),
    );
  });
}

export function mountMessage(container, store, actions) {
  function showChanges() {
    actions.showTab('progress');
    document.getElementById('history').focus({ preventScroll: true });
    document.getElementById('history').scrollIntoView();
  }

  watch(store, ['message'], ({ message }) =>
    replace(
      container,
      message &&
        h(
          'div',
          { class: 'message' },
          h('p', {}, message.text),
          message.linkToChanges &&
            button('See what changed', showChanges, { kind: 'quiet' }),
          dismissButton(actions.dismissMessage),
        ),
    ),
  );
}

export function mountError(container, store, actions) {
  watch(store, ['error'], ({ error }) =>
    replace(
      container,
      error &&
        h(
          'div',
          { class: 'error' },
          h(
            'div',
            {},
            h('p', {}, error.detail),
            error.fieldErrors.length > 0 &&
              h(
                'ul',
                {},
                error.fieldErrors.map(({ field, message }) => h('li', {}, `${field}: ${message}`)),
              ),
          ),
          error.retry && actionButton('Try again', error.retry),
          dismissButton(actions.dismissError),
        ),
    ),
  );
}

const dismissButton = (dismiss) =>
  button(icon('close'), dismiss, { kind: 'icon', 'aria-label': 'Dismiss' });
