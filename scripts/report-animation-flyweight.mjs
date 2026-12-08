import fs from "node:fs/promises";
import path from "node:path";
import { FileBlob, SpreadsheetFile, Workbook } from "@oai/artifact-tool";

const base = "docs/benchmarks/animation-flyweight";
const [input = `${base}/raw/runs.csv`, output = `${base}/animation-flyweight-results.xlsx`, previews] =
    process.argv.slice(2);

const csv = await fs.readFile(input, "utf8");
// Preserve the exact UTC instant text, including precision finer than a JavaScript Date.
const timestampPrefix = "UTC ";
const typedCsv = csv.replace(/^(\d{4}-\d{2}-\d{2}T[^,\r\n]+Z),/gm, `${timestampPrefix}$1,`);
const source = await Workbook.fromCSV(typedCsv, { sheetName: "Raw CSV" });
const [header, ...records] = source.worksheets.getItemAt(0).getUsedRange().values;
const textColumns = new Set(["timestamp_utc", "revision", "source_sha256", "replay_sha256", "scenario", "mode", "java_runtime"]);
const runs = records.filter(row => row[0]).map(row => header.map((key, index) => {
    const value = row[index];
    if (value === null || value === undefined || value === "") return null;
    if (key === "timestamp_utc") return String(value).slice(timestampPrefix.length);
    if (textColumns.has(key)) return String(value);
    const number = Number(value);
    if (!Number.isFinite(number)) throw new Error(`Invalid value in ${key}: ${value}`);
    return number;
}));

const metrics = [
    ["Displayed entities", "entities", "#,##0"],
    ["Warm-up frames per JVM", "warmup_frames", "#,##0"],
    ["Measured frames per JVM", "measured_frames", "#,##0"],
    ["Prepare animation state (ms)", "prepare_ms", "0.000"],
    ["AnimationClip instances created", "clips_created", "#,##0"],
    ["AnimationFrame instances created", "frames_created", "#,##0"],
    ["Fallback clips", "fallback_clips", "#,##0"],
    ["Preparation allocations (KiB)", "prepare_alloc_bytes", "#,##0.0", 1024],
    ["Measured frame allocations (KiB)", "measured_alloc_bytes", "#,##0.0", 1024],
    ["Prepared scenario retained heap (KiB)", "retained_heap_bytes", "#,##0.0", 1024],
    ["Animation update median (ms/frame)", "update_p50_ms", "0.0000"],
    ["Animation update p95 (ms/frame)", "update_p95_ms", "0.0000"],
    ["Draw median (ms/frame)", "draw_p50_ms", "0.0000"],
    ["Draw p95 (ms/frame)", "draw_p95_ms", "0.0000"],
    ["Total frame median (ms/frame)", "frame_p50_ms", "0.0000"],
    ["Total frame p95 (ms/frame)", "frame_p95_ms", "0.0000"],
    ["Offscreen throughput (frames/s)", "offscreen_frames_per_s", "#,##0.0"],
    ["GC collections during frames", "gc_count", "0.0"],
    ["GC pause time during frames (ms)", "gc_pause_ms", "0.0"],
    ["Visible-game FPS (frames/s)", "visible_game_fps", "0.0"],
];

const workbook = Workbook.create();
const summary = workbook.worksheets.add("Results");
const raw = workbook.worksheets.add("Runs");
const font = "Helvetica Neue";
const ink = "#172840";
const muted = "#4D5C72";
const band = "#E8EDF4";
const inside = "#F2F6FB";
const inputInk = "#2457A0";

function styleBase(sheet, range) {
    sheet.showGridLines = false;
    const body = sheet.getRange(range);
    body.format.font = { name: font, size: 10, color: ink };
    body.format.rowHeight = 14;
    body.format.verticalAlignment = "center";
    sheet.getRange("A:A").format.columnWidthPx = 26;
}

function heading(sheet, range, label) {
    const row = sheet.getRange(range);
    row.format.font = { name: font, size: 14, bold: true, color: ink };
    row.format.rowHeight = 22;
    row.format.borders = { bottom: { style: "thin", color: ink } };
    row.getCell(0, 0).values = [[label]];
}

function headerBand(range) {
    range.format.fill = band;
    range.format.rowHeight = 14;
    range.format.font = { name: font, size: 10, bold: true, color: ink };
}

function col(index) {
    let code = "";
    for (let n = index + 1; n > 0; n = Math.floor((n - 1) / 26)) {
        code = String.fromCharCode(65 + (n - 1) % 26) + code;
    }
    return code;
}

