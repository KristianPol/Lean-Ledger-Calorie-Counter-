import {
  CustomFood, Entry, Exercise, Macros, SavedMeal, addDays, customFoodFromJson, customFoodToJson, entryFromJson, entryToJson,
  parseDate, savedMealFromJson, savedMealToJson, toggled, today, tef, total,
} from "./model";
import { Body, bodyFromJson, bodyToJson } from "./nutrition";
import { DaySettings, dayTarget, daySettingsFromJson, daySettingsToJson, daySteps, countsTef } from "./days";
import { DayTarget } from "./nutrition";
import { DayLog } from "./model";
import { SavedFood, remember } from "./search";
import { Workout } from "./training";
import { AmountUnit, FoodPrefs, rememberAmount } from "./logging";

/** One change to the water of a day. */
export interface WaterLog { id: number; date: string; ml: number; at: number }

export type Value = string | number;
/** Where saved values live. Reads are synchronous from memory; writes go through to the backend. */
export interface Backend {
  load(): Promise<Record<string, Value>>;
  put(key: string, value: Value | undefined): void;
  replaceAll(all: Record<string, Value>, photos: Record<string, Uint8Array>): Promise<void>;
  /** Progress photos, by day. They are large, so they are read one at a time. */
  photoDates(): Promise<string[]>;
  getPhoto(date: string): Promise<Uint8Array | null>;
  putPhoto(date: string, bytes: Uint8Array): Promise<void>;
  deletePhoto(date: string): Promise<void>;
  /** Copies the current photos aside before a restore, so the restore can be undone. */
  stashPhotos(): Promise<void>;
  stashedPhotos(): Promise<Record<string, Uint8Array>>;
}

export class MemoryBackend implements Backend {
  data: Record<string, Value> = {};
  photos: Record<string, Uint8Array> = {};
  async load() { return { ...this.data }; }
  put(k: string, v: Value | undefined) { if (v === undefined) delete this.data[k]; else this.data[k] = v; }
  async replaceAll(all: Record<string, Value>, photos: Record<string, Uint8Array>) { this.data = { ...all }; this.photos = { ...photos }; }
  async photoDates() { return Object.keys(this.photos); }
  async getPhoto(d: string) { return this.photos[d] ?? null; }
  async putPhoto(d: string, b: Uint8Array) { this.photos[d] = b; }
  async deletePhoto(d: string) { delete this.photos[d]; }
  stash: Record<string, Uint8Array> = {};
  async stashPhotos() { this.stash = { ...this.photos }; }
  async stashedPhotos() { return { ...this.stash }; }
}

/** Keys starting with "_" stay on the device and are not backed up. */
export const isLocalKey = (k: string) => k.startsWith("_");
export const INT_KEYS = ["waterGoal", "fastHours"];
export const LONG_KEYS = ["fastStart"];
const FOOD_CACHE_LIMIT = 800;

export class Store {
  private data = new Map<string, Value>();
  private photoSet = new Set<string>();
  constructor(private backend: Backend, initial: Record<string, Value> = {}, photoDates: string[] = []) {
    for (const [k, v] of Object.entries(initial)) this.data.set(k, v);
    photoDates.forEach(d => this.photoSet.add(d));
  }

  static async open(backend: Backend) { return new Store(backend, await backend.load(), await backend.photoDates()); }

  private str(k: string) { const v = this.data.get(k); return typeof v === "string" ? v : null; }
  private num(k: string) { const v = this.data.get(k); return typeof v === "number" ? v : null; }
  private set(k: string, v: Value | null) {
    if (v == null) this.data.delete(k); else this.data.set(k, v);
    this.backend.put(k, v ?? undefined);
  }
  private list<T>(k: string, parse: (o: any) => T): T[] {
    const s = this.str(k);
    try { return s ? (JSON.parse(s) as any[]).map(parse) : []; } catch { return []; }
  }
  private writeList(k: string, items: unknown[]) { this.set(k, JSON.stringify(items)); }
  private obj(k: string): Record<string, any> {
    const s = this.str(k);
    try { return s ? JSON.parse(s) : {}; } catch { return {}; }
  }
  private writeObj(k: string, o: unknown) { this.set(k, JSON.stringify(o)); }

  /** Snapshot of everything that goes into a backup. */
  snapshot(): Record<string, Value> {
    return Object.fromEntries([...this.data].filter(([k]) => !isLocalKey(k)));
  }
  /** Replaces all backed-up data. Device-only values are kept. */
  async replaceAll(all: Record<string, Value>, photos: Record<string, Uint8Array> = {}) {
    const local = Object.fromEntries([...this.data].filter(([k]) => isLocalKey(k)));
    const next = { ...all, ...local };
    await this.backend.replaceAll(next, photos);
    this.data = new Map(Object.entries(next));
    this.photoSet = new Set(Object.keys(photos));
  }

