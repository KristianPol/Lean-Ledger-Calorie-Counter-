import { daySettings, daySettingsFromJson, dayTarget } from "./days";
import { it, describe, expect, test } from "vitest";
import { MemoryBackend, Store } from "./store";
import { readBackup, writeBackup } from "./backup";
import { addDays, carbsOf, carbsShown, makeEntry, today } from "./model";
import { writeZip } from "./zip";

const goal = { kcal: 2000, protein: 150, carbs: 200, fat: 67 };
const body = { sex: "MALE" as const, age: 30, heightCm: 180, weightKg: 80 };
const entry = (id: number, date: string) =>
  makeEntry({ id, date, meal: "Lunch", name: "Rice", grams: 100, macros: { kcal: 130, protein: 3, carbs: 28, fat: 0.5 } });

describe("store", () => {
  test("past days keep their settings", async () => {
    const s = await Store.open(new MemoryBackend());
    const yesterday = addDays(today(), -1);
    s.goal = goal; s.body = body; s.deficit = null;
    s.save(entry(1, yesterday));
    s.keepHistory();
    s.goal = { ...goal, kcal: 1500 };
    expect(s.targetFor(yesterday)!.goal.kcal).toBe(2000);
    expect(s.targetFor(today())!.goal.kcal).toBe(1500);
  });
  test("an adjustment from the old formula is removed once", async () => {
    const s = await Store.open(new MemoryBackend());
    (s as any).set("correction", "150"); // as left by an older version: no day uses the new formula
    s.goal = null;
    expect(s.keepHistory()).toBe(true);
    expect(s.correction).toBe(0);
    s.goal = goal; s.body = body; s.keepHistory();
    s.setCorrection(100);
    expect(s.keepHistory()).toBe(false);
    expect(s.correction).toBe(100);
  });
  test("data reaches the backend and reloads", async () => {
    const b = new MemoryBackend();
    const s = await Store.open(b);
    s.save(entry(1, today())); s.setWater(today(), 500);
    const again = await Store.open(b);
    expect(again.entries(today()).length).toBe(1);
    expect(again.water(today())).toBe(500);
  });
  test("backup round trip", async () => {
    const s = await Store.open(new MemoryBackend());
    s.goal = goal; s.body = body; s.save(entry(1, today())); s.setWeight(today(), 80); s.startFast(1700000000000, 16);
    s.addToFoodCache([{ food: { name: "X", per100: goal, servingGrams: null, extra: {} }, barcode: null }]);
    const bytes = writeBackup(s.snapshot());
    const { data } = await readBackup(bytes);
    expect(data).toEqual(s.snapshot());
    expect("_foodCache" in data).toBe(false);
    const other = new Store(new MemoryBackend(), data);
    expect(other.entries(today()).length).toBe(1);
    expect(other.fast).toEqual({ start: 1700000000000, hours: 16 });
  });
  test("restore keeps device-only data", async () => {
    const s = await Store.open(new MemoryBackend());
    s.addToFoodCache([{ food: { name: "X", per100: goal, servingGrams: null, extra: {} }, barcode: "1" }]);
    await s.replaceAll({ goal: JSON.stringify(goal) });
    expect(s.goal).toEqual(goal);
    expect(s.cachedBarcode("1")?.name).toBe("X");
  });
  test("damaged backups are rejected", async () => {
    const good = writeBackup({ goal: JSON.stringify(goal) });
    await expect(readBackup(good.slice(0, 50))).rejects.toThrow();
    await expect(readBackup(new Uint8Array([1, 2, 3]))).rejects.toThrow();
    const enc = (o: unknown) => writeZip([{ name: "data.json", data: new TextEncoder().encode(JSON.stringify(o)) }]);
    await expect(readBackup(enc({ app: "other", format: 1, data: {} }))).rejects.toThrow(/not a LeanLedger/);
    await expect(readBackup(enc({ app: "local.caloriecounter", format: 2, data: {} }))).rejects.toThrow();
    await expect(readBackup(enc({ app: "local.caloriecounter", format: 1, photos: [], data: { entries: { type: "string", value: "[{\"id\":1}]" } } }))).rejects.toThrow();
    await expect(readBackup(enc({ app: "local.caloriecounter", format: 1, photos: ["2026-01-01.img"], data: {} }))).rejects.toThrow(/incomplete/);
    const sneaky = writeZip([{ name: "data.json", data: new TextEncoder().encode(JSON.stringify({ app: "local.caloriecounter", format: 1, photos: [], data: {} })) }, { name: "../evil", data: new Uint8Array(1) }]);
    await expect(readBackup(sneaky)).rejects.toThrow(/Unexpected/);
    const flipped = good.slice(); flipped[40] ^= 0xff;
    await expect(readBackup(flipped)).rejects.toThrow();
  });
});

