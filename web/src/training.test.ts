import { expect, test } from "vitest";
import { Workout, liftNames, liftProgress, lastTime, measureSummary, oneRepMax, records, setCount, workoutVolume } from "./training";
import { estimateMaintenance, losingTooFast, nextCorrection, plausible, MIN_FOOD_DAYS } from "./insights";
import { addDays } from "./model";

const day = (id: number, date: string, sets: { kg: number; reps: number }[], name = "Bench press"): Workout =>
  ({ id, date, name: "Push", lifts: [{ name, sets }] });
const first = day(1, "2026-11-20", [{ kg: 80, reps: 8 }, { kg: 90, reps: 3 }]);
const second = day(2, "2026-11-27", [{ kg: 90, reps: 5 }, { kg: 60, reps: 20 }], "bench Press");
const empty = day(3, "2026-12-01", []);
const all = [second, empty, first];

test("totals", () => {
  expect(workoutVolume(first)).toBe(910);
  expect(setCount(first)).toBe(2);
});
test("one-rep max only for sensible sets", () => {
  expect(oneRepMax({ kg: 100, reps: 1 })).toBe(100);
  expect(oneRepMax({ kg: 90, reps: 5 })).toBeCloseTo(105, 3);
  expect(oneRepMax({ kg: 60, reps: 13 })).toBeNull();
  expect(oneRepMax({ kg: 0, reps: 5 })).toBeNull();
});
test("last time looks back only", () => {
  expect(lastTime(all, "Bench press", empty)!.workoutId).toBe(2);
  expect(lastTime(all, "Bench press", second)!.workoutId).toBe(1);
  expect(lastTime(all, "Bench press", first)).toBeNull();
  const later = day(4, "2026-11-27", [{ kg: 50, reps: 5 }]);
  expect(lastTime([...all, later], "Bench press", later)!.workoutId).toBe(2);
});
test("records and progress", () => {
  const best = records(all, "Bench press")!;
  expect(best.heaviest).toEqual({ kg: 90, reps: 5 });
  expect(best.bestOneRepMax).toBeCloseTo(105, 3);
  expect(best.mostReps).toBe(20);
  expect(best.bestVolume).toBe(1650);
  expect(best.times).toBe(2);
  expect(records(all, "Squat")).toBeNull();
  expect(liftNames(all)).toEqual(["bench Press"]);
  expect(liftProgress(all, "Bench press", false).map(p => Math.round(p[1]))).toEqual([101, 105]);
  expect(liftProgress(all, "Bench press", true).map(p => p[1])).toEqual([8, 20]);
});
test("measurement change", () => {
  const days = { "2026-12-01": { waist: 80 }, "2026-11-01": { waist: 84, arm: 35 } };
  expect(measureSummary(days, "waist")).toEqual(["2026-12-01", 80, -4]);
  expect(measureSummary(days, "arm")).toEqual(["2026-11-01", 35, 0]);
  expect(measureSummary(days, "hips")).toBeNull();
});
test("maintenance from intake and weight", () => {
  const intake = Array(MIN_FOOD_DAYS).fill(2000);
  const weights: [string, number][] = [0, 2, 4, 6, 8, 10, 12, 14].map(i => [addDays("2026-11-01", i), 80 - 0.05 * i]);
  const r = estimateMaintenance(intake, weights)!;
  expect(r.maintenance).toBeCloseTo(2385, 3);
  expect(r.kgPerWeek).toBeCloseTo(-0.35, 3);
  expect(estimateMaintenance(intake.slice(1), weights)).toBeNull();
  expect(estimateMaintenance(intake, weights.slice(0, 5))).toBeNull();
  expect(estimateMaintenance(intake, [0, 1, 2, 3, 4, 5].map(i => [addDays("2026-11-01", i), 80] as [string, number]))).toBeNull();
  expect(plausible(1500, 1800)).toBe(false);
  expect(plausible(2400, 1800)).toBe(true);
  expect(losingTooFast(-0.9, 80)).toBe(true);
  expect(losingTooFast(-0.5, 80)).toBe(false);
  expect(losingTooFast(0.9, 80)).toBe(false);
});
test("correction stays inside its limits", () => {
  expect(nextCorrection(0, 900)).toBe(200);
  expect(nextCorrection(400, 900)).toBe(500);
  expect(nextCorrection(0, -900)).toBe(-200);
  expect(nextCorrection(-200, -900)).toBe(-300);
  expect(nextCorrection(0, 123)).toBe(120);
});