  // ---- Progress photos ----
  photoDates(): string[] { return [...this.photoSet].sort(); }
  hasPhoto(date: string) { return this.photoSet.has(date); }
  photo(date: string) { return this.backend.getPhoto(date); }
  async setPhoto(date: string, bytes: Uint8Array) { await this.backend.putPhoto(date, bytes); this.photoSet.add(date); }
  async removePhoto(date: string) { await this.backend.deletePhoto(date); this.photoSet.delete(date); }
  async allPhotos(): Promise<Record<string, Uint8Array>> {
    const out: Record<string, Uint8Array> = {};
    for (const d of this.photoSet) { const b = await this.backend.getPhoto(d); if (b) out[d] = b; }
    return out;
  }

  // ---- Diary ----
  allEntries(): Entry[] { return this.list("entries", entryFromJson); }
  entries(date: string) { return this.allEntries().filter(e => e.date === date); }
  save(e: Entry) {
    const all = this.allEntries(); const i = all.findIndex(x => x.id === e.id);
    if (i < 0) all.push(e); else all[i] = e;
    this.writeList("entries", all.map(entryToJson));
  }
  delete(id: number) { this.writeList("entries", this.allEntries().filter(e => e.id !== id).map(entryToJson)); }
  loggedDates() { return new Set(this.allEntries().map(e => e.date)); }

  // ---- Water card look (device-only) ----
  get waterStyle() { return this.str("_waterStyle") ?? "pool"; }
  set waterStyle(s: string) { this.set("_waterStyle", s); }
  get waterCup() { return Number(this.str("_waterCup")) || 250; }
  set waterCup(ml: number) { this.set("_waterCup", String(ml)); }

  // ---- Display and meal goals ----
  get netCarbs() { return (this.str("netCarbs") ?? "false") === "true"; }
  set netCarbs(on: boolean) { this.set("netCarbs", String(on)); }
  /** Percent of the day's calorie target given to a meal. 0 means no goal. */
  mealShare(meal: string): number { return this.obj("mealGoals")[meal] ?? 0; }
  setMealShares(shares: Record<string, number>) {
    this.writeObj("mealGoals", Object.fromEntries(Object.entries(shares).filter(([, v]) => v > 0)));
  }

  // ---- Diary notes ----
  note(date: string): string { return this.obj("notes")[date] ?? ""; }
  setNote(date: string, text: string) {
    const o = this.obj("notes"); if (!text.trim()) delete o[date]; else o[date] = text.trim();
    this.writeObj("notes", o);
  }

  // ---- Exercise ----
  allExercises(): Exercise[] { return this.list("exercises", (o): Exercise => o); }
  exercises(date: string) { return this.allExercises().filter(e => e.date === date); }
  saveExercise(x: Exercise) {
    const all = this.allExercises(); const i = all.findIndex(e => e.id === x.id);
    if (i < 0) all.push(x); else all[i] = x;
    this.writeList("exercises", all);
  }
  deleteExercise(id: number) { this.writeList("exercises", this.allExercises().filter(e => e.id !== id)); }

  // ---- Steps (typed in on the web), water, fasting ----
  steps(date: string): number { return this.obj("steps")[date] ?? 0; }
  setSteps(date: string, n: number) {
    const o = this.obj("steps"); if (n > 0) o[date] = n; else delete o[date];
    this.writeObj("steps", o);
  }
  water(date: string): number { return this.obj("water")[date] ?? 0; }
  setWater(date: string, ml: number) { this.writeObj("water", { ...this.obj("water"), [date]: ml }); }
  /** Every change to the water is a row, so the day can be charted later. */
  waterLog(): WaterLog[] { return this.list("waterLog", (o): WaterLog => o); }
  /** Adds or takes away water, and writes the change to the log. */
  addWater(date: string, delta: number) {
    const before = this.water(date);
    const after = Math.max(0, Math.min(10_000, before + delta));
    this.setWater(date, after);
    this.writeList("waterLog", [...this.waterLog(), { id: Date.now() + this.waterLog().length, date, ml: after - before, at: Date.now() }]);
  }
  get waterGoal() { return this.num("waterGoal") ?? 2000; }
  set waterGoal(ml: number) { this.set("waterGoal", ml); }
  get fast(): { start: number; hours: number } | null {
    const s = this.num("fastStart");
    return s && s > 0 ? { start: s, hours: this.num("fastHours") ?? 12 } : null;
  }
  startFast(ms: number, hours: number) { this.set("fastStart", ms); this.set("fastHours", hours); }
  stopFast() { this.set("fastStart", null); this.set("fastHours", null); }

