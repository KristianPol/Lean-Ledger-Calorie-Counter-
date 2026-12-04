import { Macros } from "./model";
import { ACTIVITY_FACTOR, BASELINE_STEPS, Aim, Body, DayTarget, DEFAULT_HEIGHT_CM, allowedAim, bmr, bodyFromJson, bodyToJson, burnTarget, stepKcal } from "./nutrition";

/**
 * The settings that decide a day's target. A copy is saved for each day, so changing the settings or the weight
 * later does not rewrite past days.
 */
export interface DaySettings {
  goal: Macros | null; deficit: number | null; body: Body | null; weightKg: number | null;
  correction: number; countTef: boolean;
  /** The target never goes below the fixed number in goal, the quiz's typical day. False on days saved before. */
  typical: boolean;
  /** Resting burn is BMR × 1.2, which covers digestion, standing and fidgeting. False on days saved before. */
  sedentary: boolean;
}

export const daySettings = (p: Partial<DaySettings> & Pick<DaySettings, "goal" | "deficit" | "body" | "weightKg">): DaySettings =>
  ({ correction: 0, countTef: true, typical: false, sedentary: false, ...p });

/** TEF is only added on older days: the sedentary factor already includes it. */
export const countsTef = (d: DaySettings) => d.countTef && !d.sedentary;
/** Calories for daily movement and digestion on top of BMR. */
export const dailyMovement = (d: DaySettings, b: Body) => d.sedentary ? bmr(b) * (ACTIVITY_FACTOR.SEDENTARY - 1) : 0;

export const currentBody = (d: DaySettings): Body | null =>
  d.body ? { ...d.body, weightKg: d.weightKg ?? d.body.weightKg } : null;

export function daySteps(d: DaySettings, steps: number): number {
  const w = d.weightKg ?? d.body?.weightKg;
  const extra = d.sedentary ? Math.max(steps - BASELINE_STEPS, 0) : steps;
  return w == null ? 0 : stepKcal(extra, w, d.body?.heightCm ?? DEFAULT_HEIGHT_CM);
}

/** True when the target is worked out from what was burned. */
export function usesBurn(d: DaySettings): boolean {
  const b = currentBody(d);
  return d.goal != null && d.deficit != null && b != null && allowedAim(b, "LOSE" as Aim) === "LOSE";
}

/** added is the calories from counted TEF, exercise and steps. */
export function dayTarget(d: DaySettings, added: number): DayTarget | null {
  if (!d.goal) return null;
  if (!usesBurn(d)) return { goal: d.goal, deficit: null, atMinimum: false };
  const base = d.goal, body = currentBody(d)!;
  const extra = dailyMovement(d, body) + added + d.correction;
  const burnedT = burnTarget(base, body, d.deficit!, extra);
  const usual = base.kcal + d.correction;
  if (!d.typical || burnedT.goal.kcal >= usual) return burnedT;
  const kcal = Math.round(usual);
  const protein = Math.min(base.protein, kcal * 0.4 / 4);
  const scale = (kcal - protein * 4) / (base.fat * 9 + base.carbs * 4 || 1);
  return {
    goal: { kcal, protein, carbs: base.carbs * scale, fat: base.fat * scale },
    deficit: bmr(body) + extra - kcal, atMinimum: false, typical: true,
  };
}

export const daySettingsToJson = (d: DaySettings) => {
  const o: Record<string, unknown> = { correction: d.correction, countTef: d.countTef, typical: d.typical, sedentary: d.sedentary };
  if (d.goal) o.goal = d.goal;
  if (d.deficit != null) o.deficit = d.deficit;
  if (d.body) o.body = bodyToJson(d.body);
  if (d.weightKg != null) o.weight = d.weightKg;
  return o;
};

export const daySettingsFromJson = (o: any): DaySettings => ({
  goal: o.goal ?? null,
  deficit: o.deficit ?? null,
  body: o.body ? bodyFromJson(o.body) : null,
  weightKg: o.weight ?? null,
  correction: o.correction ?? 0,
  // Days saved before this setting existed counted TEF.
  countTef: o.countTef ?? true,
  typical: o.typical ?? false,
  sedentary: o.sedentary ?? false,
});

/** Days to move for a swipe: left is the next day. 0 when it is too short or mostly vertical. */
export const swipeStep = (dx: number, dy: number, min: number) =>
  Math.abs(dx) < min || Math.abs(dx) < 2 * Math.abs(dy) ? 0 : dx < 0 ? 1 : -1;
