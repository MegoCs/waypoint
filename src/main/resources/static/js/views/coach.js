// The LLM coach's part in the path: that it is at work, and what the service said when it could
// not answer or answered only in part.

import { actionButton, button } from '../components.js';
import { nextToTailor } from '../coaching.js';
import { h, icon } from '../dom.js';
import { plural } from '../format.js';

/** Says that the coach is at work while the plan stays usable; hidden otherwise. */
export function createCoachStrip() {
  const text = h('p', { role: 'status' });
  // Hidden from assistive technology, which would otherwise announce every second.
  const elapsed = h('span', { class: 'elapsed', 'aria-hidden': 'true' });
  const element = h('div', { class: 'coach' }, text, elapsed);
  let timer = null;

  return {
    element,
    /** @param request the request the coach is answering, see `coaching` in store.js */
    render(agent, request) {
      clearInterval(timer);
      // Without an LLM the answer is immediate, so there is no work to show.
      const isWorking = request?.startedAt !== undefined && agent?.state !== 'OFF';
      element.hidden = !isWorking;
      element.classList.toggle('is-working', isWorking);
      say(text, isWorking ? working(request) : '');
      if (!isWorking) return;
      const tick = () => {
        elapsed.textContent = `${Math.floor((Date.now() - request.startedAt) / 1000)} s`;
      };
      tick();
      timer = setInterval(tick, 1000);
    },
  };
}

const working = ({ stepIds }) =>
  `The AI coach is tailoring your next ${plural(stepIds.length, 'step')}. The plan is ready to ` +
  'use meanwhile. This can take up to 45 seconds.';

/** Leaves unchanged text alone, because a status is announced again whenever it is written. */
function say(status, message) {
  if (status.textContent !== message) status.textContent = message;
}

/** Whether asking the AI makes sense: it is configured, and a pending step is still standard. */
export const canTailor = (path, agent) => agent?.state !== 'OFF' && nextToTailor(path).length > 0;

export const coachBanner = ({ text, fallback }, tailorable, actions) =>
  h(
    'div',
    { class: fallback ? 'notice notice-fallback' : 'notice' },
    h(
      'p',
      {},
      h('strong', {}, fallback ? 'Standard guidance instead of the AI' : 'About the AI’s answer'),
      ' ',
      text,
    ),
    fallback &&
      tailorable &&
      actionButton('Ask the AI again', actions.tailorPath, { focusKey: 'retry-tailoring' }),
    button(icon('close'), actions.dismissCoachNotice, {
      kind: 'icon',
      'aria-label': 'Dismiss this notice',
    }),
  );