  // ---- Goals and body ----
  get body(): Body | null {
    const o = this.obj("body"); return o.age != null ? bodyFromJson(o) : null;
  }
  set body(b: Body | null) { this.freezePast(); this.writeObj("body", b ? bodyToJson(b) : {}); }
  get goal(): Macros | null { const s = this.str("goal"); try { return s ? JSON.parse(s) : null; } catch { return null; } }
  set goal(g: Macros | null) { this.freezePast(); this.set("goal", g ? JSON.stringify(g) : null); }
  weekdayGoal(day: number): Macros | null { return this.obj("dayGoals")[String(day)] ?? null; }
  get deficit(): number | null { const s = this.str("deficit"); return s ? Number(s) : null; }
  set deficit(d: number | null) { this.freezePast(); this.set("deficit", d == null ? null : String(d)); }
  get correction() { const s = this.str("correction"); return s ? Number(s) : 0; }
  setCorrection(kcal: number) {
    this.freezePast(); this.set("correction", String(kcal)); this.set("correctionDate", today());
  }
  get correctionDate(): string | null { return this.str("correctionDate"); }
  get countTef() { return (this.str("countTef") ?? "true") === "true"; }

  // ---- Weight ----
  /** date and kg, newest first. One value per day. */
  weights(): [string, number][] {
    return Object.entries(this.obj("weights") as Record<string, number>).sort((a, b) => (a[0] < b[0] ? 1 : -1));
  }
  setWeight(date: string, kg: number | null) {
    this.freezePast();
    const o = this.obj("weights"); if (kg == null) delete o[date]; else o[date] = kg;
    this.writeObj("weights", o);
    if (kg == null && this.photoSet.has(date)) void this.removePhoto(date);
  }

  // ---- Settings by day ----
  private liveSettings(date: string, weightKg: number | null = this.weights()[0]?.[1] ?? null): DaySettings {
    const wd = (parseDate(date).getDay() + 6) % 7 + 1; // 1 Monday to 7 Sunday
    const own = this.weekdayGoal(wd);
    return {
      goal: own ?? this.goal, deficit: own ? null : this.deficit, body: this.body, weightKg,
      correction: this.correction, countTef: this.countTef, typical: true, sedentary: true,
    };
  }

  /** Past days use their saved copy. Today and later follow the current settings. */
  settingsFor(date: string): DaySettings {
    const saved = date < today() ? this.obj("daySettings")[date] : null;
    return saved ? daySettingsFromJson(saved) : this.liveSettings(date);
  }

  /**
   * Saves a copy for every past day that has none: since the first record, and at least the last 30 days.
   * Called before any setting changes, so a missing day gets the settings from before the change.
   */
  private freezePast() {
    const t = today();
    const recorded = [...this.allEntries().map(e => e.date), ...this.allExercises().map(e => e.date),
      ...this.weights().map(w => w[0])];
    const oldest = recorded.length ? recorded.reduce((a, b) => (a < b ? a : b)) : t;
    let day = oldest < addDays(t, -30) ? oldest : addDays(t, -30);
    const saved = this.obj("daySettings");
    const weight = this.weights()[0]?.[1] ?? null;
    let changed = false;
    while (day < t) {
      if (!saved[day]) {
        const s = this.liveSettings(day, weight);
        // Before the first setup there is nothing worth keeping.
        if (s.goal) { saved[day] = daySettingsToJson(s); changed = true; }
      }
      day = addDays(day, 1);
    }
    if (changed) this.writeObj("daySettings", saved);
  }

  /**
   * An adjustment approved before daily burn became BMR × 1.2 would count movement twice. No saved day with
   * the new formula means it is from before.
   */
  private dropOldCorrection(): boolean {
    if (!this.correction || Object.values<any>(this.obj("daySettings")).some(d => d.sedentary)) return false;
    this.set("correction", null); this.set("correctionDate", null);
    return true;
  }

  /** Keeps today's copy current. It stops changing once the day is over. True when an old adjustment was removed. */
  keepHistory(): boolean {
    const dropped = this.dropOldCorrection();
    this.freezePast();
    const t = today();
    const saved = this.obj("daySettings");
    const now = this.liveSettings(t);
    if (now.goal) {
      const json = daySettingsToJson(now);
      if (JSON.stringify(saved[t]) !== JSON.stringify(json)) { saved[t] = json; this.writeObj("daySettings", saved); }
    }
    return dropped;
  }

  countedTef(date: string) { return countsTef(this.settingsFor(date)) ? tef(total(this.entries(date))) : 0; }
  stepCalories(date: string) { return daySteps(this.settingsFor(date), this.steps(date)); }
  /** Calories added by digestion, exercise and steps. */
  addedCalories(date: string) {
    return this.countedTef(date) + this.exercises(date).reduce((s, x) => s + x.kcal, 0) + this.stepCalories(date);
  }
  targetFor(date: string): DayTarget | null { return dayTarget(this.settingsFor(date), this.addedCalories(date)); }

