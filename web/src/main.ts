import "./style.css";
import { h, svg, sheet, toast, fmt, fmt1, toRem } from "./dom";
import {
  CustomFood, Entry, Food, MEALS, carbsOf, carbsShown, Macros, SavedMeal, ZERO, NUTRIENTS, addDays, diaryText, entryToJson, fromPercent, makeEntry, mealsToCopy,
  newId, oneServing, parseAmount, parseDate, streak, tef, today, total, withGrams,
} from "./model";
import { ACTIVITY_FACTOR, BASELINE_STEPS,
  AGES, Activity, Aim, Body, CUSTOM_DEFICIT, CUSTOM_SURPLUS, DEFICITS, FAST_HOURS, HEIGHTS_CM, SURPLUSES, WEIGHTS_KG,
  allowedAim, bmi, canFast, plan,
} from "./nutrition";
import { swipeStep, currentBody, dailyMovement, daySteps, usesBurn } from "./days";
import { ringStops } from "./model";
import { IdbBackend } from "./idb";
import { Store } from "./store";
import { readBackup, writeBackup } from "./backup";
import { barcodeFood, searchFoods } from "./api";
import { startScan } from "./scan";
import { diaryCsv, weightsCsv } from "./csv";
import { renderMarkdown } from "./md";
import privacyMd from "../../PRIVACY.md?raw";
import termsMd from "../../TERMS.md?raw";
import thirdPartyMd from "../../THIRD_PARTY.md?raw";
import securityMd from "../../SECURITY.md?raw";
import changelogMd from "../../CHANGELOG.md?raw";
import {
  COMPLETE_DAY_KCAL, CORRECTION_MINIMUM, CORRECTION_WAIT_DAYS, ESTIMATE_DAYS, MIN_FOOD_DAYS, MIN_WEIGH_INS, MIN_WEIGH_SPAN,
  estimateMaintenance, losingTooFast, nextCorrection, plausible, weekSummary, weightTrend,
} from "./insights";
import {
  COMMON_LIFTS, Lift, MAX_SET_KG, MAX_SET_REPS, MEASURES, MEASURE_CM, Workout, lastTime, liftNames, liftProgress, measureSummary,
  records, setCount, workoutVolume,
} from "./training";
import { distinctFoods, matches, matchScore, ranked } from "./search";
import { COMMON_FOODS, SPORTS, STEPS_WARNING, burned, commonFoods, countsAsSteps, history } from "./suggestions";
import { lastAmount, mealNow, rankForMeal } from "./logging";

type Tab = "home" | "workout" | "food" | "profile" | "progress" | "log";
const TABS: [Tab, string][] = [["home", "Home"], ["workout", "Workout"], ["food", "Food"], ["profile", "Profile"]];

let store: Store;
let backend: IdbBackend;
let persisted: boolean | null = null;
const ui = { range: 7, tab: "home" as Tab, date: today(), meal: MEALS[0], query: "", online: [] as Food[], status: "", updateReady: null as null | (() => void) };
const root = () => document.getElementById("app")!;

// ---------- helpers ----------

const num = (el: HTMLElement) => (el as HTMLInputElement).value;
const field = (label: string, input: HTMLElement) => [h("label", null, label), input];
const inputEl = (props: Record<string, any>) => h("input", { inputmode: "decimal", autocomplete: "off", ...props });
const selectEl = (opts: [string, string][], value: string, props: Record<string, any> = {}) =>
  h("select", props, ...opts.map(([v, l]) => h("option", { value: v, selected: v === value }, l)));
const err = (msg: string) => toast(msg, undefined, 4000);

function dateLabel(d: string) {
  if (d === today()) return "Today";
  if (d === addDays(today(), -1)) return "Yesterday";
  return parseDate(d).toLocaleDateString(undefined, { weekday: "short", day: "numeric", month: "short" });
}

/** Food per 100 g from a logged entry, so past entries can be logged again. */
function foodFromEntry(e: Entry): Food {
  const f = 100 / e.grams!;
  return {
    name: e.name, servingGrams: e.servingGrams, extra: Object.fromEntries(Object.entries(e.extra).map(([k, v]) => [k, v * f])),
    per100: { kcal: e.macros.kcal * f, protein: e.macros.protein * f, carbs: e.macros.carbs * f, fat: e.macros.fat * f },
  };
}

function entryFor(food: Food, grams: number, date: string, meal: string, id = newId()): Entry {
  const f = grams / 100;
  return makeEntry({
    id, date, meal, name: food.name, grams, servingGrams: food.servingGrams,
    macros: { kcal: food.per100.kcal * f, protein: food.per100.protein * f, carbs: food.per100.carbs * f, fat: food.per100.fat * f },
    extra: Object.fromEntries(Object.entries(food.extra).map(([k, v]) => [k, v * f])),
  });
}

function keepHistory() {
  if (store.keepHistory()) toast("Your trend adjustment was removed, because the burn calculation changed.");
}
function afterChange() { keepHistory(); render(); }

// ---------- shared pieces ----------

/** A drawn chevron, used for the folded sections. */
function chevron() {
  return svg("svg", { class: "chev", viewBox: "0 0 18 18", "aria-hidden": "true" },
    svg("path", { d: "M7 4 L12 9 L7 14", fill: "none", stroke: "currentColor", "stroke-width": 2, "stroke-linecap": "round", "stroke-linejoin": "round" }));
}

/** The "more" control on a meal or exercise card. */
function dotsMark() {
  return svg("svg", { class: "dots", viewBox: "0 0 20 20", "aria-hidden": "true" },
    ...[3, 10, 17].map(x => svg("circle", { cx: x, cy: 10, r: 1.6, fill: "currentColor" })));
}

/** A small sheet of actions for the "more" button. */
function actionMenu(title: string, actions: [string, () => void][]) {
  sheet(close => [h("h2", null, title),
    ...actions.map(([label, run]) => h("button", { class: "block", onClick: () => { close(); run(); } }, label)),
    h("button", { class: "text block", onClick: close }, "Close")]);
}

/** Food rows and set rows share one horizontal drag. Returns the element and a way to close it. */
function swipeRow(content: HTMLElement, actionLabel: string, onDelete: () => void) {
  const action = h("button", { class: "action", "aria-label": actionLabel, onClick: onDelete }, actionLabel);
  const el = h("div", { class: "swipe" }, action, h("div", { class: "content" }, content));
  el.dataset.open = "false";
  horizontalDrag(el, (dx, width) => {
    const max = width;
    const x = Math.max(-max, Math.min(0, dx));
    content.style.transform = x === 0 ? "" : `translateX(${toRem(x)}rem)`;
    return x;
  }, (dx, width, flick) => {
    const open = dx < -width * 0.4 || (flick && dx < 0);
    content.style.transition = "transform var(--dur-base) var(--ease-out)";
    content.style.transform = open ? `translateX(${toRem(-width)}rem)` : "";
    el.dataset.open = String(open);
    setTimeout(() => { content.style.transition = ""; }, 320);
    if (dx < -width * 0.6) { onDelete(); return; }
  });
  return el;
}

/** Pointer drag that only starts once the movement is clearly horizontal, so vertical scrolling still works. */
function horizontalDrag(el: HTMLElement, move: (dx: number, width: number) => number, end: (dx: number, width: number, flick: boolean) => void) {
  let from: { x: number; y: number; t: number } | null = null;
  let width = 0;
  el.addEventListener("pointerdown", e => {
    if (e.pointerType === "mouse" && e.button !== 0) return;
    if ((e.target as Element).closest("input, select, textarea, a")) return;
    from = { x: e.clientX, y: e.clientY, t: Date.now() };
    width = el.getBoundingClientRect().width;
  });
  el.addEventListener("pointermove", e => {
    if (!from) return;
    const dx = e.clientX - from.x, dy = e.clientY - from.y;
    if (Math.abs(dy) > Math.abs(dx) && Math.abs(dy) > 6) { from = null; return; }
    if (Math.abs(dx) < 6) return;
    if (e.cancelable) e.preventDefault();
    move(dx, width);
  });
  const done = (e: PointerEvent) => {
    if (!from) return;
    const dx = e.clientX - from.x, flick = Date.now() - from.t < 300 && Math.abs(dx) > 24;
    from = null;
    end(dx, width, flick);
  };
  el.addEventListener("pointerup", done);
  el.addEventListener("pointercancel", () => { if (from) { from = null; end(0, width, false); } });
}

/** The four meal chips, equal width on one line. */
function mealChips(onChange: (meal: string) => void) {
  return h("div", { class: "seg meal-chips", role: "group", "aria-label": "Meal" }, ...MEALS.map(m => h("button", {
    class: m === ui.meal ? "on" : "", "aria-pressed": m === ui.meal ? "true" : "false",
    onClick: (e: Event) => {
      ui.meal = m;
      const box = (e.currentTarget as HTMLElement).parentElement!;
      box.querySelectorAll("button").forEach(b => { b.classList.toggle("on", b === e.currentTarget); b.setAttribute("aria-pressed", String(b === e.currentTarget)); });
      onChange(m);
    },
  }, m)));
}

/** Sections that fold shut. The set remembers which ones are open, so a re-render keeps them open. */
const openFolds = new Set<string>();

function fold(key: string, title: string, ...body: (Node | null | false)[]) {
  const box = h("details", { class: "fold", open: openFolds.has(key) },
    h("summary", null, h("h2", null, title), chevron()),
    h("div", { class: "body" }, ...body));
  // The toggle event is queued, so a control in the body could re-render before it fires.
  box.querySelector("summary")!.addEventListener("click", () => {
    if (!(box as HTMLDetailsElement).open) openFolds.add(key); else openFolds.delete(key);
  });
  return box;
}

/** Progress arc. It starts at the top and runs clockwise. */
function arc(frac: number, r: number): string {
  if (frac <= 0) return "";
  const a = frac * 2 * Math.PI;
  return `M90 ${90 - r} A${r} ${r} 0 ${frac > 0.5 ? 1 : 0} 1 ${(90 + r * Math.sin(a)).toFixed(2)} ${(90 - r * Math.cos(a)).toFixed(2)}`;
}

/** What is left of a day's budget: the target, plus burned calories when the target is fixed, minus food. */
function balanceOf(date: string) {
  const t = store.targetFor(date);
  if (!t) return null;
  const burned = t.deficit == null ? store.addedCalories(date) : 0, eaten = total(store.entries(date));
  return { t, burned, eaten, budget: t.goal.kcal + burned, left: t.goal.kcal + burned - eaten.kcal };
}

const group = (n: number) => Math.round(n).toLocaleString();
const equation = (b: NonNullable<ReturnType<typeof balanceOf>>) =>
  `${b.t.deficit == null ? "Goal" : "Target"} ${group(b.t.goal.kcal)} − Food ${group(b.eaten.kcal)}${b.burned > 0 ? ` + Burned ${group(b.burned)}` : ""}`;

const calm = () => matchMedia("(prefers-reduced-motion: reduce)").matches;
let shownBalance: { key: string; value: number } | null = null;

/** The big number. Rolls from the last value shown for [key]. Red only when over. */
function balanceNumber(left: number, key: string) {
  const value = Math.round(left), from = shownBalance?.key === key ? shownBalance.value : null;
  shownBalance = { key, value };
  const el = h("div", { class: "balance" + (value < 0 ? " over" : ""), role: "img", "aria-label": `${group(Math.abs(value))} kcal ${value >= 0 ? "left" : "over"}` }, group(Math.abs(value)));
  if (from != null && from !== value && !calm()) {
    const start = performance.now(), a = Math.abs(from), z = Math.abs(value);
    const step = (now: number) => {
      const t = Math.min(1, (now - start) / 400);
      el.textContent = group(a + (z - a) * (1 - (1 - t) ** 3));
      if (t < 1) requestAnimationFrame(step);
    };
    requestAnimationFrame(step);
  }
  return el;
}

/** The balance, what it is made of, and optionally the calorie ring. */
function hero(b: NonNullable<ReturnType<typeof balanceOf>>, key: string, withRing: boolean) {
  return h("div", { class: "hero" }, h("div", { class: "grow" }, balanceNumber(b.left, key),
    h("div", { class: "muted" }, b.left >= 0 ? "kcal left" : "kcal over"), h("p", { class: "muted small" }, equation(b))),
    withRing && ring(b.eaten, b.budget));
}

function ring(eaten: Macros, target: number) {
  const r = 70, left = target - eaten.kcal;
  const colors = ["var(--macro-protein)", "var(--macro-carbs)", "var(--macro-fat)", "var(--accent)"];
  let drawn = 0;
  const slices = ringStops(eaten, target).map((end, i) => ({ end, color: colors[i] }))
    .filter(s => s.end > drawn + 0.001 && (drawn = s.end, true));
  return svg("svg", { class: "ring", viewBox: "0 0 180 180", role: "img", "aria-label": `${fmt(eaten.kcal)} of ${fmt(target)} calories eaten, ${fmt(Math.abs(left))} ${left >= 0 ? "left" : "over"}` },
    svg("circle", { cx: 90, cy: 90, r, fill: "none", stroke: "var(--raised)", "stroke-width": 16 }),
    // Longest first: each shorter slice is drawn over it, which leaves rounded joins without gaps.
    ...slices.reverse().map(s => svg("path", { d: arc(Math.min(s.end, 0.9995), r), fill: "none", stroke: s.color, "stroke-width": 16, "stroke-linecap": "round" })));
}

/** Everything known about one day's food: macros against the target, then other nutrients. */
function nutritionSheet(date: string) {
  sheet(close => {
    const day = store.entries(date), eaten = total(day), goal = store.targetFor(date)?.goal;
    const row = (label: string, value: string, detail?: string, sub = false) =>
      h("div", { class: sub ? "item sub" : "item" }, h("span", { class: "grow" }, label, detail ? h("div", { class: "muted small" }, detail) : null), h("span", null, value));
    const macro = (label: string, got: number, target: number | undefined, unit: string, perGram: number) => {
      const bits: string[] = [];
      if (target != null) bits.push(`${fmt(Math.abs(target - got))} ${target >= got ? "left" : "over"}`);
      if (perGram && eaten.kcal > 0) bits.push(`${fmt(got * perGram / eaten.kcal * 100)}% of calories`);
      return row(label, `${fmt(got)}${target != null ? ` / ${fmt(target)}` : ""} ${unit}`, bits.join(" · "));
    };
    // A nutrient total is incomplete when only some of the foods report it.
    const nutrient = (key: string) => {
      const x = NUTRIENTS.find(n => n.key === key)!, known = day.filter(e => e.extra[key] != null);
      const sum = known.reduce((s, e) => s + e.extra[key], 0) * x.perGram;
      return row(x.label, known.length ? `${fmt1(sum)}${known.length < day.length ? "+" : ""} ${x.unit}` : "—", undefined, x.sub);
    };
    const group = (title: string, keys: string[]) => [h("h2", { class: "pad" }, title), ...keys.map(nutrient)];
    const keys = NUTRIENTS.map(n => n.key), from = keys.indexOf("vitamin-a"), minerals = ["calcium", "iron", "magnesium", "zinc", "phosphorus"];
    return [h("h2", null, "Today's nutrition"),
      macro("Calories", eaten.kcal, goal?.kcal, "kcal", 0), macro("Protein", eaten.protein, goal?.protein, "g", 4),
      macro(store.netCarbs ? "Net carbs" : "Carbs", carbsOf(day, store.netCarbs), goal?.carbs, "g", 4), macro("Fat", eaten.fat, goal?.fat, "g", 9),
      ...group("Fats, fibre and salts", keys.slice(0, from)),
      ...group("Vitamins", keys.slice(from).filter(k => !minerals.includes(k))),
      ...group("Minerals", minerals),
      h("p", { class: "muted small" }, "— means no data. + means some foods have no data, so the real total may be higher. Many database foods list no vitamins."),
      h("button", { class: "text block", onClick: close }, "Close")];
  });
}