describe("my foods, meals, favourites, weekday goals", () => {
  test("round trip through storage and backup", async () => {
    const s = await Store.open(new MemoryBackend());
    s.saveCustomFood({ id: 1, food: { name: "Granola", per100: { kcal: 450, protein: 10, carbs: 60, fat: 18 }, servingGrams: 45, extra: {} } });
    s.saveMeal({ id: 2, name: "Lunch combo", recipeServings: null, items: [entry(3, "")] });
    s.saveMeal({ id: 4, name: "Stew", recipeServings: 4, items: [entry(5, "")] });
    s.toggleFavourite(entry(6, today()));
    expect(s.customFoods()[0].food.servingGrams).toBe(45);
    expect(s.savedMeals().map(m => m.recipeServings)).toEqual([null, 4]);
    expect(s.favourites()[0].date).toBe("");
    s.toggleFavourite(entry(7, today()));
    expect(s.favourites()).toEqual([]);
    const { data } = await readBackup(writeBackup(s.snapshot()));
    expect(new Store(new MemoryBackend(), data).savedMeals().length).toBe(2);
    s.deleteMeal(2); s.deleteCustomFood(1);
    expect(s.savedMeals().length).toBe(1);
    expect(s.customFoods()).toEqual([]);
  });
  test("weekday goal applies to that weekday and is saved for past days", async () => {
    const s = await Store.open(new MemoryBackend());
    s.goal = goal; s.body = body;
    const wd = (new Date().getDay() + 6) % 7 + 1;
    s.setWeekdayGoal(wd, { ...goal, kcal: 1700 });
    expect(s.targetFor(today())!.goal.kcal).toBe(1700);
    s.setWeekdayGoal(wd, null);
    expect(s.targetFor(today())!.goal.kcal).toBe(2000);
  });
});

