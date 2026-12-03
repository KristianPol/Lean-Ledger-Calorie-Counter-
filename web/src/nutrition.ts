import { Macros } from "./model";

export type Sex = "MALE" | "FEMALE";
export type Activity = "SEDENTARY" | "LIGHT" | "MODERATE" | "VERY";
export type Aim = "LOSE" | "MAINTAIN" | "GAIN";

export const ACTIVITY_FACTOR: Record<Activity, number> = {
  SEDENTARY: 1.2, LIGHT: 1.375, MODERATE: 1.55, VERY: 1.725,
};

export interface Body { sex: Sex; age: number; heightCm: number; weightKg: number }

export const bmi = (b: Body) => b.weightKg / (b.heightCm / 100 * (b.heightCm / 100));
/** Resting calories a day (Mifflin-St Jeor). */
export const bmr = (b: Body) => 10 * b.weightKg + 6.25 * b.heightCm - 5 * b.age + (b.sex === "MALE" ? 5 : -161);

// Same keys as the Android backup: sex, age, height, weight.
export const bodyToJson = (b: Body) => ({ sex: b.sex, age: b.age, height: b.heightCm, weight: b.weightKg });
export const bodyFromJson = (o: any): Body => ({ sex: o.sex, age: o.age, heightCm: o.height, weightKg: o.weight });

export const DEFAULT_HEIGHT_CM = 170;

/** Rough calories for walking: about 0.5 kcal per kg per km, stride 0.414 times the height. */
export const stepKcal = (steps: number, weightKg: number, heightCm: number) =>
  0.5 * weightKg * steps * heightCm * 0.414 / 100_000;

/** Steps a day already covered by the sedentary factor, so they earn no extra calories. */
export const BASELINE_STEPS = 2000;

export interface DayTarget { goal: Macros; deficit: number | null; atMinimum: boolean; typical?: boolean }

/**
 * BMR plus calories added by digestion, exercise and steps, minus the deficit. The deficit is at most a quarter of
 * that burn and the target stays above the usual minimum (never above the burn itself).
 */
export function burnTarget(base: Macros, body: Body, deficit: number, added: number): DayTarget {
  const burn = bmr(body) + added;
  const wanted = burn - Math.min(deficit, burn * 0.25);
  const floor = Math.min(body.sex === "MALE" ? 1500 : 1200, burn);
  const kcal = Math.round(Math.max(wanted, floor));
  const protein = Math.min(base.protein, kcal * 0.4 / 4);
  const rest = kcal - protein * 4;
  const energy = base.fat * 9 + base.carbs * 4;
  const fatShare = energy > 0 ? base.fat * 9 / energy : 0.5;
  return {
    goal: { kcal, protein, carbs: rest * (1 - fatShare) / 4, fat: rest * fatShare / 9 },
    deficit: burn - kcal,
    atMinimum: floor > wanted,
  };
}

export const FAST_HOURS = [12, 14, 16];

/** No fasting without known body data, under 18, or with a BMI under 18.5. */
export const canFast = (body: Body | null, latestKg: number | null) =>
  body != null && body.age >= 18 && bmi({ ...body, weightKg: latestKg ?? body.weightKg }) >= 18.5;

export interface Plan { goal: Macros; maintenanceKcal: number; aim: Aim; note: string | null; bmr: number }

export const DEFICITS = [250, 500, 750];
export const SURPLUSES = [150, 300, 500];
export const CUSTOM_DEFICIT = { start: 50, end: 1000 };
export const CUSTOM_SURPLUS = { start: 50, end: 500 };

/** No deficit for under-18s or underweight users, and no surplus under 18. */
export const allowedAim = (b: Body, wanted: Aim): Aim =>
  b.age < 18 || (wanted === "LOSE" && bmi(b) < 18.5) ? "MAINTAIN" : wanted;

export const AGES = { start: 14, end: 100 };
export const HEIGHTS_CM = { start: 120, end: 230 };
export const WEIGHTS_KG = { start: 35, end: 300 };

const inRange = (v: number, r: { start: number; end: number }) => v >= r.start && v <= r.end;

/** Mifflin-St Jeor estimate. Under-18s and underweight users never get a calorie deficit. */
export function plan(body: Body, activity: Activity, wanted: Aim, size: number | null = null): Plan {
  if (!(inRange(body.age, AGES) && inRange(body.heightCm, HEIGHTS_CM) && inRange(body.weightKg, WEIGHTS_KG))) {
    throw new RangeError("body out of range");
  }
  const male = body.sex === "MALE";
  const base = bmr(body);
  const maintenance = base * ACTIVITY_FACTOR[activity];

  const aim = allowedAim(body, wanted);
  let note: string | null = null;
  if (body.age < 18) {
    note = "Under 18: this formula is made for adults and you may still be growing, so this is a rough " +
      "maintenance figure only. Ask a doctor or dietitian before changing your weight.";
  } else if (wanted === "LOSE" && bmi(body) < 18.5) {
    note = "Your BMI is under 18.5, so no calorie deficit was applied. Talk to a doctor about your weight.";
  }

  const deficit = size == null
    ? Math.min(500, maintenance * 0.2)
    : Math.min(size, CUSTOM_DEFICIT.end, maintenance * 0.25);
  let kcal = aim === "LOSE" ? maintenance - deficit
    : aim === "MAINTAIN" ? maintenance
    : maintenance + Math.min(size ?? 300, CUSTOM_SURPLUS.end);
  const floor = Math.min(male ? 1500 : 1200, maintenance);
  if (aim === "LOSE" && size != null && (deficit < size || kcal < floor)) {
    note = "Your chosen deficit was made smaller. It is limited to a quarter of maintenance, and the target " +
      "does not go below a minimum.";
  }
  kcal = Math.round(Math.max(kcal, floor) / 10) * 10;

  const h = body.heightCm / 100;
  const proteinWeight = bmi(body) > 30 ? 25 * h * h : body.weightKg;
  const perKg = aim === "MAINTAIN" ? 1.4 : 1.8;
  const protein = Math.round(Math.min(proteinWeight * perKg, kcal * 0.35 / 4));
  const fat = Math.round(kcal * 0.30 / 9);
  const carbs = Math.round((kcal - protein * 4 - fat * 9) / 4);
  return { goal: { kcal, protein, carbs, fat }, maintenanceKcal: maintenance, aim, note, bmr: base };
}
