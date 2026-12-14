// Which steps the LLM coach has tailored and which it would take next.

/** The service tailors at most this many steps per request, see docs/api-contract.md. */
export const BATCH_SIZE = 8;

export const isTailored = ({ guidance }) => guidance.source === 'AGENT';

export const pendingSteps = ({ steps }) => steps.filter(({ status }) => status !== 'DONE');

/** The steps the next request to the coach is about: the first pending ones it has not tailored. */
export const nextToTailor = (path) =>
  pendingSteps(path)
    .filter((step) => !isTailored(step))
    .slice(0, BATCH_SIZE);