function macroBar(label: string, got: number, goal: number, color: string) {
  const pct = goal > 0 ? Math.min(100, (got / goal) * 100) : 0;
  const fill = h("i", { vars: { width: `${pct}%`, background: color } });
  return h("div", null, h("div", { class: "small macro-label" }, h("span", null, label), h("span", { class: "muted" }, `${fmt(got)} / ${fmt(goal)} g`)), h("div", { class: "bar" }, fill));
}

// ---------- Home ----------

function homeView() {
  const date = ui.date;
  const isToday = date === today();
  const target = store.targetFor(date);
  const eaten = total(store.entries(date));
  const bal = balanceOf(date);
  const days = streak(store.loggedDates(), today());
  const out: Node[] = [
    h("div", { class: "row center between", style: "margin-bottom:1rem" },
      h("h1", { class: "grow", style: "margin:0" }, isToday ? "Today" : dateLabel(date)),
      h("span", { class: "chip" }, days > 0 ? `${days} day${days === 1 ? "" : "s"} streak` : "No streak yet")),
    weekStrip(),
  ];

  if (!target) {
    out.push(h("div", { class: "card" }, h("h2", null, "Set your targets"),
      h("p", { class: "muted" }, "Answer a few questions to get calorie and macro targets. They are estimates, not medical advice."),
      h("button", { class: "primary block", onClick: () => quiz() }, "Start setup")));
  } else {
    const g = target.goal;
    const ringBox = ring(eaten, bal!.budget);
    const card = h("div", { class: "card balance-card tap", role: "button", tabindex: "0", "aria-label": "Open nutrition details",
      onClick: () => nutritionSheet(date), onKeydown: (e: KeyboardEvent) => { if (e.key === "Enter" || e.key === " ") nutritionSheet(date); } },
      h("div", { class: "top" },
        h("div", { class: "grow" },
          balanceNumber(bal!.left, date),
          h("div", { class: "muted" }, bal!.left >= 0 ? "kcal left" : "kcal over"),
          h("div", { class: "equation" }, equation(bal!))),
        ringBox,
        chevron()),
      h("div", { class: "macros" }, macroBar("Protein", eaten.protein, g.protein, "var(--macro-protein)"),
        macroBar(store.netCarbs ? "Net carbs" : "Carbs", carbsOf(store.entries(date), store.netCarbs), g.carbs, "var(--macro-carbs)"),
        macroBar("Fat", eaten.fat, g.fat, "var(--macro-fat)")));
    out.push(card);
  }

  out.push(waterCard(date));
  return out;
}

/** The Workout tab: start a session, or look back at the ones you have done. */
function workoutView() {
  const all = store.workouts().sort((a, b) => (a.date < b.date ? 1 : a.date > b.date ? -1 : b.id - a.id));
  const out: Node[] = [h("h1", null, "Workout"),
    h("div", { class: "row", style: "margin-bottom:1rem" },
      h("button", { class: "primary grow", onClick: () => workoutSheet(null) }, "Start workout"),
      h("button", { class: "grow", onClick: () => recordsSheet() }, "Personal records"))];
  const list = h("div", { class: "card" }, h("h2", null, "Your workouts"));
  for (const w of all.slice(0, 10)) {
    list.append(h("button", { class: "food-row", onClick: () => workoutSheet(w) },
      h("span", { class: "grow" }, h("span", { class: "name" }, w.name || "Workout"),
        h("span", { class: "serving" }, `${dateLabel(w.date)} · ${setCount(w)} ${setCount(w) === 1 ? "set" : "sets"}`)),
      h("span", { class: "muted" }, `${fmt(workoutVolume(w))} kg`)));
  }
  if (!all.length) list.append(h("p", { class: "muted small" }, "Log sets, reps and weight. Workouts add no calories."));
  out.push(list);
  return out;
}

/** The Profile tab: the safety net first, then progress and the folded sections. */
function profileView() {
  const out: Node[] = [h("h1", null, "Profile")];
  const reminder = backupReminder();
  if (reminder) out.push(reminder);
  if (ui.updateReady) out.push(updateBanner());
  out.push(h("div", { class: "card" }, h("h2", null, "Progress"),
    h("button", { class: "block", onClick: () => { ui.tab = "progress"; tabDir = 1; render(); } }, "Open progress")));
  out.push(...moreView());
  return out;
}

/** The day's exercise, note and share, kept on Profile now that the Diary is only food. */
function dayLog(date: string) {
  const ex = store.exercises(date);
  const exCard = h("div", { class: "card" }, h("div", { class: "row center between" }, h("h2", { style: "margin:0" }, "Exercise"),
    h("span", { class: "muted" }, `${fmt(ex.reduce((s, x) => s + x.kcal, 0))} kcal burned`)));
  for (const x of ex) {
    exCard.append(h("div", { class: "food-row" }, h("span", { class: "grow" }, x.name), h("span", { class: "muted" }, `${fmt(x.kcal)} kcal`),
      h("button", { class: "danger icon", "aria-label": `Delete ${x.name}`, onClick: () => confirmDelete(`Delete ${x.name}?`, () => store.deleteExercise(x.id)) }, crossMark())));
  }
  exCard.append(h("button", { class: "text", onClick: () => addExercise(date) }, "+ Add exercise"));
  const note = store.note(date);
  const noteCard = h("div", { class: "card" }, h("h2", null, "Note"),
    h("p", { class: note ? "" : "muted" }, note || "Nothing written for this day."),
    h("button", { class: "text", onClick: () => noteSheet(date, note) }, note ? "Edit note" : "+ Add note"));
  return [exCard, noteCard, h("button", { class: "block", onClick: () => shareDiary() }, "Share diary as text")];
}

function movement(date: string) {
  const s = store.settingsFor(date), b = currentBody(s);
  return b ? dailyMovement(s, b) : 0;
}

function updateBanner() {
  return h("div", { class: "banner" }, "A new version is ready. ", h("button", { class: "text", onClick: ui.updateReady! }, "Update now"));
}

/** True when there is data and no backup in the last 7 days. */
function backupNeeded(): boolean {
  if (!store.allEntries().length && !store.weights().length) return false;
  const last = store.lastBackup;
  if (!last) return true;
  const days = Math.round((parseDate(today()).getTime() - parseDate(last).getTime()) / 86_400_000);
  return days >= 7;
}

/** Browser data can be wiped, so ask for a backup when there is data and none in the last 7 days. */
function backupReminder() {
  if (!backupNeeded()) return null;
  const last = store.lastBackup;
  const days = last ? Math.round((parseDate(today()).getTime() - parseDate(last).getTime()) / 86_400_000) : Infinity;
  return h("div", { class: "banner" }, last ? `Your last backup was ${days} days ago. ` : "You have not made a backup yet. ",
    "Browser data can be erased.", h("div", { class: "pad" }, h("button", { class: "text", onClick: () => exportBackup() }, "Back up now")));
}

function waterVisual(ml: number, goal: number, actions?: Node) {
  const pct = Math.min(100, ml / goal * 100), cup = store.waterCup;
  const label = { role: "img", "aria-label": `${ml} of ${goal} ml of water` };
  if (store.waterStyle === "bar") return [h("div", { class: "bar", ...label }, h("i", { vars: { width: `${pct}%` } })), actions];
  if (store.waterStyle === "glasses") {
    return [h("div", { class: "glasses", ...label }, ...Array.from({ length: Math.min(24, Math.ceil(goal / cup)) }, (_, i) =>
      h("span", null, h("i", { vars: { height: `${Math.max(0, Math.min(1, (ml - i * cup) / cup)) * 100}%` } })))), actions];
  }
  // The water tile: a fill anchored to the bottom, with two waves drifting over its edge.
  const wave = (cls: string) => svg("svg", { class: "wave " + cls, viewBox: "0 0 200 10", preserveAspectRatio: "none", "aria-hidden": "true" },
    svg("path", { d: "M0 5 Q25 0 50 5 T100 5 T150 5 T200 5 V10 H0 Z" }));
  return h("div", { class: "water", ...label, vars: { "--pct": `${Math.round(ml / goal * 100)}` } },
    h("div", { class: "fill" }, wave("back"), wave("front")),
    h("output", { class: "label" }, `${Math.round(ml / goal * 100)}%`),
    actions);
}

function waterCard(date: string) {
  const ml = store.water(date), goal = store.waterGoal, cup = store.waterCup;
  const set = (v: number) => { store.addWater(date, v); render(); };
  // The buttons sit on the water, so the tile is the only thing the eye needs.
  const actions = h("div", { class: "actions" },
    h("button", { class: "minus", "aria-label": `Remove ${cup} millilitres`, onClick: () => set(-cup) }, "−"),
    h("button", { class: "plus", "aria-label": `Add ${cup} millilitres`, onClick: () => set(cup) }, `+ ${cup} ml`));
  const body = waterVisual(ml, goal, actions);
  return h("div", { class: "card" },
    h("div", { class: "row center between", style: "margin-bottom:0.75rem" }, h("h2", { style: "margin:0" }, "Water"), h("span", { class: "muted" }, `${ml} / ${goal} ml`)),
    ...(Array.isArray(body) ? body : [body]));
}

function waterSheet() {
  sheet(close => {
    const style = selectEl([["pool", "Pool"], ["glasses", "Glasses"], ["bar", "Bar"]], store.waterStyle);
    const cup = inputEl({ inputmode: "numeric", value: String(store.waterCup) });
    const goal = inputEl({ inputmode: "numeric", value: String(store.waterGoal) });
    return [h("h2", null, "Water"), ...field("Look", style), ...field("Glass size (ml)", cup), ...field("Daily goal (ml)", goal),
      h("button", { class: "primary block pad", onClick: () => {
        const c = parseAmount(num(cup)), g = parseAmount(num(goal));
        if (c == null || !Number.isInteger(c) || c < 50 || c > 1000) return err("Glass size: 50 to 1000 ml.");
        if (g == null || !Number.isInteger(g) || g < 250 || g > 10_000) return err("Daily goal: 250 to 10000 ml.");
        store.waterStyle = num(style); store.waterCup = c; store.waterGoal = g;
        close(); render();
      } }, "Save"),
      h("button", { class: "text block", onClick: close }, "Close")];
  });
}

function stepsCard(date: string) {
  const steps = store.steps(date);
  const box = inputEl({ inputmode: "numeric", value: steps ? String(steps) : "", placeholder: "Steps today", "aria-label": "Steps" });
  return h("div", { class: "card" }, h("h2", null, "Steps"),
    h("p", { class: "muted small" }, "A web app cannot read Apple Health. Type your steps, or paste them from an iPhone Shortcut."),
    h("div", { class: "row" }, h("div", { class: "grow" }, box), h("button", {
      onClick: () => {
        const v = box instanceof HTMLInputElement && box.value.trim() === "" ? 0 : parseAmount(num(box));
        if (v == null || !Number.isInteger(v) || v > 200_000) return err("Enter a whole number of steps.");
        store.setSteps(date, v); afterChange();
      },
    }, "Save")),
    h("button", { class: "block pad", onClick: async () => {
      let text = "";
      try { text = (await navigator.clipboard.readText()).trim(); } catch { return err("Pasting was not allowed."); }
      const v = /^\d{1,6}$/.test(text) ? Number(text) : null;
      if (v == null || v > 200_000) return err("The clipboard does not hold a step count. Run your Shortcut first.");
      store.setSteps(date, v); toast(`Saved ${v} steps`); afterChange();
    } }, "Paste steps"),
    h("details", null, h("summary", { class: "muted small" }, "Set up the Shortcut"),
      h("p", { class: "muted small" }, "In the Shortcuts app, make a shortcut with these actions: Find Health Samples (type Steps, start date is today); Calculate Statistics (Sum); Round Number; Copy to Clipboard. Run it, then tap Paste steps. Check the first result against the Health app.")),
    steps > 0 && h("p", { class: "muted small" }, `About ${fmt(store.stepCalories(date))} kcal burned (estimate). The first ${BASELINE_STEPS} steps are part of daily movement.`));
}

/** Monday to Sunday of this week: a filled accent circle with a tick for each day with food logged,
    an outlined circle for today, a plain raised circle for the rest. Tap opens the day. */
function weekStrip() {
  const t = today(), logged = store.loggedDates();
  const monday = addDays(t, -((parseDate(t).getDay() + 6) % 7));
  return h("div", { class: "week" }, ...["Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"].map((name, i) => {
    const day = addDays(monday, i), done = logged.has(day), todayHere = day === t;
    return h("button", { class: todayHere ? "today" : "", "aria-label": `${name}, ${done ? "logged" : "not logged"}${todayHere ? ", today" : ""}. Open in diary`,
      onClick: () => { ui.date = day; ui.tab = "food"; dayDir = 0; render(); window.scrollTo(0, 0); } },
      h("span", null, name[0]),
      h("b", { class: done ? "done" : "" }, done ? "✓" : ""));
  }));
}

function fastCard() {
  const body = store.body, latest = store.weights()[0]?.[1] ?? null;
  const fast = store.fast;
  const card = h("div", { class: "card" }, h("h2", null, "Fasting timer"));
  if (!canFast(body, latest)) {
    card.append(h("p", { class: "muted small" }, !body ? "Complete the setup quiz to unlock the fasting timer." :
      "Fasting is off for under-18s and for a BMI under 18.5. Talk to a doctor before fasting."));
    return card;
  }
  if (fast) {
    const hrs = (Date.now() - fast.start) / 3_600_000;
    card.append(h("div", { class: "bar" }, h("i", { vars: { width: `${Math.min(100, hrs / fast.hours * 100)}%` } })),
      h("p", null, `${fmt1(hrs)} h of ${fast.hours} h`, hrs >= fast.hours ? " — goal reached" : ""),
      h("button", { class: "block", onClick: () => { store.stopFast(); render(); } }, "Stop fast"));
  } else {
    let hours = FAST_HOURS[0];
    const seg = h("div", { class: "seg" }, ...FAST_HOURS.map(x => h("button", {
      class: x === hours ? "on" : "", onClick: (e: Event) => {
        hours = x; seg.querySelectorAll("button").forEach(b => b.classList.toggle("on", b === e.target));
      },
    }, `${x} h`)));
    card.append(seg, h("p", { class: "muted small" }, "Fasting is not for everyone. Stop if you feel unwell. There are no notifications."),
      h("button", { class: "primary block", onClick: () => { store.startFast(Date.now(), hours); render(); } }, "Start fast"));
  }
  return card;
}

// ---------- Diary ----------

/** The day as words ("Today", "Yesterday", "Tue, 1 Dec"). Tapping it opens the phone's own date picker. */
function datePicker(date: string) {
  const input = h("input", { type: "date", class: "hidden-date", value: date, tabindex: "-1", "aria-hidden": "true", onChange: (e: Event) => {
    const v = (e.target as HTMLInputElement).value;
    if (/^\d{4}-\d{2}-\d{2}$/.test(v)) { ui.date = v; render(); }
  } }) as HTMLInputElement;
  return h("div", { class: "grow datebox" }, h("button", { class: "datebtn block", "aria-label": `${dateLabel(date)}. Choose a date`,
    onClick: () => { try { input.showPicker(); } catch { input.focus(); input.click(); } } }, dateLabel(date)), input);
}

let lastFoods: { key: string; ids: Set<unknown> } | null = null;

/** The ids not drawn the last time this day was drawn. Empty the first time a day is drawn. */
function newFoods(key: string, ids: unknown[]) {
  const fresh = lastFoods?.key === key ? new Set(ids.filter(id => !lastFoods!.ids.has(id))) : new Set<unknown>();
  lastFoods = { key, ids: new Set(ids) };
  return fresh;
}

