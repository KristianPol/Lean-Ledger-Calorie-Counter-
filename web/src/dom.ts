// Tiny DOM helpers. Text is always set with textContent, never as HTML, so food names cannot inject markup.
type Kid = Node | string | null | false | undefined;
type Props = Record<string, any> | null;

function apply(el: Element, props: Props, kids: Kid[]) {
  for (const [k, v] of Object.entries(props ?? {})) {
    if (v == null || v === false) continue;
    if (k.startsWith("on")) el.addEventListener(k.slice(2).toLowerCase(), v);
    else if (k === "class") el.setAttribute("class", v);
    else if (k === "style") (el as HTMLElement).style.cssText = v;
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

/** Device pixels to rem, so no style ever receives a pixel value. */
export const rem = () => parseFloat(getComputedStyle(document.documentElement).fontSize) || 16;
export const toRem = (distance: number) => distance / rem();

const reduced = () => matchMedia("(prefers-reduced-motion: reduce)").matches;

/** Bottom sheet over the page. Returns a close function.
    A full sheet takes the whole screen, for the flows the plan calls full-screen.
    A sheet can be dragged down: it follows the finger and the backdrop fades with it. */
export function sheet(build: (close: () => void) => Kid[], full = false): () => void {
  const scrim = h("div", { class: full ? "scrim full" : "scrim" });
  const box = h("div", { class: (full ? "sheet full" : "sheet") + (reduced() ? "" : " rise") });
  let closing = false;
  const close = () => {
    if (closing) return;
    closing = true;
    scrim.style.pointerEvents = "none";
    if (reduced()) { scrim.remove(); return; }
    box.style.transition = `transform var(--dur-base) var(--ease-out)`;
    scrim.style.transition = `opacity var(--dur-base) var(--ease-out)`;
    box.style.transform = "translateY(100%)";
    scrim.style.opacity = "0";
    setTimeout(() => scrim.remove(), 300);
  };
  if (!full) box.append(h("div", { class: "grab", "aria-hidden": "true" }));
  for (const kid of build(close)) if (kid != null && kid !== false) box.append(kid);
  scrim.append(box);
  scrim.addEventListener("click", e => { if (e.target === scrim) close(); });
  document.body.append(scrim);
  if (!full) dragDown(scrim, box, close);
  return close;
}

/** Drag a sheet down to dismiss it. The sheet follows the finger; past 35% or a flick, it closes. */
function dragDown(scrim: HTMLElement, box: HTMLElement, close: () => void) {
  if (reduced()) return;
  let from: { y: number; t: number } | null = null;
  let dy = 0;
  box.addEventListener("pointerdown", e => {
    if (e.pointerType === "mouse" && e.button !== 0) return;
    if ((e.target as Element).closest("input, select, textarea, button, a, label")) return;
    if (box.scrollTop > 0) return;
    from = { y: e.clientY, t: Date.now() };
    dy = 0;
  });
  box.addEventListener("pointermove", e => {
    if (!from) return;
    dy = e.clientY - from.y;
    if (dy <= 0) { box.style.transform = ""; scrim.style.opacity = ""; return; }
    if (e.cancelable) e.preventDefault();
    box.classList.add("dragging");
    box.style.transform = `translateY(${toRem(dy)}rem)`;
    scrim.style.opacity = String(Math.max(0, 1 - dy / box.getBoundingClientRect().height * 0.9));
  });
  const end = () => {
    if (!from) return;
    const height = box.getBoundingClientRect().height;
    const flick = dy > 0 && (Date.now() - from.t) < 300 && dy > height * 0.12;
    from = null;
    box.classList.remove("dragging");
    if (dy > height * 0.35 || flick) close();
    else {
      box.style.transition = `transform var(--dur-fast) var(--ease-out)`;
      scrim.style.transition = `opacity var(--dur-fast) var(--ease-out)`;
      box.style.transform = "";
      scrim.style.opacity = "";
      setTimeout(() => { box.style.transition = ""; scrim.style.transition = ""; }, 200);
    }
  };
  box.addEventListener("pointerup", end);
  box.addEventListener("pointercancel", end);
  box.addEventListener("pointerleave", () => { if (from) end(); });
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