describe("photos, workouts, measurements", () => {
  test("photos travel through a backup and replace the old ones", async () => {
    const b = new MemoryBackend();
    const s = await Store.open(b);
    await s.setPhoto("2026-12-01", new Uint8Array([1, 2, 3]));
    await s.setPhoto("2026-12-02", new Uint8Array([4]));
    const got = await readBackup(writeBackup(s.snapshot(), await s.allPhotos()));
    expect(Object.keys(got.photos).sort()).toEqual(["2026-12-01", "2026-12-02"]);
    expect([...got.photos["2026-12-01"]]).toEqual([1, 2, 3]);
    const other = await Store.open(new MemoryBackend());
    await other.setPhoto("2020-01-01", new Uint8Array([9]));
    await other.replaceAll(got.data, got.photos);
    expect(other.photoDates()).toEqual(["2026-12-01", "2026-12-02"]);
    expect(await other.photo("2020-01-01")).toBeNull();
  });
  test("undo restores the data and photos from before", async () => {
    const s = await Store.open(new MemoryBackend());
    s.goal = goal; await s.setPhoto("2026-12-01", new Uint8Array([7]));
    await s.saveSafetyCopy();
    await s.replaceAll({}, {});
    expect(s.goal).toBeNull(); expect(s.photoDates()).toEqual([]);
    await s.restoreSafetyCopy();
    expect(s.goal).toEqual(goal); expect(s.photoDates()).toEqual(["2026-12-01"]);
  });
  test("a photo missing from the file is reported", async () => {
    const enc = (o: unknown) => writeZip([{ name: "data.json", data: new TextEncoder().encode(JSON.stringify(o)) }]);
    await expect(readBackup(enc({ app: "local.caloriecounter", format: 1, photos: ["2026-01-01.img"], data: {} }))).rejects.toThrow(/incomplete/);
  });
  test("deleting a weight removes its photo", async () => {
    const s = await Store.open(new MemoryBackend());
    s.setWeight("2026-12-01", 80);
    await s.setPhoto("2026-12-01", new Uint8Array([1]));
    s.setWeight("2026-12-01", null);
    await new Promise(r => setTimeout(r, 0));
    expect(s.hasPhoto("2026-12-01")).toBe(false);
  });
  test("workouts and measurements survive a backup", async () => {
    const s = await Store.open(new MemoryBackend());
    s.saveWorkout({ id: 1, date: "2026-12-01", name: "Push", lifts: [{ name: "Bench press", sets: [{ kg: 80, reps: 8 }] }] });
    s.setMeasurements("2026-12-01", { waist: 80 });
    const { data } = await readBackup(writeBackup(s.snapshot()));
    const t = new Store(new MemoryBackend(), data);
    expect(t.workouts()[0].lifts[0].sets[0]).toEqual({ kg: 80, reps: 8 });
    expect(t.measurements()["2026-12-01"].waist).toBe(80);
    s.setMeasurements("2026-12-01", {}); s.deleteWorkout(1);
    expect(s.workouts()).toEqual([]);
    expect(s.measurements()).toEqual({});
  });
});

test("diary notes are saved, trimmed, removed when empty, and backed up", async () => {
  const s = await Store.open(new MemoryBackend());
  s.setNote("2026-12-01", "  felt great  ");
  expect(s.note("2026-12-01")).toBe("felt great");
  const { data } = await readBackup(writeBackup(s.snapshot()));
  expect(new Store(new MemoryBackend(), data).note("2026-12-01")).toBe("felt great");
  s.setNote("2026-12-01", "   ");
  expect(s.note("2026-12-01")).toBe("");
});

test("net carbs, meal goals and backups", async () => {
  const s = await Store.open(new MemoryBackend());
  s.netCarbs = true; s.setMealShares({ Breakfast: 25, Lunch: 0, Dinner: 40 });
  expect(s.mealShare("Breakfast")).toBe(25); expect(s.mealShare("Lunch")).toBe(0);
  const { data } = await readBackup(writeBackup(s.snapshot()));
  const t = new Store(new MemoryBackend(), data);
  expect(t.netCarbs).toBe(true); expect(t.mealShare("Dinner")).toBe(40);
});
test("carbs minus fibre never goes below zero", () => {
  const e = makeEntry({ id: 1, date: "2026-12-01", meal: "Lunch", name: "x", macros: { kcal: 0, protein: 0, carbs: 50, fat: 0 }, extra: { fiber: 7 } });
  expect(carbsShown(e, true)).toBe(43); expect(carbsShown({ ...e, extra: { fiber: 80 } }, true)).toBe(0);
  expect(carbsShown({ ...e, extra: {} }, true)).toBe(50); expect(carbsOf([e, e], false)).toBe(100);
});

describe("usual day target", () => {
  const base = { kcal: 2000, protein: 120, carbs: 230, fat: 65 };
  const d = daySettings({ goal: base, deficit: 500, body: { sex: "MALE", age: 30, heightCm: 180, weightKg: 80 }, weightKg: 80 });
  it("is a lower bound, passed on active days, absent on old days", () => {
    expect(dayTarget({ ...d, typical: true }, 0)!.goal.kcal).toBe(2000);
    expect(dayTarget({ ...d, typical: true }, 2000)!.goal.kcal).toBe(dayTarget(d, 2000)!.goal.kcal);
    expect(daySettingsFromJson({ goal: base }).typical).toBe(false);
  });
});
