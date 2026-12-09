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
  await page.getByRole("button", { name: /my data/i }).click();
  console.log("Uploading public sample");
  const start = Date.now();
  await page
    .locator("input[type=file]")
    .setInputFiles(root + "23andme-public.txt");
  await page
    .getByText("929,696 variants loaded", { exact: false })
    .first()
    .waitFor({ timeout: 120000 });
  console.log(
    "PASS actual Web upload:",
    expected.parsedVariants,
    "variants in",
    Date.now() - start,
    "ms",
  );
  await page.screenshot({ path: root + "web-uploaded.png", fullPage: true });
  await page.mouse.click(1350, 950);
  await page.locator(".my-data-dropdown").waitFor({ state: "hidden" });
  console.log(
    "RUN buttons",
    await page.getByRole("button", { name: /run all/i }).count(),
  );
  await page.getByRole("button", { name: /run all/i }).click();
  await page.locator(".disclaimer-text").evaluate((e) => {
    e.scrollTop = e.scrollHeight;
    e.dispatchEvent(new Event("scroll", { bubbles: true }));
  });
  const analysisStart=Date.now();
  await page.getByRole("button", { name: /I Understand/ }).click();
  await page
    .getByRole("heading", { name: "Analysis Complete!", exact: true })
    .waitFor();

  assert.ok(analysisWorkers>=1,"Chromium Run All must execute background workers");
  assert.equal(workerFallbacks.length,0,"Background workers must successfully run Rust");
  console.log(`PASS Run All: ${studies.length} studies, ${expected.matches} matches in ${Date.now()-analysisStart} ms using ${analysisWorkers} workers`);
  await page.screenshot({ path: root + "web-runall.png", fullPage: true });
  writeFileSync(root + "web-errors.json", JSON.stringify(errors, null, 2));
  await page.getByRole("button", { name: "Close", exact: true }).last().click();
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
  const password = "public sample test only";
  await page.getByRole("button", { name: "Save", exact: true }).click();
  await page.getByRole("heading", { name: "Save on This Device" }).waitFor();
  await page.getByLabel("Passphrase", { exact: true }).fill(password);
  await page.getByLabel("Confirm Passphrase", { exact: true }).fill(password);
  await page.locator(".modal-dialog").getByRole("button", { name: "Save", exact: true }).click();
  await page.locator('[data-tour="save-button"]').getByText("Saved", { exact: true }).waitFor();
  await page.reload({ waitUntil: "domcontentloaded" });
  await page.getByRole("heading", { name: "Welcome Back", exact: true }).waitFor();
  await page.getByPlaceholder("Enter passphrase", { exact: true }).fill(password);
  await page.getByRole("button", { name: "Unlock", exact: true }).click();
  await page.getByRole("heading", { name: "Welcome Back", exact: true }).waitFor({ state: "hidden" });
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
