import { Food, parseFood } from "./model";

// Open Food Facts (ODbL). Only on submit, never on every letter.
const FIELDS = "code,product_name,brands,nutriments,serving_quantity";

async function get(url: string): Promise<any | null> {
  const r = await fetch(url, { signal: AbortSignal.timeout(15_000) });
  if (r.status === 404) return null;
  if (!r.ok) throw new Error(`Food search failed (${r.status}).`);
  return r.json();
}

export async function searchFoods(query: string): Promise<Food[]> {
  const j = await get(`https://search.openfoodfacts.org/search?q=${encodeURIComponent(query)}&page_size=30&fields=${FIELDS}`);
  return (j?.hits ?? []).map(parseFood).filter((f: Food | null): f is Food => f != null);
}

/** Null when the barcode is unknown or has no usable nutrition data. */
export async function barcodeFood(code: string): Promise<Food | null> {
  const j = await get(`https://world.openfoodfacts.org/api/v2/product/${encodeURIComponent(code)}.json?fields=${FIELDS}`);
  return j?.product ? parseFood(j.product) : null;
}
