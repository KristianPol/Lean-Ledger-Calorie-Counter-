export const MEALS = ["Breakfast", "Lunch", "Dinner", "Snacks"];

export interface Macros { kcal: number; protein: number; carbs: number; fat: number }
export const ZERO: Macros = { kcal: 0, protein: 0, carbs: 0, fat: 0 };
export const addM = (a: Macros, b: Macros): Macros =>
  ({ kcal: a.kcal + b.kcal, protein: a.protein + b.protein, carbs: a.carbs + b.carbs, fat: a.fat + b.fat });
export const mulM = (a: Macros, f: number): Macros =>
  ({ kcal: a.kcal * f, protein: a.protein * f, carbs: a.carbs * f, fat: a.fat * f });

/** A nutrient beyond the four macros. key is the Open Food Facts name; values are grams. */
export interface Nutrient { key: string; label: string; unit: string; perGram: number; sub: boolean }
const n = (key: string, label: string, unit: string, perGram = 1, sub = false): Nutrient =>
  ({ key, label, unit, perGram, sub });
export const NUTRIENTS: Nutrient[] = [
  n("saturated-fat", "Saturated fat", "g", 1, true),
  n("polyunsaturated-fat", "Polyunsaturated fat", "g", 1, true),
  n("monounsaturated-fat", "Monounsaturated fat", "g", 1, true),
  n("trans-fat", "Trans fat", "g", 1, true),
  n("cholesterol", "Cholesterol", "mg", 1_000),
  n("sodium", "Sodium", "mg", 1_000),
  n("potassium", "Potassium", "mg", 1_000),
  n("fiber", "Dietary fiber", "g"),
  n("sugars", "Sugars", "g"),
  n("added-sugars", "Added sugars", "g", 1, true),
  n("vitamin-a", "Vitamin A", "µg", 1_000_000),
  n("vitamin-c", "Vitamin C", "mg", 1_000),
  n("vitamin-d", "Vitamin D", "µg", 1_000_000),
  n("vitamin-e", "Vitamin E", "mg", 1_000),
  n("vitamin-k", "Vitamin K", "µg", 1_000_000),
  n("vitamin-b1", "Vitamin B1 (thiamin)", "mg", 1_000),
  n("vitamin-b2", "Vitamin B2 (riboflavin)", "mg", 1_000),
  n("vitamin-pp", "Vitamin B3 (niacin)", "mg", 1_000),
  n("vitamin-b6", "Vitamin B6", "mg", 1_000),
  n("vitamin-b9", "Folate (B9)", "µg", 1_000_000),
  n("vitamin-b12", "Vitamin B12", "µg", 1_000_000),
  n("calcium", "Calcium", "mg", 1_000),
  n("iron", "Iron", "mg", 1_000),
  n("magnesium", "Magnesium", "mg", 1_000),
  n("zinc", "Zinc", "mg", 1_000),
  n("phosphorus", "Phosphorus", "mg", 1_000),
];

/** Extra nutrients in grams. A missing key means unknown, not zero. */
export type Extras = Record<string, number>;
export const scaleExtras = (e: Extras, f: number): Extras =>
  Object.fromEntries(Object.entries(e).map(([k, v]) => [k, v * f]));

/** A database or custom food. Values are per 100 g (or 100 ml). */
export interface Food { name: string; per100: Macros; servingGrams: number | null; extra: Extras }

/** A diary line, or an item inside a saved meal. grams is null for quick-add entries. */
export interface Entry {
  id: number; date: string; meal: string; name: string; grams: number | null; macros: Macros;
  servingGrams: number | null; extra: Extras;
}

export const makeEntry = (e: Partial<Entry> & Pick<Entry, "id" | "date" | "meal" | "name" | "macros">): Entry =>
  ({ grams: null, servingGrams: null, extra: {}, ...e });

/** Carbs minus fibre, never below zero. Foods with no fibre value count all their carbs. */
export const carbsShown = (e: Entry, net: boolean) => net ? Math.max(0, e.macros.carbs - (e.extra["fiber"] ?? 0)) : e.macros.carbs;
export const carbsOf = (es: Entry[], net: boolean) => es.reduce((s, e) => s + carbsShown(e, net), 0);

export const scaledEntry = (e: Entry, f: number): Entry => ({
  ...e, grams: e.grams == null ? null : e.grams * f, macros: mulM(e.macros, f), extra: scaleExtras(e.extra, f),
});
export const withGrams = (e: Entry, g: number): Entry => ({ ...scaledEntry(e, g / e.grams!), grams: g });

