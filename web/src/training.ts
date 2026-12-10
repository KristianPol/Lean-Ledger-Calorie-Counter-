import { searchKey } from "./search";

// Strength training data and records, ported from Training.kt.

/** One set. kg is 0 for body-weight exercises. done marks a finished set in an active workout. */
export interface WorkSet { kg: number; reps: number; done?: boolean }
export interface Lift { name: string; sets: WorkSet[] }
export interface Workout { id: number; date: string; name: string; lifts: Lift[] }

export const COMMON_LIFTS = [
  "Bench press", "Incline dumbbell press", "Squat", "Deadlift", "Romanian deadlift", "Overhead press",
  "Barbell row", "Lat pulldown", "Pull-up", "Dip", "Leg press", "Leg curl", "Leg extension", "Calf raise",
  "Lateral raise", "Biceps curl", "Triceps pushdown", "Hip thrust",
];
export const MAX_SET_KG = 1000;
export const MAX_SET_REPS = 1000;

export const volumeOf = (sets: WorkSet[]) => sets.reduce((s, x) => s + x.kg * x.reps, 0);
export const workoutVolume = (w: Workout) => w.lifts.reduce((s, l) => s + volumeOf(l.sets), 0);
export const setCount = (w: Workout) => w.lifts.reduce((s, l) => s + l.sets.length, 0);

/** Estimated one-rep max (Epley). Only for sets of 1 to 12 reps: with more reps it gets unreliable. */
export function oneRepMax(s: WorkSet): number | null {
  if (s.kg <= 0 || s.reps < 1 || s.reps > 12) return null;
  return s.reps === 1 ? s.kg : s.kg * (1 + s.reps / 30);
}

const same = (a: string, b: string) => searchKey(a) === searchKey(b);
const byDate = (a: Workout, b: Workout) => (a.date < b.date ? -1 : a.date > b.date ? 1 : a.id - b.id);

/** One exercise in one workout. */
export interface Session { date: string; workoutId: number; sets: WorkSet[] }

/** Every time an exercise was done with at least one set, oldest first. */
export function sessions(workouts: Workout[], lift: string): Session[] {
  return [...workouts].sort(byDate).flatMap(w => {
    const sets = w.lifts.filter(l => same(l.name, lift)).flatMap(l => l.sets);
    return sets.length ? [{ date: w.date, workoutId: w.id, sets }] : [];
  });
}

/** The latest session before current: an earlier day, or an earlier workout on the same day. */
export function lastTime(workouts: Workout[], lift: string, current: { id: number; date: string }): Session | null {
  const before = sessions(workouts, lift).filter(s => s.date < current.date || (s.date === current.date && s.workoutId < current.id));
  return before.length ? before[before.length - 1] : null;
}

export interface Records { name: string; heaviest: WorkSet; bestOneRepMax: number | null; mostReps: number; bestVolume: number; times: number }

export function records(workouts: Workout[], lift: string): Records | null {
  const done = sessions(workouts, lift);
  if (!done.length) return null;
  const sets = done.flatMap(s => s.sets);
  const maxes = sets.map(oneRepMax).filter((x): x is number => x != null);
  return {
    name: lift,
    heaviest: sets.reduce((a, b) => (b.kg > a.kg || (b.kg === a.kg && b.reps > a.reps) ? b : a)),
    bestOneRepMax: maxes.length ? Math.max(...maxes) : null,
    mostReps: Math.max(...sets.map(s => s.reps)),
    bestVolume: Math.max(...done.map(s => volumeOf(s.sets))),
    times: done.length,
  };
}

/** Exercise names that have sets, most recently done first, using the newest spelling. */
export function liftNames(workouts: Workout[]): string[] {
  const seen = new Set<string>();
  return [...workouts].sort(byDate).reverse().flatMap(w => w.lifts.filter(l => l.sets.length).map(l => l.name))
    .filter(n => !seen.has(searchKey(n)) && !!seen.add(searchKey(n)));
}

/** One value per day for the chart: best estimated one-rep max, or with reps the most reps in a set. */
export function liftProgress(workouts: Workout[], lift: string, reps: boolean): [string, number][] {
  const days = new Map<string, WorkSet[]>();
  for (const s of sessions(workouts, lift)) days.set(s.date, [...(days.get(s.date) ?? []), ...s.sets]);
  return [...days].flatMap(([day, sets]) => {
    const best = reps ? Math.max(...sets.map(s => s.reps)) : Math.max(...sets.map(oneRepMax).filter((x): x is number => x != null));
    return isFinite(best) ? [[day, best] as [string, number]] : [];
  }).sort((a, b) => (a[0] < b[0] ? -1 : 1));
}

// ---- Body measurements ----
export const MEASURES: [string, string][] = [["chest", "Chest"], ["waist", "Waist"], ["hips", "Hips"], ["arm", "Upper arm"], ["thigh", "Thigh"]];
export const MEASURE_CM = { start: 10, end: 300 };

/** The newest value of one measurement, and the change since its first value. */
export function measureSummary(days: Record<string, Record<string, number>>, key: string): [string, number, number] | null {
  const values = Object.entries(days).sort((a, b) => (a[0] < b[0] ? -1 : 1)).flatMap(([d, v]) => (v[key] != null ? [[d, v[key]] as [string, number]] : []));
  if (!values.length) return null;
  const [day, latest] = values[values.length - 1];
  return [day, latest, latest - values[0][1]];
}
