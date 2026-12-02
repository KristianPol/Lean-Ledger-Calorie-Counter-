import { describe, expect, test } from "vitest";
import { matches, matchScore, ranked, remember, distinctFoods, SavedFood } from "./search";
import { Food } from "./model";
import { history, commonFoods, COMMON_FOODS, burned, countsAsSteps } from "./suggestions";
import { MEALS } from "./model";

const food = (name: string, kcal = 100): Food => ({ name, per100: { kcal, protein: 1, carbs: 2, fat: 3 }, servingGrams: 30, extra: {} });

describe("search", () => {
  test("ignores accents and word order", () => {
    expect(matches("Rapsöl (Rapso)", "rapsol")).toBe(true);
    expect(matches("Chicken breast, cooked", "cooked chicken")).toBe(true);
    expect(matches("Weißbrot", "weissbrot")).toBe(true);
    expect(matches("Anything", "")).toBe(true);
    expect(matchScore("Chicken breast", "chicken rice")).toBe(0);
  });
  test("best match first", () => {
    const names = ["Pineapple", "Green apple", "Apple pie", "Apple", "Applesauce"];
    expect(ranked(names, "apple", s => s)).toEqual(["Apple", "Apple pie", "Applesauce", "Green apple", "Pineapple"]);
    expect(ranked(names, "", s => s)).toEqual(names);
  });
  test("cache keeps newest once with barcode", () => {
    const old: SavedFood[] = [{ food: food("Rice"), barcode: "111111" }, { food: food("Egg"), barcode: null }];
    const merged = remember(old, [{ food: food("Oats"), barcode: null }, { food: food("rice"), barcode: null }], 10);
    expect(merged.map(m => m.food.name)).toEqual(["Oats", "rice", "Egg"]);
    expect(merged[1].barcode).toBe("111111");
    expect(remember(old, [{ food: food("Oats"), barcode: null }], 2).length).toBe(2);
    expect(distinctFoods([food("Fries"), food("fries"), food("Fries", 151)]).length).toBe(2);
  });
});

describe("suggestions", () => {
  test("recommendations", () => {
    const e = (id: number, name: string) => ({ id, name });
    const logged = [e(1, "Rice"), e(2, "Egg"), e(3, "rice"), e(4, "Oats")];
    expect(history(logged, x => x.name, x => x.id, false).map(x => x.id)).toEqual([4, 3, 2]);
    expect(history(logged, x => x.name, x => x.id, true).map(x => x.id)).toEqual([3, 4, 2]);
    for (const m of MEALS) expect(commonFoods(m).length).toBe(4);
    expect(commonFoods("")).toEqual(COMMON_FOODS);
    expect(burned(8, 70, 30)).toBeCloseTo(245, 3);
  });
  test("step-counted activities", () => {
    expect(countsAsSteps("Morning run")).toBe(true);
    expect(countsAsSteps("Crunches")).toBe(false);
  });
});
