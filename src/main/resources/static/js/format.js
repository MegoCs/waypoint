// How values of the API contract read on screen.

export const LEVELS = ['BEGINNER', 'INTERMEDIATE', 'ADVANCED', 'EXPERT'];

const LEVEL_LABELS = {
  NONE: 'None',
  BEGINNER: 'Beginner',
  INTERMEDIATE: 'Intermediate',
  ADVANCED: 'Advanced',
  EXPERT: 'Expert',
};

export const GOAL_KINDS = { ROLE: 'Role', PROJECT: 'Project', STACK: 'Stack' };

const DATE = new Intl.DateTimeFormat('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
const TIME = new Intl.DateTimeFormat('en-GB', { hour: '2-digit', minute: '2-digit' });

export const levelLabel = (level) => LEVEL_LABELS[level] ?? level;

/** How many of the four levels are reached: 0 for NONE, 4 for EXPERT. */
export const levelRank = (level) => LEVELS.indexOf(level) + 1;

export const hours = (count) => `${count} h`;

export const plural = (count, noun) => `${count} ${noun}${count === 1 ? '' : 's'}`;

/** Formats a calendar date (YYYY-MM-DD) without shifting it through a time zone. */
export function calendarDate(isoDate) {
  const [year, month, day] = isoDate.split('-').map(Number);
  return DATE.format(new Date(year, month - 1, day));
}

/** Formats an instant in local time: the time alone for today, with the date otherwise. */
export function moment(isoInstant) {
  const instant = new Date(isoInstant);
  const isToday = instant.toDateString() === new Date().toDateString();
  return isToday ? TIME.format(instant) : `${DATE.format(instant)}, ${TIME.format(instant)}`;
}
