FROM node:22-alpine@sha256:83d923b3c7447fd998cbada9d918d67f64efc7375a104f4ce681f0e8cd496400 AS builder
WORKDIR /app/shared/node-eventing
COPY shared/node-eventing/package.json shared/node-eventing/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY shared/node-eventing/ ./
RUN npm run build

WORKDIR /app/pricing-service
COPY pricing-service/package.json pricing-service/package-lock.json ./
# postinstall rebuilds ../shared/node-eventing, already built above.
RUN npm ci --no-audit --no-fund --ignore-scripts
COPY pricing-service/ ./
RUN npm run build && npm prune --omit=dev --no-audit --no-fund --ignore-scripts

FROM node:22-alpine@sha256:83d923b3c7447fd998cbada9d918d67f64efc7375a104f4ce681f0e8cd496400 AS runtime
ENV NODE_ENV=production
# Same layout as the builder: node_modules/@agricontract/eventing is a relative
# symlink to ../shared/node-eventing, which has no runtime dependencies of its own.
WORKDIR /app/pricing-service
COPY --from=builder /app/shared/node-eventing/package.json /app/shared/node-eventing/package.json
COPY --from=builder /app/shared/node-eventing/dist /app/shared/node-eventing/dist
COPY --from=builder /app/pricing-service/package.json ./package.json
COPY --from=builder /app/pricing-service/node_modules ./node_modules
COPY --from=builder /app/pricing-service/dist ./dist
# Read by dist/infrastructure/persistence/migrate.js (pricing-migrate in docker-compose).
COPY --from=builder /app/pricing-service/migrations ./migrations
USER node
EXPOSE 8091
HEALTHCHECK --interval=15s --timeout=5s --start-period=30s --retries=5 \
  CMD ["node", "-e", "fetch('http://127.0.0.1:' + (process.env.SERVER_PORT || 8091) + '/health').then((r) => process.exit(r.status === 200 ? 0 : 1)).catch(() => process.exit(1))"]
CMD ["node", "dist/main.js"]
