import { Macros } from "./model";
import { Aim, Body, DayTarget, DEFAULT_HEIGHT_CM, allowedAim, bodyFromJson, bodyToJson, burnTarget, stepKcal } from "./nutrition";

/**
 * The settings that decide a day's target. A copy is saved for each day, so changing the settings or the weight
 * later does not rewrite past days.
 */
export interface DaySettings {
  goal: Macros | null; deficit: number | null; body: Body | null; weightKg: number | null;
  correction: number; countTef: boolean;
}

export const daySettings = (p: Partial<DaySettings> & Pick<DaySettings, "goal" | "deficit" | "body" | "weightKg">): DaySettings =>
  ({ correction: 0, countTef: true, ...p });

export const currentBody = (d: DaySettings): Body | null =>
  d.body ? { ...d.body, weightKg: d.weightKg ?? d.body.weightKg } : null;

export function daySteps(d: DaySettings, steps: number): number {
  const w = d.weightKg ?? d.body?.weightKg;
  return w == null ? 0 : stepKcal(steps, w, d.body?.heightCm ?? DEFAULT_HEIGHT_CM);
}

/** True when the target is worked out from what was burned. */
export function usesBurn(d: DaySettings): boolean {
  const b = currentBody(d);
  return d.goal != null && d.deficit != null && b != null && allowedAim(b, "LOSE" as Aim) === "LOSE";
}

/** added is the calories from digestion, exercise and steps. */
export function dayTarget(d: DaySettings, added: number): DayTarget | null {
  if (!d.goal) return null;
  return usesBurn(d)
    ? burnTarget(d.goal, currentBody(d)!, d.deficit!, added + d.correction)
    : { goal: d.goal, deficit: null, atMinimum: false };
}

export const daySettingsToJson = (d: DaySettings) => {
  const o: Record<string, unknown> = { correction: d.correction, countTef: d.countTef };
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
});
