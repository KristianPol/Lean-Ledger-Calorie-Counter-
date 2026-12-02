import { Food, MEALS } from "./model";

/** One item per name, newest first or most often logged first. The newest copy is kept. */
export function history<T>(items: T[], name: (t: T) => string, id: (t: T) => number, frequent: boolean): T[] {
  const groups = new Map<string, T[]>();
  for (const it of items) {
    const k = name(it).toLowerCase();
    groups.set(k, [...(groups.get(k) ?? []), it]);
  }
  const rows = [...groups.values()].map(same => ({ item: same.reduce((a, b) => (id(b) > id(a) ? b : a)), n: same.length }));
  rows.sort((a, b) => id(b.item) - id(a.item));
  if (frequent) rows.sort((a, b) => b.n - a.n); // stable, so recent order breaks ties
  return rows.map(r => r.item);
}

const common = (name: string, serving: number, kcal: number, protein: number, carbs: number, fat: number): Food =>
  ({ name, per100: { kcal, protein, carbs, fat }, servingGrams: serving, extra: {} });

const egg = common("Egg, whole", 50, 143, 12.6, 0.7, 9.5);
const oats = common("Oats, dry", 40, 389, 16.9, 66.3, 6.9);
const banana = common("Banana", 118, 89, 1.1, 22.8, 0.3);
const yogurt = common("Greek yogurt, plain, nonfat", 170, 59, 10.2, 3.6, 0.4);
const chicken = common("Chicken breast, cooked", 140, 165, 31, 0, 3.6);
const rice = common("White rice, cooked", 150, 130, 2.7, 28.2, 0.3);
const bread = common("Wholemeal bread", 40, 247, 13, 41, 3.4);
const broccoli = common("Broccoli", 90, 34, 2.8, 6.6, 0.4);
const salmon = common("Salmon, cooked", 120, 206, 22, 0, 12.4);
const pasta = common("Pasta, cooked", 180, 158, 5.8, 30.9, 0.9);
const apple = common("Apple", 180, 52, 0.3, 13.8, 0.2);
const almonds = common("Almonds", 28, 579, 21.2, 21.6, 49.9);

const BY_MEAL: Record<string, Food[]> = {
  [MEALS[0]]: [egg, oats, banana, yogurt],
  [MEALS[1]]: [chicken, rice, bread, broccoli],
  [MEALS[2]]: [salmon, pasta, chicken, broccoli],
  [MEALS[3]]: [apple, almonds, banana, yogurt],
};
export const COMMON_FOODS: Food[] = [...new Set(Object.values(BY_MEAL).flat())];
export const commonFoods = (meal: string) => BY_MEAL[meal] ?? COMMON_FOODS;

export interface Sport { name: string; met: number }
export const SPORTS: Sport[] = [
  { name: "Walking, brisk", met: 4.3 }, { name: "Running, 8 km/h", met: 8.3 }, { name: "Cycling, moderate", met: 6.8 },
  { name: "Weight training", met: 3.5 }, { name: "Swimming, moderate", met: 5.8 }, { name: "Hiking", met: 5.3 },
  { name: "Football", met: 7 }, { name: "Rowing machine", met: 7 }, { name: "Elliptical trainer", met: 5 },
  { name: "Dancing", met: 5 }, { name: "Jump rope", met: 11 }, { name: "Yoga", met: 2.5 },
];

// Matches the start of a word, so "crunches" is not a run.
const STEP_ACTIVITY = /(?:^|[^\p{L}\p{N}])(walk|run|jog|hik|treadmill|spazier|wander|jogg|lauf|gehen)/iu;
/** True when an exercise is probably already counted by a step counter. */
export const countsAsSteps = (name: string) => STEP_ACTIVITY.test(name);
export const STEPS_WARNING =
  "Your steps for this day are already counted. If they include this activity, do not log it again.";

/** Calories on top of resting (MET minus 1), because the daily target already covers resting. */
export const burned = (met: number, weightKg: number, minutes: number) => (met - 1) * weightKg * minutes / 60;
