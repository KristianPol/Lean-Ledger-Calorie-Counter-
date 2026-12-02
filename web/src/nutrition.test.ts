import { describe, expect, test } from "vitest";
import { Body, plan, burnTarget, allowedAim } from "./nutrition";

const adult: Body = { sex: "MALE", age: 30, heightCm: 180, weightKg: 80 }; // BMR 1780

describe("nutrition", () => {
  test("known value", () => {
    const p = plan(adult, "MODERATE", "MAINTAIN");
    expect(p.bmr).toBe(1780);
    expect(p.maintenanceKcal).toBeCloseTo(2759, 3);
    expect(p.goal).toEqual({ kcal: 2760, protein: 112, carbs: 371, fat: 92 });
    expect(p.note).toBeNull();
  });
  test("aims move calories", () => {
    expect(plan(adult, "MODERATE", "LOSE").goal.kcal).toBe(2260);
    expect(plan(adult, "MODERATE", "GAIN").goal.kcal).toBe(3060);
  });
  test("chosen size", () => {
    expect(plan(adult, "MODERATE", "LOSE", 250).goal.kcal).toBe(2510);
    expect(plan(adult, "MODERATE", "LOSE", 500).note).toBeNull();
    expect(plan(adult, "MODERATE", "GAIN", 150).goal.kcal).toBe(2910);
    expect(plan(adult, "MODERATE", "GAIN", 5000).goal.kcal).toBe(3260);
    const capped = plan(adult, "MODERATE", "LOSE", 1000);
    expect(capped.goal.kcal).toBe(2070);
    expect(capped.note).not.toBeNull();
    expect(plan({ ...adult, age: 17 }, "LIGHT", "LOSE", 750).aim).toBe("MAINTAIN");
  });
  test("target from burn", () => {
    const base = { kcal: 2000, protein: 150, carbs: 200, fat: 66.7 };
    const normal = burnTarget(base, adult, 500, 520);
    expect(normal.goal.kcal).toBe(1800);
    expect(normal.deficit).toBe(500);
    expect(normal.goal.protein).toBe(150);
    expect(normal.goal.protein * 4 + normal.goal.carbs * 4 + normal.goal.fat * 9).toBeCloseTo(1800, 2);
    const early = burnTarget(base, adult, 500, 0);
    expect(early.goal.kcal).toBe(1500);
    expect(early.atMinimum).toBe(true);
    expect(burnTarget(base, adult, 1000, 1220).goal.kcal).toBe(2250);
  });
  test("no deficit for minors or underweight", () => {
    for (const body of [{ ...adult, age: 17 }, { ...adult, weightKg: 55 }]) {
      const p = plan(body, "LIGHT", "LOSE");
      expect(p.aim).toBe("MAINTAIN");
      expect(p.note).not.toBeNull();
      expect(Math.abs(p.maintenanceKcal - p.goal.kcal)).toBeLessThanOrEqual(5);
    }
    expect(allowedAim({ ...adult, age: 17 }, "GAIN")).toBe("MAINTAIN");
  });
  test("every result is sane", () => {
    for (const sex of ["MALE", "FEMALE"] as const) for (const age of [14, 18, 60, 100])
      for (const h of [120, 170, 230]) for (const w of [35, 70, 300])
        for (const a of ["SEDENTARY", "LIGHT", "MODERATE", "VERY"] as const)
          for (const aim of ["LOSE", "MAINTAIN", "GAIN"] as const) {
            const p = plan({ sex, age, heightCm: h, weightKg: w }, a, aim);
            const g = p.goal;
            expect(g.protein > 0 && g.carbs > 0 && g.fat > 0).toBe(true);
            expect(Math.abs(g.kcal - (g.protein * 4 + g.carbs * 4 + g.fat * 9))).toBeLessThanOrEqual(4);
            const floor = Math.min(sex === "MALE" ? 1500 : 1200, p.maintenanceKcal);
            expect(g.kcal).toBeGreaterThanOrEqual(floor - 5);
          }
  });
  test("rejects out of range", () => {
    expect(() => plan({ ...adult, age: 13 }, "LIGHT", "MAINTAIN")).toThrow();
  });
});
