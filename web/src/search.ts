import { Food } from "./model";

/** Lower case without accents or punctuation, so "rapsol" finds "Rapsöl". */
export const searchKey = (text: string) =>
  text.toLowerCase().replaceAll("ß", "ss").normalize("NFD").replace(/\p{Mn}+/gu, "")
    .replace(/[^\p{L}\p{N}]+/gu, " ").trim();

/** How well name fits query, higher is better. 0 means some typed word is missing. Word order is ignored. */
export function matchScore(name: string, query: string): number {
  const q = searchKey(query);
  if (!q) return 1;
  const n = searchKey(name);
  const words = q.split(" ");
  if (!words.every(w => n.includes(w))) return 0;
  const parts = n.split(" ");
  if (n === q) return 5;
  if (n.startsWith(q + " ")) return 4;
  if (n.startsWith(q)) return 3;
  if (words.every(w => parts.some(p => p.startsWith(w)))) return 2;
  return 1;
}
export const matches = (name: string, query: string) => matchScore(name, query) > 0;

/** Best matches first. Equal matches keep their order. */
export const ranked = <T>(items: T[], query: string, name: (t: T) => string): T[] =>
  items.map(i => [i, matchScore(name(i), query)] as const).sort((a, b) => b[1] - a[1]).map(x => x[0]);

const key = (f: Food) => `${searchKey(f.name)}|${Math.trunc(f.per100.kcal)}`;

/** Drops repeats with the same name and calories. */
export const distinctFoods = (foods: Food[]) => {
  const seen = new Set<string>();
  return foods.filter(f => !seen.has(key(f)) && !!seen.add(key(f)));
};

/** A food seen online, with its barcode if it was looked up by one. */
export interface SavedFood { food: Food; barcode: string | null }

/** Puts fresh first, keeps one copy of each food and its barcode, and cuts off the oldest beyond limit. */
export function remember(saved: SavedFood[], fresh: SavedFood[], limit: number): SavedFood[] {
  const groups = new Map<string, SavedFood[]>();
  for (const s of [...fresh, ...saved]) groups.set(key(s.food), [...(groups.get(key(s.food)) ?? []), s]);
  return [...groups.values()]
    .map(same => ({ ...same[0], barcode: same.find(s => s.barcode)?.barcode ?? null }))
    .slice(0, limit);
}
