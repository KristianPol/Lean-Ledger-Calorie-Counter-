import { describe, expect, test } from "vitest";
import { MemoryBackend, Store } from "./store";
import { readBackup, writeBackup } from "./backup";
import { addDays, makeEntry, today } from "./model";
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
    const data = await readBackup(bytes);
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