/** Same flat shape as Android: kcal, protein, carbs, fat beside the other fields. */
export function entryToJson(e: Entry) {
  const o: Record<string, unknown> = {
    id: e.id, date: e.date, meal: e.meal, name: e.name, grams: e.grams,
    kcal: e.macros.kcal, protein: e.macros.protein, carbs: e.macros.carbs, fat: e.macros.fat,
  };
  if (e.servingGrams != null) o.serving = e.servingGrams;
  if (Object.keys(e.extra).length) o.extra = e.extra;
  return o;
}
const posOrNull = (v: unknown) => (typeof v === "number" && v > 0 ? v : null);
export const entryFromJson = (o: any): Entry => ({
  id: o.id, date: o.date, meal: o.meal, name: o.name, grams: o.grams == null ? null : o.grams,
  macros: { kcal: o.kcal, protein: o.protein, carbs: o.carbs, fat: o.fat },
  servingGrams: posOrNull(o.serving), extra: o.extra ?? {},
});

/** Calories spent digesting food: protein 25 %, carbs 7.5 %, fat 2 % of each macro's energy. */
export const tef = (m: Macros) => m.protein * 4 * 0.25 + m.carbs * 4 * 0.075 + m.fat * 9 * 0.02;

export interface Exercise { id: number; date: string; name: string; kcal: number }

// Local-date helpers. Never use toISOString(): it is UTC and shifts the day near midnight.
const p2 = (v: number) => String(v).padStart(2, "0");
export const dateStr = (d: Date) => `${d.getFullYear()}-${p2(d.getMonth() + 1)}-${p2(d.getDate())}`;
export const parseDate = (s: string) => { const [y, m, d] = s.split("-").map(Number); return new Date(y, m - 1, d); };
export const addDays = (s: string, n: number) => { const d = parseDate(s); d.setDate(d.getDate() + n); return dateStr(d); };
export const today = () => dateStr(new Date());

/**
 * Where each macro's slice of the calorie ring ends, as parts of the full ring: protein, carbs, fat, then calories
 * without macros. The ring is full once the food reaches the budget.
 */
export function ringStops(eaten: Macros, budget: number): number[] {
  const kcal = [eaten.protein * 4, eaten.carbs * 4, eaten.fat * 9];
  const parts = [...kcal, Math.max(0, eaten.kcal - kcal[0] - kcal[1] - kcal[2])];
  const all = parts.reduce((a, b) => a + b, 0);
  if (all <= 0 || budget <= 0) return parts.map(() => 0);
  const filled = Math.min(1, eaten.kcal / budget);
  let sum = 0;
  return parts.map(p => (sum += p) / all * filled);
}

/** Days in a row with food logged. An empty today does not break the streak. */
export function streak(logged: Set<string>, todayStr: string): number {
  let day = logged.has(todayStr) ? todayStr : addDays(todayStr, -1);
  let count = 0;
  while (logged.has(day)) { count++; day = addDays(day, -1); }
  return count;
}

export interface DayLog {
  date: string; goal: Macros | null; entries: Entry[]; exercises: Exercise[]; waterMl: number;
  steps?: number; stepKcal?: number;
}

export const total = (entries: Entry[]) => entries.reduce((s, e) => addM(s, e.macros), ZERO);

export function diaryText(days: DayLog[]): string {
  const r = (v: number) => String(Math.round(v));
  const line = (m: Macros) => `${r(m.kcal)} kcal, protein ${r(m.protein)} g, carbs ${r(m.carbs)} g, fat ${r(m.fat)} g`;
  return "My food diary. TEF and step calories are estimates.\n\n" + days.map(day => {
    const out = [day.date];
    if (day.goal) out.push(`Target: ${line(day.goal)}`);
    const eaten = total(day.entries);
    out.push(`Eaten: ${line(eaten)}`, `TEF: ${r(tef(eaten))} kcal`, `Water: ${day.waterMl} ml`);
    if ((day.steps ?? 0) > 0) out.push(`Steps: ${day.steps}, about ${r(day.stepKcal ?? 0)} kcal burned`);
    const sorted = [...day.entries].sort((a, b) => MEALS.indexOf(a.meal) - MEALS.indexOf(b.meal));
    for (const e of sorted) {
      const g = e.grams != null ? ` (${r(e.grams)} g)` : "";
      out.push(`- ${e.meal}: ${e.name}${g}: ${line(e.macros)}`);
    }
    for (const x of day.exercises) out.push(`- Exercise: ${x.name}: ${r(x.kcal)} kcal burned`);
    return out.join("\n");
  }).join("\n\n");
}

export interface PastMeal { date: string; meal: string; items: Entry[] }

/** Meals up to date that can be copied into meal on that day, newest day first. */
export function mealsToCopy(entries: Entry[], date: string, meal: string, limit = 30): PastMeal[] {
  const groups = new Map<string, PastMeal>();
  for (const e of entries) {
    if (e.date > date || (e.date === date && e.meal === meal)) continue;
    const k = `${e.date}|${e.meal}`;
    if (!groups.has(k)) groups.set(k, { date: e.date, meal: e.meal, items: [] });
    groups.get(k)!.items.push(e);
  }
  return [...groups.values()]
    .sort((a, b) => (a.date < b.date ? 1 : a.date > b.date ? -1 : MEALS.indexOf(a.meal) - MEALS.indexOf(b.meal)))
    .slice(0, limit);
}

