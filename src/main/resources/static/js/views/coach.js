// The LLM coach's part in the path: how many steps it covers, the means to have it tailor more,
// that it is at work, and what the service said when it could not answer or only in part.

import { actionButton, button } from '../components.js';
import { BATCH_SIZE, isTailored, nextToTailor, pendingSteps } from '../coaching.js';
import { h, icon, replace } from '../dom.js';
import { plural } from '../format.js';

/**
 * One line above the steps. It says how many of them are tailored, because the coach takes a few at
 * a time, or that the coach is at work.
 */
export function createCoachStrip(actions) {
  const text = h('p', { role: 'status' });
  const control = h('div', {});
  const element = h('div', { class: 'coach' }, text, control);
  let timer = null;

  return {
    element,
    /**
     * @param path null when there is none yet
     * @param request the last request to the coach, see `coaching` in store.js
     */
    render(path, agent, request) {
      clearInterval(timer);
      element.hidden = !path || pendingSteps(path).length === 0;
      // Without an LLM the answer is immediate, so there is no work to show.
      const isWorking = request?.startedAt !== undefined && agent?.state !== 'OFF';
      element.classList.toggle('is-working', isWorking);
      if (element.hidden) {
        say(text, '');
        replace(control);
      } else if (isWorking) {
        say(text, working(request));
        // Hidden from assistive technology, which would otherwise announce every second.
        const elapsed = h('span', { class: 'elapsed', 'aria-hidden': 'true' });
        const tick = () => {
          elapsed.textContent = `${Math.floor((Date.now() - request.startedAt) / 1000)} s`;
        };
        tick();
        timer = setInterval(tick, 1000);
        replace(control, elapsed);
      } else {
        say(text, coverage(path, agent));
        replace(control, canTailor(path, agent) && tailorButton(path, actions));
      }
    },
  };
}

function working({ stepIds, isFollowed }) {
  const steps = `your next ${plural(stepIds.length, 'step')}`;
  return isFollowed
    ? `The AI coach was already asked to tailor ${steps}. They appear here when they are ready; ` +
        'the plan is ready to use meanwhile.'
    : `The AI coach is tailoring ${steps}. The plan is ready to use meanwhile. This can take up ` +
        'to 45 seconds.';
}

function coverage(path, agent) {
  const pending = pendingSteps(path);
  const tailored = pending.filter(isTailored).length;
  const standard = pending.length - tailored;
  const counts = `${tailored} of ${plural(pending.length, 'pending step')} tailored to you`;
  if (standard === 0) return `${counts}.`;
  return [
    `${counts}, ${standard} with standard guidance.`,
    agent?.state === 'OFF' && 'The AI is off, so it cannot tailor them.',
    agent?.state !== 'OFF' &&
      standard > BATCH_SIZE &&
      `The AI coach takes the next ${BATCH_SIZE} at a time.`,
  ]
    .filter(Boolean)
    .join(' ');
}

function tailorButton(path, actions) {
  const count = nextToTailor(path).length;
  return actionButton(
    count === 1 ? 'Tailor the next step with AI' : `Tailor the next ${count} with AI`,
    actions.tailorPath,
    { kind: 'primary', focusKey: 'tailor-path' },
  );
}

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
