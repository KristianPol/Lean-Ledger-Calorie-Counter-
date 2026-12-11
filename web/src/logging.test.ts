import { describe, expect, test } from "vitest";
import { gramsFor, lastAmount, mealFromClock, rankForMeal, rememberAmount } from "./logging";
import { MemoryBackend, Store } from "./store";
import { makeEntry, today } from "./model";

describe("the meal from the clock", () => {
  const at = (h: number, m = 0) => mealFromClock(h * 60 + m);
  test("breakfast starts at 04:00 and ends at 10:29", () => {
    expect(at(3, 59)).toBe("Snacks");
    expect(at(4, 0)).toBe("Breakfast");
    expect(at(10, 29)).toBe("Breakfast");
  });
  test("lunch runs from 10:30 to 14:59", () => {
    expect(at(10, 30)).toBe("Lunch");
    expect(at(14, 59)).toBe("Lunch");
  });
  test("dinner runs from 15:00 to 20:59", () => {
    expect(at(15, 0)).toBe("Dinner");
    expect(at(20, 59)).toBe("Dinner");
  });
  test("the rest of the night is snacks", () => {
    expect(at(21, 0)).toBe("Snacks");
    expect(at(0, 0)).toBe("Snacks");
    expect(at(23, 59)).toBe("Snacks");
  });
  test("minutes outside a day still land inside one", () => {
    expect(mealFromClock(-1)).toBe("Snacks");
    expect(mealFromClock(24 * 60 + 5 * 60)).toBe("Breakfast");
  });
});

describe("recent and frequent", () => {
  const row = (id: number, name: string, meal: string) => ({ id, name, meal });
  const name = (r: { name: string }) => r.name;
  const meal = (r: { meal: string }) => r.meal;
  const id = (r: { id: number }) => r.id;

  test("one row per food, ranked by how often it was logged in that meal", () => {
    const rows = [row(1, "Egg", "Breakfast"), row(2, "Oats", "Breakfast"), row(3, "Egg", "Breakfast"), row(4, "Egg", "Lunch")];
    const ranked = rankForMeal(rows, "Breakfast", name, meal, id);
    expect(ranked.map(r => r.item.name)).toEqual(["Egg", "Oats"]);
    expect(ranked[0].count).toBe(2);
  });

  test("a tie goes to the newest entry", () => {
    const rows = [row(7, "Oats", "Breakfast"), row(3, "Egg", "Breakfast")];
    expect(rankForMeal(rows, "Breakfast", name, meal, id).map(r => r.item.name)).toEqual(["Oats", "Egg"]);
  });

  test("foods from other meals and blank names are left out", () => {
    const rows = [row(1, "Egg", "Lunch"), row(2, "  ", "Breakfast")];
    expect(rankForMeal(rows, "Breakfast", name, meal, id)).toEqual([]);
  });

  test("names are grouped without regard to case", () => {
    const rows = [row(1, "egg", "Breakfast"), row(2, "EGG", "Breakfast")];
    expect(rankForMeal(rows, "Breakfast", name, meal, id).length).toBe(1);
    expect(rankForMeal(rows, "Breakfast", name, meal, id)[0].count).toBe(2);
  });
});

describe("the last amount and unit of a food", () => {
  test("is remembered under the food's name, ignoring case", () => {
    const prefs = rememberAmount({}, "Egg, whole", "servings", 2);
    expect(lastAmount(prefs, "egg, WHOLE")).toEqual({ unit: "servings", amount: 2 });
  });

  test("a later amount replaces the earlier one", () => {
    let prefs = rememberAmount({}, "Oats", "servings", 1);
    prefs = rememberAmount(prefs, "Oats", "grams", 60);
    expect(lastAmount(prefs, "Oats")).toEqual({ unit: "grams", amount: 60 });
  });

  test("an amount of zero or less is not remembered", () => {
    const prefs = rememberAmount({}, "Banana", "servings", 0);
    expect(lastAmount(prefs, "Banana")).toBeNull();
  });

  test("a remembered serving converts to grams, and grams stay grams", () => {
    expect(gramsFor({ servingGrams: 50 }, { unit: "servings", amount: 1.5 })).toBe(75);
    expect(gramsFor({ servingGrams: 50 }, { unit: "grams", amount: 80 })).toBe(80);
  });

  test("a food with no serving defaults to one 100 g portion", () => {
    expect(gramsFor({ servingGrams: null }, null)).toBe(100);
  });
});

describe("undoing a logged food", () => {
  const entry = (id: number) => makeEntry({
    id, date: today(), meal: "Breakfast", name: "Egg, whole", grams: 50,
    macros: { kcal: 72, protein: 6.3, carbs: 0.4, fat: 4.8 },
  });

  test("deleting the entry the toast names leaves the diary as it was", async () => {
    const s = await Store.open(new MemoryBackend());
    const e = entry(1);
    s.save(e);
    expect(s.entries(today())).toHaveLength(1);
    s.delete(e.id);
    expect(s.entries(today())).toHaveLength(0);
  });

  test("an undo does not touch a different entry", async () => {
    const s = await Store.open(new MemoryBackend());
    const a = entry(1), b = { ...entry(2), name: "Oats" };
    s.save(a); s.save(b);
    s.delete(b.id);
    expect(s.entries(today()).map(x => x.name)).toEqual(["Egg, whole"]);
  });

  test("the quick add values are remembered in the store", async () => {
    const backend = new MemoryBackend();
    const s = await Store.open(backend);
    s.quickAddLast = { kcal: 250, protein: 20, carbs: 30, fat: 5 };
    const again = await Store.open(backend);
    expect(again.quickAddLast).toEqual({ kcal: 250, protein: 20, carbs: 30, fat: 5 });
  });
});