function foodView() {
  const date = ui.date;
  const out: Node[] = [h("h1", null, "Diary")];
  out.push(h("div", { class: "day-nav" },
    h("button", { class: "arrow", "aria-label": "Previous day", onClick: () => changeDay(-1) }, "‹"),
    datePicker(date),
    h("button", { class: "arrow", "aria-label": "Next day", onClick: () => changeDay(1) }, "›")));

  const target = store.targetFor(date)?.goal;
  const all = store.entries(date), sum = total(all);
  const bal = balanceOf(date);
  if (bal) {
    out.push(h("div", { class: "day-summary" }, balanceNumber(bal.left, date),
      h("div", { class: "equation" }, h("span", null, equation(bal)),
        h("span", { class: "macros-line" }, `P ${fmt(sum.protein)} · C ${fmt(carbsOf(all, store.netCarbs))} · F ${fmt(sum.fat)} g`))));
  } else {
    out.push(h("div", { class: "day-summary" }, h("p", { class: "muted" }, `${fmt(sum.kcal)} kcal · P ${fmt(sum.protein)} · C ${fmt(carbsOf(all, store.netCarbs))} · F ${fmt(sum.fat)} g`)));
  }
  // Running balance: the day's budget minus each food in turn, meal by meal. A food added since the last draw pops in.
  let running = bal ? bal.budget : null;
  const fresh = newFoods(date, all.map(e => e.id));
  let hinted = false;

  for (const meal of MEALS) {
    const items = all.filter(e => e.meal === meal);
    const share = store.mealShare(meal), mealGoal = share > 0 && target ? target.kcal * share / 100 : null;
    const eatenHere = total(items).kcal;
    // A meal card: its name, its total, a round add and a quiet menu for Copy and Save.
    const card = h("div", { class: "card meal-card" }, h("div", { class: "meal-head" },
      h("h2", null, meal),
      h("span", { class: mealGoal != null && eatenHere > mealGoal ? "total warn" : "total" },
        mealGoal != null ? `${fmt(eatenHere)} / ${fmt(mealGoal)} kcal` : `${fmt(eatenHere)} kcal`),
      h("button", { class: "add-round", "aria-label": `Add food to ${meal}`, onClick: () => openFoodFlow(meal) }, "+"),
      h("button", { class: "more", "aria-label": `More for ${meal}`, onClick: () => actionMenu(meal, [
        ["Copy from…", () => copyMeal(meal)],
        ["Save as meal", () => items.length ? saveAsMeal(meal, items) : toast("Nothing in this meal yet.")],
      ]) }, dotsMark())));

    for (const e of items) {
      if (running != null) running -= e.macros.kcal;
      const but = h("button", { class: "food-row" + (fresh.has(e.id) ? " pop" : ""), onClick: () => editEntry(e) },
        h("span", { class: "grow" }, h("span", { class: "name" }, e.name),
          h("span", { class: "serving" }, (e.grams != null ? `${fmt(e.grams)} g` : "Quick add") + (store.netCarbs ? ` · Net C ${fmt(carbsShown(e, true))}` : ""))),
        h("span", { class: "kcal" }, fmt(e.macros.kcal)),
        running != null && h("span", { class: "bal" + (running < 0 ? " over" : ""), "aria-label": `${group(Math.abs(running))} ${running >= 0 ? "left" : "over"} after this food` }, group(running)));
      const del = () => {
        store.delete(e.id); afterChange();
        toast("Entry deleted", { label: "Undo", run: () => { store.save(e); afterChange(); } });
      };
      card.append(swipeRow(but, "Delete", del));
    }
    // An empty meal is a short card with one line of muted text.
    if (!items.length && !hinted) {
      hinted = true;
      card.append(h("p", { class: "meal-empty" }, "Nothing yet. Swipe to copy yesterday, or tap +."));
    }
    out.push(card);
  }
  return out;
}

/** Changes the diary day and animates the new day in from the side it came from. */
function changeDay(step: number) {
  dayDir = step;
  ui.date = addDays(ui.date, step);
  render();
}

function confirmDelete(question: string, run: () => void) {
  sheet(close => [h("h2", null, question),
    h("div", { class: "row pad" }, h("span", { class: "grow" }), h("button", { onClick: close }, "Keep"),
      h("button", { class: "danger", onClick: () => { close(); run(); afterChange(); } }, "Delete"))]);
}

function noteSheet(date: string, current: string) {
  sheet(close => {
    const box = h("textarea", { rows: 4, maxlength: 2000, "aria-label": "Note" }) as HTMLTextAreaElement;
    box.value = current;
    return [h("h2", null, `Note, ${dateLabel(date)}`), box,
      h("div", { class: "row pad" }, current && h("button", { class: "danger", onClick: () => { store.setNote(date, ""); close(); render(); } }, "Delete"),
        h("span", { class: "grow" }), h("button", { onClick: close }, "Cancel"),
        h("button", { class: "primary", onClick: () => { store.setNote(date, box.value); close(); render(); } }, "Save"))];
  });
}

function editEntry(e: Entry) {
  sheet(close => {
    const grams = inputEl({ value: e.grams != null ? fmt1(e.grams) : "" });
    const meal = selectEl(MEALS.map(m => [m, m]), e.meal);
    const kcal = inputEl({ value: fmt1(e.macros.kcal) });
    const body: (Node | null)[] = [h("h2", null, e.name)];
    if (e.grams != null) body.push(...field("Amount (g or ml)", grams));
    else body.push(...field("Calories", kcal));
    const more = e.grams == null ? nutrientFields(e.extra) : null;
    body.push(...field("Meal", meal), more?.node ?? null,
      h("button", { class: "text", onClick: () => { close(); copyToDays(e); } }, "Copy to other days"),
      h("div", { class: "row pad" },
        h("button", { class: "danger", onClick: () => {
          store.delete(e.id); close(); afterChange();
          toast("Entry deleted", { label: "Undo", run: () => { store.save(e); afterChange(); } });
        } }, "Delete"),
        h("span", { class: "grow" }),
        h("button", { onClick: close }, "Cancel"),
        h("button", { class: "primary", onClick: () => {
          let next: Entry;
          if (e.grams != null) {
            const g = parseAmount(num(grams)); if (!g || g <= 0) return err("Enter an amount above 0.");
            next = withGrams(e, g);
          } else {
            const k = parseAmount(num(kcal)); if (k == null) return err("Enter calories.");
            const extra = more!.read(); if (!extra) { more!.node.setAttribute("open", ""); return err("Nutrients must be numbers, or empty."); }
            next = { ...e, macros: { ...e.macros, kcal: k }, extra };
          }
          store.save({ ...next, meal: num(meal) }); close(); afterChange();
        } }, "Save")));
    return body;
  });
}

function mealGoalsSheet() {
  sheet(close => {
    const ins = MEALS.map(m => inputEl({ inputmode: "numeric", value: store.mealShare(m) ? String(store.mealShare(m)) : "" }));
    return [h("h2", null, "Meal goals"), h("p", { class: "muted small" }, "Give each meal a percent of the day's calorie target. The shares add up to at most 100."),
      ...MEALS.flatMap((m, i) => field(`${m} (% of calories)`, ins[i])),
      h("div", { class: "row pad" }, h("span", { class: "grow" }), h("button", { onClick: close }, "Cancel"),
        h("button", { class: "primary", onClick: () => {
          const v = ins.map(i => num(i).trim() === "" ? 0 : Number(num(i).trim()));
          if (v.some(x => !Number.isInteger(x) || x < 0 || x > 100)) return err("Each share is a whole number from 0 to 100.");
          const sum = v.reduce((a, b) => a + b, 0);
          if (sum > 100) return err(`Shares add up to ${sum}%. At most 100.`);
          store.setMealShares(Object.fromEntries(MEALS.map((m, i) => [m, v[i]]))); close(); afterChange();
        } }, "Save"))];
  });
}

/** Logs a copy of one entry on other days, from a week back to a week ahead. */
function copyToDays(e: Entry) {
  sheet(close => {
    const days = Array.from({ length: 15 }, (_, i) => addDays(e.date, i - 7)).filter(d => d !== e.date);
    const boxes = days.map(d => h("input", { type: "checkbox" }) as HTMLInputElement);
    return [h("h2", null, `Copy ${e.name} to`),
      ...days.map((d, i) => h("label", { class: "row" }, boxes[i], h("span", { class: "grow" }, dateLabel(d)))),
      h("div", { class: "row pad" }, h("span", { class: "grow" }), h("button", { onClick: close }, "Cancel"),
        h("button", { class: "primary", onClick: () => {
          const picked = days.filter((_, i) => boxes[i].checked);
          for (const d of picked) store.save({ ...e, id: newId(), date: d });
          close(); afterChange(); if (picked.length) toast(`Copied to ${picked.length} ${picked.length === 1 ? "day" : "days"}`);
        } }, "Copy"))];
  });
}

function addExercise(date: string) {
  sheet(close => {
    const weight = store.weights()[0]?.[1] ?? store.body?.weightKg ?? null;
    const sport = selectEl([["", "Custom"], ...SPORTS.map(s => [s.name, s.name] as [string, string])], "");
    const name = inputEl({ inputmode: "text", placeholder: "Exercise name" });
    const minutes = inputEl({ placeholder: "Minutes (for the list)" });
    const kcal = inputEl({ placeholder: "Calories burned" });
    const note = h("p", { class: "warn small" });
    const update = () => {
      const s = SPORTS.find(x => x.name === num(sport));
      if (s) {
        (name as HTMLInputElement).value = s.name;
        const m = parseAmount(num(minutes));
        if (m && weight) (kcal as HTMLInputElement).value = String(Math.round(burned(s.met, weight, m)));
      }
      note.textContent = store.steps(date) > 0 && countsAsSteps(num(name)) ? STEPS_WARNING : "";
    };
    sport.addEventListener("change", update); minutes.addEventListener("input", update); name.addEventListener("input", update);
    return [h("h2", null, "Add exercise"), ...field("Pick an exercise", sport), ...field("Name", name),
      ...(weight ? field("Minutes", minutes) : [h("p", { class: "muted small" }, "Finish the setup quiz to estimate calories from minutes.")]),
      ...field("Calories burned", kcal), note,
      h("div", { class: "row pad" }, h("span", { class: "grow" }), h("button", { onClick: close }, "Cancel"),
        h("button", { class: "primary", onClick: () => {
          const n = num(name).trim(), k = parseAmount(num(kcal));
          if (!n) return err("Enter a name."); if (k == null || k > 20_000) return err("Enter the calories burned.");
          store.saveExercise({ id: newId(), date, name: n, kcal: k }); close(); afterChange();
        } }, "Add"))];
  });
}

function shareDiary() {
  sheet(close => [h("h2", null, "Share diary"), h("p", { class: "muted" }, "Copies plain text you can paste anywhere."),
    ...[1, 7, 30].map(n => h("button", { class: "block pad", onClick: async () => {
      const days = Array.from({ length: n }, (_, i) => store.dayLog(addDays(today(), -i))).reverse();
      const text = diaryText(days);
      close();
      try {
        if (navigator.share) await navigator.share({ text }); else { await navigator.clipboard.writeText(text); toast("Copied"); }
      } catch { /* cancelled */ }
    } }, n === 1 ? "Today" : `Last ${n} days`))]);
}

// ---------- Log food ----------

/** Opens the food picker over the current screen. From Home the meal comes from the clock; from a meal, that meal. */
function openFoodFlow(meal?: string) {
  ui.meal = meal ?? mealNow(new Date());
  ui.query = "";
  ui.online = [];
  ui.status = "";
  sheet(close => foodFlow(close), true);
}

/** The food picker. It is a flow, not a tab: two taps logs a usual food. */
function foodFlow(close: () => void) {
  const headerTotal = h("span", { class: "muted" }, "");
  const mealKcal = () => total(store.entries(ui.date).filter(e => e.meal === ui.meal)).kcal;
  const refreshHeader = () => { headerTotal.textContent = `${ui.meal} · ${fmt(mealKcal())} kcal`; };

  const list = h("div");
  const status = h("p", { class: "muted small" }, "");
  const q = h("input", { type: "search", placeholder: "Search foods", value: ui.query, autocomplete: "off", "aria-label": "Search foods" }) as HTMLInputElement;

  const entriesAll = store.allEntries().filter(e => e.grams != null);
  const cache = store.foodCache().map(s => s.food);
  const mine = store.customFoods().map(c => c.food);

  const addOne = (food: Food, button: HTMLElement) => {
    const pref = lastAmount(store.foodPrefs(), food.name);
    const unit = pref?.unit ?? (food.servingGrams ? "servings" : "grams");
    const amount = pref?.amount ?? (food.servingGrams ? 1 : 100);
    const g = unit === "grams" ? amount : (food.servingGrams ?? 100) * amount;
    // Remember the amount the food was logged with, so the next tap is the same.
    store.setFoodPref(food.name, unit, amount);
    const e = entryFor(food, g, ui.date, ui.meal);
    store.save(e);
    refreshHeader();
    button.classList.add("on", "pop");
    button.replaceChildren(doneMark());
    setTimeout(() => button.classList.remove("pop"), 220);
    toast(`Added ${food.name}`, { label: "Undo", run: () => { store.delete(e.id); refreshHeader(); render(); } }, 4000);
  };

  const row = (food: Food) => {
    const plus = h("button", { class: "add-round", "aria-label": `Add ${food.name} to ${ui.meal}`, onClick: (ev: Event) => { ev.stopPropagation(); addOne(food, plus); } }, "+");
    const main = h("div", { class: "food-row" },
      h("button", { class: "rowmain grow", onClick: () => amountSheet(food) },
        h("span", { class: "name" }, food.name), h("span", { class: "serving" }, servingLabel(food))),
      h("span", { class: "kcal" }, fmt(kcalOf(food))),
      plus);
    return main;
  };

  const section = (title: string, foods: Food[]) => {
    if (!foods.length) return;
    list.append(h("div", { class: "list-label" }, title));
    foods.forEach(f => list.append(row(f)));
  };

  const localMatches = (query: string) => distinctFoods(ranked([...mine, ...entriesAll.map(foodFromEntry), ...COMMON_FOODS, ...cache].filter(f => matches(f.name, query)), query, f => f.name));

  const fill = () => {
    const query = q.value.trim();
    list.replaceChildren();
    if (!query) {
      // The list is the home of the screen: what this meal usually holds, ranked by how often and how recently.
      const usual = rankForMeal(entriesAll, ui.meal, e => e.name, e => e.meal, e => e.id).map(r => foodFromEntry(r.item));
      const seen = new Set(usual.map(f => f.name.toLowerCase()));
      const common = commonFoods(ui.meal).filter(f => !seen.has(f.name.toLowerCase()));
      section("Recent and frequent", usual.length ? usual : common);
      if (usual.length) section("Also for this meal", common);
      return;
    }
    const local = localMatches(query);
    section("On this phone", local);
    if (ui.status === "searching") { list.append(h("div", { class: "skeleton" }), h("div", { class: "skeleton" })); return; }
    const online = distinctFoods(ranked(ui.online, query, f => f.name)).filter(f => !local.some(l => l.name === f.name && l.per100.kcal === f.per100.kcal));
    section("Online", online);
    if (!list.childElementCount) {
      list.append(h("p", { class: "muted" }, "No results. Try quick add."));
      if (ui.status === "error") list.append(h("p", { class: "muted small" }, "Online search is not available right now."));
    }
  };

  let timer = 0;
  const runSearch = async (query: string) => {
    ui.status = "searching"; fill();
    try {
      ui.online = await searchFoods(query);
      store.addToFoodCache(ui.online.map(food => ({ food, barcode: null })));
      ui.status = "";
    } catch { ui.online = []; ui.status = "error"; }
    if (q.value.trim() === query) fill();
  };
  q.addEventListener("input", () => {
    clearTimeout(timer);
    const query = q.value.trim();
    if (!query) { ui.status = ""; fill(); return; }
    timer = window.setTimeout(() => void runSearch(query), 300);
    // Local results appear at once; online results follow the pause.
    ui.status = "searching"; fill();
  });

  const chips = mealChips(() => { refreshHeader(); fill(); });
  refreshHeader();
  fill();

  return [
    h("div", { class: "row center", style: "margin-bottom:1rem" },
      h("button", { class: "icon", "aria-label": "Close", onClick: close }, closeMark()),
      h("h1", { class: "grow", style: "margin:0; font-size:1.5rem; text-align:center" }, "Log food"),
      headerTotal),
    chips,
    h("div", { class: "search-row" },
      q,
      h("button", { class: "square", "aria-label": "Scan a barcode", onClick: () => scanSheet() }, barcodeMark()),
      h("button", { class: "square", "aria-label": "Quick add calories", onClick: () => quickAdd() }, "kcal")),
    list,
    h("p", { class: "row-hint" }, "Tap + to add one serving. Tap a row to change the amount."),
    status,
  ];
}

