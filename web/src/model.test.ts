import { describe, expect, test } from "vitest";
import {
  makeEntry, withGrams, total, ZERO, entryToJson, entryFromJson, tef, streak, diaryText, mealsToCopy,
  toggled, parseAmount, parseFood, dateStr,
} from "./model";
import { canFast } from "./nutrition";

const entry = makeEntry({
  id: 1, date: "2026-12-01", meal: "Lunch", name: "Rice", grams: 100,
  macros: { kcal: 130, protein: 3, carbs: 28, fat: 0.5 },
});

describe("model", () => {
  test("scaling and totals", () => {
    const dbl = withGrams(entry, 200);
    expect(dbl.macros).toEqual({ kcal: 260, protein: 6, carbs: 56, fat: 1 });
    expect(total([entry, dbl]).kcal).toBeCloseTo(390, 3);
    expect(total([])).toEqual(ZERO);
  });
  test("json round trip", () => {
    for (const e of [entry, { ...entry, grams: null }]) {
      expect(entryFromJson(JSON.parse(JSON.stringify(entryToJson(e))))).toEqual(e);
    }
  });
  test("reads version 0.1 entries", () => {
    const old = `{"id":1,"date":"2026-12-01","meal":"Lunch","name":"Rice","grams":100,"kcal":130,"protein":3,"carbs":28,"fat":0.5}`;
    expect(entryFromJson(JSON.parse(old))).toEqual(entry);
    const s = { ...entry, servingGrams: 45 };
    expect(entryFromJson(JSON.parse(JSON.stringify(entryToJson(s))))).toEqual(s);
  });
  test("thermic effect", () => {
    expect(tef({ kcal: 1700, protein: 100, carbs: 100, fat: 100 })).toBeCloseTo(148, 3);
    expect(tef(ZERO)).toBe(0);
  });
  test("streaks", () => {
    const t = "2026-12-01";
    expect(streak(new Set(), t)).toBe(0);
    expect(streak(new Set(["2026-11-30", "2026-11-29", "2026-11-27"]), t)).toBe(2);
    expect(streak(new Set(["2026-12-01", "2026-11-30"]), t)).toBe(2);
    expect(streak(new Set(["2026-11-29"]), t)).toBe(0);
  });
  test("fasting eligibility", () => {
    const adult = { sex: "MALE" as const, age: 18, heightCm: 180, weightKg: 75 };
    expect(canFast(adult, null)).toBe(true);
    expect(canFast(null, 75)).toBe(false);
    expect(canFast({ ...adult, age: 17 }, null)).toBe(false);
    expect(canFast(adult, 55)).toBe(false);
  });
  test("shared text", () => {
    const run = { id: 2, date: "2026-12-01", name: "Run", kcal: 300 };
    const out = diaryText([{ date: "2026-12-01", goal: null, entries: [entry], exercises: [run], waterMl: 500 }]);
    for (const part of ["Lunch: Rice (100 g): 130 kcal", "Water: 500 ml", "Run: 300 kcal burned"]) expect(out).toContain(part);
    const steps = diaryText([{ date: "2026-12-01", goal: null, entries: [], exercises: [], waterMl: 0, steps: 10000, stepKcal: 253.6 }]);
    expect(steps).toContain("Steps: 10000, about 254 kcal burned");
  });
  test("copy sources", () => {
    const e = (id: number, date: string, meal: string) => ({ ...entry, id, date, meal });
    const log = [e(1, "2026-11-30", "Dinner"), e(2, "2026-11-30", "Breakfast"), e(3, "2026-12-01", "Lunch"),
      e(4, "2026-12-01", "Breakfast"), e(5, "2026-12-02", "Lunch")];
    expect(mealsToCopy(log, "2026-12-01", "Breakfast").map(m => m.items[0].id)).toEqual([3, 2, 1]);
  });
  test("favourites toggle by name", () => {
    const one = toggled([], entry);
    expect(one[0].date).toBe("");
    expect(toggled(one, { ...entry, name: "Egg" }).length).toBe(2);
    expect(toggled(one, { ...entry, id: 9, name: "RICE" })).toEqual([]);
  });
  test("amounts", () => {
    expect(parseAmount(" 1,5 ")).toBe(1.5);
    for (const bad of ["", "-1", "NaN", "Infinity", "1.2.3", "9999999"]) expect(parseAmount(bad)).toBeNull();
  });
  test("foods", () => {
    const nutriments = { "energy-kcal_100g": 539, "fat_100g": 30.9 };
    const a = parseFood({ product_name: "Spread", brands: "Acme", nutriments, serving_quantity: "15" })!;
    expect(a.name).toBe("Spread (Acme)");
    expect(a.per100).toEqual({ kcal: 539, protein: 0, carbs: 0, fat: 30.9 });
    expect(a.servingGrams).toBe(15);
    expect(parseFood({ product_name: "Spread", brands: ["Acme"], nutriments })!.name).toBe("Spread (Acme)");
    expect(parseFood({ product_name: "No data" })).toBeNull();
    expect(parseFood({ product_name: "No energy", nutriments: {} })).toBeNull();
  });
  test("local date, not UTC", () => {
    expect(dateStr(new Date(2026, 11, 1, 23, 59))).toBe("2026-12-01");
  });
});
