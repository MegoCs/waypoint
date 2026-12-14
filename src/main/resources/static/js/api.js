// Client for the HTTP API described in docs/api-contract.md. The only module that knows its URLs,
// and the only one that sends access keys.

import { accessKeyOf } from './profiles.js';

const BASE = '/api/v1';

/** Longer than the service's own 45 s budget for an LLM call, so the service answers first. */
const TIMEOUT_MILLIS = 90_000;

/** A failed request. `status` is 0 when no answer arrived at all. */
export class ApiError extends Error {
  /**
   * @param fieldErrors the problem detail's `errors`: `[{ field, message }]`
   * @param retryAfter how many seconds the service asks to wait, or null
   */
  constructor(status, detail, fieldErrors = [], retryAfter = null) {
    super(detail);
    this.name = 'ApiError';
    this.status = status;
    this.fieldErrors = fieldErrors;
    this.retryAfter = retryAfter;
  }
}

async function request(method, path, body, accessKey = null) {
  let response;
  try {
    response = await fetch(BASE + path, {
      method,
      headers: {
        Accept: 'application/json, application/problem+json',
        ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
        ...(accessKey === null ? {} : { Authorization: `Bearer ${accessKey}` }),
      },
      body: body === undefined ? undefined : JSON.stringify(body),
      signal: AbortSignal.timeout(TIMEOUT_MILLIS),
    });
  } catch (cause) {
    throw new ApiError(
      0,
      cause.name === 'TimeoutError'
        ? 'The service did not answer in time.'
        : 'The service could not be reached. Check that it is running.',
    );
  }
  if (!response.ok) throw await problem(response);
  return response.status === 204 ? null : response.json();
}

async function problem(response) {
  // A proxy or a crashed service may answer with something that is not a problem detail.
  const body = await response.json().catch(() => ({}));
  const detail = body.detail ?? body.title ?? `The service answered with status ${response.status}.`;
  // The header may also hold a date, which this service does not use.
  const retryAfter = Number.parseInt(response.headers.get('Retry-After'), 10) || null;
  return new ApiError(response.status, detail, body.errors ?? [], retryAfter);
}

/** Resolves to null when the request fails with one of these statuses, which are expected. */
const absentOn = (statuses) => (error) => {
  if (error instanceof ApiError && statuses.includes(error.status)) return null;
  throw error;
};

/** A request for one learner's data, which the service answers only with that learner's key. */
const learnerRequest = (method, id, path = '', body = undefined, accessKey = accessKeyOf(id)) =>
  request(method, `/learners/${encodeURIComponent(id)}${path}`, body, accessKey);

export const api = {
  skills: () => request('GET', '/skills'),
  goalTemplates: () => request('GET', '/goal-templates'),

  /** Resolves to `{ accessKey, learner }`; the service never shows the key again. */
  createLearner: (profile) => request('POST', '/learners', profile),
  learner: (id) => learnerRequest('GET', id),
  /** Reads a learner with a key this browser has not stored, which is how a key is checked. */
  learnerWithKey: (id, accessKey) => learnerRequest('GET', id, '', undefined, accessKey),
  updateLearner: (id, profile) => learnerRequest('PUT', id, '', profile),
  deleteLearner: (id) => learnerRequest('DELETE', id),
  rateSkill: (id, skillId, rating) => learnerRequest('PUT', id, `/skills/${skillId}`, rating),
  forgetSkill: (id, skillId) => learnerRequest('DELETE', id, `/skills/${skillId}`),
  setGoal: (id, goal) => learnerRequest('PUT', id, '/goal', goal),

  /** The gap, or null while the learner has no goal (409). */
  gap: (id) => learnerRequest('GET', id, '/gap').catch(absentOn([409])),
  requireSkill: (id, skillId, targetLevel) =>
    learnerRequest('PUT', id, `/gap/skills/${skillId}`, { targetLevel }),
  waiveSkill: (id, skillId) => learnerRequest('DELETE', id, `/gap/skills/${skillId}`),

  /** The path, or null when none was generated (404) or there is no goal yet (409). */
  path: (id) => learnerRequest('GET', id, '/path').catch(absentOn([404, 409])),
  /** Creates or replans the path without waiting for the LLM coach; `tailorPath` asks it. */
  planPath: (id) => learnerRequest('POST', id, '/path?tailor=false'),
  tailorPath: (id) => learnerRequest('POST', id, '/path/tailoring'),
  completeStep: (id, stepId) =>
    learnerRequest('POST', id, `/path/steps/${encodeURIComponent(stepId)}/completion`),

  agent: () => request('GET', '/agent'),
  injectFault: (fault) => request('PUT', '/agent/fault-injection', { fault }),
};
