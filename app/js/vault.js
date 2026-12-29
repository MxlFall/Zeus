// Vault/Cofre: criptografia AES-GCM com chave derivada de PIN (PBKDF2).
// A lógica crypto é pura e testável; a persistência usa IndexedDB (browser).

const enc = new TextEncoder();
const dec = new TextDecoder();

// ---------- Crypto puro (testável em Node) ----------

export async function deriveKey(pin, saltB64) {
  const salt = saltB64 ? b64ToBytes(saltB64) : crypto.getRandomValues(new Uint8Array(16));
  const baseKey = await crypto.subtle.importKey(
    'raw', enc.encode(pin), 'PBKDF2', false, ['deriveKey']
  );
  const key = await crypto.subtle.deriveKey(
    { name: 'PBKDF2', salt, iterations: 100000, hash: 'SHA-256' },
    baseKey,
    { name: 'AES-GCM', length: 256 },
    false,
    ['encrypt', 'decrypt']
  );
  return { key, saltB64: bytesToB64(salt) };
}

export async function hashPin(pin, saltB64) {
  const salt = b64ToBytes(saltB64);
  const hash = await crypto.subtle.digest('SHA-256', concat(salt, enc.encode(pin)));
  return bytesToB64(new Uint8Array(hash));
}

export async function encryptBytes(key, dataBytes) {
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const ciphertext = await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, key, dataBytes);
  return { ivB64: bytesToB64(iv), dataB64: bytesToB64(new Uint8Array(ciphertext)) };
}

export async function decryptBytes(key, ivB64, dataB64) {
  const iv = b64ToBytes(ivB64);
  const data = b64ToBytes(dataB64);
  const plain = await crypto.subtle.decrypt({ name: 'AES-GCM', iv }, key, data);
  return new Uint8Array(plain);
}

export async function encryptFile(key, file) {
  const buf = new Uint8Array(await file.arrayBuffer());
  const { ivB64, dataB64 } = await encryptBytes(key, buf);
  return { ivB64, dataB64, size: file.size, type: file.type };
}

export async function decryptToFile(key, entry) {
  const plain = await decryptBytes(key, entry.ivB64, entry.dataB64);
  return new Blob([plain], { type: entry.type || 'application/octet-stream' });
}

// ---------- Helpers ----------

function bytesToB64(bytes) {
  let bin = '';
  for (let i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
  return btoa(bin);
}
function b64ToBytes(b64) {
  const bin = atob(b64);
  const bytes = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
  return bytes;
}
function concat(a, b) {
  const out = new Uint8Array(a.length + b.length);
  out.set(a); out.set(b, a.length);
  return out;
}

// ---------- Persistência (IndexedDB, browser only) ----------

const DB_NAME = 'zeus-vault';
const STORE = 'entries';
const META = 'meta';

function openDB() {
  return new Promise((resolve, reject) => {
    const req = indexedDB.open(DB_NAME, 1);
    req.onupgradeneeded = () => {
      const db = req.result;
      if (!db.objectStoreNames.contains(STORE)) db.createObjectStore(STORE, { keyPath: 'id' });
      if (!db.objectStoreNames.contains(META)) db.createObjectStore(META);
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
}

async function idbPut(store, value, key) {
  const db = await openDB();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(store, 'readwrite');
    const req = key !== undefined ? tx.objectStore(store).put(value, key) : tx.objectStore(store).put(value);
    req.onsuccess = () => resolve();
    req.onerror = () => reject(req.error);
  });
}
async function idbGet(store, key) {
  const db = await openDB();
  return new Promise((resolve, reject) => {
    const req = db.transaction(store).objectStore(store).get(key);
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
}
async function idbGetAll(store) {
  const db = await openDB();
  return new Promise((resolve, reject) => {
    const req = db.transaction(store).objectStore(store).getAll();
    req.onsuccess = () => resolve(req.result || []);
    req.onerror = () => reject(req.error);
  });
}
async function idbDelete(store, key) {
  const db = await openDB();
  return new Promise((resolve, reject) => {
    const req = db.transaction(store, 'readwrite').objectStore(store).delete(key);
    req.onsuccess = () => resolve();
    req.onerror = () => reject(req.error);
  });
}

// ---------- Vault (estado + operações) ----------

export class Vault {
  constructor() {
    this.key = null;       // CryptoKey desbloqueada
    this.saltB64 = null;
    this.pinHashB64 = null;
    this.unlocked = false;
  }

  async init() {
    this.saltB64 = await idbGet(META, 'saltB64') || null;
    this.pinHashB64 = await idbGet(META, 'pinHashB64') || null;
    return !this.pinHashB64; // true = precisa configurar PIN
  }

  async setupPin(pin) {
    const derived = await deriveKey(pin, this.saltB64);
    this.key = derived.key;
    this.saltB64 = derived.saltB64;
    this.pinHashB64 = await hashPin(pin, this.saltB64);
    await idbPut(META, this.saltB64, 'saltB64');
    await idbPut(META, this.pinHashB64, 'pinHashB64');
    this.unlocked = true;
  }

  async unlock(pin) {
    if (!this.saltB64 || !this.pinHashB64) throw new Error('Vault não configurado.');
    const attemptHash = await hashPin(pin, this.saltB64);
    if (attemptHash !== this.pinHashB64) throw new Error('PIN incorreto.');
    const derived = await deriveKey(pin, this.saltB64);
    this.key = derived.key;
    this.unlocked = true;
  }

  lock() {
    this.key = null;
    this.unlocked = false;
  }

  async addFile(file, displayName) {
    if (!this.unlocked) throw new Error('Vault bloqueado.');
    const enc = await encryptFile(this.key, file);
    const entry = {
      id: crypto.randomUUID(),
      name: displayName || file.name,
      ivB64: enc.ivB64,
      dataB64: enc.dataB64,
      size: enc.size,
      type: enc.type,
      createdAt: Date.now(),
    };
    await idbPut(STORE, entry);
    return entry;
  }

  async list() {
    const entries = await idbGetAll(STORE);
    return entries
      .map(e => ({ id: e.id, name: e.name, size: e.size, type: e.type, createdAt: e.createdAt }))
      .sort((a, b) => b.createdAt - a.createdAt);
  }

  async getEntry(id) {
    return await idbGet(STORE, id);
  }

  async openFile(id) {
    if (!this.unlocked) throw new Error('Vault bloqueado.');
    const entry = await idbGet(STORE, id);
    if (!entry) throw new Error('Entrada não encontrada.');
    return await decryptToFile(this.key, entry);
  }

  async remove(id) {
    await idbDelete(STORE, id);
  }
}
