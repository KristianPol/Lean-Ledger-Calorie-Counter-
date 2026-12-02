import { h } from "./dom";

// Renders the small subset of Markdown the policy files use. Text is set with textContent, never as HTML,
// and only http(s) links are made clickable.
const INLINE = /\*\*(.+?)\*\*|`([^`]+)`|(https?:\/\/[^\s)]+)/g;

function inline(text: string): (Node | string)[] {
  const out: (Node | string)[] = [];
  let last = 0;
  for (const m of text.matchAll(INLINE)) {
    out.push(text.slice(last, m.index));
    if (m[1] != null) out.push(h("strong", null, m[1]));
    else if (m[2] != null) out.push(h("code", null, m[2]));
    else {
      const url = m[3].replace(/[.,;]+$/, "");
      out.push(h("a", { href: url, target: "_blank", rel: "noopener noreferrer" }, url));
      out.push(m[3].slice(url.length));
    }
    last = m.index! + m[0].length;
  }
  out.push(text.slice(last));
  return out;
}

export function renderMarkdown(src: string): HTMLElement[] {
  const out: HTMLElement[] = [];
  let para: string[] = [], list: string[] = [];
  const flush = () => {
    if (para.length) out.push(h("p", null, ...inline(para.join(" ")))); para = [];
    if (list.length) out.push(h("ul", null, ...list.map(i => h("li", null, ...inline(i))))); list = [];
  };
  for (const line of src.split("\n")) {
    if (/^# /.test(line)) { flush(); continue; } // the sheet shows its own title
    if (/^## /.test(line)) { flush(); out.push(h("h3", null, line.slice(3))); }
    else if (/^- /.test(line)) { if (para.length) flush(); list.push(line.slice(2)); }
    else if (!line.trim()) flush();
    else if (list.length && /^\s+/.test(line)) list[list.length - 1] += " " + line.trim();
    else { if (list.length) flush(); para.push(line.trim()); }
  }
  flush();
  return out;
}
