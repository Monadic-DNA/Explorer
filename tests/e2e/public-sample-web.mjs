import { openBrowser } from "./public-sample-browser.mjs";
import { readFileSync, writeFileSync } from "node:fs";
import assert from "node:assert/strict";
const root = new URL("../../.test-data/public-sample/", import.meta.url)
  .pathname;
const origin = process.env.EXPLORER_TEST_URL || "http://127.0.0.1:3000";
let expected = JSON.parse(readFileSync(root + "expected.json"));
let studies = JSON.parse(readFileSync(root + "studies.json"));
const copies=Number(process.env.EXPLORER_PERF_COPIES||1);
assert.ok(Number.isInteger(copies) && copies>=1 && copies<=100);
if(copies>1){
  studies=Array.from({length:copies},(_,copy)=>studies.map(row=>({...row,id:row.id+copy*10000000}))).flat();
  expected={...expected,matches:expected.matches*copies,results:Array.from({length:copies},(_,copy)=>expected.results.map(row=>({...row,studyId:row.studyId+copy*10000000}))).flat()};
}
const { browser, page } = await openBrowser();
page.setDefaultTimeout(60000);
try {
  const errors = [];
  let analysisWorkers=0;const workerFallbacks=[];
  page.on("worker",()=>analysisWorkers++);
  page.on("console",message=>{if(message.text().includes("Background worker unavailable"))workerFallbacks.push(message.text());});
  page.on("pageerror", (e) => errors.push(e.message));
  page.on("dialog", async (dialog) => {
    console.log("DIALOG", dialog.type(), dialog.message().slice(0, 120));
    await dialog.accept();
  });
  await page.goto(origin, { waitUntil: "domcontentloaded" });
  await page.evaluate(async (studies) => {
    const db = await new Promise((res, rej) => {
      const r = indexedDB.open("gwas-catalog", 1);
      r.onupgradeneeded = () => {
        const db = r.result;
        const store = db.createObjectStore("studies", { keyPath: "id" });
        store.createIndex("snps", "snps");
        db.createObjectStore("metadata", { keyPath: "key" });
      };
      r.onsuccess = () => res(r.result);
      r.onerror = () => rej(r.error);
    });
    await new Promise((res, rej) => {
      const tx = db.transaction(["studies", "metadata"], "readwrite");
      studies.forEach((s) => tx.objectStore("studies").put(s));
      tx.objectStore("metadata").put({
        key: "catalog",
        downloadDate: new Date().toISOString(),
        fileUrl: "local-api-catalog-snapshot",
        totalStudies: studies.length,
        version: "1.0.2",
      });
      tx.oncomplete = res;
      tx.onerror = () => rej(tx.error);
    });
    db.close();
  }, studies);
  // The theme control appears when the menu is hydrated and ready for clicks.
  await page.locator('[data-tour="theme-button"]').waitFor();
  await page.getByRole("button", { name: /my data/i }).click();
  console.log("Uploading public sample");
  const start = Date.now();
  await page
    .locator("input[type=file]")
    .setInputFiles(root + "23andme-public.txt");
  const intro = page.getByRole("dialog", { name: "My DNA Story" });
  await intro.locator(".story-first").waitFor({timeout:120000});
  assert.ok(analysisWorkers >= 1);
  assert.equal(workerFallbacks.length, 0);
  console.log(`PASS upload and automatic matching in ${Date.now()-start} ms with ${analysisWorkers} workers`);
  await intro.getByRole("button", {name:/Add to Favorites/}).click();
  const favoriteName = await intro.locator("h2").innerText();
  const password = "public sample test only";
  await intro.locator(".story-save").click();
  await page.getByRole("heading", { name: "Save on This Device" }).waitFor();
  await page.getByLabel("Passphrase", { exact: true }).fill(password);
  await page.getByLabel("Confirm Passphrase", { exact: true }).fill(password);
  await page.locator(".modal-dialog").getByRole("button", { name: "Save", exact: true }).click();
  await intro.locator(".story-save").getByText("Saved", { exact: true }).waitFor();
  await intro.getByRole("button", {name:/Skip/}).click();
  await page.getByRole("button", { name: /my data/i }).click();
  await page.getByText(`${expected.parsedVariants.toLocaleString("en-US")} variants loaded`, { exact: false }).first().waitFor();
  await page.locator("#genotype-upload").setInputFiles({
    name: "replacement.txt", mimeType: "text/plain", buffer: readFileSync(root + "23andme-public.txt"),
  });
  const matching = page.getByRole("dialog", { name: "Matching your DNA" });
  await matching.getByRole("button", { name: "Cancel" }).click();
  await matching.waitFor({ state: "hidden" });
  if (!await page.locator(".my-data-dropdown").isVisible()) {
    await page.getByRole("button", { name: /my data/i }).click();
  }
  await page.locator(".genotype-status-file").filter({ hasText: "23andme-public.txt" }).waitFor();
  await page.mouse.click(1350, 950);
  await page.locator(".my-data-dropdown").waitFor({ state: "hidden" });
  await page.getByRole("button", { name: /run all/i }).click();
  await page.locator(".disclaimer-text").evaluate(element => element.scrollTop = element.scrollHeight);
  await page.locator(".disclaimer-button.primary").click();
  await page.getByRole("heading", { name: "Analysis Complete!" }).waitFor({ timeout: 120000 });
  await page.locator(".status-section.complete button").click();
  console.log("PASS variant count and manual Run All");
  writeFileSync(root + "web-errors.json", JSON.stringify(errors, null, 2));
  await page.getByRole("button", { name: /^results/i }).click();

  await page.screenshot({ path: root + "web-results.png", fullPage: true });
  const downloadEvent = page.waitForEvent("download");
  await page.getByRole("button", { name: /save.*file|export/i }).click();
  const download = await downloadEvent;
  await download.saveAs(root + "web-results.tsv");
  writeFileSync(
    root + "web-check.json",
    JSON.stringify(
      {
        variants: expected.parsedVariants,
        uploadMilliseconds: Date.now() - start,
        errors,
      },
      null,
      2,
    ),
  );
  const lines = readFileSync(root + "web-results.tsv", "utf8")
    .trim()
    .split(/\r?\n/);
  const headers = lines.shift().split("\t");
  const rows = lines.map((line) =>
    Object.fromEntries(line.split("\t").map((value, i) => [headers[i], value])),
  );
  assert.equal(rows.length, expected.matches);
  const byId = new Map(rows.map((row) => [Number(row["Study ID"]), row]));
  for (const wanted of expected.results) {
    const row = byId.get(wanted.studyId);
    assert.ok(row);
    assert.equal(row["Matched SNP"], wanted.matchedSnp);
    assert.equal(row["Your Genotype"], wanted.userGenotype);
    assert.equal(row["Effect Type"], wanted.effectType);
    assert.equal(row["Risk Level"], wanted.riskLevel);
    assert.ok(Math.abs(Number(row["Risk Score"]) - wanted.riskScore) < 1e-12);
  }
  console.log(
    "PASS all " +
      rows.length +
      " exported Web scores, genotypes, SNPs, effect types and directions match independent Python reference",
  );
  console.log("PASS web exported results", root + "web-results.tsv");
  await page.reload({ waitUntil: "domcontentloaded" });
  await page.getByRole("heading", { name: "Welcome Back", exact: true }).waitFor();
  await page.getByPlaceholder("Enter passphrase", { exact: true }).fill(password);
  await page.getByRole("button", { name: "Unlock", exact: true }).click();
  await page.getByRole("heading", { name: "Welcome Back", exact: true }).waitFor({ state: "hidden" });
  await page.locator(".favorite-list summary").click();
  assert.equal(await page.locator(".favorite-list a").first().innerText(), favoriteName);
  await page.getByRole("button", { name: /my data/i }).click();
  await page.getByText(`${expected.parsedVariants.toLocaleString("en-US")} variants loaded`, { exact: false }).first().waitFor();
  await page.mouse.click(1350, 950);
  await page.locator(".my-data-dropdown").waitFor({ state: "hidden" });
  await page.getByRole("button", { name: /^results/i }).click();
  const restoredDownload = page.waitForEvent("download");
  await page.getByRole("button", { name: /save.*file|export/i }).click();
  const restoredLines = readFileSync(await (await restoredDownload).path(), "utf8")
    .trim()
    .split(/\r?\n/);
  assert.equal(restoredLines.shift(), headers.join("\t"));
  assert.deepEqual(restoredLines.sort(), lines.sort());
  console.log("PASS encrypted browser vault restores the genome and all results after reload");
} finally {
  await browser.close();
}
