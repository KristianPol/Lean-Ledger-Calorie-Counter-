import { Value, INT_KEYS, LONG_KEYS, isLocalKey } from "./store";
import { entryFromJson } from "./model";
import { bodyFromJson } from "./nutrition";
import { daySettingsFromJson } from "./days";
import { readZip, writeZip } from "./zip";

// Same file as the Android app: a ZIP with data.json (every saved setting and record) and photos/.
const APP = "local.caloriecounter";
const MAX_DATA = 30 * 1024 * 1024;
const PHOTO = /^\d{4}-\d{2}-\d{2}\.img$/;

export function writeBackup(data: Record<string, Value>, photos: Record<string, Uint8Array> = {}): Uint8Array {
  const values: Record<string, unknown> = {};
  for (const [k, v] of Object.entries(data)) {
    if (isLocalKey(k)) continue;
    const type = typeof v === "string" ? "string" : LONG_KEYS.includes(k) ? "long" : "int";
    values[k] = { type, value: v };
  }
  const names = Object.keys(photos).filter(d => PHOTO.test(`${d}.img`)).sort();
  // The photo list lets a restore notice a file that was cut short.
  const root = { app: APP, format: 1, photos: names.map(d => `${d}.img`), data: values };
  return writeZip([{ name: "data.json", data: new TextEncoder().encode(JSON.stringify(root)) },
    ...names.map(d => ({ name: `photos/${d}.img`, data: photos[d] }))]);
}

/** Reads and checks a backup. Throws if it is not a complete, readable backup, so bad data never replaces good. */
export interface Backup { data: Record<string, Value>; photos: Record<string, Uint8Array> }

export async function readBackup(bytes: Uint8Array): Promise<Backup> {
  const files = await readZip(bytes);
  const raw = files.get("data.json");
  if (!raw) throw new Error("This is not a LeanLedger backup.");
  if (raw.length > MAX_DATA) throw new Error("The backup is too large.");
  let root: any;
  try { root = JSON.parse(new TextDecoder().decode(raw)); } catch { throw new Error("The backup is damaged."); }
  if (root?.app !== APP || root.format !== 1) throw new Error("This is not a LeanLedger backup, or it is from a newer version.");
  for (const name of files.keys()) {
    if (name !== "data.json" && !(name.startsWith("photos/") && PHOTO.test(name.slice(7)))) {
      throw new Error("Unexpected file in backup.");
    }
  }
  for (const p of root.photos ?? []) if (!files.has(`photos/${p}`)) throw new Error("The backup is incomplete.");
  const data: Record<string, Value> = {};
  for (const [k, item] of Object.entries<any>(root.data ?? {})) {
    if (isLocalKey(k)) continue;
    const ok = item.type === "string" ? typeof item.value === "string"
      : (item.type === "int" || item.type === "long") && Number.isInteger(item.value);
    if (!ok) throw new Error("Unknown value in backup.");
    data[k] = item.value;
  }
  checkData(data);
  const photos: Record<string, Uint8Array> = {};
  for (const [name, bytes] of files) if (name.startsWith("photos/")) photos[name.slice(7, -4)] = bytes;
  return { data, photos };
}

/** Parses every known record the way the app will. Throws on anything it could not load. */
function checkData(data: Record<string, Value>) {
  const text = (k: string) => {
    const v = data[k];
    if (v === undefined) return null;
    if (typeof v !== "string") throw new Error(`Bad value for ${k}.`);
    return v;
  };
  const list = (k: string, f: (o: any) => unknown) => {
    const s = text(k); if (s == null) return;
    const a = JSON.parse(s); if (!Array.isArray(a)) throw new Error(`Bad value for ${k}.`);
    a.forEach(f);
  };
  const map = (k: string, f: (v: any, key: string) => void) => {
    const s = text(k); if (s == null) return;
    const o = JSON.parse(s);
    if (o == null || typeof o !== "object" || Array.isArray(o)) throw new Error(`Bad value for ${k}.`);
    for (const [key, v] of Object.entries(o)) f(v, key);
  };
  const need = (cond: boolean, k: string) => { if (!cond) throw new Error(`Bad value for ${k}.`); };
  const num = (v: unknown) => typeof v === "number" && isFinite(v);
  const macros = (m: any, k: string) =>
    need(m && num(m.kcal) && num(m.protein) && num(m.carbs) && num(m.fat), k);
  try {
    list("entries", o => { const e = entryFromJson(o); need(typeof e.id === "number" && typeof e.date === "string" && macros(e.macros, "entries") === undefined, "entries"); });
    list("exercises", o => need(num(o.id) && typeof o.date === "string" && num(o.kcal), "exercises"));
    list("foods", o => need(num(o.id) && typeof o.name === "string", "foods"));
    list("meals", o => { need(num(o.id) && Array.isArray(o.items), "meals"); o.items.forEach(entryFromJson); });
    list("favourites", o => entryFromJson(o));
    list("workouts", o => need(num(o.id), "workouts"));
    map("measurements", (d, k) => need(d && Object.values(d).every(num), `measurements ${k}`));
    const goal = text("goal"); if (goal) macros(JSON.parse(goal), "goal");
    map("dayGoals", (m) => macros(m, "dayGoals"));
    map("daySettings", (d) => { const s = daySettingsFromJson(d); if (s.goal) macros(s.goal, "daySettings"); });
    map("weights", (v, k) => need(/^\d{4}-\d{2}-\d{2}$/.test(k) && num(v), "weights"));
    map("water", v => need(num(v), "water"));
    map("notes", v => need(typeof v === "string", "notes"));
    map("mealGoals", v => need(num(v) && v >= 1 && v <= 100, "mealGoals"));
    const netV = text("netCarbs"); need(netV == null || netV === "true" || netV === "false", "netCarbs");
    map("steps", v => need(num(v), "steps"));
    const body = text("body"); if (body) { const o = JSON.parse(body); if (o.age != null) need(num(bodyFromJson(o).age), "body"); }
    for (const k of ["deficit", "correction"]) { const s = text(k); if (s != null) need(isFinite(Number(s)), k); }
    for (const k of ["stepSource", "correctionDate", "lastBackup"]) text(k);
    const tefV = text("countTef"); need(tefV == null || tefV === "true" || tefV === "false", "countTef");
  } catch (e) {
    throw e instanceof Error && /^Bad value|^Unknown/.test(e.message) ? e : new Error("The backup is damaged.");
  }
  for (const k of INT_KEYS) need(data[k] === undefined || typeof data[k] === "number", k);
  for (const k of LONG_KEYS) need(data[k] === undefined || typeof data[k] === "number", k);
}
