import path from 'node:path'
import { configDefaults, defineConfig } from 'vitest/config'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react(), tailwindcss()],
  build: {
    manifest: true,
    rolldownOptions: {
      output: {
        codeSplitting: {
          groups: [
            {
              name: 'vendor-react',
              test: /node_modules\/(react|react-dom|react-router|react-router-dom|scheduler)\//,
              priority: 30,
            },
            {
              name: 'vendor-query',
              test: /node_modules\/(@tanstack\/|axios|zustand)/,
              priority: 25,
            },
            {
              name: 'shared-shell',
              test: /src\/shared\/(?:api|auth|lib|layout|ui\/(?:button|banner|error-state|toast|app-sidebar|brand-logo|drawer|render-error-boundary|status-badge|skeleton|icon-button))/,
              priority: 22,
            },
            {
              name: 'vendor-keycloak',
              test: /node_modules\/keycloak-js\//,
              priority: 20,
            },
            {
              name: 'vendor-base-ui',
              test: /node_modules\/(@base-ui|@floating-ui)\//,
              priority: 18,
            },
            {
              name: 'vendor-leaflet',
              test: /node_modules\/(leaflet|react-leaflet|@react-leaflet)\//,
              priority: 15,
            },
            {
              name: 'feat-admin',
              test: /src\/features\/(audit|security|staff)\//,
              priority: 10,
            },
            {
              name: 'feat-moderation',
              test: /src\/features\/(moderation|level2-inspection|reputation)\//,
              priority: 10,
            },
            {
              name: 'feat-seller',
              test: /src\/features\/(seller-catalog|eudr)\//,
              priority: 10,
            },
            {
              name: 'feat-workspace',
              test: /src\/features\/(rfq|conversations|escrow)\//,
              priority: 10,
            },
          ],
        },
      },
    },
  },
  resolve: {
    alias: {
      '@': path.resolve(__dirname, './src'),
    },
  },
  test: {
    exclude: [...configDefaults.exclude, '**/.stryker-tmp/**'],
  },
  server: {
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
      '/ws': {
        target: 'http://localhost:8080',
        ws: true,
        changeOrigin: true,
      },
    },
  },
})
