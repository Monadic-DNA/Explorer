import type { SavedResult } from "./results-manager";
import { coreCall } from "./core";

export type Finding = {
  id: number;
  name: string;
  scene: string;
  fact: string;
  finding: string;
  evidence: string;
  accession: string;
  p: string;
};
export type Chapter = {
  title: string;
  opening: string;
  bridge: string;
  items: Finding[];
  question: string;
};
export type Book = { first: Finding[]; chapters: Chapter[]; enhanced: boolean };

// Mirror the native GROUP BY trait, max(p_mlog). Yield periodically on large imports.
export async function planStory(results: SavedResult[], signal: AbortSignal): Promise<Book> {
  const best = new Map<string, SavedResult>();
  for (let i = 0; i < results.length; i++) {
    if (i && i % 10000 === 0) {
      await new Promise(resolve => setTimeout(resolve, 0));
      signal.throwIfAborted();
    }
    const row = results[i];
    const key = row.traitName.trim().toLowerCase();
    const prev = best.get(key);
    if (!prev || Number(row.pValueMlog || 0) > Number(prev.pValueMlog || 0)) best.set(key, row);
  }
  const rows = Array.from(best.values(), ({ studyId, traitName, gwasId, pValue, pValueMlog,
    effectSize, effectType, riskLevel, sampleSize, replicationSampleSize }) => ({
    studyId, traitName, gwasId, pValue, pValueMlog, effectSize, effectType, riskLevel,
    sampleSize, replicationSampleSize,
  }));
  let worker: Worker;
  try {
    worker = new Worker(new URL("./story-worker.ts", import.meta.url), { type: "module" });
  } catch {
    return coreCall<Book>("story_plan", rows);
  }
  const stop = () => worker.terminate();
  try {
    return await new Promise<Book>((resolve, reject) => {
      signal.addEventListener("abort", () => reject(signal.reason), { once: true });
      worker.onmessage = event => resolve(event.data);
      worker.onerror = () => reject(new Error("Could not assemble your book."));
      worker.postMessage(rows);
    });
  } finally {
    stop();
  }
}

// The encrypted results snapshot needs only the validated prose and its chapter identity.
export function serializeReflections(book: Book): string {
  return JSON.stringify(book.chapters.map(({ title, items, opening, question }, chapter) => ({
    chapter, title, ids: items.map(item => item.id), opening, question,
  })));
}

export function restoreReflections(book: Book, response: string): Book {
  if (!response) return book;
  try {
    const saved = JSON.parse(response);
    const sameChapters = book.chapters.every(({ title, items }, i) =>
      saved[i]?.title === title && JSON.stringify(saved[i]?.ids) === JSON.stringify(items.map(item => item.id)));
    if (sameChapters) return coreCall<Book>("story_reflections", { book, response });
  } catch {
    // A stale or invalid reflection should never prevent reading the local edition.
  }
  return book;
}
