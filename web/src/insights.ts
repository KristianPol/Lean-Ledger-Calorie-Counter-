import { DayLog, parseDate, total } from "./model";

// Weekly summary and the smoothed weight trend. Pure functions, ported from Insights.kt.
const SMOOTHING_PER_DAY = 0.1;
const daysBetween = (a: string, b: string) => Math.round((parseDate(b).getTime() - parseDate(a).getTime()) / 86_400_000);

/** Smoothed weight, oldest first. A longer gap between weigh-ins gives the newer one more influence. */
export function weightTrend(weighIns: [string, number][]): [string, number][] {
  let last: [string, number] | null = null;
  return [...weighIns].sort((a, b) => (a[0] < b[0] ? -1 : 1)).map(([day, kg]) => {
    const value = last == null ? kg
      : last[1] + (1 - Math.pow(1 - SMOOTHING_PER_DAY, daysBetween(last[0], day))) * (kg - last[1]);
    last = [day, value];
    return [day, value] as [string, number];
  });
}

export interface WeekSummary {
  foodDays: number; kcal: number | null; protein: number | null; stepDays: number; steps: number | null;
  waterDays: number; water: number | null; exerciseKcal: number;
}

/** Averages only count days that have that value, so a missed day does not pull them down. */
export function weekSummary(days: DayLog[]): WeekSummary {
  const mean = (xs: number[]) => (xs.length ? xs.reduce((a, b) => a + b, 0) / xs.length : null);
  const food = days.filter(d => d.entries.length).map(d => total(d.entries));
  const walked = days.filter(d => (d.steps ?? 0) > 0);
  const drunk = days.filter(d => d.waterMl > 0);
  return {
    foodDays: food.length, kcal: mean(food.map(f => f.kcal)), protein: mean(food.map(f => f.protein)),
    stepDays: walked.length, steps: mean(walked.map(d => d.steps!)),
    waterDays: drunk.length, water: mean(drunk.map(d => d.waterMl)),
    exerciseKcal: days.reduce((s, d) => s + d.exercises.reduce((x, e) => x + e.kcal, 0), 0),
  };
}

// ---- Adaptive estimate ----
export const ESTIMATE_DAYS = 28;
export const MIN_FOOD_DAYS = 21;
export const MIN_WEIGH_INS = 6;
export const MIN_WEIGH_SPAN = 14;
/** Days below this are treated as only partly logged and left out. */
export const COMPLETE_DAY_KCAL = 800;
export const CORRECTION_MIN = -300;
export const CORRECTION_MAX = 500;
export const CORRECTION_STEP = 200;
export const CORRECTION_MINIMUM = 50;
export const CORRECTION_WAIT_DAYS = 14;
const KCAL_PER_KG = 7700;

export interface Estimate { maintenance: number; kgPerWeek: number }

/**
 * Maintenance from what was eaten and how the weight moved: average intake minus the energy stored or used per day.
 * intake holds the calories of completely logged days. Null when there is not enough data.
 */
export function estimateMaintenance(intake: number[], weighIns: [string, number][]): Estimate | null {
  if (intake.length < MIN_FOOD_DAYS || weighIns.length < MIN_WEIGH_INS) return null;
  const days = weighIns.map(w => Math.round(parseDate(w[0]).getTime() / 86_400_000));
  if (Math.max(...days) - Math.min(...days) < MIN_WEIGH_SPAN) return null;
  const meanDay = days.reduce((a, b) => a + b, 0) / days.length;
  const kgs = weighIns.map(w => w[1]);
  const meanKg = kgs.reduce((a, b) => a + b, 0) / kgs.length;
  // The slope of a straight line through all weigh-ins is less affected by one odd day than first minus last.
  const slope = days.reduce((s, d, i) => s + (d - meanDay) * (kgs[i] - meanKg), 0) / days.reduce((s, d) => s + (d - meanDay) ** 2, 0);
  return { maintenance: intake.reduce((a, b) => a + b, 0) / intake.length - slope * KCAL_PER_KG, kgPerWeek: slope * 7 };
}

/** A result far outside what a body can plausibly burn points to missing food or weigh-in errors. */
export const plausible = (maintenance: number, bmr: number) => maintenance >= bmr && maintenance <= bmr * 2.2;
/** Losing more than 1 % of body weight a week. */
export const losingTooFast = (kgPerWeek: number, weightKg: number) => -kgPerWeek > weightKg * 0.01;

/** The next adjustment on the way to wanted, inside both limits, in steps of 10 kcal. */
export function nextCorrection(current: number, wanted: number): number {
  const target = Math.min(CORRECTION_MAX, Math.max(CORRECTION_MIN, wanted));
  const next = current + Math.min(CORRECTION_STEP, Math.max(-CORRECTION_STEP, target - current));
  return Math.round(next / 10) * 10;
}