/** A serving line for a food: "1 egg · 50 g" where the food knows its serving, "per 100 g" otherwise. */
function servingLabel(f: Food): string {
  if (f.servingGrams) return `1 serving · ${fmt(f.servingGrams)} g`;
  return "100 g";
}
const kcalOf = (f: Food) => f.servingGrams ? f.per100.kcal * f.servingGrams / 100 : f.per100.kcal;

function barcodeMark() {
  return svg("svg", { viewBox: "0 0 24 24", "aria-hidden": "true", fill: "none", stroke: "currentColor", "stroke-width": 1.8 },
    ...[3, 6, 9, 12, 15, 18, 21].map(x => svg("path", { d: `M${x} 4 V20` })));
}

/** An arc of a circle between two angles, in degrees, starting at the top. */
function arcPath(from: number, to: number, r: number, cx = 90, cy = 90) {
  const at = (a: number) => [cx + r * Math.cos(a * Math.PI / 180), cy + r * Math.sin(a * Math.PI / 180)];
  const [x0, y0] = at(from), [x1, y1] = at(to);
  return `M${x0.toFixed(2)} ${y0.toFixed(2)} A${r} ${r} 0 ${to - from > 180 ? 1 : 0} 1 ${x1.toFixed(2)} ${y1.toFixed(2)}`;
}

/** A donut of one food's macros in the world's three shades, with the calories in the middle. */
function macroDonut(m: Macros) {
  const parts: [string, number, string][] = [["Carbs", m.carbs, "var(--macro-carbs)"], ["Fat", m.fat, "var(--macro-fat)"], ["Protein", m.protein, "var(--macro-protein)"]];
  const total = parts.reduce((s, p) => s + p[1], 0);
  let angle = -90;
  const arcs = parts.filter(p => p[1] > 0).map(([, value, color]) => {
    const end = angle + (total > 0 ? (value / total) * 360 : 0);
    const d = arcPath(angle, end, 60);
    angle = end;
    return svg("path", { d, fill: "none", stroke: color, "stroke-width": 14 });
  });
  const summary = `A donut of the macros: ${parts.map(p => `${Math.round(total > 0 ? (p[1] / total) * 100 : 0)}% ${p[0]}`).join(", ")}`;
  return svg("svg", { class: "donut", viewBox: "0 0 180 180", role: "img", "aria-label": summary },
    svg("circle", { cx: 90, cy: 90, r: 60, fill: "none", stroke: "var(--raised)", "stroke-width": 14 }),
    ...arcs,
    svg("text", { x: 90, y: 86, "text-anchor": "middle", "font-size": 30, "font-weight": 700, fill: "var(--text)" }, String(Math.round(m.kcal))),
    svg("text", { x: 90, y: 108, "text-anchor": "middle", "font-size": 13, fill: "var(--muted)" }, "kcal"));
}

function amountSheet(food: Food, startGrams?: number) {
  sheet(close => {
    const pref = lastAmount(store.foodPrefs(), food.name);
    let unit = startGrams != null ? "grams" : pref?.unit ?? (food.servingGrams ? "servings" : "grams");
    let amount = startGrams != null ? startGrams : pref?.amount ?? (food.servingGrams ? 1 : 100);
    const grams = (): number => unit === "grams" ? amount : (food.servingGrams ?? 100) * amount;

    const amountIn = inputEl({ value: fmt1(amount), inputmode: "decimal", "aria-label": "Amount" });

    // The live ring, the macro split, and the share of the day's targets.
    const live = h("div", { class: "live-card" });
    const share = h("div", { class: "share" });
    const addBtn = h("button", { class: "primary block" }, "");

    const setAmount = (v: number) => {
      amount = Math.max(0, Math.round(v * 100) / 100);
      (amountIn as HTMLInputElement).value = fmt1(amount);
      update();
    };

    const update = () => {
      const g = grams();
      if (!(g > 0)) { live.replaceChildren(h("p", { class: "muted small" }, "Enter an amount above 0.")); share.replaceChildren(); addBtn.textContent = "Add to " + ui.meal; return; }
      const e = entryFor(food, g, ui.date, ui.meal);
      const target = store.targetFor(ui.date)?.goal;
      const macroTotal = e.macros.carbs + e.macros.fat + e.macros.protein;
      live.replaceChildren(
        macroDonut(e.macros),
        h("div", { class: "live-grid" }, ...partsOf(e.macros).map(([label, value, unitLabel]) => h("div", { class: "live-cell" },
          h("span", { class: "live-value" }, `${Math.round(macroTotal > 0 ? (value / macroTotal) * 100 : 0)}%`),
          h("span", { class: "live-figure" }, `${fmt1(value)} g`),
          h("span", { class: "live-unit" }, label)))));
      share.replaceChildren(h("h3", null, "Share of the day's targets"));
      addBtn.textContent = `Add ${fmt(e.macros.kcal)} kcal to ${ui.meal}`;
      if (!target) { share.append(h("p", { class: "muted small" }, "Set your targets to see this.")); return; }
      const rows: [string, number, number, string][] = [
        ["Calories", e.macros.kcal, target.kcal, ""],
        ["Carbs", e.macros.carbs, target.carbs, " g"],
        ["Fat", e.macros.fat, target.fat, " g"],
        ["Protein", e.macros.protein, target.protein, " g"],
      ];
      share.append(h("div", { class: "share-row" }, ...rows.map(([label, value, goal, unitLabel]) => {
        const pct = goal > 0 ? Math.round((value / goal) * 100) : 0;
        return h("div", { class: "share-cell", "aria-label": `${label}: ${fmt(value)}${unitLabel} of ${fmt(goal)}${unitLabel}, ${pct} percent of the day's target` },
          h("span", { class: "share-value" }, `${pct}%`),
          h("div", { class: "share-bar" }, h("i", { vars: { width: `${Math.min(100, pct)}%` } })),
          h("span", { class: "share-label" }, label));
      })));
      addBtn.textContent = `Add ${fmt(e.macros.kcal)} kcal to ${ui.meal}`;
    };

    amountIn.addEventListener("input", () => { const v = parseAmount(num(amountIn)); amount = v == null ? 0 : v; update(); });

    // Unit chips on their own row, the label telling you what a serving is.
    const unitRow = h("div", { class: "seg" },
      ...[["servings", food.servingGrams ? `Servings (${fmt(food.servingGrams)} g)` : "Servings"], ["grams", "Grams"]].map(([u, label]) => h("button", {
        class: u === unit ? "on" : "", onClick: (ev: Event) => {
          const before = grams();
          unit = u as "servings" | "grams";
          // Keep the real amount when the unit changes; start at one serving from grams.
          amount = unit === "grams" ? before : food.servingGrams ? Math.round(before / food.servingGrams * 100) / 100 : before;
          (amountIn as HTMLInputElement).value = fmt1(amount);
          (ev.currentTarget as HTMLElement).parentElement!.querySelectorAll("button").forEach(b => b.classList.toggle("on", b === ev.currentTarget));
          update();
        },
      }, label))) as HTMLElement;

    const step = (dir: number) => setAmount(amount + dir * (unit === "servings" ? 0.5 : 10));
    const quick = h("div", { class: "quick-amounts" }, ...(unit === "servings" ? [0.5, 1, 2, 3] : [50, 100, 150, 200]).map(v =>
      h("button", { onClick: () => setAmount(v) }, v === 0.5 ? "½" : String(v))));

    const isFav = () => store.favourites().some(f => f.name.toLowerCase() === food.name.toLowerCase());
    const star = h("button", { class: "text", "aria-label": "Favourite", onClick: () => {
      const g = grams(); if (!(g > 0)) return err("Enter an amount first.");
      store.toggleFavourite(entryFor(food, g, "", ""));
      star.textContent = isFav() ? "★ Favourite" : "☆ Favourite";
    } }, isFav() ? "★ Favourite" : "☆ Favourite");

    update();
    const chips = mealChips(update);
    addBtn.addEventListener("click", () => {
      const g = grams();
      if (!(g > 0)) return err("Enter an amount above 0.");
      store.setFoodPref(food.name, unit, amount);
      store.save(entryFor(food, g, ui.date, ui.meal));
      close(); toast(`Added ${food.name} to ${ui.meal}`); afterChange();
    });

    return [h("div", { class: "row center between" }, h("h2", { style: "margin:0" }, food.name), star),
      chips,
      h("div", { class: "list-label" }, "Amount"),
      h("div", { class: "stepper" },
        h("button", { "aria-label": "Less", onClick: () => step(-1) }, "−"),
        amountIn,
        h("button", { "aria-label": "More", onClick: () => step(1) }, "+")),
      h("div", { style: "margin-top:0.5rem" }, unitRow),
      h("div", { style: "margin-top:0.5rem" }, quick),
      live, share,
      NUTRIENTS.some(n => food.extra[n.key] != null) ? h("details", { class: "more" }, h("summary", { class: "muted small" }, "More nutrients per 100 g"),
        ...NUTRIENTS.filter(n => food.extra[n.key] != null).map(n => h("div", { class: "small muted" }, `${n.label}: ${fmt1(food.extra[n.key] * n.perGram)} ${n.unit}`))) : null,
      h("div", { style: "margin-top:1rem" }, addBtn)] as Node[];
  });
}

/** The three macros, in the order the plan shows them, with their colours. */
function partsOf(m: Macros): [string, number, string, string][] {
  return [["Carbs", m.carbs, "g", "var(--macro-carbs)"], ["Fat", m.fat, "g", "var(--macro-fat)"], ["Protein", m.protein, "g", "var(--macro-protein)"]];
}

/** Optional nutrients, folded away until opened. read() gives grams, or null when a field is not a number. */
function nutrientFields(extra: Record<string, number> = {}) {
  const rows = NUTRIENTS.map(n => {
    const text = extra[n.key] == null ? "" : String(Math.round(extra[n.key] * n.perGram * 100) / 100);
    return { n, text, input: inputEl({ value: text, "aria-label": `${n.label} (${n.unit})` }) };
  });
  const node = h("details", { class: "more" }, h("summary", null, "More nutrients (optional)"),
    ...rows.flatMap(r => field(`${r.n.label} (${r.n.unit})`, r.input)));
  const read = () => {
    const out: Record<string, number> = {};
    for (const { n, text, input } of rows) {
      const typed = num(input).trim();
      if (!typed) continue;
      // An untouched field keeps the stored value, without the rounding of the text.
      const v = typed === text ? extra[n.key] : (parseAmount(typed) ?? NaN) / n.perGram;
      if (!(v >= 0)) return null;
      out[n.key] = v;
    }
    return out;
  };
  return { node, read };
}

/** Quick add: a kcal field and optional macros, starting from the last quick add. */
function quickAdd() {
  sheet(close => {
    const last = store.quickAddLast;
    const kcal = inputEl({ inputmode: "numeric", placeholder: "Calories", value: last ? String(Math.round(last.kcal)) : "", "aria-label": "Calories" });
    const p = inputEl({ inputmode: "numeric", placeholder: "Protein (g)", value: last?.protein ? fmt1(last.protein) : "", "aria-label": "Protein in grams" });
    const c = inputEl({ inputmode: "numeric", placeholder: "Carbs (g)", value: last?.carbs ? fmt1(last.carbs) : "", "aria-label": "Carbs in grams" });
    const f = inputEl({ inputmode: "numeric", placeholder: "Fat (g)", value: last?.fat ? fmt1(last.fat) : "", "aria-label": "Fat in grams" });
    return [h("h2", null, `Quick add to ${ui.meal}`),
      h("div", { class: "list-label" }, "Calories"), kcal,
      h("div", { class: "row", style: "margin-top:0.75rem" }, h("div", { class: "grow" }, p), h("div", { class: "grow" }, c), h("div", { class: "grow" }, f)),
      h("p", { class: "muted small", style: "margin-top:0.75rem" }, "Macros are optional. The last values are remembered."),
      h("div", { style: "margin-top:1rem" }, h("button", { class: "primary block", onClick: () => {
        const v = [kcal, p, c, f].map(x => (num(x).trim() === "" ? 0 : parseAmount(num(x))));
        if (v.some(x => x == null) || !(v[0]! > 0)) return err("Enter calories above 0. Macros may be empty or numbers.");
        const macros = { kcal: v[0]!, protein: v[1]!, carbs: v[2]!, fat: v[3]! };
        store.quickAddLast = macros;
        store.save(makeEntry({ id: newId(), date: ui.date, meal: ui.meal, name: "Quick add", macros, extra: {} }));
        close(); toast(`Added ${fmt(macros.kcal)} kcal to ${ui.meal}`); afterChange();
      } }, "Add to diary"))];
  });
}

/** Saved barcodes first, then Open Food Facts. Throws if offline. */
async function lookupBarcode(code: string): Promise<Food | null> {
  const cached = store.cachedBarcode(code);
  if (cached) return cached;
  const food = await barcodeFood(code);
  if (food) store.addToFoodCache([{ food, barcode: code }]);
  return food;
}

function scanSheet() {
  sheet(close => {
    const video = h("video", { class: "scan", playsinline: true, muted: true, autoplay: true }) as HTMLVideoElement;
    video.muted = true;
    const msg = h("p", { class: "muted small" }, "Starting camera…");
    let stop: (() => void) | null = null, done = false;
    const finish = () => { done = true; stop?.(); };
    // Stop the camera however the sheet is closed (Cancel or tapping outside).
    new MutationObserver((_, o) => { if (!document.contains(video)) { finish(); o.disconnect(); } })
      .observe(document.body, { childList: true });
    startScan(video, async code => {
      if (done) return;
      finish(); msg.textContent = `Found ${code}. Looking up…`;
      try {
        const food = await lookupBarcode(code);
        if (!food) { err("Not found, or it has no nutrition data."); close(); return; }
        close(); amountSheet(food);
      } catch { err("Lookup failed. Check your connection."); close(); }
    }).then(s => { if (done) s(); else stop = s; msg.textContent = "Point the camera at the barcode."; })
      .catch(e => {
        done = true;
        msg.textContent = e?.name === "NotAllowedError"
          ? "Camera access was blocked. Allow it in Settings, or type the barcode instead."
          : "The camera could not start. Type the barcode instead.";
      });
    return [h("h2", null, "Scan barcode"), video, msg,
      h("div", { class: "row pad" }, h("button", { class: "grow", onClick: () => { finish(); close(); barcodeSheet(); } }, "Type instead"),
        h("button", { class: "grow", onClick: () => { finish(); close(); } }, "Cancel"))];
  });
}

function barcodeSheet() {
  sheet(close => {
    const code = inputEl({ inputmode: "numeric", placeholder: "Barcode digits" });
    const msg = h("p", { class: "muted small" }, "Type the digits under the barcode.");
    return [h("h2", null, "Find by barcode"), ...field("Barcode", code), msg,
      h("div", { class: "row pad" }, h("span", { class: "grow" }), h("button", { onClick: close }, "Cancel"),
        h("button", { class: "primary", onClick: async () => {
          const c = num(code).replace(/\s/g, "");
          if (!/^\d{6,14}$/.test(c)) return err("A barcode has 6 to 14 digits.");
          msg.textContent = "Looking up…";
          let food: Food | null;
          try { food = await lookupBarcode(c); } catch { msg.textContent = "Lookup failed. Check your connection."; return; }
          if (!food) { msg.textContent = "Not found, or it has no nutrition data."; return; }
          close(); amountSheet(food);
        } }, "Look up"))];
  });
}

