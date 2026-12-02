import { Backend, Value } from "./store";

const STORE = "kv";
const PHOTOS = "photos";
const STASH = "photos-safety";

const wrap = <T>(r: IDBRequest<T>) =>
  new Promise<T>((ok, bad) => { r.onsuccess = () => ok(r.result); r.onerror = () => bad(r.error); });
const done = (t: IDBTransaction) =>
  new Promise<void>((ok, bad) => { t.oncomplete = () => ok(); t.onerror = t.onabort = () => bad(t.error); });

/** IndexedDB: one key-value store. Names match the Android saved data. */
export class IdbBackend implements Backend {
  private db!: IDBDatabase;
  /** Last write problem, for the UI to show. */
  error: unknown = null;

  async open() {
    const req = indexedDB.open("leanledger", 3);
    // Versions 2 and 3 add the photo stores. Existing data is kept.
    req.onupgradeneeded = () => {
      const names = req.result.objectStoreNames;
      if (!names.contains(STORE)) req.result.createObjectStore(STORE);
      if (!names.contains(PHOTOS)) req.result.createObjectStore(PHOTOS);
      if (!names.contains(STASH)) req.result.createObjectStore(STASH);
    };
    this.db = await wrap(req);
    return this;
  }

  async load() {
    const t = this.db.transaction(STORE);
    const keys = await wrap(t.objectStore(STORE).getAllKeys());
    const vals = await wrap(t.objectStore(STORE).getAll());
    return Object.fromEntries(keys.map((k, i) => [String(k), vals[i] as Value]));
  }

  put(key: string, value: Value | undefined) {
    const t = this.db.transaction(STORE, "readwrite");
    if (value === undefined) t.objectStore(STORE).delete(key); else t.objectStore(STORE).put(value, key);
    done(t).catch(e => { this.error = e; });
  }

  async replaceAll(all: Record<string, Value>, photos: Record<string, Uint8Array>) {
    // One transaction, so a failed restore leaves the old data and photos untouched.
    const t = this.db.transaction([STORE, PHOTOS], "readwrite");
    const s = t.objectStore(STORE), p = t.objectStore(PHOTOS);
    s.clear(); p.clear();
    for (const [k, v] of Object.entries(all)) s.put(v, k);
    for (const [d, b] of Object.entries(photos)) p.put(b, d);
    await done(t);
  }

  async photoDates() { return (await wrap(this.db.transaction(PHOTOS).objectStore(PHOTOS).getAllKeys())).map(String); }
  async getPhoto(date: string) {
    const v = await wrap(this.db.transaction(PHOTOS).objectStore(PHOTOS).get(date));
    return v ? new Uint8Array(v) : null;
  }
  async putPhoto(date: string, bytes: Uint8Array) {
    const t = this.db.transaction(PHOTOS, "readwrite"); t.objectStore(PHOTOS).put(bytes, date); await done(t);
  }
  async stashPhotos() {
    const keys = await wrap(this.db.transaction(PHOTOS).objectStore(PHOTOS).getAllKeys());
    const vals = await wrap(this.db.transaction(PHOTOS).objectStore(PHOTOS).getAll());
    const t = this.db.transaction(STASH, "readwrite");
    t.objectStore(STASH).clear();
    keys.forEach((k, i) => t.objectStore(STASH).put(vals[i], k));
    await done(t);
  }
  async stashedPhotos() {
    const t = this.db.transaction(STASH);
    const keys = await wrap(t.objectStore(STASH).getAllKeys());
    const vals = await wrap(t.objectStore(STASH).getAll());
    return Object.fromEntries(keys.map((k, i) => [String(k), new Uint8Array(vals[i])]));
  }
  async deletePhoto(date: string) {
    const t = this.db.transaction(PHOTOS, "readwrite"); t.objectStore(PHOTOS).delete(date); await done(t);
  }
}