/** Adds the food to the favourites, or removes it. Foods are told apart by name, ignoring case. */
export function toggled(favs: Entry[], food: Entry): Entry[] {
  const rest = favs.filter(f => f.name.toLowerCase() !== food.name.toLowerCase());
  return rest.length < favs.length ? rest : [...rest, { ...food, date: "", meal: "" }];
}

/** A saved meal (recipeServings null: logs each item) or a recipe (logs one entry worth some servings). */
export interface SavedMeal { id: number; name: string; recipeServings: number | null; items: Entry[] }

export function oneServing(m: SavedMeal): Entry {
  const f = 1 / m.recipeServings!;
  const grams = m.items.every(i => i.grams != null) ? m.items.reduce((s, i) => s + i.grams!, 0) * f : null;
  // Only keep nutrients that every ingredient reports, so totals are never undercounted.
  const keys = m.items.map(i => Object.keys(i.extra)).reduce<string[] | null>(
    (a, b) => (a == null ? b : a.filter(k => b.includes(k))), null) ?? [];
  const extra = Object.fromEntries(keys.map(k => [k, m.items.reduce((s, i) => s + i.extra[k], 0) * f]));
  return { id: 0, date: "", meal: "", name: m.name, grams, macros: mulM(total(m.items), f), servingGrams: grams, extra };
}

/** Grams of protein, carbs and fat from calories and percentages of calories. */
export const fromPercent = (kcal: number, protein: number, carbs: number, fat: number): Macros =>
  ({ kcal, protein: kcal * protein / 100 / 4, carbs: kcal * carbs / 100 / 4, fat: kcal * fat / 100 / 9 });

let lastId = 0;
/** Millisecond timestamp that stays unique when several items are created at once. */
export function newId(): number { lastId = Math.max(Date.now(), lastId + 1); return lastId; }

/** Accepts "1.5" and "1,5". Rejects negatives, NaN and absurd values. */
export function parseAmount(text: string): number | null {
  const t = text.trim().replace(",", ".");
  if (!/^\d*\.?\d+$|^\d+\.?$/.test(t)) return null;
  const v = Number(t);
  return v >= 0 && v <= 100_000 ? v : null;
}

/** Open Food Facts product to Food. Null if it has no name or no energy value. */
export function parseFood(product: any): Food | null {
  const nut = product?.nutriments;
  if (!nut) return null;
  const name = String(product.product_name ?? "").trim();
  const num = (v: unknown) => { const x = typeof v === "string" ? Number(v) : v; return typeof x === "number" && isFinite(x) ? x : NaN; };
  const kcal = num(nut["energy-kcal_100g"]);
  if (!name || !(kcal >= 0)) return null;
  const grams = (k: string) => { const v = num(nut[k]); return v >= 0 ? v : 0; };
  const extra: Extras = {};
  for (const x of NUTRIENTS) { const v = num(nut[`${x.key}_100g`]); if (v >= 0) extra[x.key] = v; }
  // "brands" is a string in the product API and an array in the search API.
  const b = product.brands;
  const brands = String(Array.isArray(b) ? b[0] ?? "" : b ?? "");
  const serving = num(product.serving_quantity);
  return {
    name: brands.trim() === "" ? name : `${name} (${brands})`,
    per100: { kcal, protein: grams("proteins_100g"), carbs: grams("carbohydrates_100g"), fat: grams("fat_100g") },
    servingGrams: serving > 0 ? serving : null,
    extra,
  };
}

/** A food the user created. */
export interface CustomFood { id: number; food: Food }
export const customFoodToJson = (c: CustomFood) => {
  const o: Record<string, unknown> = { id: c.id, name: c.food.name, per100: c.food.per100, extra: c.food.extra };
  if (c.food.servingGrams != null) o.serving = c.food.servingGrams;
  return o;
};
export const customFoodFromJson = (o: any): CustomFood => ({
  id: o.id, food: { name: o.name, per100: o.per100, servingGrams: posOrNull(o.serving), extra: o.extra ?? {} },
});

export const savedMealToJson = (m: SavedMeal) => {
  const o: Record<string, unknown> = { id: m.id, name: m.name, items: m.items.map(entryToJson) };
  if (m.recipeServings != null) o.recipeServings = m.recipeServings;
  return o;
};
export const savedMealFromJson = (o: any): SavedMeal =>
  ({ id: o.id, name: o.name, recipeServings: posOrNull(o.recipeServings), items: o.items.map(entryFromJson) });
