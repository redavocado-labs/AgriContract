#!/usr/bin/env node
// UI token and one-off checker (docs/fe/rules.md S-01, S-04, S-05, L-02, A-02, R-06).
// Report-only by default. Pass --strict to exit 1 on any violation (phase G5).
// Usage: node scripts/check-tokens.mjs [--strict] [frontend-root]
import fs from "node:fs"
import path from "node:path"

const args = process.argv.slice(2)
const strict = args.includes("--strict")
const root = path.resolve(args.find((a) => !a.startsWith("--")) ?? process.cwd())
const scanDirs = ["src/routes", "src/features", "src/shared"].map((d) => path.join(root, d))
const skip = [/\/src\/mocks\//, /component-showcase\.tsx$/, /\.test\.tsx?$/]

const allowedMaxW = new Set(["max-w-(--container-app)", "max-w-(--container-public)", "max-w-(--container-form)"])

const checks = [
  { id: "S-01", name: "hex colour", re: /#[0-9a-fA-F]{6}\b|#[0-9a-fA-F]{3}\b(?![0-9a-fA-F])/g, only: (f) => !f.endsWith(".css") },
  { id: "S-04", name: "arbitrary font size", re: /\btext-\[\d+(?:\.\d+)?(?:px|rem)\]/g },
  { id: "S-04", name: "arbitrary spacing", re: /\b-?(?:p|px|py|pt|pb|pl|pr|m|mx|my|mt|mb|ml|mr|gap|gap-x|gap-y|space-x|space-y)-\[\d+(?:\.\d+)?px\]/g },
  { id: "S-04", name: "arbitrary Tailwind colour", re: /\b(?:bg|text|border|ring|fill|stroke)-\[(?:#|rgb|hsl)[^\]]*\]/g },
  { id: "S-04", name: "raw Tailwind palette colour", re: /\b(?:bg|text|border|ring)-(?:red|green|blue|amber|yellow|emerald|orange|slate|gray|zinc|neutral|stone|sky|indigo|rose|lime|teal|cyan|violet|purple|pink|fuchsia)-\d{2,3}\b/g },
  { id: "S-05", name: "radius outside the scale", re: /\brounded-(?:xl|2xl|3xl|\[[^\]]+\])/g, only: (f) => !f.includes("/shared/ui/") },
  { id: "L-02", name: "arbitrary container width", re: /\bmax-w-\[[^\]]+\]|\bmax-w-\([^)]*\)/g, filter: (m) => !allowedMaxW.has(m) },
  { id: "A-02", name: "button smaller than 44px", re: /<Button[^>]*\bsize="(?:xs|sm|icon-xs|icon-sm)"/g, only: (f) => !f.includes("data-table") },
]

function walk(dir, out = []) {
  if (!fs.existsSync(dir)) return out
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const p = path.join(dir, entry.name)
    if (entry.isDirectory()) walk(p, out)
    else if (/\.(tsx?|css)$/.test(entry.name)) out.push(p)
  }
  return out
}

const files = scanDirs.flatMap((d) => walk(d)).filter((f) => !skip.some((r) => r.test(f.split(path.sep).join("/"))))
const problems = []

for (const file of files) {
  const rel = path.relative(root, file).split(path.sep).join("/")
  const text = fs.readFileSync(file, "utf8")
  const lines = text.split("\n")
  for (const check of checks) {
    if (check.only && !check.only(rel)) continue
    lines.forEach((line, i) => {
      for (const m of line.matchAll(check.re)) {
        if (check.filter && !check.filter(m[0])) continue
        problems.push({ rel, line: i + 1, id: check.id, name: check.name, match: m[0] })
      }
    })
  }
  // R-06: only one component (capitalised function) per route file
  if (rel.startsWith("src/routes/") && !rel.includes("/layouts/") && !rel.includes("showcase")) {
    const comps = [...text.matchAll(/^(?:export\s+)?function\s+([A-Z]\w*)/gm)].map((m) => m[1])
    if (comps.length > 1) {
      problems.push({ rel, line: 1, id: "R-06", name: "child component in route file", match: comps.slice(1).join(", ") })
    }
  }
}

const byRule = new Map()
for (const p of problems) {
  const key = `${p.id} ${p.name}`
  byRule.set(key, (byRule.get(key) ?? 0) + 1)
}

for (const p of problems) console.log(`${p.rel}:${p.line}  [${p.id}] ${p.name}: ${p.match}`)
console.log("\nTotals by rule:")
for (const [k, v] of [...byRule].sort((a, b) => b[1] - a[1])) console.log(`  ${String(v).padStart(4)}  ${k}`)
console.log(`\n${problems.length} violations in ${new Set(problems.map((p) => p.rel)).size} files.${strict ? "" : " (report mode, not blocking)"}`)

if (strict && problems.length) process.exit(1)