// ---------- My foods, saved meals, recipes, copy meal ----------

function copyMeal(meal: string) {
  sheet(close => {
    const past = mealsToCopy(store.allEntries(), ui.date, meal);
    return [h("h2", null, `Copy into ${meal}`), !past.length && h("p", { class: "muted" }, "No earlier meals to copy."),
      ...past.map(p => h("button", { class: "item", onClick: () => {
        p.items.forEach(e => store.save({ ...e, id: newId(), date: ui.date, meal }));
        close(); toast(`Copied ${p.items.length} items`); afterChange();
      } }, h("span", { class: "grow" }, `${dateLabel(p.date)}, ${p.meal}`,
        h("div", { class: "muted small" }, p.items.map(i => i.name).join(", "))), h("span", null, `${fmt(total(p.items).kcal)} kcal`))),
      h("button", { class: "text block", onClick: close }, "Close")];
  });
}

function saveAsMeal(meal: string, items: Entry[]) {
  sheet(close => {
    const name = inputEl({ inputmode: "text", value: meal });
    const servings = inputEl({ placeholder: "Servings (recipe only)" });
    const save = (recipe: boolean) => {
      const n = name instanceof HTMLInputElement ? name.value.trim() : "";
      const sv = recipe ? parseAmount(num(servings)) : null;
      if (!n) return err("Enter a name.");
      if (recipe && (!sv || sv <= 0 || sv > 1000)) return err("Enter how many servings the recipe makes.");
      store.saveMeal({ id: newId(), name: n, recipeServings: sv, items: items.map(i => ({ ...i, id: newId(), date: "", meal: "" })) });
      close(); toast(recipe ? "Recipe saved" : "Meal saved");
    };
    return [h("h2", null, "Save these items"), ...field("Name", name),
      h("p", { class: "muted small" }, "A saved meal logs each item again. A recipe logs one serving of the whole dish."),
      h("button", { class: "primary block", onClick: () => save(false) }, "Save as meal"),
      ...field("Servings", servings), h("button", { class: "block pad", onClick: () => save(true) }, "Save as recipe"),
      h("button", { class: "text block", onClick: close }, "Cancel")];
  });
}

function mealSheet(m: SavedMeal) {
  sheet(close => {
    const meal = selectEl(MEALS.map(x => [x, x]), ui.meal);
    const serv = inputEl({ value: "1" });
    const body: (Node | false)[] = [h("h2", null, m.name),
      h("p", { class: "muted small" }, m.items.map(i => i.name).join(", ")),
      ...field("Meal", meal)];
    if (m.recipeServings) {
      const one = oneServing(m);
      body.push(...field(`Servings eaten (recipe makes ${m.recipeServings})`, serv),
        h("p", { class: "muted small" }, `One serving: ${fmt(one.macros.kcal)} kcal`));
    } else body.push(h("p", { class: "muted small" }, `Total: ${fmt(total(m.items).kcal)} kcal`));
    body.push(h("div", { class: "row pad" },
      h("button", { class: "danger", onClick: () => { store.deleteMeal(m.id); close(); render(); } }, "Delete"), h("span", { class: "grow" }),
      h("button", { class: "primary", onClick: () => {
        ui.meal = num(meal);
        if (m.recipeServings) {
          const n = parseAmount(num(serv)); if (!n || n <= 0) return err("Enter the servings you ate.");
          const one = oneServing(m);
          store.save({ ...one, id: newId(), date: ui.date, meal: ui.meal, grams: one.grams == null ? null : one.grams * n,
            macros: { kcal: one.macros.kcal * n, protein: one.macros.protein * n, carbs: one.macros.carbs * n, fat: one.macros.fat * n },
            extra: Object.fromEntries(Object.entries(one.extra).map(([k, v]) => [k, v * n])) });
        } else m.items.forEach(i => store.save({ ...i, id: newId(), date: ui.date, meal: ui.meal }));
        close(); toast(`Added to ${ui.meal}`); afterChange();
      } }, "Add to diary")));
    return body;
  });
}

function myFoods() {
  sheet(close => {
    const foods = store.customFoods();
    return [h("div", { class: "row between" }, h("h2", null, "My foods"), h("button", { class: "primary", onClick: () => { close(); editFood(null); } }, "+ New food")),
      !foods.length && h("p", { class: "muted" }, "Create foods that are not in the database, like a home recipe or a local product."),
      ...foods.map(c => h("div", { class: "item" },
        h("button", { class: "text grow", onClick: () => { close(); amountSheet(c.food); } }, c.food.name),
        h("button", { class: "text", onClick: () => { close(); editFood(c); } }, "Edit"))),
      h("button", { class: "text block", onClick: close }, "Close")];
  });
}

function editFood(existing: CustomFood | null) {
  sheet(close => {
    const f = existing?.food;
    const name = inputEl({ inputmode: "text", value: f?.name ?? "" });
    const v = [f?.per100.kcal, f?.per100.protein, f?.per100.carbs, f?.per100.fat, f?.servingGrams]
      .map(x => inputEl({ value: x != null ? fmt1(x) : "" }));
    return [h("h2", null, existing ? "Edit food" : "New food"), h("p", { class: "muted small" }, "Enter values per 100 g (or 100 ml)."),
      ...field("Name", name), ...field("Calories per 100 g", v[0]), ...field("Protein (g)", v[1]), ...field("Carbs (g)", v[2]),
      ...field("Fat (g)", v[3]), ...field("One serving in grams (optional)", v[4]),
      h("div", { class: "row pad" },
        existing && h("button", { class: "danger", onClick: () => { store.deleteCustomFood(existing.id); close(); render(); } }, "Delete"),
        h("span", { class: "grow" }), h("button", { onClick: close }, "Cancel"),
        h("button", { class: "primary", onClick: () => {
          const n = num(name).trim();
          const vals = v.slice(0, 4).map(x => (num(x).trim() === "" ? (x === v[0] ? null : 0) : parseAmount(num(x))));
          const serving = num(v[4]).trim() === "" ? null : parseAmount(num(v[4]));
          if (!n) return err("Enter a name.");
          if (vals.some(x => x == null) || !(vals[0]! >= 0) || vals[0]! > 1000) return err("Enter calories per 100 g (0 to 1000).");
          if (serving === 0 || (num(v[4]).trim() !== "" && serving == null)) return err("Serving size must be above 0.");
          store.saveCustomFood({ id: existing?.id ?? newId(), food: { name: n, servingGrams: serving, extra: f?.extra ?? {},
            per100: { kcal: vals[0]!, protein: vals[1]!, carbs: vals[2]!, fat: vals[3]! } } });
          close(); toast("Saved"); render();
        } }, "Save"))];
  });
}

// ---------- Targets by weekday ----------

const WEEKDAYS = ["Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"];

function weekdayTargets() {
  sheet(close => [h("h2", null, "Targets by weekday"),
    h("p", { class: "muted small" }, "A weekday target is a fixed number and replaces the every-day target for that weekday."),
    ...WEEKDAYS.map((name, i) => {
      const own = store.weekdayGoal(i + 1);
      return h("button", { class: "item", onClick: () => { close(); macroSheet(name, own ?? store.goal, g => { store.setWeekdayGoal(i + 1, g); afterChange(); },
        own ? () => { store.setWeekdayGoal(i + 1, null); afterChange(); } : null); } },
        h("span", { class: "grow" }, name), h("span", { class: "muted" }, own ? `${fmt(own.kcal)} kcal` : "Every day"));
    }),
    h("button", { class: "text block", onClick: close }, "Close")]);
}

/** Targets in grams, or as percentages of calories. */
function macroSheet(title: string, start: Macros | null, onSave: (g: Macros) => void, onReset: (() => void) | null) {
  sheet(close => {
    let percent = false;
    const g = start ?? { kcal: 2000, protein: 120, carbs: 220, fat: 65 };
    const kcal = inputEl({ value: String(Math.round(g.kcal)) });
    const labels = ["Protein", "Carbs", "Fat"], perG = [4, 4, 9], grams = [g.protein, g.carbs, g.fat];
    const boxes = labels.map((_, i) => inputEl({ value: String(Math.round(grams[i])) }));
    const labelEls = labels.map(l => h("label", null, `${l} (g)`));
    const toggle = h("div", { class: "seg" }, ...["Grams", "Percent of calories"].map((t, i) => h("button", { class: i === 0 ? "on" : "", onClick: (e: Event) => {
      const wantPercent = i === 1; if (wantPercent === percent) return;
      const energy = parseAmount(num(kcal)) ?? g.kcal;
      boxes.forEach((b, k) => { const v = parseAmount(num(b)) ?? 0; (b as HTMLInputElement).value = String(Math.round(wantPercent ? v * perG[k] / energy * 100 : v * energy / 100 / perG[k])); });
      percent = wantPercent; labelEls.forEach((l, k) => { l.textContent = `${labels[k]} (${percent ? "%" : "g"})`; });
      (e.target as HTMLElement).parentElement!.querySelectorAll("button").forEach(x => x.classList.toggle("on", x === e.target));
    } }, t)));
    return [h("h2", null, title), toggle, ...field("Calories", kcal), ...boxes.flatMap((b, i) => [labelEls[i], b]),
      h("div", { class: "row pad" }, onReset && h("button", { class: "danger", onClick: () => { onReset(); close(); } }, "Use every-day"),
        h("span", { class: "grow" }), h("button", { onClick: close }, "Cancel"),
        h("button", { class: "primary", onClick: () => {
          const energy = parseAmount(num(kcal)); const parsed = boxes.map(b => parseAmount(num(b)));
          if (!energy || energy <= 0 || parsed.some(x => x == null)) return err("Enter calories and amounts above 0.");
          const v = parsed as number[];
          const sum = v[0] + v[1] + v[2];
          if (percent && Math.abs(sum - 100) > 1) return err(`The three percentages must add up to 100. Now: ${fmt(sum)}.`);
          onSave(percent ? fromPercent(energy, v[0], v[1], v[2]) : { kcal: energy, protein: v[0], carbs: v[1], fat: v[2] });
          close(); toast("Targets saved");
        } }, "Save"))];
  });
}

// ---------- Progress ----------

const RECENT_WEIGHINS = 10;

function progressView() {
  const out: Node[] = [h("h1", null, "Progress")];
  const weights = store.weights();
  const input = inputEl({ placeholder: "Weight (kg)", "aria-label": "Weight in kg" });
  const dateIn = h("input", { type: "date", value: today(), max: today(), "aria-label": "Date" });
  out.push(h("div", { class: "card" }, h("h2", null, "Log weight"), h("div", { class: "row" },
    h("div", { class: "grow" }, input), h("div", { class: "grow" }, dateIn)),
    h("button", { class: "primary block pad", onClick: () => {
      const kg = parseAmount(num(input)); const d = num(dateIn);
      if (kg == null || kg < WEIGHTS_KG.start || kg > WEIGHTS_KG.end) return err(`Enter ${WEIGHTS_KG.start} to ${WEIGHTS_KG.end} kg.`);
      if (!/^\d{4}-\d{2}-\d{2}$/.test(d) || d > today()) return err("Pick a date that is not in the future.");
      store.setWeight(d, kg); afterChange();
    } }, "Save weight")));

  out.push(weekCard(), estimateCard(), calorieChartCard(), waterChartCard(), volumeChartCard(), workoutsCard(), measurementsCard());
  if (weights.length >= 2) out.push(h("div", { class: "card" }, h("h2", null, "Weight"), chart([...weights].reverse().slice(-60))));
  if (store.photoDates().length >= 2) out.push(h("div", { class: "card row between" }, h("span", null, "Progress photos"),
    h("button", { onClick: () => compareSheet() }, "Compare")));
  const card = h("div", { class: "card" }, h("h2", null, "History"));
  if (!weights.length) card.append(h("p", { class: "muted" }, "No weigh-ins yet."));
  const row = ([d, kg]: (typeof weights)[number]) =>h("div", { class: "item" }, h("span", { class: "grow" }, dateLabel(d)), h("span", null, `${fmt1(kg)} kg`),
      h("button", { class: "text", onClick: () => photoSheet(d) }, store.hasPhoto(d) ? "Photo" : "+ Photo"),
      h("button", { class: "danger icon", "aria-label": `Delete weight of ${d}`, onClick: () =>
        confirmDelete(`Delete the weigh-in for ${dateLabel(d)}${store.hasPhoto(d) ? " and its photo" : ""}?`, () => store.setWeight(d, null)) }, "✕"));
  card.append(...weights.slice(0, RECENT_WEIGHINS).map(row));
  if (weights.length > RECENT_WEIGHINS) {
    const more: HTMLElement = h("button", { class: "text block", onClick: () => { more.replaceWith(...weights.slice(RECENT_WEIGHINS).map(row)); } }, `Show all ${weights.length}`);
    card.append(more);
  }
  out.push(card);
  return out;
}

function weekCard() {
  const w = weekSummary(Array.from({ length: 7 }, (_, i) => store.dayLog(addDays(today(), -i))));
  const line = (label: string, v: string, n: number) => h("div", { class: "row between pad" }, h("span", null, label), h("span", { class: "muted" }, n ? `${v} (${n} ${n === 1 ? "day" : "days"})` : "No data"));
  return h("div", { class: "card" }, h("h2", null, "Last 7 days"),
    line("Calories a day", w.kcal == null ? "" : `${fmt(w.kcal)} kcal`, w.foodDays),
    line("Protein a day", w.protein == null ? "" : `${fmt(w.protein)} g`, w.foodDays),
    line("Steps a day", w.steps == null ? "" : fmt(w.steps), w.stepDays),
    line("Water a day", w.water == null ? "" : `${fmt(w.water)} ml`, w.waterDays),
    h("div", { class: "row between pad" }, h("span", null, "Exercise burned"), h("span", { class: "muted" }, `${fmt(w.exerciseKcal)} kcal`)),
    h("p", { class: "muted small" }, "Averages count only days that have data."));
}

function calorieChartCard() {
  const card = h("div", { class: "card" }, h("h2", null, "Calories"));
  const seg = h("div", { class: "seg" }, ...[7, 30].map(n => h("button", { class: n === ui.range ? "on" : "", onClick: () => { ui.range = n; render(); } }, `${n} days`)));
  const days = Array.from({ length: ui.range }, (_, i) => store.dayLog(addDays(today(), i - ui.range + 1)));
  const eaten = days.map(d => total(d.entries).kcal);
  const logged = eaten.filter(k => k > 0);
  const W = 300, H = 120, gap = ui.range > 7 ? 1 : 4, bw = (W - gap * (days.length - 1)) / days.length;
  const max = Math.max(1, ...eaten, ...days.map(d => d.goal?.kcal ?? 0));
  const bars = days.flatMap((d, i) => {
    const x = i * (bw + gap), hh = (eaten[i] / max) * (H - 16), over = d.goal != null && eaten[i] > d.goal.kcal;
    const out: SVGElement[] = [svg("rect", { x, y: H - 14 - hh, width: bw, height: Math.max(hh, 0), rx: 2, fill: over ? "var(--danger)" : "var(--accent)" })];
    if (d.goal) out.push(svg("rect", { x, y: H - 14 - (d.goal.kcal / max) * (H - 16), width: bw, height: 2, fill: "var(--muted)" }));
    return out;
  });
  card.append(seg, svg("svg", { class: "chart", viewBox: `0 0 ${W} ${H}`, role: "img", "aria-label": `Calories eaten over the last ${ui.range} days` },
    ...bars, svg("text", { x: 0, y: H - 2 }, document.createTextNode(dateLabel(days[0].date))), svg("text", { x: W - 28, y: H - 2 }, document.createTextNode("Today"))),
    h("p", { class: "muted small" }, logged.length ? `Average on logged days: ${fmt(logged.reduce((a, b) => a + b, 0) / logged.length)} kcal. Grey marks are targets; red bars are over target.` : "Nothing logged in this period."));
  return card;
}

