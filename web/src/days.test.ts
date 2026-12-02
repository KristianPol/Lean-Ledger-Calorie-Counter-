import { describe, expect, test } from "vitest";
import { daySettings, daySettingsFromJson, daySettingsToJson, dayTarget, daySteps } from "./days";

const base = { kcal: 2000, protein: 150, carbs: 200, fat: 66.7 };
const adult = { sex: "MALE" as const, age: 30, heightCm: 180, weightKg: 90 };

describe("day settings", () => {
  test("saved copy keeps its own weight and settings", () => {
    const day = daySettings({ goal: base, deficit: 500, body: adult, weightKg: 80 });
    expect(daySettingsFromJson(JSON.parse(JSON.stringify(daySettingsToJson(day))))).toEqual(day);
    expect(dayTarget(day, 520)!.goal.kcal).toBe(1800);
    expect(dayTarget({ ...day, correction: 100 }, 520)!.goal.kcal).toBe(1900);
  });
  test("TEF setting saved with the day; old copies counted TEF", () => {
    const off = daySettings({ goal: base, deficit: 500, body: adult, weightKg: 80, countTef: false });
    expect(daySettingsFromJson(daySettingsToJson(off))).toEqual(off);
    const o: any = daySettingsToJson(off); delete o.countTef;
    expect(daySettingsFromJson(o).countTef).toBe(true);
  });
  test("fixed targets ignore burn", () => {
    for (const d of [
      daySettings({ goal: base, deficit: null, body: adult, weightKg: 80, correction: 200 }),
      daySettings({ goal: base, deficit: 500, body: { ...adult, age: 17 }, weightKg: 80 }),
      daySettings({ goal: base, deficit: 500, body: adult, weightKg: 55 }),
      daySettings({ goal: base, deficit: 500, body: null, weightKg: 80 }),
    ]) expect(dayTarget(d, 900)!.goal).toEqual(base);
    const empty = daySettings({ goal: null, deficit: null, body: null, weightKg: null });
    expect(dayTarget(empty, 0)).toBeNull();
    expect(daySettingsFromJson(daySettingsToJson(empty))).toEqual(empty);
    expect(daySteps(empty, 10000)).toBe(0);
  });
});
