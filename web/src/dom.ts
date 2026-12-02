// Tiny DOM helpers. Text is always set with textContent, never as HTML, so food names cannot inject markup.
type Kid = Node | string | null | false | undefined;
type Props = Record<string, any> | null;

function apply(el: Element, props: Props, kids: Kid[]) {
  for (const [k, v] of Object.entries(props ?? {})) {
    if (v == null || v === false) continue;
    if (k.startsWith("on")) el.addEventListener(k.slice(2).toLowerCase(), v);
    else if (k === "class") el.setAttribute("class", v);
    else if (k === "vars") for (const [n, x] of Object.entries<string>(v)) (el as HTMLElement).style.setProperty(n, x);
    else if (k === "value" || k === "checked" || k === "disabled") (el as any)[k] = v;
    else el.setAttribute(k, v === true ? "" : String(v));
  }
  for (const kid of kids) if (kid != null && kid !== false) el.append(kid);
}

export function h(tag: string, props: Props = null, ...kids: Kid[]): HTMLElement {
  const el = document.createElement(tag); apply(el, props, kids); return el;
}
export function svg(tag: string, props: Props = null, ...kids: Kid[]): SVGElement {
  const el = document.createElementNS("http://www.w3.org/2000/svg", tag); apply(el, props, kids); return el;
}

/** Bottom sheet over the page. Returns a close function. */
export function sheet(build: (close: () => void) => Kid[]): () => void {
  const scrim = h("div", { class: "scrim" });
  const close = () => scrim.remove();
  const box = h("div", { class: "sheet" }, ...build(close));
  scrim.append(box);
  scrim.addEventListener("click", e => { if (e.target === scrim) close(); });
  document.body.append(scrim);
  return close;
}

let toastEl: HTMLElement | null = null;
export function toast(text: string, action?: { label: string; run: () => void }, ms = 6000) {
  toastEl?.remove();
  const el = h("div", { class: "toast", role: "status" }, h("span", { class: "grow" }, text));
  if (action) el.append(h("button", { onClick: () => { el.remove(); action.run(); } }, action.label));
  document.body.append(el); toastEl = el;
  setTimeout(() => el.remove(), ms);
}

export const fmt = (v: number) => String(Math.round(v));
export const fmt1 = (v: number) => String(Math.round(v * 10) / 10);
