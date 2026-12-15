import { test } from "node:test";
import assert from "node:assert/strict";
import { planStory, restoreReflections, serializeReflections } from "../lib/story";
import { dataFingerprint, deserializeResults, serializeResults } from "../lib/vault-snapshots";
import type { SavedResult } from "../lib/results-manager";

test("web stories use the strongest representative and restore prose only for matching chapters", async () => {
  const row: SavedResult = {
    studyId: 1, traitName: "Height", studyTitle: "Test", riskScore: 0.2, riskLevel: "increased",
    userGenotype: "AG", matchedSnp: "rs123", riskAllele: "A", analysisDate: "2026-12-14",
    pValue: "1e-8", pValueMlog: "8", sampleSize: "20000", effectType: "beta", effectSize: "0.2",
  };
  const rows = [row, { ...row, studyId: 2, traitName: "HEIGHT", pValue: "1e-12", pValueMlog: "12" }];
  const local = await planStory(rows, new AbortController().signal);
  assert.deepEqual(local.first.map(item => item.id), [2]);
  const opening = "Imagine a walk through the woods.";
  const reflections = serializeReflections({
    ...local, enhanced: true,
    chapters: local.chapters.map(c => ({ ...c, opening, question: "What do you see?" })),
  });
  const saved = deserializeResults(serializeResults(rows, reflections, [2]));
  assert.deepEqual(saved.results, rows);
  assert.deepEqual(saved.favorites, [2]);
  assert.notEqual(dataFingerprint(null, rows), dataFingerprint(null, rows, "", [2]));
  assert.equal(restoreReflections(local, saved.reflections).chapters[0].opening, opening);
  assert.notEqual(dataFingerprint(null, rows), dataFingerprint(null, rows, reflections));
  const changed = await planStory([row], new AbortController().signal);
  assert.equal(restoreReflections(changed, saved.reflections), changed);
  assert.equal(restoreReflections(local, "bad data"), local);
  const legacy = new TextEncoder().encode(JSON.stringify({ version: 1, results: rows }));
  assert.deepEqual(deserializeResults(legacy), { results: rows, reflections: "", favorites: [] });
});