const firstRawRow = 6;
const right = col(header.length);
styleBase(raw, `A1:${right}${runs.length + 5}`);
heading(raw, `B2:${right}2`, "Measured runs");
raw.getRange("B3").values = [["Source file raw/runs.csv"]];
raw.getRange("B3").format.font = { name: font, size: 10, color: muted };
const rawHeaders = raw.getRange(`B5:${right}5`);
rawHeaders.values = [header];
headerBand(rawHeaders);
const rawBody = raw.getRange(`B${firstRawRow}:${right}${runs.length + 5}`);
raw.getRange(`B${firstRawRow}:B${runs.length + 5}`).setNumberFormat("@");
rawBody.values = runs;
rawBody.format.font = { name: font, size: 10, color: inputInk };
raw.freezePanes.freezeRows(5);
header.forEach((key, index) => {
    const letter = col(index + 1);
    const width = key.endsWith("_sha256") ? 480 : key === "revision" ? 335
        : key === "timestamp_utc" ? 240 : Math.max(105, key.length * 8 + 14);
    raw.getRange(`${letter}:${letter}`).format.columnWidthPx = width;
    if (key.endsWith("_ms") || key === "offscreen_frames_per_s") {
        raw.getRange(`${letter}${firstRawRow}:${letter}${runs.length + 5}`).setNumberFormat("0.000000");
    }
});

styleBase(summary, "A1:D52");
summary.getRange("B:B").format.columnWidthPx = 305;
summary.getRange("C:D").format.columnWidthPx = 154;
heading(summary, "B2:D2", "Character Animation Flyweight");
summary.mergeCells("B3:D3");
summary.getRange("B3").values = [["Each result is the median across six fresh JVM runs per mode."]];
summary.getRange("B3").format.font = { name: font, size: 10, color: muted };
summary.getRange("B3:D3").format.rowHeight = 18;

const scenarioIndex = header.indexOf("scenario");
const modeIndex = header.indexOf("mode");
const checked = [];
for (const [scenario, label, titleRow] of [
    ["ordinary", "Ordinary Gameplay", 5],
    ["stress", "Stress Scenario", 29],
]) {
    const titles = summary.getRange(`B${titleRow}:D${titleRow}`);
    titles.format.font = { name: font, size: 11, bold: true, color: ink };
    titles.format.rowHeight = 20;
    titles.getCell(0, 0).values = [[label]];
    const labels = summary.getRange(`B${titleRow + 1}:D${titleRow + 1}`);
    headerBand(labels);
    labels.values = [["Metric", "Without Flyweight", "With Flyweight"]];
    for (let i = 0; i < metrics.length; i++) {
        const [metric, key, format, divider = 1] = metrics[i];
        const row = titleRow + 2 + i;
        const values = summary.getRange(`C${row}:D${row}`);
        summary.getRange(`B${row}`).values = [[metric]];
        values.setNumberFormat(format);
        values.format.horizontalAlignment = "right";
        if (i === 3 || i === 9 || i === 14) {
            summary.getRange(`B${row}:D${row}`).format.fill = inside;
        }
        const index = header.indexOf(key);
        for (const [column, mode] of ["without", "with"].entries()) {
            const indices = runs.map((record, j) => record[scenarioIndex] === scenario && record[modeIndex] === mode ? j : -1)
                .filter(j => j >= 0);
            if (indices.length !== 6) throw new Error(`Expected six ${scenario} ${mode} runs`);
            const cells = indices.map(j => `Runs!${col(index + 1)}${firstRawRow + j}`).join(",");
            const target = values.getCell(0, column);
            const rawValues = indices.map(j => runs[j][index]);
            const sorted = rawValues.filter(value => typeof value === "number").sort((a, b) => a - b);
            const unavailable = key === "visible_game_fps" ? "Not measured" : "Unavailable";
            target.formulas = [[`=IF(COUNT(${cells})=6,MEDIAN(${cells})${divider === 1 ? "" : `/${divider}` },"${unavailable}")`]];
            const expected = sorted.length === 6 ? (sorted[2] + sorted[3]) / 2 / divider : unavailable;
            checked.push([row, column + 2, expected]);
        }
    }
}

function reconcile(sheet) {
    for (const [row, column, expected] of checked) {
        const actual = sheet.getCell(row - 1, column).values[0][0];
        if (actual !== expected && (typeof actual !== "number" || typeof expected !== "number"
                || Math.abs(actual - expected) > 1e-8 * Math.max(1, Math.abs(expected)))) {
            throw new Error(`Result mismatch at ${col(column)}${row}: ${actual} versus ${expected}`);
        }
    }
}

workbook.recalculate();
reconcile(summary);
if (previews) {
    await fs.mkdir(previews, { recursive: true });
    for (const [name, sheetName, range] of [
        ["ordinary", "Results", "A1:D26"],
        ["stress", "Results", "A28:D51"],
        ["raw", "Runs", "A1:F12"],
    ]) {
        const rendered = await workbook.render({ sheetName, range, scale: 1, format: "png" });
        await fs.writeFile(path.join(previews, `${name}.png`), new Uint8Array(await rendered.arrayBuffer()));
    }
}
const xlsx = await SpreadsheetFile.exportXlsx(workbook);
await xlsx.save(output);
const reopened = await SpreadsheetFile.importXlsx(await FileBlob.load(output));
reconcile(reopened.worksheets.getItem("Results"));
const savedRaw = reopened.worksheets.getItem("Runs").getRange(`B${firstRawRow}:${right}${runs.length + 5}`).values;
if (JSON.stringify(savedRaw) !== JSON.stringify(runs)) {
    throw new Error("The exported runs differ from the input data");
}
console.log(`Saved two verified results tables from ${runs.length} raw rows to ${output}`);
