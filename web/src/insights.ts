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
