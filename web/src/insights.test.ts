import { expect, test } from "vitest";
import { weekSummary, weightTrend } from "./insights";
import { makeEntry } from "./model";

test("trend smooths and respects gaps", () => {
  expect(weightTrend([["2026-11-02", 81], ["2026-11-01", 80]]).at(-1)![1]).toBeCloseTo(80.1, 3);
  expect(weightTrend([["2026-11-01", 80], ["2026-11-11", 81]]).at(-1)![1]).toBeCloseTo(80.651, 3);
  expect(weightTrend([])).toEqual([]);
});
test("week averages skip missing days", () => {
  const food = makeEntry({ id: 1, date: "d", meal: "Lunch", name: "Rice", grams: 100, macros: { kcal: 2000, protein: 100, carbs: 0, fat: 0 } });
  const w = weekSummary([
    { date: "a", goal: null, entries: [food], exercises: [{ id: 2, date: "a", name: "Swim", kcal: 200 }], waterMl: 1000, steps: 8000 },
    { date: "b", goal: null, entries: [], exercises: [], waterMl: 0, steps: 0 },
  ]);
  expect(w).toEqual({ foodDays: 1, kcal: 2000, protein: 100, stepDays: 1, steps: 8000, waterDays: 1, water: 1000, exerciseKcal: 200 });
  expect(weekSummary([]).kcal).toBeNull();
});
