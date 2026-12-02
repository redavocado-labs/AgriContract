import { mkdirSync, readdirSync, readFileSync, writeFileSync } from "node:fs"
import path from "node:path"
import { fileURLToPath } from "node:url"

const frontendDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..")
const srcDir = path.join(frontendDir, "src")
const fontsDir = path.join(srcDir, "assets", "fonts")
const fontPath = path.join(fontsDir, "material-symbols-outlined.woff2")
const manifestPath = path.join(fontsDir, "material-symbols-icons.json")

const USER_AGENT =
  "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

function walk(dir, out = []) {
  for (const entry of readdirSync(dir, { withFileTypes: true })) {
    const fullPath = path.join(dir, entry.name)
    if (entry.isDirectory()) walk(fullPath, out)
    else if (/\.(ts|tsx)$/.test(entry.name)) out.push(fullPath)
  }
  return out
}

function collectUsedIcons() {
  const icons = new Set()
  for (const file of walk(srcDir)) {
    const source = readFileSync(file, "utf8")

    // Direct text inside className="...ms..." tags: >icon_name<
    for (const match of source.matchAll(/className=[^>]*\bms\b[^>]*>\s*([a-z][a-z0-9_]*)\s*</g)) {
      icons.add(match[1])
    }

    // Ternary expression inside className="...ms..." tags: {cond ? "a" : "b"}
    for (const match of source.matchAll(/className=[^>]*\bms\b[^>]*>\s*\{([^}]+)\}\s*</g)) {
      const expr = match[1]
      const ternary = expr.match(/\?\s*["']([a-z][a-z0-9_]*)["']\s*:\s*["']([a-z][a-z0-9_]*)["']/)
      if (ternary) {
        icons.add(ternary[1])
        icons.add(ternary[2])
      }
    }

    // Explicit icon/triggerIcon props or object properties
    for (const match of source.matchAll(/\b(?:icon|triggerIcon)\s*[:=]\s*["']([a-z][a-z0-9_]*)["']/g)) {
      icons.add(match[1])
    }
  }
  return [...icons].sort()
}

async function main() {
  const checkOnly = process.argv.includes("--check")
  const usedIcons = collectUsedIcons()

  if (checkOnly) {
    let bundled = []
    try {
      bundled = JSON.parse(readFileSync(manifestPath, "utf8"))
    } catch {
      console.error(`Missing icon manifest at ${manifestPath}. Run: npm run icons:sync`)
      process.exit(1)
    }
    const bundledSet = new Set(bundled)
    const missing = usedIcons.filter((icon) => !bundledSet.has(icon))
    if (missing.length > 0) {
      console.error(
        `Missing Material Symbols glyphs in local woff2 subset: ${missing.join(", ")}\n` +
          `Run "npm run icons:sync" in frontend/ to regenerate the subset.`
      )
      process.exit(1)
    }
    console.log(`Material Symbols subset OK (${usedIcons.length} used / ${bundled.length} bundled).`)
    return
  }

  const params = new URLSearchParams({
    family: "Material Symbols Outlined:opsz,wght,FILL,GRAD@24,400,0,0",
    icon_names: usedIcons.join(","),
    display: "block",
  })
  const cssUrl = `https://fonts.googleapis.com/css2?${params.toString()}`
  const cssRes = await fetch(cssUrl, { headers: { "User-Agent": USER_AGENT } })
  if (!cssRes.ok) {
    const body = await cssRes.text()
    throw new Error(`Google Fonts CSS request failed (${cssRes.status}): ${body.slice(0, 300)}`)
  }
  const css = await cssRes.text()
  const woffMatch = css.match(/url\((https:\/\/fonts\.gstatic\.com\/[^)]+)\)\s*format\(['"]woff2['"]\)/)
  if (!woffMatch) {
    throw new Error(`Could not find .woff2 URL in Google Fonts CSS:\n${css}`)
  }

  const fontRes = await fetch(woffMatch[1], { headers: { "User-Agent": USER_AGENT } })
  if (!fontRes.ok) {
    throw new Error(`Font download failed (${fontRes.status})`)
  }
  const buffer = Buffer.from(await fontRes.arrayBuffer())
  mkdirSync(fontsDir, { recursive: true })
  writeFileSync(fontPath, buffer)
  writeFileSync(manifestPath, `${JSON.stringify(usedIcons, null, 2)}\n`)
  console.log(
    `Saved ${usedIcons.length} icons to ${path.relative(frontendDir, fontPath)} (${(buffer.length / 1024).toFixed(1)} KB).`
  )
}

await main()