  dayLog(date: string): DayLog {
    return {
      date, goal: this.targetFor(date)?.goal ?? null, entries: this.entries(date), exercises: this.exercises(date),
      waterMl: this.water(date), steps: this.steps(date), stepKcal: this.stepCalories(date),
    };
  }

  // ---- Strength training and body measurements ----
  workouts(): Workout[] { return this.list("workouts", (o): Workout => o); }
  saveWorkout(w: Workout) { this.writeList("workouts", [...this.workouts().filter(x => x.id !== w.id), w]); }
  deleteWorkout(id: number) { this.writeList("workouts", this.workouts().filter(x => x.id !== id)); }
  /** date to measurement name to centimetres. */
  measurements(): Record<string, Record<string, number>> { return this.obj("measurements"); }
  setMeasurements(date: string, values: Record<string, number>) {
    const o = this.obj("measurements");
    if (!Object.keys(values).length) delete o[date]; else o[date] = values;
    this.writeObj("measurements", o);
  }

  // ---- My foods, saved meals and recipes, favourites ----
  customFoods(): CustomFood[] {
    return this.list("foods", customFoodFromJson).sort((a, b) => a.food.name.toLowerCase().localeCompare(b.food.name.toLowerCase()));
  }
  saveCustomFood(c: CustomFood) {
    this.writeList("foods", [...this.customFoods().filter(x => x.id !== c.id), c].map(customFoodToJson));
  }
  deleteCustomFood(id: number) { this.writeList("foods", this.customFoods().filter(x => x.id !== id).map(customFoodToJson)); }

  savedMeals(): SavedMeal[] {
    return this.list("meals", savedMealFromJson).sort((a, b) => a.name.toLowerCase().localeCompare(b.name.toLowerCase()));
  }
  saveMeal(m: SavedMeal) { this.writeList("meals", [...this.savedMeals().filter(x => x.id !== m.id), m].map(savedMealToJson)); }
  deleteMeal(id: number) { this.writeList("meals", this.savedMeals().filter(x => x.id !== id).map(savedMealToJson)); }

  /** A favourite is a copy with its amount. Editing the original food does not update it. */
  favourites(): Entry[] {
    return this.list("favourites", entryFromJson).sort((a, b) => a.name.toLowerCase().localeCompare(b.name.toLowerCase()));
  }
  toggleFavourite(food: Entry) { this.writeList("favourites", toggled(this.favourites(), food).map(entryToJson)); }

  /** The last unit and amount used for each food, so the next log is one tap. Device-only. */
  foodPrefs(): FoodPrefs {
    const o = this.obj("_foodPrefs") as FoodPrefs;
    return o && typeof o === "object" ? o : {};
  }
  setFoodPref(name: string, unit: AmountUnit, amount: number) {
    this.writeObj("_foodPrefs", rememberAmount(this.foodPrefs(), name, unit, amount));
  }
  /** The last quick add values, so the next one starts where the last one ended. */
  get quickAddLast(): Macros | null {
    try { return JSON.parse(this.str("_quickAdd") ?? "null"); } catch { return null; }
  }
  set quickAddLast(m: Macros | null) { this.set("_quickAdd", m ? JSON.stringify(m) : null); }

  /** Override for one weekday, 1 (Monday) to 7 (Sunday). Null removes it. */
  setWeekdayGoal(day: number, g: Macros | null) {
    this.freezePast();
    const o = this.obj("dayGoals"); if (g == null) delete o[String(day)]; else o[String(day)] = g;
    this.writeObj("dayGoals", o);
  }

  /** The data as it was just before the last restore. Device-only, so it is not in backups. */
  async saveSafetyCopy() { await this.backend.stashPhotos(); this.set("_safetyCopy", JSON.stringify(this.snapshot())); }
  safetyCopy(): Record<string, Value> | null {
    const s = this.str("_safetyCopy");
    try { return s ? JSON.parse(s) : null; } catch { return null; }
  }
  async restoreSafetyCopy() {
    const c = this.safetyCopy(); if (!c) throw new Error("No safety copy.");
    await this.replaceAll(c, await this.backend.stashedPhotos());
  }
  get lastBackup() { return this.str("lastBackup"); }
  set lastBackup(d: string | null) { this.set("lastBackup", d); }

  /** Online results kept on the phone. Not part of backups. A damaged cache is only a lost shortcut. */
  foodCache(): SavedFood[] { return this.list("_foodCache", (o): SavedFood => o); }
  addToFoodCache(fresh: SavedFood[]) { this.writeList("_foodCache", remember(this.foodCache(), fresh, FOOD_CACHE_LIMIT)); }
  cachedBarcode(code: string) { return this.foodCache().find(f => f.barcode === code)?.food ?? null; }
}
