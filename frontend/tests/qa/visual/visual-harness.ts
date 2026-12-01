import { expect, type Page } from "@playwright/test"

/**
 * Mandatory responsive viewports for visual regression (rule M-09).
 */
export const VISUAL_VIEWPORTS = [
  { name: "mobile-390", width: 390, height: 844 },
  { name: "tablet-768", width: 768, height: 1024 },
  { name: "desktop-1440", width: 1440, height: 900 },
] as const

/**
 * Stabilizes fonts, animations, and transitions before taking a screenshot
 * so visual baselines do not flake across machines.
 */
export async function stabilizeForScreenshot(page: Page): Promise<void> {
  await page.emulateMedia({ reducedMotion: "reduce" })
  await page.addStyleTag({
    content: `
      *, *::before, *::after {
        animation-duration: 0s !important;
        animation-delay: 0s !important;
        transition-duration: 0s !important;
        transition-delay: 0s !important;
        caret-color: transparent !important;
      }
    `,
  })
  await page.evaluate(async () => {
    if ("fonts" in document) {
      await document.fonts.ready
    }
  })
}

/**
 * Captures and compares screenshots at 390, 768, and 1440 px for a route.
 * Baselines are committed only after product owner approval (rewrite-plan G4/G5).
 */
export async function expectResponsiveScreenshots(
  page: Page,
  routePath: string,
  screenName: string,
  options?: { fullPage?: boolean; waitForSelector?: string }
): Promise<void> {
  for (const vp of VISUAL_VIEWPORTS) {
    await page.setViewportSize({ width: vp.width, height: vp.height })
    await page.goto(routePath, { waitUntil: "networkidle" })
    if (options?.waitForSelector) {
      await page.waitForSelector(options.waitForSelector)
    }
    await stabilizeForScreenshot(page)
    await expect(page).toHaveScreenshot(`${screenName}-${vp.name}.png`, {
      fullPage: options?.fullPage ?? true,
      animations: "disabled",
    })
  }
}
