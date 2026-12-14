// Which steps the LLM coach has tailored and which it would take next, and the requests to it that
// this browser has sent and may still be waiting for.

import { readJson, writeJson } from './storage.js';

/** The service tailors at most this many steps per request, see docs/api-contract.md. */
export const BATCH_SIZE = 8;

const REQUESTS_KEY = 'waypoint.coaching';

/** The service gives the coach 45 seconds; after this, no answer is coming any more. */
const MAX_WAIT_MILLIS = 50_000;

export const isTailored = ({ guidance }) => guidance.source === 'AGENT';

export const pendingSteps = ({ steps }) => steps.filter(({ status }) => status !== 'DONE');

/** The steps the next request to the coach is about: the first pending ones it has not tailored. */
export const nextToTailor = (path) =>
  pendingSteps(path)
    .filter((step) => !isTailored(step))
    .slice(0, BATCH_SIZE);

export const mayStillRun = ({ startedAt }) => Date.now() - startedAt < MAX_WAIT_MILLIS;

const requestsUnderWay = () =>
  Object.entries(readJson(REQUESTS_KEY, {})).filter(([, request]) => mayStillRun(request));

// A request outlives the page that sent it: the service finishes the work even when the page is
// reloaded. Keeping a note of it lets the next page wait for the result instead of asking twice.
export const noteRequest = (learnerId, { startedAt, stepIds }) =>
  writeJson(
    REQUESTS_KEY,
    Object.fromEntries([...requestsUnderWay(), [learnerId, { startedAt, stepIds }]]),
  );

export const clearRequest = (learnerId) =>
  writeJson(
    REQUESTS_KEY,
    Object.fromEntries(requestsUnderWay().filter(([id]) => id !== learnerId)),
  );

/** A request that another page of this browser sent and that may still be running, or null. */
export const requestUnderWay = (learnerId) =>
  Object.fromEntries(requestsUnderWay())[learnerId] ?? null;
