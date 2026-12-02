import { Entry } from "./model";

/** One CSV cell. Quoted, and a leading = + - @ is defused so a food name cannot run as a spreadsheet formula. */
export function cell(v: string | number | null): string {
  let s = v == null ? "" : String(v);
  if (/^[=+\-@\t\r]/.test(s) && typeof v === "string") s = "'" + s;
  return /[",\n\r]/.test(s) ? `"${s.replaceAll('"', '""')}"` : s;
}

const row = (cells: (string | number | null)[]) => cells.map(cell).join(",");
const r1 = (n: number) => Math.round(n * 10) / 10;

export function diaryCsv(entries: Entry[]): string {
  const sorted = [...entries].sort((a, b) => (a.date < b.date ? -1 : a.date > b.date ? 1 : a.id - b.id));
  return [row(["date", "meal", "name", "grams", "kcal", "protein_g", "carbs_g", "fat_g"]),
    ...sorted.map(e => row([e.date, e.meal, e.name, e.grams == null ? null : r1(e.grams), r1(e.macros.kcal),
      r1(e.macros.protein), r1(e.macros.carbs), r1(e.macros.fat)]))].join("\r\n") + "\r\n";
}

export function weightsCsv(weights: [string, number][]): string {
  return [row(["date", "kg"]), ...[...weights].reverse().map(([d, kg]) => row([d, kg]))].join("\r\n") + "\r\n";
}
