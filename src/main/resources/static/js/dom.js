// Small helpers for building DOM nodes. Text always becomes a text node, never markup, so nothing
// a learner or the LLM wrote can be interpreted as HTML.

/**
 * Creates an element. Props starting with "on" are listeners, `dataset` and `value` are assigned,
 * the rest are attributes; null, undefined and false leave the attribute out.
 */
export function h(tag, props = {}, ...children) {
  const { dataset, value, ...rest } = props;
  const node = document.createElement(tag);
  for (const [name, setting] of Object.entries(rest)) {
    if (setting === null || setting === undefined || setting === false) continue;
    if (name.startsWith('on')) node.addEventListener(name.slice(2), setting);
    else node.setAttribute(name, setting === true ? '' : String(setting));
  }
  Object.assign(node.dataset, dataset);
  node.append(...present(children));
  if (value !== undefined) node.value = value; // after the children, so a select finds its option
  return node;
}

/** Replaces a container's content and keeps keyboard focus on the control with the same key. */
export function replace(container, ...children) {
  const focused = container.contains(document.activeElement)
    ? document.activeElement.dataset.focusKey
    : undefined;
  container.replaceChildren(...present(children));
  if (focused) focusByKey(focused);
}

export function focusByKey(key) {
  const target = document.querySelector(`[data-focus-key="${CSS.escape(key)}"]`);
  target?.focus({ preventScroll: true });
  return target !== null && document.activeElement === target;
}

/**
 * Remembers where keyboard focus is before an action disables or redraws the focused control, and
 * puts it back afterwards: on the same control, or on its section when the control is gone.
 */
export function rememberFocus() {
  const origin = document.activeElement;
  const key = origin?.dataset?.focusKey;
  const section = origin?.closest?.('section[id]');
  return () => {
    if (document.activeElement !== document.body) return;
    if (origin?.isConnected && !origin.disabled) origin.focus({ preventScroll: true });
    if (document.activeElement !== document.body) return;
    if (key && focusByKey(key)) return;
    if (section && !section.hidden) {
      section.tabIndex = -1;
      section.focus({ preventScroll: true });
    }
  };
}

const ICONS = {
  close: 'M4 4l8 8M12 4l-8 8',
  check: 'M3 8.5l3.2 3.2L13 4.8',
  chevron: 'M6 3.5L10.5 8 6 12.5',
};

export function icon(name) {
  const svgNamespace = 'http://www.w3.org/2000/svg';
  const svg = document.createElementNS(svgNamespace, 'svg');
  svg.setAttribute('viewBox', '0 0 16 16');
  svg.setAttribute('class', `icon icon-${name}`);
  svg.setAttribute('aria-hidden', 'true');
  const path = document.createElementNS(svgNamespace, 'path');
  path.setAttribute('d', ICONS[name]);
  svg.append(path);
  return svg;
}

function present(children) {
  return children
    .flat(Infinity)
    .filter((child) => child !== null && child !== undefined && child !== false);
}
