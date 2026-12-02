import { Backend, Value } from "./store";

const STORE = "kv";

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
    const req = indexedDB.open("leanledger", 1);
    req.onupgradeneeded = () => { req.result.createObjectStore(STORE); };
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

  async replaceAll(all: Record<string, Value>) {
    const t = this.db.transaction(STORE, "readwrite");
    const s = t.objectStore(STORE);
    s.clear();
    for (const [k, v] of Object.entries(all)) s.put(v, k);
    await done(t);
  }
}
