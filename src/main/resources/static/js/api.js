// Client for the HTTP API described in docs/api-contract.md. The only module that knows its URLs.

const BASE = '/api/v1';

/** Longer than the service's own 45 s budget for an LLM call, so the service answers first. */
const TIMEOUT_MILLIS = 90_000;

/** A failed request. `status` is 0 when no answer arrived at all. */
export class ApiError extends Error {
  /** @param fieldErrors the problem detail's `errors`: `[{ field, message }]` */
  constructor(status, detail, fieldErrors = []) {
    super(detail);
    this.name = 'ApiError';
    this.status = status;
    this.fieldErrors = fieldErrors;
  }
}

async function request(method, path, body) {
  let response;
  try {
    response = await fetch(BASE + path, {
      method,
      headers: {
        Accept: 'application/json, application/problem+json',
        ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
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
  return new ApiError(response.status, detail, body.errors ?? []);
}

/** Resolves to null when the request fails with one of these statuses, which are expected. */
const absentOn = (statuses) => (error) => {
  if (error instanceof ApiError && statuses.includes(error.status)) return null;
  throw error;
};

const learner = (id) => `/learners/${encodeURIComponent(id)}`;

export const api = {
  skills: () => request('GET', '/skills'),
  goalTemplates: () => request('GET', '/goal-templates'),

  learners: () => request('GET', '/learners'),
  learner: (id) => request('GET', learner(id)),
  createLearner: (profile) => request('POST', '/learners', profile),
  updateLearner: (id, profile) => request('PUT', learner(id), profile),
  deleteLearner: (id) => request('DELETE', learner(id)),
  rateSkill: (id, skillId, rating) => request('PUT', `${learner(id)}/skills/${skillId}`, rating),
  forgetSkill: (id, skillId) => request('DELETE', `${learner(id)}/skills/${skillId}`),
  setGoal: (id, goal) => request('PUT', `${learner(id)}/goal`, goal),

  /** The gap, or null while the learner has no goal (409). */
  gap: (id) => request('GET', `${learner(id)}/gap`).catch(absentOn([409])),
  requireSkill: (id, skillId, targetLevel) =>
    request('PUT', `${learner(id)}/gap/skills/${skillId}`, { targetLevel }),
  waiveSkill: (id, skillId) => request('DELETE', `${learner(id)}/gap/skills/${skillId}`),

  /** The path, or null when none was generated (404) or there is no goal yet (409). */
  path: (id) => request('GET', `${learner(id)}/path`).catch(absentOn([404, 409])),
  generatePath: (id) => request('POST', `${learner(id)}/path`),
  tailorPath: (id) => request('POST', `${learner(id)}/path/tailoring`),
  completeStep: (id, stepId) =>
    request('POST', `${learner(id)}/path/steps/${encodeURIComponent(stepId)}/completion`),

  agent: () => request('GET', '/agent'),
  injectFault: (fault) => request('PUT', '/agent/fault-injection', { fault }),
};
