import { MEALS } from "./model";

/** The meal the clock suggests: breakfast 04:00–10:29, lunch 10:30–14:59, dinner 15:00–20:59, snacks otherwise. */
export function mealFromClock(minutes: number): string {
  const m = ((Math.floor(minutes) % 1440) + 1440) % 1440;
  if (m >= 4 * 60 && m < 10 * 60 + 30) return MEALS[0];
  if (m >= 10 * 60 + 30 && m < 15 * 60) return MEALS[1];
  if (m >= 15 * 60 && m < 21 * 60) return MEALS[2];
  return MEALS[3];
}

/** The meal for a Date, using the device clock. */
export function mealNow(now: Date): string {
  return mealFromClock(now.getHours() * 60 + now.getMinutes());
}

export interface Ranked<T> { item: T; count: number; score: number }

/**
 * One row per food name, for one meal. Ranked by how often it was logged in that meal,
 * then by the newest entry, so a usual breakfast beats a one-off from years ago.
 */
export function rankForMeal<T>(items: T[], meal: string, name: (t: T) => string, mealOf: (t: T) => string, id: (t: T) => number): Ranked<T>[] {
  const groups = new Map<string, { newest: T; count: number }>();
  for (const it of items) {
    if (mealOf(it) !== meal) continue;
    const k = name(it).trim().toLowerCase();
    if (!k) continue;
    const seen = groups.get(k);
    if (!seen) groups.set(k, { newest: it, count: 1 });
    else groups.set(k, { newest: id(it) > id(seen.newest) ? it : seen.newest, count: seen.count + 1 });
  }
  return [...groups.values()]
    .map(g => ({ item: g.newest, count: g.count, score: g.count }))
    .sort((a, b) => b.score - a.score || id(b.item) - id(a.item));
}

export type AmountUnit = "servings" | "grams";
export interface FoodPref { unit: AmountUnit; amount: number }
export type FoodPrefs = Record<string, FoodPref>;

/** The key used for a food in the preferences map. */
export const prefKey = (name: string) => name.trim().toLowerCase();

/** Remembers the last unit and amount for a food, so two taps is enough next time. */
export function rememberAmount(prefs: FoodPrefs, name: string, unit: AmountUnit, amount: number): FoodPrefs {
  if (!(amount > 0)) return prefs;
  return { ...prefs, [prefKey(name)]: { unit, amount } };
}

export function lastAmount(prefs: FoodPrefs, name: string): FoodPref | null {
  return prefs[prefKey(name)] ?? null;
}

/** How much of the food the remembered preference stands for, in grams. */
export function gramsFor(food: { servingGrams: number | null }, pref: FoodPref | null): number {
  if (!pref) return food.servingGrams ?? 100;
  if (pref.unit === "grams") return pref.amount;
  return (food.servingGrams ?? 100) * pref.amount;
}
