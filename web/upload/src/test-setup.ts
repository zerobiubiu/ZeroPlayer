const memory = new Map<string, string>();
const memoryStorage: Storage = {
  get length() {
    return memory.size;
  },
  clear() {
    memory.clear();
  },
  getItem(key) {
    return memory.has(key) ? memory.get(key) ?? null : null;
  },
  key(index) {
    return [...memory.keys()][index] ?? null;
  },
  removeItem(key) {
    memory.delete(key);
  },
  setItem(key, value) {
    memory.set(key, String(value));
  },
};
Object.defineProperty(globalThis, "localStorage", { value: memoryStorage, configurable: true });

if (typeof window.matchMedia !== "function") {
  window.matchMedia = (query: string) => ({
    matches: false,
    media: query,
    onchange: null,
    addListener: () => undefined,
    removeListener: () => undefined,
    addEventListener: () => undefined,
    removeEventListener: () => undefined,
    dispatchEvent: () => false,
  });
}

const dialogProto = HTMLDialogElement.prototype;
const nativeShow = dialogProto.showModal;
dialogProto.showModal = function showModal() {
  try {
    if (typeof nativeShow === "function") nativeShow.call(this);
    else this.open = true;
  } catch {
    this.open = true;
  }
};
const nativeClose = dialogProto.close;
dialogProto.close = function close(returnValue?: string) {
  try {
    if (typeof nativeClose === "function") nativeClose.call(this, returnValue);
    else throw new Error("close missing");
  } catch {
    this.open = false;
    this.dispatchEvent(new Event("close"));
  }
};