/** The water of each day, as bars, so the drink can be seen over time. */
function waterChartCard() {
  const card = h("div", { class: "card" }, h("h2", null, "Water"));
  const days = Array.from({ length: ui.range }, (_, i) => addDays(today(), i - ui.range + 1));
  const amounts = days.map(d => store.water(d));
  const goal = store.waterGoal;
  const W = 300, H = 120, gap = ui.range > 7 ? 1 : 4, bw = (W - gap * (days.length - 1)) / days.length;
  const max = Math.max(1, goal, ...amounts);
  const bars = days.flatMap((d, i) => {
    const x = i * (bw + gap), hh = (amounts[i] / max) * (H - 16);
    return [svg("rect", { x, y: H - 14 - hh, width: bw, height: Math.max(hh, 0), rx: 2, fill: "var(--accent)" })];
  });
  const goalY = H - 14 - (goal / max) * (H - 16);
  card.append(
    h("div", { class: "seg" }, ...[7, 30].map(n => h("button", { class: n === ui.range ? "on" : "", onClick: () => { ui.range = n; render(); } }, `${n} days`))),
    svg("svg", { class: "chart", viewBox: `0 0 ${W} ${H}`, role: "img", "aria-label": `Water over the last ${ui.range} days, goal ${goal} millilitres a day` },
      ...bars, svg("rect", { x: 0, y: goalY, width: W, height: 2, fill: "var(--muted)" }),
      svg("text", { x: 0, y: H - 2 }, document.createTextNode(dateLabel(days[0]))), svg("text", { x: W - 28, y: H - 2 }, document.createTextNode("Today"))),
    h("p", { class: "muted small" }, `Goal ${fmt(goal)} ml a day. The grey line is the goal.`));
  return card;
}

/** The training volume of each week, as bars. */
function volumeChartCard() {
  const card = h("div", { class: "card" }, h("h2", null, "Weekly volume"));
  const weeks = 8;
  const buckets: { label: string; kg: number; sets: number }[] = [];
  for (let i = weeks - 1; i >= 0; i--) {
    const monday = addDays(today(), -(i * 7 + ((parseDate(today()).getDay() + 6) % 7)));
    const sunday = addDays(monday, 6);
    const inWeek = store.workouts().filter(w => w.date >= monday && w.date <= sunday);
    const kg = inWeek.reduce((sum, w) => sum + workoutVolume(w), 0);
    const sets = inWeek.reduce((sum, w) => sum + setCount(w), 0);
    buckets.push({ label: dateLabel(monday), kg, sets });
  }
  const W = 300, H = 120, gap = 4, bw = (W - gap * (buckets.length - 1)) / buckets.length;
  const max = Math.max(1, ...buckets.map(b => b.kg));
  const bars = buckets.flatMap((b, i) => {
    const x = i * (bw + gap), hh = (b.kg / max) * (H - 16);
    return [svg("rect", { x, y: H - 14 - hh, width: bw, height: Math.max(hh, 0), rx: 2, fill: "var(--accent)" }),
      svg("text", { x, y: H - 2 }, document.createTextNode(b.label))];
  });
  card.append(
    svg("svg", { class: "chart", viewBox: `0 0 ${W} ${H}`, role: "img", "aria-label": `Training volume over the last ${weeks} weeks` }, ...bars),
    h("p", { class: "muted small" }, "Kilograms lifted in each week. A week with no workout has no bar."));
  return card;
}

function chart(points: [string, number][]) {
  const W = 300, H = 120, pad = 14;
  const trend = weightTrend(points).map(p => p[1]);
  const vals = points.map(p => p[1]), lo = Math.min(...vals, ...trend), hi = Math.max(...vals, ...trend), span = hi - lo || 1;
  const at = (v: number, i: number) => [pad + (i / (points.length - 1)) * (W - 2 * pad), H - pad - ((v - lo) / span) * (H - 2 * pad)];
  const xy = points.map((p, i) => at(p[1], i)), tr = trend.map(at);
  return svg("svg", { class: "chart", viewBox: `0 0 ${W} ${H}`, role: "img", "aria-label": `Weight from ${fmt1(vals[0])} to ${fmt1(vals[vals.length - 1])} kg, smoothed trend ${fmt1(trend[trend.length - 1])} kg` },
    svg("polyline", { points: tr.map(p => p.join(",")).join(" "), "stroke-width": 3 }),
    ...xy.map(p => svg("circle", { cx: p[0], cy: p[1], r: 2, opacity: 0.5 })),
    svg("text", { x: 2, y: 10 }, document.createTextNode(`${fmt1(hi)} kg`)), svg("text", { x: 2, y: H - 2 }, document.createTextNode(`${fmt1(lo)} kg`)));
}

// ---------- Progress photos ----------

/** Shrinks a camera photo to a long side of at most 1280 units, as JPEG, so storage and backups stay small. */
async function shrinkPhoto(file: File): Promise<Uint8Array> {
  const bmp = await createImageBitmap(file);
  const scale = Math.min(1, 1280 / Math.max(bmp.width, bmp.height));
  const canvas = document.createElement("canvas");
  canvas.width = Math.round(bmp.width * scale); canvas.height = Math.round(bmp.height * scale);
  canvas.getContext("2d")!.drawImage(bmp, 0, 0, canvas.width, canvas.height);
  const blob = await new Promise<Blob | null>(ok => canvas.toBlob(ok, "image/jpeg", 0.85));
  if (!blob) throw new Error("This picture cannot be used.");
  return new Uint8Array(await blob.arrayBuffer());
}

async function photoImg(date: string, alt: string) {
  const bytes = await store.photo(date);
  if (!bytes) return h("p", { class: "muted" }, "No photo.");
  const url = URL.createObjectURL(new Blob([bytes as BlobPart]));
  const img = h("img", { src: url, alt, class: "photo" });
  img.addEventListener("load", () => URL.revokeObjectURL(url));
  return img;
}

function photoSheet(date: string) {
  sheet(close => {
    const holder = h("div");
    if (store.hasPhoto(date)) photoImg(date, `Progress photo for ${date}`).then(i => holder.append(i));
    const pick = h("input", { type: "file", accept: "image/*", class: "hidden", onChange: async (e: Event) => {
      const f = (e.target as HTMLInputElement).files?.[0]; if (!f) return;
      try { await store.setPhoto(date, await shrinkPhoto(f)); close(); toast("Photo saved"); render(); }
      catch (x) { err(x instanceof Error ? x.message : "This picture cannot be used."); }
    } });
    return [h("h2", null, `Photo, ${dateLabel(date)}`), holder, pick,
      h("div", { class: "row pad" }, store.hasPhoto(date) && h("button", { class: "danger", onClick: async () => {
        await store.removePhoto(date); close(); render(); } }, "Remove"), h("span", { class: "grow" }),
        h("button", { onClick: close }, "Close"), h("button", { class: "primary", onClick: () => pick.click() }, store.hasPhoto(date) ? "Replace" : "Take or choose")),
      h("p", { class: "muted small" }, "Photos stay on this phone and are included in backups.")];
  });
}

function compareSheet() {
  sheet(close => {
    const dates = store.photoDates();
    const a = selectEl(dates.map(d => [d, dateLabel(d)]), dates[0]);
    const b = selectEl(dates.map(d => [d, dateLabel(d)]), dates[dates.length - 1]);
    const left = h("div", { class: "grow" }), right = h("div", { class: "grow" });
    const show = async () => {
      left.replaceChildren(await photoImg(num(a), `Photo ${num(a)}`));
      right.replaceChildren(await photoImg(num(b), `Photo ${num(b)}`));
    };
    a.addEventListener("change", show); b.addEventListener("change", show); void show();
    return [h("h2", null, "Compare photos"), h("div", { class: "row" }, h("div", { class: "grow" }, a), h("div", { class: "grow" }, b)),
      h("div", { class: "row pad" }, left, right), h("button", { class: "text block", onClick: close }, "Close")];
  });
}

// ---------- Adaptive estimate ----------

/** Suggests a correction from real intake and weight change. Nothing changes without approval. */
function estimateCard() {
  const card = h("div", { class: "card" }, h("h2", null, "Adaptive calorie estimate"));
  const note = (t: string, cls = "muted small") => card.append(h("p", { class: cls }, t));
  const t = today();
  const settings = store.settingsFor(t);
  const body = settings.body ? { ...settings.body, weightKg: settings.weightKg ?? settings.body.weightKg } : null;
  if (!body) { note("Take the quiz to use this."); return card; }
  if (allowedAim(body, "LOSE") !== "LOSE") { note("Not offered under 18 or with a BMI under 18.5. Ask a doctor or dietitian about your calories."); return card; }

  const first = addDays(t, -ESTIMATE_DAYS);
  const complete = Array.from({ length: ESTIMATE_DAYS }, (_, i) => addDays(first, i))
    .map(d => [d, total(store.entries(d)).kcal] as [string, number]).filter(x => x[1] >= COMPLETE_DAY_KCAL);
  const weighIns = store.weights().filter(w => w[0] >= first && w[0] < t);
  const est = estimateMaintenance(complete.map(c => c[1]), weighIns);
  if (!est) {
    note(`Uses the last ${ESTIMATE_DAYS} full days. It needs ${MIN_FOOD_DAYS} days with at least ${COMPLETE_DAY_KCAL} kcal logged (you have ${complete.length}) and ${MIN_WEIGH_INS} weigh-ins spread over ${MIN_WEIGH_SPAN} days (you have ${weighIns.length}).`);
    return card;
  }
  const bmrNow = 10 * body.weightKg + 6.25 * body.heightCm - 5 * body.age + (body.sex === "MALE" ? 5 : -161);
  if (!plausible(est.maintenance, bmrNow)) { note("The food and weight data do not fit together, so no estimate is shown. Check for missing food or wrong weigh-ins."); return card; }
  card.append(h("div", { class: "row between pad" }, h("span", null, "Estimated maintenance"), h("span", { class: "muted" }, `${Math.floor(est.maintenance / 10) * 10} kcal`)),
    h("div", { class: "row between pad" }, h("span", null, "Weight trend per week"), h("span", { class: "muted" }, `${est.kgPerWeek > 0 ? "+" : ""}${est.kgPerWeek.toFixed(2)} kg`)));
  note("This is rough. Unlogged food, water weight and changes in activity all affect it.");
  const tooFast = losingTooFast(est.kgPerWeek, body.weightKg);
  if (tooFast) note("You are losing more than 1 % of your weight a week. Consider eating more. If this continues or you feel unwell, talk to a doctor.", "warn small");
  if (!usesBurn(settings)) { note("Your target is fixed, so this is for information only. To let it adjust your target, retake the quiz and choose weight loss."); return card; }

  // Compare with what the app counted as burned on the same days. If steps exist, only days with steps are fair.
  const withSteps = complete.filter(c => store.steps(c[0]) > 0);
  const compared = withSteps.length ? withSteps : complete;
  if (compared.length < MIN_WEIGH_SPAN) { note(`No adjustment yet: steps are recorded on only ${withSteps.length} of the logged days. At least ${MIN_WEIGH_SPAN} are needed.`); return card; }
  const counted = compared.map(([d]) => {
    const past = store.settingsFor(d); const b = past.body ? { ...past.body, weightKg: past.weightKg ?? past.body.weightKg } : body;
    const bm = 10 * b.weightKg + 6.25 * b.heightCm - 5 * b.age + (b.sex === "MALE" ? 5 : -161);
    return bm * ACTIVITY_FACTOR.SEDENTARY + store.exercises(d).reduce((s, x) => s + x.kcal, 0) + daySteps({ ...past, sedentary: true }, store.steps(d));
  }).reduce((a, b) => a + b, 0) / compared.length;
  const current = settings.correction;
  const next = nextCorrection(current, est.maintenance - counted);
  const sgn = (v: number) => `${v > 0 ? "+" : ""}${Math.round(v)}`;
  if (current !== 0) {
    card.append(h("div", { class: "row between pad" }, h("span", null, "Current adjustment"), h("span", { class: "muted" }, `${sgn(current)} kcal`)),
      h("button", { class: "text", onClick: () => { store.setCorrection(0); afterChange(); } }, "Remove adjustment"));
  }
  const allowedFrom = store.correctionDate ? addDays(store.correctionDate, CORRECTION_WAIT_DAYS) : null;
  if (Math.abs(next - current) < CORRECTION_MINIMUM) note("No change suggested. Your current calculation is close.");
  else if (tooFast && next < current) note("No lower target is suggested while you are losing this quickly.");
  else if (allowedFrom && t < allowedFrom) note(`The next change is possible from ${allowedFrom}.`);
  else card.append(h("button", { class: "primary block pad", onClick: () => sheet(close => [h("h2", null, "Apply suggested change?"),
    h("p", null, `Change the calories counted as burned by ${sgn(next - current)} a day (adjustment ${sgn(next)} kcal)? This affects your target from today, within the usual limits. If you often forget to log food, this estimate is too low: do not apply a decrease then.`),
    h("div", { class: "row pad" }, h("span", { class: "grow" }), h("button", { onClick: close }, "Cancel"),
      h("button", { class: "primary", onClick: () => { store.setCorrection(next); close(); afterChange(); } }, "Apply"))]) }, "Review suggested change"));
  return card;
}

// ---------- Workouts and measurements ----------

/** A drawn tick, for a finished set. */
function doneMark() {
  return svg("svg", { class: "icon-done", width: 16, height: 16, viewBox: "0 0 16 16", "aria-hidden": "true" },
    svg("path", { d: "M3 8.5 L6.5 12 L13 4.5", fill: "none", stroke: "currentColor", "stroke-width": 2.2, "stroke-linecap": "round", "stroke-linejoin": "round" }));
}

/** A drawn cross, for removing a row. */
function crossMark() {
  return svg("svg", { class: "icon-cross", width: 16, height: 16, viewBox: "0 0 16 16", "aria-hidden": "true" },
    svg("path", { d: "M4.5 4.5 L11.5 11.5 M11.5 4.5 L4.5 11.5", fill: "none", stroke: "currentColor", "stroke-width": 2, "stroke-linecap": "round" }));
}

/** A drawn close, for a sheet. */
function closeMark() {
  return svg("svg", { class: "icon-close", width: 20, height: 20, viewBox: "0 0 20 20", "aria-hidden": "true" },
    svg("path", { d: "M5 5 L15 15 M15 5 L5 15", fill: "none", stroke: "currentColor", "stroke-width": 2, "stroke-linecap": "round" }));
}

function workoutsCard() {
  const all = store.workouts().sort((a, b) => (a.date < b.date ? 1 : a.date > b.date ? -1 : b.id - a.id));
  const card = h("div", { class: "card" }, h("h2", null, "Workouts"),
    h("div", { class: "row" }, h("button", { class: "primary grow", onClick: () => workoutSheet(null) }, "Log workout"),
      h("button", { class: "grow", onClick: () => recordsSheet() }, "Records")));
  for (const w of all.slice(0, 5)) {
    card.append(h("button", { class: "item", onClick: () => workoutSheet(w) },
      h("span", { class: "grow" }, w.name, h("div", { class: "muted small" }, `${dateLabel(w.date)} · ${setCount(w)} sets`)),
      h("span", { class: "muted" }, `${fmt(workoutVolume(w))} kg`)));
  }
  if (!all.length) card.append(h("p", { class: "muted small" }, "Log sets, reps and weight. Workouts add no calories."));
  return card;
}

function workoutSheet(existing: Workout | null) {
  sheet(close => {
    const others = store.workouts();
    const w: Workout = existing ? JSON.parse(JSON.stringify(existing)) : { id: newId(), date: ui.date, name: "", lifts: [] };
    const name = inputEl({ inputmode: "text", placeholder: "Workout name", value: w.name, class: "name-input", "aria-label": "Workout name" });
    const date = h("input", { type: "date", class: "hidden-date", value: w.date, max: today(), "aria-label": "Workout date" });
    const body = h("div");
    const names = [...new Set([...liftNames(others), ...COMMON_LIFTS])];
    const draw = () => {
      body.replaceChildren(...w.lifts.map((lift, li) => {
        const last = lastTime(others.filter(o => o.id !== w.id), lift.name, { id: w.id, date: (date as HTMLInputElement).value || w.date });
        // The set table: set number, what you did last time, the weight, the reps, and a done tick.
        const head = h("div", { class: "set-head" },
          h("span", null, "Set"), h("span", null, "Previous"), h("span", null, "kg"), h("span", null, "Reps"), h("span", { "aria-hidden": "true" }));
        const rows = lift.sets.map((s, si) => {
          const row = h("div", { class: "set-row" + (s.done ? " done" : "") },
            h("span", { class: "set-no" }, String(si + 1)),
            h("span", { class: "set-previous" }, last?.sets[si] ? `${last.sets[si].kg} × ${last.sets[si].reps}` : "—"),
            inputEl({ value: s.kg ? String(s.kg) : "", placeholder: "kg", "aria-label": `Weight in kg for set ${si + 1}`,
              onInput: (e: Event) => { s.kg = parseAmount((e.target as HTMLInputElement).value) ?? 0; } }),
            inputEl({ inputmode: "numeric", value: s.reps ? String(s.reps) : "", placeholder: "reps", "aria-label": `Reps for set ${si + 1}`,
              onInput: (e: Event) => { s.reps = Math.round(parseAmount((e.target as HTMLInputElement).value) ?? 0); } }),
            h("button", { class: "set-done" + (s.done ? " on" : ""), "aria-pressed": s.done ? "true" : "false", "aria-label": `Set ${si + 1} done`,
              onClick: () => { s.done = !s.done; if (s.done) { const box = body.querySelectorAll(".set-done")[si]; box?.classList.add("pop"); } draw(); } }, doneMark()));
          return swipeRow(row, "Delete", () => { lift.sets.splice(si, 1); draw(); toast("Set deleted", { label: "Undo", run: () => { lift.sets.splice(si, 0, s); draw(); } }); });
        });
        return h("div", { class: "card lift" }, h("div", { class: "lift-head" }, h("h2", null, lift.name),
          h("button", { class: "more", "aria-label": `More for ${lift.name}`, onClick: () => actionMenu(lift.name, [
            ["Remove exercise", () => { w.lifts.splice(li, 1); draw(); }],
          ]) }, dotsMark())),
          head, ...rows,
          h("button", { class: "add-set", onClick: () => { const p = lift.sets[lift.sets.length - 1]; lift.sets.push(p ? { ...p, done: false } : (last?.sets[0] ? { ...last.sets[0], done: false } : { kg: 0, reps: 0 })); draw(); } }, "+ Add set"));
      }));
    };
    draw();
    // A running clock for the session, and the summary of what has been logged.
    const started = Date.now();
    const clock = h("span", null, "00:00");
    const timer = setInterval(() => {
      const s = Math.floor((Date.now() - started) / 1000);
      clock.textContent = `${String(Math.floor(s / 60)).padStart(2, "0")}:${String(s % 60).padStart(2, "0")}`;
    }, 1000);
    const done = () => { clearInterval(timer); close(); };
    const summary = h("button", { class: "meta", style: "background:none;padding:0;text-align:left;min-height:0;font-weight:400", "aria-label": "Change the workout date" });
    const refreshSummary = () => {
      const sets = w.lifts.flatMap(l => l.sets);
      const count = sets.filter(s => s.reps > 0).length;
      summary.textContent = `${dateLabel((date as HTMLInputElement).value || w.date)} · ${clock.textContent} · ${fmt(workoutVolume({ id: w.id, date: w.date, name: w.name, lifts: w.lifts }))} kg · ${count} ${count === 1 ? "set" : "sets"}`;
    };
    summary.addEventListener("click", () => { try { (date as HTMLInputElement).showPicker(); } catch { (date as HTMLInputElement).focus(); } });
    date.addEventListener("change", () => { w.date = (date as HTMLInputElement).value; refreshSummary(); });
    refreshSummary();
    const obs = new MutationObserver(refreshSummary);
    obs.observe(body, { childList: true, subtree: true });
    const finish = () => {
      const lifts: Lift[] = w.lifts.map(l => ({ name: l.name, sets: l.sets.filter(s => s.reps > 0) })).filter(l => l.sets.length);
      const bad = lifts.some(l => l.sets.some(s => s.kg < 0 || s.kg > MAX_SET_KG || s.reps > MAX_SET_REPS));
      const d = (date as HTMLInputElement).value;
      if (!lifts.length) return err("Add at least one set with reps.");
      if (bad) return err(`Weight is 0 to ${MAX_SET_KG} kg and reps 1 to ${MAX_SET_REPS}.`);
      if (!/^\d{4}-\d{2}-\d{2}$/.test(d) || d > today()) return err("Pick a date that is not in the future.");
      store.saveWorkout({ id: w.id, date: d, name: (num(name).trim() || "Workout"), lifts });
      done(); toast("Workout saved"); render();
    };
    return [h("div", { class: "flow-head" },
        h("div", { class: "grow" }, name, summary, date),
        h("button", { class: "primary", onClick: finish }, "Finish")),
      body,
      h("button", { class: "add-exercise", onClick: () => addExerciseSheet(names, n => { w.lifts.push({ name: n, sets: [] }); draw(); }) }, "+ Add exercise"),
      h("button", { class: "cancel-workout", onClick: () => {
        done();
        if (existing) { store.saveWorkout(existing); render(); }
      } }, "Cancel workout"),
      existing && h("button", { class: "text block", style: "text-align:center;color:var(--danger)", onClick: () => {
        store.deleteWorkout(w.id); done();
        toast("Workout deleted", { label: "Undo", run: () => { store.saveWorkout(existing); render(); } }); render();
      } }, "Delete workout")];
  }, true);
}

/** The exercise picker: search the lifts you know, or add the typed name as a new exercise. */
function addExerciseSheet(names: string[], pick: (name: string) => void) {
  sheet(close => {
    const q = h("input", { type: "search", placeholder: "Search exercises", "aria-label": "Search exercises" }) as HTMLInputElement;
    const list = h("div");
    const fill = () => {
      const query = q.value.trim().toLowerCase();
      const matchesHere = names.filter(n => n.toLowerCase().includes(query)).slice(0, 40);
      list.replaceChildren();
      if (query && !names.some(n => n.toLowerCase() === query)) {
        list.append(h("button", { class: "food-row", onClick: () => { pick(q.value.trim()); close(); } },
          h("span", { class: "grow" }, h("span", { class: "name" }, `Add “${q.value.trim()}” as a new exercise`))));
      }
      for (const n of matchesHere) list.append(h("button", { class: "food-row", onClick: () => { pick(n); close(); } },
        h("span", { class: "grow" }, h("span", { class: "name" }, n))));
      if (!list.childElementCount) list.append(h("p", { class: "muted" }, "Type a name to add it as a new exercise."));
    };
    q.addEventListener("input", fill); fill();
    return [h("h2", null, "Add exercise"), q, h("div", { style: "margin-top:0.75rem" }, list)];
  });
}

function recordsSheet() {
  sheet(close => {
    const all = store.workouts();
    const names = liftNames(all);
    const body = h("div");
    const show = (lift: string) => {
      const r = records(all, lift)!;
      const pts = liftProgress(all, lift, false);
      body.replaceChildren(...[h("button", { class: "text", onClick: () => list() }, "‹ All exercises"), h("h2", null, lift),
        h("div", { class: "row between pad" }, h("span", null, "Heaviest set"), h("span", { class: "muted" }, `${r.heaviest.kg} kg × ${r.heaviest.reps}`)),
        r.bestOneRepMax != null ? h("div", { class: "row between pad" }, h("span", null, "Best estimated 1-rep max"), h("span", { class: "muted" }, `${fmt1(r.bestOneRepMax)} kg`)) : null,
        h("div", { class: "row between pad" }, h("span", null, "Most reps in a set"), h("span", { class: "muted" }, String(r.mostReps))),
        h("div", { class: "row between pad" }, h("span", null, "Best volume in a workout"), h("span", { class: "muted" }, `${fmt(r.bestVolume)} kg`)),
        h("div", { class: "row between pad" }, h("span", null, "Times done"), h("span", { class: "muted" }, String(r.times))),
        pts.length >= 2 ? chart(pts) : null, h("p", { class: "muted small" }, "One-rep max is estimated (Epley) from sets of 1 to 12 reps.")].filter((x): x is HTMLElement | SVGElement => x != null));
    };
    const list = () => body.replaceChildren(...[h("h2", null, "Records"), names.length ? null : h("p", { class: "muted" }, "Log a workout to see records."),
      ...names.map(n => h("button", { class: "item", onClick: () => show(n) }, h("span", { class: "grow" }, n), h("span", { class: "muted" }, "›")))].filter((x): x is HTMLElement => x != null));
    list();
    return [body, h("button", { class: "text block", onClick: close }, "Close")];
  });
}

function measurementsCard() {
  const days = store.measurements();
  const card = h("div", { class: "card" }, h("h2", null, "Body measurements"));
  let any = false;
  for (const [key, label] of MEASURES) {
    const m = measureSummary(days, key); if (!m) continue; any = true;
    card.append(h("div", { class: "row between pad" }, h("span", null, label),
      h("span", { class: "muted" }, `${fmt1(m[1])} cm${m[2] !== 0 ? ` (${m[2] > 0 ? "+" : ""}${fmt1(m[2])})` : ""}`)));
  }
  if (!any) card.append(h("p", { class: "muted small" }, "Chest, waist, hips, arm and thigh in centimetres."));
  card.append(h("button", { class: "block", onClick: () => measureSheet(today()) }, "Log measurements"));
  return card;
}

function measureSheet(date: string) {
  sheet(close => {
    const day = store.measurements()[date] ?? {};
    const dateIn = h("input", { type: "date", value: date, max: today() });
    const inputs = MEASURES.map(([k]) => inputEl({ value: day[k] != null ? fmt1(day[k]) : "" }));
    return [h("h2", null, "Log measurements"), ...field("Date", dateIn), ...MEASURES.flatMap(([, l], i) => field(`${l} (cm)`, inputs[i])),
      h("div", { class: "row pad" }, h("span", { class: "grow" }), h("button", { onClick: close }, "Cancel"),
        h("button", { class: "primary", onClick: () => {
          const values: Record<string, number> = {};
          for (let i = 0; i < MEASURES.length; i++) {
            const t = num(inputs[i]).trim(); if (!t) continue;
            const v = parseAmount(t);
            if (v == null || v < MEASURE_CM.start || v > MEASURE_CM.end) return err(`${MEASURES[i][1]}: ${MEASURE_CM.start} to ${MEASURE_CM.end} cm.`);
            values[MEASURES[i][0]] = v;
          }
          const d = num(dateIn);
          if (!/^\d{4}-\d{2}-\d{2}$/.test(d) || d > today()) return err("Pick a date that is not in the future.");
          store.setMeasurements(d, values); close(); toast("Saved"); render();
        } }, "Save"))];
  });
}

// ---------- More ----------

function moreView() {
  const out: Node[] = [];
  if (ui.updateReady) out.unshift(updateBanner());

  const t = store.goal;
  out.push(fold("targets", "Targets",
    t ? h("p", { class: "muted" }, `${fmt(t.kcal)} kcal · P ${fmt(t.protein)} · C ${fmt(t.carbs)} · F ${fmt(t.fat)} g`) : h("p", { class: "muted" }, "Not set."),
    h("button", { class: "block", onClick: () => quiz() }, t ? "Redo setup quiz" : "Start setup quiz"),
    t && h("div", { class: "pad" }), t && h("div", { class: "row" },
      h("button", { class: "grow", onClick: () => macroSheet("Every-day target", t, g => { store.goal = g; store.deficit = null; afterChange(); }, null) }, "Edit numbers"),
      h("button", { class: "grow", onClick: () => weekdayTargets() }, "By weekday")),
    t && h("p", { class: "muted small" }, "Editing the numbers makes the target a fixed number.")));

  out.push(fold("settings", "Settings",
    h("label", { class: "row" }, h("input", { type: "checkbox", checked: store.netCarbs, onChange: (e: Event) => {
      store.netCarbs = (e.target as HTMLInputElement).checked; afterChange(); } }), h("span", { class: "grow" }, "Show net carbs (carbs minus fibre)")),
    h("p", { class: "muted small" }, "Foods without a fibre value count all their carbs. Your carb target is not changed."),
    h("div", { class: "row between pad" }, h("span", { class: "muted small" },
      MEALS.some(m => store.mealShare(m)) ? MEALS.filter(m => store.mealShare(m)).map(m => `${m} ${store.mealShare(m)}%`).join(" · ") : "No meal goals."),
      h("button", { class: "text", onClick: () => mealGoalsSheet() }, "Meal goals")),
    ...field("Daily water goal (ml)", h("input", { inputmode: "numeric", value: String(store.waterGoal), onChange: (e: Event) => {
      const v = parseAmount((e.target as HTMLInputElement).value);
      if (v == null || !Number.isInteger(v) || v < 250 || v > 10_000) { err("Enter 250 to 10000 ml."); (e.target as HTMLInputElement).value = String(store.waterGoal); return; }
      store.waterGoal = v;
    } })),
    h("div", { class: "pad" }),
    h("button", { class: "block", onClick: () => waterSheet() }, "Water look, glass size and goal")));

  out.push(fold("steps", "Steps", stepsCard(today())));
  out.push(fold("fasting", "Fasting timer", fastCard()));
  out.push(fold("daylog", "Exercise and notes", ...dayLog(ui.date)));

  const last = store.lastBackup;
  const safety = store.safetyCopy();
  out.push(fold("backup", "Backup",
    h("p", { class: "muted small" }, "Your data is stored only on this phone. Clearing website data or removing the app can erase it. " +
      (last ? `Last backup: ${last}.` : "You have not made a backup yet.")),
    h("button", { class: "primary block", onClick: () => exportBackup() }, "Export backup"),
    h("div", { class: "pad" }),
    h("button", { class: "block", onClick: () => restorePick() }, "Restore from backup"),
    h("div", { class: "pad" }),
    h("div", { class: "row" }, h("button", { class: "grow", onClick: () => saveFile(`leanledger-diary-${today()}.csv`, diaryCsv(store.allEntries()), "text/csv") }, "Diary CSV"),
      h("button", { class: "grow", onClick: () => saveFile(`leanledger-weights-${today()}.csv`, weightsCsv(store.weights()), "text/csv") }, "Weights CSV")),
    safety && h("div", { class: "pad" }, h("button", { class: "block", onClick: () => undoRestore() }, "Undo last restore"))));

  out.push(fold("changelog", "Changelog",
    h("button", { class: "block", onClick: () => legalSheet("What's new", changelogMd) }, "What's new")));

  if (/Android/i.test(navigator.userAgent)) {
    out.push(fold("android", "Android app",
      h("a", { class: "btn", href: "https://github.com/KristianPol/Lean-Ledger-Calorie-Counter-/releases/latest", target: "_blank", rel: "noopener" }, "Get APK")));
  }

  out.push(fold("iphone", "Install on iPhone",
    h("ol", { class: "small" }, h("li", null, "Open this page in Safari."), h("li", null, "Tap Share, then Add to Home Screen."),
      h("li", null, "Open LeanLedger from the Home Screen, then enter data there.")),
    h("p", { class: "muted small" }, "Add it to the Home Screen before entering data. Safari and the Home Screen app may keep separate data."),
    h("p", { class: "muted small" }, persisted == null ? "" : persisted ? "Storage is marked persistent." : "The browser has not promised to keep this data. Make backups.")));

  out.push(fold("legal", "Legal and privacy",
    h("p", { class: "muted small" }, "Your data stays on this phone. LeanLedger gives estimates, not medical advice. For people aged 14 and over."),
    ...([["Privacy policy", privacyMd], ["Terms and health disclaimer", termsMd], ["Credits and licences", thirdPartyMd], ["Security", securityMd]] as [string, string][])
      .map(([title, md]) => h("button", { class: "item", onClick: () => legalSheet(title, md) }, h("span", { class: "grow" }, title), h("span", { class: "muted" }, "›")))));

  out.push(fold("about", "About",
    h("p", { class: "muted small" }, "LeanLedger estimates calories and macros. Estimates are not medical advice. Under-18s and people with a BMI under 18.5 never get a calorie deficit."),
    h("p", { class: "muted small" }, "Food data comes from Open Food Facts (openfoodfacts.org) under the Open Database License. Nothing you log leaves this phone except the search words and barcodes you look up. Not affiliated with MyFitnessPal, Open Food Facts, Apple or Google.")));
  return out;
}


/** Hands a file to the share sheet where there is one (iPhone), or to the Android shell's Downloads bridge, otherwise downloads it. Returns false if cancelled. */
async function saveFile(name: string, data: BlobPart, type: string): Promise<boolean> {
  // The bundled Android app cannot download blobs, so it saves through a small bridge.
  const bridge = (window as unknown as { LeanLedgerAndroid?: { saveFile?: (b: string, n: string, t: string) => void } }).LeanLedgerAndroid;
  if (bridge?.saveFile) {
    try {
      const bytes = typeof data === "string" ? new TextEncoder().encode(data) : new Uint8Array(data as ArrayBuffer);
      let binary = "";
      for (let i = 0; i < bytes.length; i += 0x8000) binary += String.fromCharCode(...bytes.subarray(i, i + 0x8000));
      bridge.saveFile(btoa(binary), name, type);
      return true;
    } catch { err("Could not save the file."); return false; }
  }
  try {
    const file = new File([data], name, { type });
    if (navigator.canShare?.({ files: [file] })) await navigator.share({ files: [file], title: name });
    else {
      const url = URL.createObjectURL(file);
      const a = h("a", { href: url, download: name }); document.body.append(a); a.click(); a.remove();
      setTimeout(() => URL.revokeObjectURL(url), 10_000);
    }
    return true;
  } catch (e) {
    if (!(e instanceof DOMException && e.name === "AbortError")) err("Could not save the file.");
    return false;
  }
}

function legalSheet(title: string, md: string) {
  sheet(close => [h("h2", null, title), h("div", { class: "legal" }, ...renderMarkdown(md)),
    h("button", { class: "text block", onClick: close }, "Close")]);
}

async function exportBackup() {
  try {
    const bytes = writeBackup(store.snapshot(), await store.allPhotos());
    await readBackup(bytes); // read back to check it
    if (!(await saveFile(`leanledger-${today()}.zip`, bytes as BlobPart, "application/zip"))) return;
    store.lastBackup = today(); toast("Backup saved. Keep the file somewhere outside this phone."); render();
  } catch (e) {
    err("Backup failed: " + (e instanceof Error ? e.message : "unknown error"));
  }
}

function restorePick() {
  const pick = h("input", { type: "file", accept: ".zip,application/zip", onChange: async (e: Event) => {
    const f = (e.target as HTMLInputElement).files?.[0]; if (!f) return;
    try {
      const backup = await readBackup(new Uint8Array(await f.arrayBuffer()));
      sheet(close => [h("h2", null, "Replace all data?"),
        h("p", null, "This replaces everything in the app with the backup. A safety copy of your current data is kept so you can undo."),
        h("div", { class: "row pad" }, h("span", { class: "grow" }), h("button", { onClick: close }, "Cancel"),
          h("button", { class: "primary", onClick: async () => {
            try {
              await store.saveSafetyCopy(); await store.replaceAll(backup.data, backup.photos); close(); toast("Backup restored"); afterChange();
            } catch { err("Restore failed. Your data was not changed."); }
          } }, "Replace"))]);
    } catch (x) { err(x instanceof Error ? x.message : "This backup cannot be read."); }
  } });
  pick.click();
}

async function undoRestore() {
  try { await store.restoreSafetyCopy(); toast("Previous data restored"); afterChange(); } catch { err("Could not undo."); }
}

// ---------- Setup quiz ----------

function quiz() {
  sheet(close => {
    const existing = store.body;
    const sex = selectEl([["MALE", "Male"], ["FEMALE", "Female"]], existing?.sex ?? "MALE");
    const age = inputEl({ inputmode: "numeric", value: existing ? String(existing.age) : "" });
    const height = inputEl({ value: existing ? String(existing.heightCm) : "" });
    const weight = inputEl({ value: String(store.weights()[0]?.[1] ?? existing?.weightKg ?? "") });
    const activity = selectEl([["SEDENTARY", "Little or no exercise"], ["LIGHT", "Light, 1 to 3 days a week"], ["MODERATE", "Moderate, 3 to 5 days"], ["VERY", "Hard exercise, 6 to 7 days"]], "LIGHT");
    const aim = selectEl([["LOSE", "Lose weight"], ["MAINTAIN", "Maintain weight"], ["GAIN", "Gain weight"]], "MAINTAIN");
    const size = selectEl([], "");
    const out = h("div");
    const fillSize = () => {
      const losing = num(aim) === "LOSE", gaining = num(aim) === "GAIN";
      size.replaceChildren(...(losing ? DEFICITS : gaining ? SURPLUSES : []).map((v, i) =>
        h("option", { value: String(v), selected: i === 1 }, `${[ "Small", "Moderate", "Large"][i]}: ${v} kcal a day`)));
      sizeBox.style.display = losing || gaining ? "" : "none";
    };
    const sizeBox = h("div", null, ...field("How big?", size));
    aim.addEventListener("change", fillSize); fillSize();

    const readBody = (): Body | null => {
      const a = parseAmount(num(age)), hh = parseAmount(num(height)), w = parseAmount(num(weight));
      if (a == null || !Number.isInteger(a) || a < AGES.start || a > AGES.end) { err(`Age: ${AGES.start} to ${AGES.end}.`); return null; }
      if (hh == null || hh < HEIGHTS_CM.start || hh > HEIGHTS_CM.end) { err(`Height: ${HEIGHTS_CM.start} to ${HEIGHTS_CM.end} cm.`); return null; }
      if (w == null || w < WEIGHTS_KG.start || w > WEIGHTS_KG.end) { err(`Weight: ${WEIGHTS_KG.start} to ${WEIGHTS_KG.end} kg.`); return null; }
      return { sex: num(sex) as Body["sex"], age: a, heightCm: hh, weightKg: w };
    };

    const calc = h("button", { class: "primary block", onClick: () => {
      const body = readBody(); if (!body) return;
      const wanted = num(aim) as Aim;
      const sz = wanted === "MAINTAIN" ? null : Number(num(size));
      const p = plan(body, num(activity) as Activity, wanted, sz);
      const diff = p.goal.kcal - p.maintenanceKcal;
      const goalIn = [p.goal.kcal, p.goal.protein, p.goal.carbs, p.goal.fat].map(v => inputEl({ value: String(Math.round(v)) }));
      const calculated = goalIn[0] instanceof HTMLInputElement ? goalIn[0].value : "";
      out.replaceChildren(h("div", { class: "card" },
        h("p", { class: "small" }, `Estimated BMR: ${fmt(p.bmr)} kcal a day. Estimated maintenance: ${fmt(p.maintenanceKcal)} kcal a day (Mifflin-St Jeor equation).`),
        p.aim !== "MAINTAIN" && h("p", { class: "small" }, `Daily ${diff < 0 ? "deficit" : "surplus"}: ${fmt(Math.abs(diff))} kcal, about ${fmt1(Math.abs(diff) * 7 / 7700)} kg a week. Real change will vary.`),
        p.note && h("p", { class: "warn small" }, p.note),
        p.aim === "LOSE" && h("p", { class: "muted small" }, `Your daily target is the calories below. It goes higher when what you burn (BMR × 1.2 + exercise + steps − ${fmt(sz!)} kcal, with limits) is above it. If you change them, your target stays fixed at your number.`)),
        ...["Calories", "Protein (g)", "Carbs (g)", "Fat (g)"].flatMap((l, i) => field(l, goalIn[i])),
        h("button", { class: "primary block pad", onClick: () => {
          const v = goalIn.map(x => parseAmount(num(x)));
          if (v.some(x => x == null || x <= 0)) return err("Enter more than 0 in every box.");
          store.goal = { kcal: v[0]!, protein: v[1]!, carbs: v[2]!, fat: v[3]! };
          store.body = body;
          const untouched = num(goalIn[0]) === calculated;
          store.deficit = untouched && allowedAim(body, wanted) === "LOSE" ? sz : null;
          // A new setup starts without the old trend adjustment.
          if (store.correction !== 0) store.setCorrection(0);
          store.setWeight(today(), body.weightKg);
          close(); toast("Targets saved"); afterChange();
        } }, "Save targets"));
    } }, "Calculate");

    void CUSTOM_DEFICIT; void CUSTOM_SURPLUS; void bmi; void ZERO; void tef; void entryToJson; void matchScore;
    return [h("h2", null, "Setup quiz"), h("p", { class: "muted small" }, "Estimates only, not medical advice. Stays on this phone."),
      ...field("Sex", sex), ...field("Age", age), ...field("Height (cm)", height), ...field("Weight (kg)", weight),
      ...field("Activity", activity), ...field("Goal", aim), sizeBox, h("div", { class: "pad" }), calc, out,
      h("button", { class: "text block", onClick: close }, "Close")];
  });
}

// ---------- shell ----------

const TAB_ICONS: Record<string, string> = {
  home: "M12 3 2 12h3v9h5v-6h4v6h5v-9h3z",
  workout: "M4 10h2v4H4zM18 10h2v4h-2zM6 8h2v8H6zM16 8h2v8h-2zM8 11h8v2H8z",
  food: "M7 3v8a2 2 0 0 0 2 2v8h1V13a2 2 0 0 0 2-2V3h-1v7h-1V3H9v7H8V3zM16 3c-1.5 1.5-2 4-2 6v3h3V9c0-2-.5-4.5-1-6z",
  profile: "M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8zm0 2c-3.9 0-7 2-7 4.5V21h14v-2.5C19 16 15.9 14 12 14z",
};

const tabIcon = (id: string, dot = false) => h("i", null, svg("svg", { viewBox: "0 0 24 24", "aria-hidden": "true" }, svg("path", { d: TAB_ICONS[id] })),
  dot ? h("span", { class: "dot", "aria-label": "Backup needed" }) : null);

function render() {
  document.querySelectorAll(".scrim").length; // sheets live outside #app and stay open
  const view = ui.tab === "home" ? homeView() : ui.tab === "workout" ? workoutView() : ui.tab === "food" ? foodView()
    : ui.tab === "progress" ? progressView() : profileView();
  const bar = h("nav", { class: "tabs", "aria-label": "Main" }, ...TABS.map(([id, label]) => h("button", {
    class: ui.tab === id ? "on" : "", "aria-current": ui.tab === id ? "page" : undefined,
    onClick: () => changeTab(id),
  }, tabIcon(id, id === "profile" && backupNeeded()), h("small", null, label))));

  const dir = swipeDir || dayDir;
  const cls = "view " + ui.tab + (dir ? (dir > 0 ? " swipe-next" : " swipe-prev") : "") + (tabDir ? (tabDir > 0 ? " tab-next" : " tab-prev") : "");
  const main = h("div", { class: cls }, ...view);
  root().replaceChildren(main, bar);
  if (ui.tab === "home") {
    root().append(h("div", { class: "fab" }, h("button", { class: "primary", onClick: () => openFoodFlow() }, "+ Log food")));
  }
  swipeDir = 0; dayDir = 0; tabDir = 0;
  if (ui.tab === "home" || ui.tab === "food") daySwipe(main);
}

/** Changes tab, sliding the new content in from the side of the tab order. */
function changeTab(id: Tab) {
  const order = TABS.map(t => t[0]);
  const from = order.indexOf(ui.tab), to = order.indexOf(id);
  tabDir = to === from ? 0 : to > from ? 1 : -1;
  if (id !== "food") ui.date = today();
  ui.tab = id;
  render();
  window.scrollTo(0, 0);
}

/** Swipe left or right to move a day on Home and Diary. The day follows the finger, then lands. */
function daySwipe(el: HTMLElement) {
  let from: { x: number; y: number; t: number } | null = null;
  let width = 0;
  el.addEventListener("pointerdown", e => {
    if (e.pointerType === "mouse" && e.button !== 0) return;
    if ((e.target as Element).closest("input, select, textarea, a, button, label, .swipe")) return;
    from = { x: e.clientX, y: e.clientY, t: Date.now() };
    width = el.getBoundingClientRect().width;
  });
  el.addEventListener("pointermove", e => {
    if (!from) return;
    const dx = e.clientX - from.x, dy = e.clientY - from.y;
    if (Math.abs(dy) > Math.abs(dx) && Math.abs(dy) > 6) { from = null; el.style.transform = ""; return; }
    if (Math.abs(dx) < 8) return;
    if (e.cancelable) e.preventDefault();
    el.style.transform = `translateX(${toRem(dx)}rem)`;
  });
  const done = (e: PointerEvent) => {
    if (!from) return;
    const dx = e.clientX - from.x, flick = Date.now() - from.t < 300 && Math.abs(dx) > 24;
    from = null;
    const ratio = width ? dx / width : 0;
    el.style.transition = "transform var(--dur-fast) var(--ease-out)";
    el.style.transform = "";
    setTimeout(() => { el.style.transition = ""; }, 200);
    let step = 0;
    if (ratio < -0.3 || (flick && dx < 0)) step = 1;
    else if (ratio > 0.3 || (flick && dx > 0)) step = -1;
    if (step) { dayDir = step; ui.date = addDays(ui.date, step); render(); }
  };
  el.addEventListener("pointerup", done);
  el.addEventListener("pointercancel", () => { from = null; el.style.transform = ""; });
}

/** Which way the last swipe went, so the new day can slide in from the right side. */
let swipeDir = 0;
let dayDir = 0;
let tabDir = 0;

async function start() {
  backend = await new IdbBackend().open();
  store = await Store.open(backend);
  keepHistory();
  try { persisted = (await navigator.storage?.persist?.()) ?? null; } catch { persisted = null; }
  render();
  let seenDay = today();
  // After midnight, leave an old diary day behind.
  const newDay = () => { if (seenDay !== today()) ui.date = seenDay = today(); };
  setInterval(() => { if (!document.querySelector(".scrim") && (ui.tab === "home" || seenDay !== today())) { newDay(); render(); } }, 60_000);
  document.addEventListener("visibilitychange", () => { if (!document.hidden && !document.querySelector(".scrim")) { newDay(); render(); } });
  if ("serviceWorker" in navigator && import.meta.env.PROD) {
    try {
      const reg = await navigator.serviceWorker.register("./sw.js");
      const offer = (w: ServiceWorker) => { ui.updateReady = () => { w.postMessage("skip"); }; if ((ui.tab === "profile" || ui.tab === "home") && !document.querySelector(".scrim")) render(); };
      // An installed app can stay open for days, so look again each time it comes back to the front.
      document.addEventListener("visibilitychange", () => { if (!document.hidden) void reg.update().catch(() => {}); });
      if (reg.waiting && navigator.serviceWorker.controller) offer(reg.waiting);
      reg.addEventListener("updatefound", () => {
        const w = reg.installing; w?.addEventListener("statechange", () => { if (w.state === "installed" && navigator.serviceWorker.controller) offer(w); });
      });
      navigator.serviceWorker.addEventListener("controllerchange", () => location.reload());
    } catch { /* the bundled app already ships its files; a worker is optional there */ }
  }
}

start().catch(e => {
  root().replaceChildren(h("div", { class: "card" }, h("h2", null, "LeanLedger cannot open its storage"),
    h("p", { class: "muted" }, "This browser blocked saved data (private mode?). Open the page in normal Safari and try again."),
    h("p", { class: "muted small" }, String(e))));
});
